#!/usr/bin/env python3
"""Verify and describe preserved Phase 1.22 inputs without changing labels."""
from pathlib import Path
import gzip,hashlib,json,sys
from collections import Counter
from render_payslips_phase17 import spans,FIELDS,normalize_value
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.23'
OLD=ROOT/'docs/evaluations/phase-1.22'
WORK=ROOT/'target/phase122-payslips'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def main():
    if (OUT/'baseline-manifest.json').exists():
        raise SystemExit('Baseline already frozen; refusing to overwrite evidence')
    manifest=json.loads((OLD/'payslip-validation-manifest.json').read_text())
    predictions=json.loads((WORK/'predictions.json').read_text())
    meta=json.loads((ROOT/'datasets/payslips-layout-v1/manifest.json').read_text())
    data=ROOT/'datasets/payslips-layout-v1/validation.jsonl.gz'
    assert sha(data)==meta['splits']['validation']['sha256']
    with gzip.open(data,'rt') as f: annotations=[json.loads(line)['annotation'] for line in f]
    rows=[]
    for doc,pred,ann in zip(manifest,predictions,annotations):
        assert doc['id']==pred['id'] and sha(WORK/(doc['id']+'.pdf'))==doc['sha256']
        evidence={}
        for tag,text in spans(ann):
            if tag in FIELDS:
                field=FIELDS[tag]
                evidence.setdefault(field,[]).append({'text':text,'normalized':normalize_value(field,text)})
        for field,expected in doc['expected'].items():
            p=pred['fields'][field]
            correct=p['status']=='EXTRACTED' and p['value']==expected
            category=('CORRECT' if correct else 'PROCESSING_422' if pred['httpStatus']==422
                else 'UNRESOLVED_'+str(p['status']))
            rows.append({'document':doc['id'],'pdfSha256':doc['sha256'],'field':field,'expected':expected,
              'actual':p['value'],'status':p['status'],'httpStatus':pred['httpStatus'],
              'sourceAnnotationEvidence':evidence.get(field,[]),'candidateEvidence':None,
              'rootCause':category,'causeConfidence':'OUTCOME_ONLY' if not correct else 'OBSERVED',
              'abstentionCorrect':None if not correct else False,
              'generalizableFix':None,'regressionReference':None})
    files={}
    for p in sorted((ROOT/'docs/evaluations').rglob('*')):
        if p.is_file() and OUT not in p.parents:files[str(p.relative_to(ROOT))]=sha(p)
    for p in sorted((ROOT/'src').rglob('*')):
        if p.is_file():files[str(p.relative_to(ROOT))]=sha(p)
    record={'baseHead':'0670b8cd5e17142f44ecd447e3674b831edf3dd9',
      'phase121ImplementationCommit':None,'phase122EvaluationCommit':None,
      'note':'Both phases were uncommitted. File hashes identify the copied effective baseline.',
      'supplementaryDocuments':len(manifest),'eligibleFields':len(rows),
      'sourceDatasetSha256':sha(data),'manifestSha256':sha(OLD/'payslip-validation-manifest.json'),
      'previousResultsSha256':sha(OLD/'payslip-validation-results.json'),
      'previousPredictionsSha256':sha(WORK/'predictions.json'),'historicalAndSourceFiles':files}
    (OUT/'baseline-manifest.json').write_text(json.dumps(record,indent=2)+'\n')
    (OUT/'supplementary-baseline-audit.json').write_text(json.dumps({'documents':len(manifest),
      'fields':len(rows),'categories':dict(Counter(r['rootCause'] for r in rows)),
      'limitation':'Prior predictions did not retain per-field candidate diagnostics. Source annotation spans are not parser evidence. Unresolved causes require a fresh instrumented run.',
      'rows':rows},indent=2)+'\n')
    print(len(manifest),'documents',len(rows),'fields',dict(Counter(r['rootCause'] for r in rows)))
if __name__=='__main__':main()
