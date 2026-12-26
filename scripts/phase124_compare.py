#!/usr/bin/env python3
"""Compare unchanged Phase 1.23 metrics with the Phase 1.24 replay."""
import json
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.24'
OLD=ROOT/'docs/evaluations/phase-1.23'
def load(p):return json.loads(p.read_text())
def scalar(r):
    return {k:r[k] for k in ('documents','completed','labeledMappedFields','exactMatchFields',
        'exactMatchAccuracy','incorrectExtractedValues','correctClassifications','fieldStatuses',
        'collectionStatuses','shouldFailDocuments','shouldFailAccepted','shouldFailResults')}
def main():
    before=load(OLD/'development-evaluation-report.json')
    after=load(OUT/'development-evaluation-report.json')
    sb=load(OLD/'supplementary-payslip-verified.json')
    sa=load(OUT/'supplementary-tesseract-results.json')
    rb=load(OLD/'reference-replay-results.json')
    ra=load(OUT/'reference-replay-results.json')
    olddocs={r['id']:r for r in before['documentResults']}
    changes=[]
    for d in after['documentResults']:
        for name,state in d.get('fields',{}).items():
            prior=olddocs[d['id']].get('fields',{}).get(name,{})
            if prior!=state:
                changes.append({'document':d['id'],'field':name,'before':prior,'after':state})
    result={'scope':'Development-exposed datasets; no independent accuracy claim',
        'phase1.23':{'starterPack':scalar(before),'supplementary':{k:sb[k] for k in ('documents','fields','outcomes','byField')},
                     'bankTransactions':rb['bankTotals'],'deductions':rb['deductionTotals'],
                     'paystubReconciliations':sum(x['currentPeriodReconciles'] is True for x in rb['paystubs'])},
        'phase1.24':{'starterPack':scalar(after),'supplementary':{k:sa[k] for k in ('documents','fields','outcomes','byField')},
                     'bankTransactions':ra['bankTotals'],'deductions':ra['deductionTotals'],
                     'paystubReconciliations':sum(x['currentPeriodReconciles'] is True for x in ra['paystubs'])},
        'fieldStatusOrExactMatchChanges':changes}
    (OUT/'accuracy-comparison.json').write_text(json.dumps(result,indent=2)+'\n')
    print('Starter pack',before['exactMatchFields'],'->',after['exactMatchFields'],'/',after['labeledMappedFields'])
    print('Supplementary',sb['outcomes'],'->',sa['outcomes'])
if __name__=='__main__':main()
