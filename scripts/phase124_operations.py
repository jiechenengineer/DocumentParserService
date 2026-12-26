#!/usr/bin/env python3
"""Migration, latency and recovery checks for the disposable Phase 1.24 stack."""
import json,os,subprocess,time,statistics
from pathlib import Path
from uuid import uuid4
from phase124_concurrency import Database
from phase122_review_stress import call
ROOT=Path(__file__).resolve().parents[1]
STORE=ROOT/'target/phase124-store'
PG=ROOT/'target/phase124-pg/data'
PGCTL='/opt/homebrew/opt/postgresql@17/bin/pg_ctl'
DSN='host=localhost port=15424 dbname=document_parser'
BASE='http://127.0.0.1:18087'
OUT=ROOT/'docs/evaluations/phase-1.24/operations-results.json'
def main():
    assert PG.is_dir() and STORE.is_dir() and 'phase-1.24' in str(PG)
    result={};db=Database(DSN)
    def fresh():
        ident=str(uuid4())
        (STORE/(ident+'.json')).write_text('{"httpStatus":200,"response":{"extractedDocument":{}}}')
        return ident,'/api/v1/documents/'+ident+'/review'
    def action(base,path,act,key,rev):
        return call(base,path+'/lifecycle',{'action':act,'reason':'local verification','reviewer':'test'},key,rev)[0]
    try:
        ident,path=fresh()
        legacy=STORE/(ident+'.review');legacy.mkdir()
        (legacy/'old.json').write_text(json.dumps({'decisionId':'legacy','kind':'LIFECYCLE',
            'timestamp':'2026-01-01T00:00:00Z','reviewState':'IN_PROGRESS'}))
        status,history=call(BASE,path)
        assert status==200 and history['reviewRevision']==1 and history['reviewState']=='IN_PROGRESS'
        key=uuid4()
        assert action(BASE,path,'APPROVE',key,1)==201
        assert action('http://127.0.0.1:18088',path,'APPROVE',key,1)==200
        status,history=call(BASE,path)
        assert status==200 and history['reviewRevision']==2 and history['reviewState']=='APPROVED'
        result['legacyImport']={'status':'PASS','revision':2,'replay':200}
        bad,badpath=fresh();d=STORE/(bad+'.review');d.mkdir()
        for n in (1,2):
            (d/(str(n)+'.json')).write_text(json.dumps({'revision':1,'decisionId':str(n),'reviewState':'IN_PROGRESS'}))
        status,_=call(BASE,badpath);assert status==409
        result['conflictingLegacy']={'status':'PASS','httpStatus':status}
        times=[]
        for _ in range(100):
            start=time.perf_counter()
            status,_=call(BASE,path)
            times.append((time.perf_counter()-start)*1000)
            assert status==200
        ordered=sorted(times)
        result['reviewReadLatencyMs']={'samples':len(times),'p50':round(statistics.median(times),3),
            'p95':round(ordered[94],3),'p99':round(ordered[98],3),'max':round(max(times),3),
            'scope':'Sequential local reads, not a production capacity benchmark'}
        fail,failpath=fresh();assert call(BASE,failpath)[0]==200
        db.query("""CREATE FUNCTION phase124_fail_event() RETURNS trigger LANGUAGE plpgsql AS
            $$ BEGIN RAISE EXCEPTION 'controlled rollback'; END $$""")
        db.query(f"""CREATE TRIGGER phase124_fail BEFORE INSERT ON review_event FOR EACH ROW
            WHEN (NEW.document_id = '{fail}'::uuid) EXECUTE FUNCTION phase124_fail_event()""")
        key=uuid4()
        try:
            code=action(BASE,failpath,'START',key,0)
            head,events=db.query(f"SELECT revision,(SELECT count(*) FROM review_event WHERE document_id='{fail}') FROM review_head WHERE document_id='{fail}'")[0]
            assert (code,head,events)==(500,'0','0')
            result['rollback']={'status':'PASS','httpStatus':code,'head':int(head),'events':int(events)}
        finally:
            db.query('DROP TRIGGER phase124_fail ON review_event')
            db.query('DROP FUNCTION phase124_fail_event()')
        assert action(BASE,failpath,'START',key,0)==201
        assert action(BASE,failpath,'START',key,0)==200
        result['retry']={'status':'PASS','first':201,'replay':200}
        db.close();db=None
        subprocess.run([PGCTL,'-D',str(PG),'-l',str(ROOT/'target/phase124-processes/postgres.log'),
            '-o','-p 15424 -k /private/tmp','-w','restart'],check=True)
        db=Database(DSN)
        status,history=call(BASE,path)
        assert status==200 and history['reviewRevision']==2 and history['reviewState']=='APPROVED'
        result['databaseRestart']={'status':'PASS','revision':2,'state':'APPROVED'}
        env=os.environ.copy()
        env.update(PARSER_DIAGNOSTICS_DIR=str(STORE),REVIEW_JDBC_URL='jdbc:postgresql://localhost:15424/document_parser',
                   REVIEW_JDBC_USER=os.environ.get('USER','j'))
        restarts=0
        for _ in range(2):
            with (ROOT/'target/phase124-processes/restart.log').open('ab') as log:
                proc=subprocess.Popen(['java','-Xmx512m','-jar',str(ROOT/'target/document-parser-1.0.0.jar'),
                    '--server.port=18089'],env=env,stdout=log,stderr=subprocess.STDOUT)
                try:
                    deadline=time.monotonic()+45
                    while True:
                        try:
                            status,history=call('http://127.0.0.1:18089',path)
                            if status==200:break
                        except OSError:pass
                        except Exception as e:
                            if not isinstance(getattr(e,'reason',None),OSError):raise
                        if proc.poll() is not None or time.monotonic()>deadline:
                            raise RuntimeError('Restarted application did not become ready')
                        time.sleep(.2)
                    assert history['reviewRevision']==2 and history['reviewState']=='APPROVED'
                    restarts+=1
                finally:proc.terminate();proc.wait(timeout=20)
        result['applicationRestart']={'status':'PASS','restarts':restarts,'revision':2}
        result['status']='PASS'
    except Exception as e:
        result['status']='FAIL';result['error']=repr(e);raise
    finally:
        if db:db.close()
        OUT.write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':main()
