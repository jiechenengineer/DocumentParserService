#!/usr/bin/env python3
"""Assemble the final evidence only after all serial verification steps finish."""
import json,shutil,subprocess
from pathlib import Path
from collections import Counter
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.23'
def read(n):return json.loads((OUT/n).read_text())
def write(n,v):(OUT/n).write_text(json.dumps(v,indent=2,ensure_ascii=False)+'\n')
def main():
    for name in ('complete-verify','live-integration','payslip-verified','negative-verified','layout-verified'):
        assert (OUT/(name+'.exit')).read_text().strip()=='0',name
    for old,new in [('supplementary-payslip-after.json','supplementary-payslip-v3.json'),
                    ('negative-probe-results.json','negative-probe-v3.json'),
                    ('layout-probe-results.json','layout-probe-v3.json')]:
        if (OUT/old).exists() and not (OUT/'evidence'/new).exists():
            shutil.copyfile(OUT/old,OUT/'evidence'/new)
    for src,dst in [('supplementary-payslip-verified.json','supplementary-payslip-after.json'),
                    ('negative-probe-verified.json','negative-probe-results.json'),
                    ('layout-probe-verified.json','layout-probe-results.json')]:
        shutil.copyfile(OUT/src,OUT/dst)
    subprocess.run(['python3',str(ROOT/'scripts/phase123_assemble.py')],check=True)
    p=read('supplementary-payslip-after.json')
    assert p['documents']==30 and p['fields']==89
    audit=read('unscored-date-audit.json')
    unscored={(r['id'],k):v for r in p['results'] for k,v in r.get('unscoredAcceptedFields',{}).items()}
    for row in audit['rows']:
        row['finalAcceptedValue']=unscored.get((row['document'],row['field']),{}).get('value')
    audit['finalUnscoredAcceptedFields']=[{'document':doc,'field':field,'value':v.get('value'),
        'evidence':v.get('evidence')} for (doc,field),v in unscored.items()]
    write('unscored-date-audit.json',audit)
    d=read('development-evaluation-report.json');ref=read('reference-replay-results.json')
    old=json.loads((ROOT/'docs/evaluations/phase-1.22/regression-comparison.json').read_text())
    pay=[r for r in d['documentResults'] if r['id'] in ('paystub_03','paystub_04','paystub_05','paystub_06')]
    correct=sum(f['exactMatch'] for r in pay for f in r['fields'].values())
    eligible=sum(len(r['fields']) for r in pay)
    review=read('review-concurrency-results.json')
    old['phase1.23']={
        'paystubScalar':{'correct':correct,'eligible':eligible},
        'deductions':{'matched':ref['deductionTotals']['matched'],'expected':ref['deductionTotals']['expected']},
        'reconciliations':{'passed':sum(r['currentPeriodReconciles'] is True for r in ref['paystubs']),'total':len(ref['paystubs'])},
        'bankTransactions':{'matched':ref['bankTotals']['matched'],'expected':ref['bankTotals']['expected']},
        'incorrectAcceptedScalars':d['incorrectExtractedValues'],
        'shouldFailRejected':{'rejected':d['shouldFailDocuments']-d['shouldFailAccepted'],'total':d['shouldFailDocuments']},
        'starterPackAllFields':{'correct':d['correctFields'],'eligible':d['labeledMappedFields']},
        'supplementary':{'correct':p['outcomes'].get('CORRECT',0),'eligible':89,'outcomes':p['outcomes'],
          'baselineCorrect':6,'scope':'Development-exposed, derived PDFs'},
        'review':{k:review[k] for k in ('completed','doubleAcceptances','staleAcceptances','inconsistentStates')},
        'negativeProbes':read('negative-probe-results.json')['counts'],
        'layoutProbes':read('layout-probe-results.json')['counts'],'independentBank':None}
    write('regression-comparison.json',old)
    print('Final comparison',old['phase1.23'])
if __name__=='__main__':main()
