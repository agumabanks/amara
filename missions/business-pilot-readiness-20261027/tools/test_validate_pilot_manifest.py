import copy
import json
import unittest
from pathlib import Path
import validate_pilot_manifest as validator

EXAMPLE = Path(__file__).resolve().parents[1] / 'templates/pilot-manifest.example.json'

def active():
    d = json.loads(EXAMPLE.read_text())
    d.update(state='ACTIVE', business_id='synthetic-business', signed_by='synthetic-owner', signed_at='2026-10-28', approved_scope=['synthetic-draft'])
    d.update(owner_ref='synthetic-owner', phone_custodian_ref='synthetic-custodian', languages=['en'], account_refs=['synthetic-account'], device_refs=['synthetic-device'], approver_refs=['synthetic-approver'], handoff_routes=['synthetic-route'])
    d['privacy']['consent_reference'] = 'synthetic-consent'
    d['release'].update(source_commit='synthetic', apk_sha256='synthetic', signer_sha256='synthetic')
    d['gates'].update(G0='PASS', G1='PASS', G2='PASS', G3='IN_PROGRESS')
    d['gate_evidence'] = {gate: ['synthetic-reference'] for gate in ('G0', 'G1', 'G2')}
    return d

class ManifestStageTest(unittest.TestCase):
    def test_supervised_pilot_can_start_before_later_certification(self):
        d = active()
        self.assertEqual([], validator.validate(d))
        self.assertEqual('NOT_VERIFIED', d['gates']['G4'])
        self.assertEqual('NOT_VERIFIED', d['gates']['G5'])

    def test_entry_gates_and_pilot_state_required(self):
        for gate in ('G0', 'G1', 'G2'):
            d = active(); d['gates'][gate] = 'NOT_VERIFIED'
            self.assertIn('ACTIVE requires ' + gate + ' PASS', validator.validate(d))
        d = active(); d['gates']['G3'] = 'NOT_VERIFIED'
        self.assertIn('ACTIVE requires G3 IN_PROGRESS or PASS', validator.validate(d))

    def test_failed_later_gate_blocks_active(self):
        for gate in ('G4', 'G5'):
            d = active(); d['gates'][gate] = 'FAIL'
            self.assertIn('ACTIVE cannot have ' + gate + ' FAIL', validator.validate(d))

    def test_evidence_signature_and_consent_are_required(self):
        d = active(); d['gate_evidence']['G2'] = []
        self.assertIn('G2 is PASS without gate_evidence', validator.validate(d))
        d = active(); d['signed_by'] = None; d['privacy']['consent_reference'] = None
        errors = validator.validate(d)
        self.assertIn('ACTIVE requires signed_by and signed_at', errors)
        self.assertIn('ACTIVE requires privacy.consent_reference', errors)

    def test_active_requires_each_nonblank_binding(self):
        for key in ('languages', 'account_refs', 'device_refs', 'approver_refs', 'handoff_routes'):
            for value in ([], [' '], [None], 'invalid'):
                d = active(); d[key] = value
                self.assertIn('ACTIVE requires nonblank ' + key + ' references', validator.validate(d))
        for key in ('business_id', 'owner_ref', 'phone_custodian_ref'):
            d = active(); d[key] = '  '
            self.assertIn('ACTIVE requires nonblank ' + key, validator.validate(d))

    def test_invalid_unhashable_states_do_not_crash(self):
        d = active(); d['state'] = []; d['gates']['G0'] = {}; d['schema_version'] = True
        errors = validator.validate(d)
        self.assertTrue(any('state must be' in e for e in errors))
        self.assertTrue(any('G0 has invalid state' in e for e in errors))
        self.assertIn('schema_version must be 1', errors)

    def test_active_rejects_empty_or_wrong_evidence_shapes(self):
        for value in ('reference', [None], ['  '], {'reference': True}):
            d = active(); d['gate_evidence']['G0'] = value
            self.assertIn('G0 is PASS without gate_evidence', validator.validate(d))
        for value in ([None], ['  '], 'scope'):
            d = active(); d['approved_scope'] = value
            self.assertIn('ACTIVE requires a non-empty approved_scope', validator.validate(d))
        for key in ('signed_by', 'signed_at'):
            d = active(); d[key] = '  '
            self.assertIn('ACTIVE requires signed_by and signed_at', validator.validate(d))
        d = active(); d['privacy']['consent_reference'] = 42; d['release']['apk_sha256'] = ' '
        self.assertIn('ACTIVE requires privacy.consent_reference', validator.validate(d))
        self.assertIn('ACTIVE requires release.apk_sha256', validator.validate(d))

    def test_draft_cannot_claim_approved_scope(self):
        d = json.loads(EXAMPLE.read_text()); d['approved_scope'] = ['synthetic']
        self.assertIn('unapproved manifest cannot list approved_scope', validator.validate(d))

if __name__ == '__main__':
    unittest.main()
