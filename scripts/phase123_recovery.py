#!/usr/bin/env python3
"""Rollback, revision, restart and reconnect checks on the disposable database."""
import os,subprocess,time,json
from pathlib import Path
from uuid import uuid4
from concurrent.futures import ThreadPoolExecutor
from phase123_concurrency import Database
from phase122_review_stress import call

ROOT=Path(__file__).resolve().parents[1]
PG='/opt/homebrew/opt/postgresql@17/bin/pg_ctl'
STORE=ROOT/'target/phase123-review-store'
DSN='host=localhost port=15423 dbname=document_parser'
def main():
    id=str(uuid4());(STORE/(id+'.json')).write_text('{"httpStatus":200,"response":{"extractedDocument":{}}}')
    path='/api/v1/documents/'+id+'/review';base='http://127.0.0.1:18082';other='http://127.0.0.1:18083'
    db=Database(DSN);result={}
    def act(url,action,key,rev):
        return call(url,path+'/lifecycle',{'action':action,'reason':'recovery test','reviewer':'test'},key,rev)[0]
    try:
        assert call(base,path)[0]==200
        db.query("""CREATE OR REPLACE FUNCTION phase123_fail_event() RETURNS trigger LANGUAGE plpgsql AS
            $$ BEGIN RAISE EXCEPTION 'controlled test rollback'; END $$""")
        db.query(f"""CREATE TRIGGER phase123_fail BEFORE INSERT ON review_event FOR EACH ROW
            WHEN (NEW.document_id = '{id}'::uuid) EXECUTE FUNCTION phase123_fail_event()""")
        key=uuid4()
        try:
            failed=act(base,'START',key,0)
            head,events=db.query(f"SELECT revision,(SELECT count(*) FROM review_event WHERE document_id='{id}') FROM review_head WHERE document_id='{id}'")[0]
            result['rollback']={'status':failed,'head':int(head),'events':int(events)}
            assert (failed,head,events)==(500,'0','0')
        finally:
            db.query('DROP TRIGGER phase123_fail ON review_event');db.query('DROP FUNCTION phase123_fail_event()')
        retry=act(other,'START',key,0);replay=act(base,'START',key,0)
        result['retry']={'status':retry,'replay':replay};assert (retry,replay)==(201,200)
        with ThreadPoolExecutor(max_workers=2) as pool:
            valid=pool.submit(act,base,'APPROVE',uuid4(),1)
            stale=pool.submit(act,other,'START',uuid4(),0)
            codes=[valid.result(),stale.result()]
        result['differentRevisions']={'statuses':codes};assert codes==[201,409]
        db.close();db=None
        subprocess.run([PG,'-D',str(ROOT/'target/phase123-pg/data'),'-l',
            str(ROOT/'target/phase123-processes/postgres.log'),'-o','-p 15423 -k /private/tmp','restart'],check=True)
        db=Database(DSN)
        code,history=call(other,path)
        result['databaseRestart']={'status':code,'revision':history.get('reviewRevision'),'state':history.get('reviewState')}
        assert code==200 and history['reviewRevision']==2 and history['reviewState']=='APPROVED'
        env=os.environ.copy();env.update({'PARSER_DIAGNOSTICS_DIR':str(STORE),
             'REVIEW_JDBC_URL':'jdbc:postgresql://localhost:15423/document_parser',
             'REVIEW_JDBC_USER':os.environ.get('USER','j')})
        def start():
            log=open(ROOT/'target/phase123-processes/restart-app.log','ab')
            proc=subprocess.Popen(['java','-jar',str(ROOT/'target/phase123-app.jar'),'--server.port=18085'],
                                  env=env,stdout=log,stderr=subprocess.STDOUT)
            deadline=time.monotonic()+30
            while time.monotonic()<deadline:
                try:
                    if call('http://127.0.0.1:18085',path)[0]==200:return proc
                except OSError:pass
                except Exception as e:
                    if not isinstance(getattr(e,'reason',None),OSError):raise
                time.sleep(.2)
            proc.terminate();raise RuntimeError('Application did not start')
        for n in range(2):
            proc=start()
            try:
                code,history=call('http://127.0.0.1:18085',path)
                assert code==200 and history['reviewRevision']==2 and history['reviewState']=='APPROVED'
            finally:proc.terminate();proc.wait(timeout=15)
        result['applicationRestart']={'status':200,'revision':2,'state':'APPROVED','restarts':2}
        result['status']='PASS'
    except Exception as e:
        result['status']='FAIL';result['error']=repr(e);raise
    finally:
        if db:db.close()
        (ROOT/'docs/evaluations/phase-1.23/review-recovery-results.json').write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':main()
