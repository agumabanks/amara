#!/usr/bin/env python3
"""Reject missing test results or changes to the exact known-failing set."""
import json,sys,xml.etree.ElementTree as E
from pathlib import Path
root=Path(__file__).resolve().parents[2]
expected=json.loads((root/'docs/KNOWN_FAILING_ANDROID.json').read_text());report={};valid=True
for variant in ['Debug','Release']:
 files=list((root/'app/build/test-results'/('test'+variant+'UnitTest')).glob('TEST-*.xml'))
 tests=errors=failures=skipped=0;bad=[]
 for f in files:
  r=E.parse(f).getroot();tests+=int(r.get('tests',0));errors+=int(r.get('errors',0));failures+=int(r.get('failures',0));skipped+=int(r.get('skipped',0))
  for case in r.findall('testcase'):
   if case.find('failure') is not None:bad.append({'class':case.get('classname'),'name':case.get('name')})
 key=lambda x:(x['class'],x['name'])
 ok=bool(files) and tests>=2145 and errors==0 and skipped==0 and sorted(bad,key=key)==sorted(expected[variant],key=key)
 report[variant]={'tests':tests,'passed':tests-failures-errors-skipped,'failures':failures,'errors':errors,'skipped':skipped,'failing':bad,'matches_known_baseline':ok};valid &= ok
print(json.dumps(report,indent=2));sys.exit(0 if valid else 1)
