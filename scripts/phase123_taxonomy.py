#!/usr/bin/env python3
"""Join prior diagnostics to frozen PDFs by SHA-256, preserving unresolved causes."""
import json,hashlib,re
from pathlib import Path
from collections import Counter
ROOT=Path(__file__).resolve().parents[1]
OLD=Path('/Users/j/Documents/projects/DocumentParserService/DocumentParserService-phase-1.22/target/phase122-diagnostics')
OUT=ROOT/'docs/evaluations/phase-1.23'
PATTERNS={'startDate':r'pay\s*period|period\s*from|begin(?:ning)?\s*date',
 'endDate':r'pay\s*period|period\s*to|ending\s*date',
 'payDate':r'pay\s*date|payment\s*date|check\s*date',
 'grossEarnings':r'gross\s*(?:pay|earnings|wages)|total\s*earnings',
 'netPay':r'net\s*(?:pay|payment)'}
def main():
    if (OUT/'supplementary-payslip-root-causes.json').exists():
        raise SystemExit('Taxonomy already frozen; refusing to overwrite evidence')
    audit=json.loads((OUT/'supplementary-baseline-audit.json').read_text())
    manifest=json.loads((ROOT/'docs/evaluations/phase-1.22/payslip-validation-manifest.json').read_text())
    ids={d['sha256']:d['id'] for d in manifest}; diags={}
    for p in OLD.glob('*.pdf'):
        h=hashlib.sha256(p.read_bytes()).hexdigest()
        if h in ids and p.with_suffix('.json').exists():
            diags[ids[h]]=json.loads(p.with_suffix('.json').read_text())
    rows=[]
    for row in audit['rows']:
        d=diags.get(row['document']);field=row['field']
        f=(d or {}).get('fields',{}).get(field,{})
        candidates=f.get('candidates',[])
        reasons=sorted({c.get('rejectionReason') for c in candidates if c.get('rejectionReason')})
        reason=f.get('reason')
        if row['rootCause']=='CORRECT':cause='CORRECT'
        elif row['httpStatus']!=200:cause='CLASSIFICATION_OR_PROCESSING'
        elif not d:cause='DIAGNOSTIC_UNAVAILABLE'
        elif 'NORMALIZATION_FAILED' in reasons:cause='NORMALIZATION'
        elif reason=='OCR_UNCERTAIN':cause='OCR_UNCERTAINTY'
        elif reason=='NO_CANDIDATE':cause='CANDIDATE_DISCOVERY'
        elif 'PAY_COLUMN_NOT_ESTABLISHED' in reasons:cause='COLUMN_ASSOCIATION'
        elif reason=='CONFLICTING_SUPPORTED_CANDIDATES':cause='CONFLICT_RESOLUTION'
        else:cause='SEMANTIC_OR_FORMAT_REJECTION'
        evidence=[]
        for e in (d or {}).get('sourceElements',[]):
            if e.get('text') and re.search(PATTERNS[field],e['text'],re.I):
                evidence.append({'sourceId':e['id'],'page':e['page'],'text':e['text'][:160]})
        row.update({'rootCause':cause,'causeConfidence':'OBSERVED_PIPELINE_OUTCOME' if d else 'LIMITED',
          'candidateEvidence':candidates,'diagnosticReason':reason,'sourceEvidence':evidence[:12],
          'generalizableFix':None if cause=='CORRECT' else 'Requires source-specific adjudication',
          'regressionReference':None})
        rows.append(row)
    result={'documents':len(manifest),'fields':len(rows),'matchedDiagnosticDocuments':len(diags),
      'categories':dict(Counter(r['rootCause'] for r in rows)),
      'limitations':'Categories describe observed pipeline outcomes. Candidate discovery does not establish whether the upstream cause was OCR, layout or missing source. Original diagnostic files were joined by PDF hash.',
      'rows':rows}
    (OUT/'supplementary-payslip-root-causes.json').write_text(json.dumps(result,indent=2)+'\n')
    print(result['categories'])
if __name__=='__main__':main()
