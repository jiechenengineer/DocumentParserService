#!/usr/bin/env python3
"""Preserve the completed development run's diagnostic snapshots and timings."""
import hashlib,json,shutil,statistics
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.24'
def main():
    report=json.loads((OUT/'development-evaluation-report.json').read_text())
    dest=OUT/'evidence'/'development-diagnostics'
    dest.mkdir(parents=True,exist_ok=True)
    records=[]
    for row in report['documentResults']:
        ident=row['id']
        src=ROOT/'target/evaluation-diagnostics'/(ident+'.json')
        data=json.loads(src.read_text())
        assert row['diagnosticRetained'] and data['response']['documentId']==data['documentId']
        assert data['httpStatus']==row['httpStatus']
        target=dest/src.name
        shutil.copyfile(src,target)
        records.append({'fixture':ident,'documentId':data['documentId'],'startedAt':data['executionStartedAt'],
            'elapsedMs':data['processingMetrics']['elapsedMs'],'sha256':hashlib.sha256(target.read_bytes()).hexdigest()})
    times=sorted(r['elapsedMs'] for r in records)
    result={'scope':'Local sequential development parses during verification; not a production load test',
        'samples':len(times),'p50Ms':statistics.median(times),'p95Ms':times[min(len(times)-1,int(.95*len(times)))],
        'maxMs':max(times),'documents':records}
    (OUT/'parse-performance.json').write_text(json.dumps(result,indent=2)+'\n')
    print('Preserved',len(records),'diagnostics')
if __name__=='__main__':main()
