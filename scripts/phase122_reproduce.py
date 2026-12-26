#!/usr/bin/env python3
"""Repeat the predeclared synthetic failures without modifying the parser."""
import json
from phase122_evaluation import ROOT,OUT,WORK,parse,sha,dump
cases=[("ambiguous_employer",WORK/"ambiguous_employer.pdf","employerName"),
       ("historical_date",WORK/"historical_date.pdf","payDate"),
       ("rotate90",ROOT/"target/phase122-layout/rotate90.pdf","payDate")]
def main():
    rows=[]
    for name,path,field in cases:
        data=path.read_bytes()
        for attempt in range(1,4):
            status,response=parse(data,"http://127.0.0.1:18082")
            result=response.get("extractedDocument",{}).get(field,{})
            rows.append({"id":name,"sha256":sha(data),"attempt":attempt,"httpStatus":status,
                "documentType":response.get("documentType"),"field":field,
                "value":result.get("value"),"status":result.get("status"),"evidence":result.get("evidence"),
                "error":response.get("error")})
            dump(OUT/"failure-reproduction.json",rows)
            print(name,attempt,status,flush=True)
if __name__=="__main__":main()
