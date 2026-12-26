#!/usr/bin/env python3
"""Rehearse binary rollback against a disposable local review database."""
import hashlib,json,os,subprocess,time
from pathlib import Path
from uuid import uuid4
from urllib.error import URLError
from phase122_review_stress import call
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.24/binary-rollback-results.json'
STORE=ROOT/'target/phase124-store'
OLD=ROOT/'target/phase124-baseline.jar'
EXPECTED='5952b5223f56bff804c13f7f0208bef975fcaa92558ba65910cb3bb38bb9fb56'
NEW_BASE='http://127.0.0.1:18087'
OLD_BASE='http://127.0.0.1:18089'
def main():
    assert hashlib.sha256(OLD.read_bytes()).hexdigest()==EXPECTED
    assert STORE.is_dir()
    env=os.environ.copy()
    env.update(PARSER_DIAGNOSTICS_DIR=str(STORE),REVIEW_JDBC_URL='jdbc:postgresql://localhost:15424/document_parser',
        REVIEW_JDBC_USER=os.environ['USER'],DOCLING_URL='http://127.0.0.1:15001',OLLAMA_URL='http://127.0.0.1:11434')
    ident=str(uuid4())
    (STORE/(ident+'.json')).write_text('{"httpStatus":200,"response":{"extractedDocument":{}}}')
    path='/api/v1/documents/'+ident+'/review'
    def action(base,name,rev,key=None):
        return call(base,path+'/lifecycle',{'action':name,'reason':'rollback rehearsal','reviewer':'test'},key or uuid4(),rev)[0]
    result={'baselineJarSha256':EXPECTED}
    try:
        assert action(NEW_BASE,'START',0)==201
        key=uuid4();assert action(NEW_BASE,'APPROVE',1,key)==201
        with (ROOT/'target/phase124-processes/rollback-baseline.log').open('wb') as log:
            java=Path('/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/java')
            proc=subprocess.Popen([str(java),'-Xmx512m','-jar',str(OLD),'--server.port=18089'],env=env,stdout=log,stderr=subprocess.STDOUT)
            try:
                deadline=time.monotonic()+60
                while True:
                    try:
                        code,history=call(OLD_BASE,path)
                        if code==200:break
                    except (OSError,URLError):pass
                    if proc.poll() is not None or time.monotonic()>deadline:raise RuntimeError('Baseline did not become ready')
                    time.sleep(.2)
                assert history['reviewRevision']==2 and history['reviewState']=='APPROVED'
                assert action(OLD_BASE,'APPROVE',1,key)==200
                assert action(OLD_BASE,'REOPEN',0)==409
                assert action(OLD_BASE,'REOPEN',2)==201
                status,history=call(NEW_BASE,path)
                assert status==200 and history['reviewRevision']==3 and history['reviewState']=='REOPENED'
                result.update(status='PASS',baselineReadRevision=2,replay=200,staleRevision=409,
                    baselineWrite=201,forwardReadRevision=3)
            finally:
                proc.terminate();proc.wait(timeout=20)
    except Exception as e:
        result.update(status='FAIL',error=repr(e));raise
    finally:OUT.write_text(json.dumps(result,indent=2)+'\n')
if __name__=='__main__':main()
