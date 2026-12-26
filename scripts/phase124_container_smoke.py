#!/usr/bin/env python3
"""Exercise the locally built image after all other Docling evaluations finish."""
import json,time
from pathlib import Path
from phase122_evaluation import ROOT,parse
from phase122_review_stress import call
BASE='http://127.0.0.1:18090'
OUT=ROOT/'docs/evaluations/phase-1.24/container-smoke.json'
def main():
    rows=[]
    try:
        for filename,kind in [('bank_04.pdf','BANK_STATEMENT'),('paystub_03.pdf','PAYSTUB')]:
            start=time.monotonic()
            code,body=parse((ROOT/'starter-pack/pdf'/filename).read_bytes(),BASE)
            row={'fixture':filename,'httpStatus':code,'documentType':body.get('documentType'),
                 'processingStatus':body.get('processingStatus'),'metadata':body.get('processingMetadata'),
                 'elapsedMs':round((time.monotonic()-start)*1000)}
            rows.append(row)
            assert code==200 and row['documentType']==kind and row['processingStatus']=='COMPLETED',row
            ident=body['documentId']
            status,review=call(BASE,'/api/v1/documents/'+ident+'/review')
            row['reviewStatus']=status
            assert status==200 and review.get('documentId')==ident
            assert row['metadata']['buildVersion']=='phase-1.24'
            print(filename,code,kind,flush=True)
    finally:OUT.write_text(json.dumps({'results':rows},indent=2)+'\n')
if __name__=='__main__':main()
