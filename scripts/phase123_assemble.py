#!/usr/bin/env python3
"""Assemble Phase 1.23 field-level outcomes from the preserved run artifacts."""
from pathlib import Path
from collections import Counter,defaultdict
import json
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.23'
def read(n):return json.loads((OUT/n).read_text())
def write(n,v):(OUT/n).write_text(json.dumps(v,indent=2,ensure_ascii=False)+'\n')
def main():
    before=read('supplementary-payslip-root-causes.json')
    after=read('supplementary-payslip-after.json')
    manifest=json.loads((ROOT/'docs/evaluations/phase-1.22/payslip-validation-manifest.json').read_text())
    groups={r['id']:r['customerGroup'] for r in manifest}
    lookup={(r['id'],k):v for r in after['results'] for k,v in r['fields'].items()}
    counts=Counter();byfield=defaultdict(Counter);bygroup=defaultdict(Counter)
    for row in before['rows']:
        key=(row['document'],row['field']);new=lookup[key]
        assert new['expected']==row['expected']
        old=row['rootCause']=='CORRECT'
        outcome=new['outcome']
        transition=('RETAINED_CORRECT' if old else 'RECOVERED') if outcome=='CORRECT' else (
            'REGRESSION' if old else outcome)
        row['phase123']={k:v for k,v in new.items() if k!='diagnostic'}
        row['phase123']['diagnostic']=new.get('diagnostic')
        row['remediationStatus']=transition
        row['regressionReference']='scripts/phase123_payslips.py (document replay)'
        if row['field'] in ('startDate','endDate','payDate'):
            row['regressionReference']+='; PhaseOnePointTwentyThreeTest date tests'
        row['abstentionCorrect']=None  # No independent adjudication of abstention is available.
        if not old:
            row['generalizableFix']={
              'NORMALIZATION':'Strictly parse supported date formats and abstain on ambiguous numeric order',
              'CANDIDATE_DISCOVERY':'Inspect explicit labels and layout associations before proposing values',
              'COLUMN_ASSOCIATION':'Require a supported label and matching column',
              'SEMANTIC_OR_FORMAT_REJECTION':'Inspect rejected evidence and field-specific format constraints',
              'OCR_UNCERTAINTY':'Retain uncertainty until independent evidence agrees',
              'CLASSIFICATION_OR_PROCESSING':'Inspect source classification and processing evidence',
              'DIAGNOSTIC_UNAVAILABLE':'Collect field diagnostics before assigning a cause'
            }.get(row['rootCause'],'Inspect source evidence')+' (candidate approach, not a confirmed fix)'
        row['customerGroup']=groups[row['document']]
        counts[transition]+=1;byfield[row['field']][outcome]+=1;bygroup[row['customerGroup']][outcome]+=1
    before['phase123Transitions']=dict(counts)
    before['phase123ByField']={k:dict(v) for k,v in byfield.items()}
    before['phase123ByCustomerGroup']={k:dict(v) for k,v in bygroup.items()}
    if 'Source annotation spans are not independent review.' not in before['limitations']:
        before['limitations']+=' Source annotation spans are not independent review. Abstention correctness is unknown without adjudication. Customer groups are not verified layout classes.'
    write('supplementary-payslip-root-causes.json',before)
    print(dict(counts))
if __name__=='__main__':main()
