#!/usr/bin/env python3
"""Evaluate the preserved, now development-exposed supplementary set."""
import json,os,argparse
from collections import Counter,defaultdict
from pathlib import Path
from phase122_evaluation import ROOT,sha,parse,same,dump
OUT=ROOT/'docs/evaluations/phase-1.23'
def main():
    cli=argparse.ArgumentParser()
    cli.add_argument('--output',type=Path,required=True)
    args=cli.parse_args()
    if args.output.exists():raise SystemExit('Output exists; choose a new path')
    manifest=json.loads((ROOT/'docs/evaluations/phase-1.22/payslip-validation-manifest.json').read_text())
    store=Path(os.environ.get('PARSER_DIAGNOSTICS_DIR',ROOT/'target/phase123-live-diagnostics'))
    results=[];totals=Counter();byfield=defaultdict(Counter)
    for d in manifest:
        data=(ROOT/'datasets/phase-1.23-supplementary-pdfs'/(d['id']+'.pdf')).read_bytes()
        if sha(data)!=d['sha256']:raise RuntimeError('PDF changed')
        status,response=parse(data,os.environ.get('PARSER_BASE_URL','http://127.0.0.1:18084'))
        did=response.get('documentId')
        diagnostic={}
        if did and (store/(did+'.json')).exists():
            diagnostic=json.loads((store/(did+'.json')).read_text()).get('fields',{})
        fields={}
        for field,expected in d['expected'].items():
            actual=response.get('extractedDocument',{}).get(field,{})
            value=actual.get('value'); state=actual.get('status')
            accepted=value is not None and state=='EXTRACTED'
            outcome=('CORRECT' if same(expected,value) else 'INCORRECT') if accepted else (
                'PROCESSING_FAILED' if status!=200 else 'WITHHELD')
            totals[outcome]+=1;byfield[field][outcome]+=1
            fields[field]={'expected':expected,'actual':value,'status':state,'outcome':outcome,
                'diagnostic':diagnostic.get(field)}
        results.append({'id':d['id'],'sha256':d['sha256'],'httpStatus':status,
                        'documentType':response.get('documentType'),'documentId':did,
                        'unscoredAcceptedFields':{k:v for k,v in response.get('extractedDocument',{}).items()
                            if k not in d['expected'] and isinstance(v,dict) and v.get('status')=='EXTRACTED' and v.get('value') is not None},
                        'fields':fields})
        dump(ROOT/'target/phase123-payslip-progress.json',results)
        print(d['id'],status,flush=True)
    dump(args.output,{'scope':'Previously exposed validation split; development evidence only',
        'documents':len(results),'fields':sum(totals.values()),'outcomes':dict(totals),
        'byField':dict(byfield),'results':results})
if __name__=='__main__':main()
