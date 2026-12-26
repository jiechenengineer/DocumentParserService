#!/usr/bin/env python3
"""Audit unscored dates from the preserved pre-fix replay against source annotations."""
import gzip,json,re
from datetime import datetime
from pathlib import Path
from render_payslips_phase17 import spans,FIELDS
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.23'
def main():
    with gzip.open(ROOT/'datasets/payslips-layout-v1/validation.jsonl.gz','rt') as f:
        annotations=[list(spans(json.loads(x)['annotation'])) for x in f]
    prior=json.loads((OUT/'supplementary-payslip-v4.json').read_text())
    rows=[]
    for doc in prior['results']:
        ann=annotations[int(doc['id'].split('-')[-1])]
        dates=[{'tag':tag,'text':text} for tag,text in ann if FIELDS.get(tag) in ('startDate','endDate','payDate')]
        order=set()
        for item in dates:
            m=re.fullmatch(r'(\d{1,2})/(\d{1,2})/\d{4}',item['text'])
            if m:
                a,b=map(int,m.groups())
                if a>12 and b<=12:order.add('DMY')
                if b>12 and a<=12:order.add('MDY')
        for field,value in doc['unscoredAcceptedFields'].items():
            quote=value.get('evidence',{}).get('quote','')
            actual=value['value']; inferred=None;basis='UNRESOLVED'
            for raw in re.findall(r'\d{1,2}/\d{1,2}/\d{4}',quote):
                for fmt in ('%m/%d/%Y','%d/%m/%Y'):
                    try:parsed=datetime.strptime(raw,fmt).date().isoformat()
                    except ValueError:continue
                    if parsed!=actual:continue
                    if len(order)==1:
                        try:
                            inferred=datetime.strptime(raw,'%d/%m/%Y' if 'DMY' in order else '%m/%d/%Y').date().isoformat()
                            basis='INFERRED_FROM_OTHER_SOURCE_DATE'
                        except ValueError:pass
            if inferred is None and any(re.search(r'\d{1,2} [A-Za-z]{3} \d{4}',x['text']) for x in dates):
                basis='MONTH_NAME_SOURCE_REQUIRES_FIELD_CHECK'
            rows.append({'document':doc['id'],'field':field,'priorValue':actual,'evidence':value.get('evidence'),
                'sourceDateAnnotations':dates,'observedDateOrder':sorted(order),'inferredValue':inferred,
                'basis':basis,'inferredMismatch':None if inferred is None else inferred!=actual})
    result={'scope':'Unscored fields, outside the original 89-field denominator. Date-order inference is not independent ground truth.',
            'rows':rows,'inferredMismatches':sum(r['inferredMismatch'] is True for r in rows)}
    (OUT/'unscored-date-audit.json').write_text(json.dumps(result,indent=2)+'\n')
    print(len(rows),'unscored dates;',result['inferredMismatches'],'inferred mismatches')
if __name__=='__main__':main()
