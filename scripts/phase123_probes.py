#!/usr/bin/env python3
"""Replay immutable Phase 1.22 synthetic probes, without modifying historical reports."""
import argparse,json,os
from collections import Counter
from pathlib import Path
from phase122_evaluation import ROOT,BASE_LINES,CASES,pdf,sha,parse,same,dump
OLD=ROOT/'docs/evaluations/phase-1.22'
OUT=ROOT/'docs/evaluations/phase-1.23'
def main():
    p=argparse.ArgumentParser();p.add_argument('--set',choices=['negative','layout'],required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
    if a.output.exists():raise SystemExit('Output exists; choose a new path')
    name='synthetic-probe-manifest.json' if a.set=='negative' else 'layout-probe-manifest.json'
    manifest=json.loads((OLD/name).read_text());results=[];counts=Counter()
    for row in manifest:
        if a.set=='negative':
            case=next(c for c in CASES if c[0]==row['id'])
            lines=BASE_LINES+case[1]
            if row['id']=='missing_net':lines=[s for s in lines if not s.startswith('Net Pay:')]
            data=pdf(lines)
        else:
            data=(ROOT/'datasets/phase-1.23-layout-pdfs'/(row['id']+'.pdf')).read_bytes()
        if sha(data)!=row['sha256']:raise RuntimeError('Probe hash mismatch')
        status,response=parse(data,os.environ.get('PARSER_BASE_URL','http://127.0.0.1:18084'))
        fields={}
        for field,expected in row['expected'].items():
            actual=response.get('extractedDocument',{}).get(field,{})
            value=actual.get('value'); accepted=actual.get('status')=='EXTRACTED' and value is not None
            result=('INCORRECT_ACCEPTANCE' if accepted else 'CORRECT_ABSTENTION') if expected is None else (
                ('CORRECT' if same(expected,value) else 'INCORRECT') if accepted else 'WITHHELD')
            counts[result]+=1
            fields[field]={'expected':expected,'actual':value,'status':actual.get('status'),'outcome':result,
                           'evidence':actual.get('evidence')}
        results.append({'id':row['id'],'sha256':row['sha256'],'httpStatus':status,'fields':fields})
        print(row['id'],status,flush=True)
    dump(a.output,{'scope':'Development-exposed synthetic regression',
          'counts':dict(counts),'results':results})
if __name__=='__main__':main()
