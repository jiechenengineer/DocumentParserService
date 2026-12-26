#!/usr/bin/env python3
"""Verify preserved historical evidence and frozen Phase 1.23 inputs."""
from pathlib import Path
import hashlib,json,sys
ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'docs/evaluations/phase-1.23'
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def read(p):return json.loads(p.read_text())
def main():
    checks=[]
    def check(p,expected,group):
        checks.append({'group':group,'path':str(p.relative_to(ROOT)),
                       'match':p.is_file() and sha(p)==expected})
    manifest=read(OUT/'baseline-manifest.json')
    for path,h in manifest['historicalAndSourceFiles'].items():
        if path.startswith('docs/'):check(ROOT/path,h,'historical')
    gt=read(ROOT/'docs/evaluations/starter-pack-ground-truth/ground-truth-manifest.json')
    for d in gt['documents']:
        for item in d['source_pdfs']:check(ROOT/item['path'],item['sha256'],'starter-pdf')
        item=d['label_json']
        if item:check(ROOT/item['path'],item['sha256'],'starter-label')
    old=ROOT/'docs/evaluations/phase-1.22'
    for name,folder in [('payslip-validation-manifest.json','phase-1.23-supplementary-pdfs'),
                         ('layout-probe-manifest.json','phase-1.23-layout-pdfs')]:
        for item in read(old/name):
            check(ROOT/'datasets'/folder/(item['id']+'.pdf'),item['sha256'],folder)
    check(ROOT/'datasets/payslips-layout-v1/validation.jsonl.gz',
          manifest['sourceDatasetSha256'],'source-dataset')
    result={'checks':checks,'passed':sum(c['match'] for c in checks),'total':len(checks)}
    (OUT/'integrity-results.json').write_text(json.dumps(result,indent=2)+'\n')
    print(result['passed'], '/',result['total'])
    return 0 if all(c['match'] for c in checks) else 1
if __name__=='__main__':sys.exit(main())
