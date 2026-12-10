#!/usr/bin/env python3
"""Validate mission artifacts, not app behavior. Requires PyYAML/openapi-spec-validator."""
from pathlib import Path
import hashlib,json,re
from datetime import datetime,timezone
import yaml
from jsonschema import Draft202012Validator, FormatChecker
from openapi_spec_validator import validate
root=Path(__file__).resolve().parents[1]
tickets=json.loads((root/'tickets.json').read_text())
ids={t['id'] for t in tickets}
assert len(ids)==len(tickets)
by={t['id']:t for t in tickets}
seen=set(); visiting=set()
def visit(i):
    assert i in ids, i
    assert i not in visiting, 'Dependency cycle: '+i
    if i in seen:return
    visiting.add(i)
    for d in by[i]['depends_on']: visit(d)
    visiting.remove(i);seen.add(i)
for t in tickets:
    for k in ('objective','files','inputs','outputs','acceptance_criteria','test_cases','gate'): assert t[k], (t['id'],k)
    visit(t['id'])
reqs=json.loads((root/'requirements.json').read_text())
for r in reqs: assert set(r['tickets'])<=ids
spec=yaml.safe_load((root/'openapi.yaml').read_text()); validate(spec)
fixtures=json.loads((root/'contract-fixtures.json').read_text())
for case in fixtures:
    schema={'$ref':'#/components/schemas/'+case['schema'], 'components':spec['components']}
    actual=Draft202012Validator(schema,format_checker=FormatChecker()).is_valid(case['value'])
    assert actual==case['valid'], case
ops=[]
for path,item in spec['paths'].items():
    for method,op in item.items():
        ops.append(op['operationId']);assert op.get('security'),path
        if method in ('post','put','patch','delete'):
            assert any(x.get('$ref','').endswith('/IdempotencyKey') for x in op['parameters']),path
assert len(set(ops))==len(ops)
links=[]
for f in root.glob('*.md'):
    for target in re.findall(r'\]\(([^)]+)\)',f.read_text()):
        if '://' in target or target.startswith('#'):continue
        dest=(f.parent/target.split('#')[0]).resolve()
        if dest==root/'verification.json':continue
        assert dest.exists(),(str(f),target)
        links.append(target)
artifacts={str(f.relative_to(root)):hashlib.sha256(f.read_bytes()).hexdigest() for f in sorted(root.rglob('*')) if f.is_file() and f.name!='verification.json'}
result={'checkedAt':datetime.now(timezone.utc).isoformat(),'scope':'Planning artifacts only; no app/backend implementation or live capability certified','checks':{'ticket_graph':'PASS','ticket_required_fields':'PASS','requirement_ticket_references':'PASS','openapi_3_1_validation':'PASS','positive_negative_contract_fixtures':'PASS','mutation_idempotency_and_auth':'PASS','local_document_links':'PASS'},'counts':{'tickets':len(tickets),'requirements':len(reqs),'api_operations':len(ops),'local_links':len(links)},'artifacts_sha256':artifacts,'unperformed':['Android feature implementation/build/soak','TypeScript service implementation/load tests','TikTok avatar input/internal audio/comment/zero-touch feasibility','Accessibility recovery','GPU inference and language validation','Public broadcast or production deployment']}
(root/'verification.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps({'checks':result['checks'],'counts':result['counts']},indent=2))
