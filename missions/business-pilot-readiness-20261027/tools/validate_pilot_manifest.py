#!/usr/bin/env python3
"""Minimal structural validator for a pilot manifest (BP-02).

This proves only document shape and internal consistency. It cannot prove that
an owner signed the manifest, that a gate was really verified, or that the
pilot has any live evidence.

Usage:
  python3 validate_pilot_manifest.py <manifest.json> [...]
Exit code 0 when every file is valid, 1 otherwise.
"""
import json
import sys

STATES = {"DRAFT", "OWNER_REVIEW", "SIGNED", "ACTIVE", "CLOSED"}
GATES = ("G0", "G1", "G2", "G3", "G4", "G5")
GATE_STATES = {"NOT_VERIFIED", "IN_PROGRESS", "PASS", "FAIL", "WAIVED"}
REQUIRED = (
    "schema_version", "pilot_id", "business_id", "state", "approved_scope",
    "excluded_scope", "languages", "account_refs", "device_refs", "owner_ref",
    "phone_custodian_ref", "approver_refs", "handoff_routes", "mode", "operating_timezone",
    "sla", "privacy", "release", "gates", "signed_by", "signed_at",
)


def nonblank(value):
    return isinstance(value, str) and bool(value.strip())


def references(value):
    return isinstance(value, list) and bool(value) and all(nonblank(item) for item in value)


def validate(doc):
    errors = []
    if not isinstance(doc, dict):
        return ["manifest must be a JSON object"]
    for key in REQUIRED:
        if key not in doc:
            errors.append("missing key: " + key)
    if errors:
        return errors

    if type(doc["schema_version"]) is not int or doc["schema_version"] != 1:
        errors.append("schema_version must be 1")
    if not isinstance(doc["state"], str) or doc["state"] not in STATES:
        errors.append("state must be one of " + ", ".join(sorted(STATES)))
    if doc["mode"] != "APPROVAL_REQUIRED":
        errors.append("pilot manifests must use mode APPROVAL_REQUIRED")
    for key in ("approved_scope", "excluded_scope", "languages", "account_refs",
                "device_refs", "approver_refs", "handoff_routes"):
        if not isinstance(doc[key], list):
            errors.append(key + " must be a list")

    gates = doc["gates"]
    if not isinstance(gates, dict):
        errors.append("gates must be an object")
        gates = {}
    evidence = doc.get("gate_evidence", {})
    if not isinstance(evidence, dict):
        errors.append("gate_evidence must be an object")
        evidence = {}
    for gate in GATES:
        value = gates.get(gate)
        if not isinstance(value, str) or value not in GATE_STATES:
            errors.append(gate + " has invalid state " + repr(value))
        if value == "PASS" and not references(evidence.get(gate)):
            errors.append(gate + " is PASS without gate_evidence")

    privacy = doc["privacy"] if isinstance(doc["privacy"], dict) else {}
    release = doc["release"] if isinstance(doc["release"], dict) else {}

    if doc["state"] in ("DRAFT", "OWNER_REVIEW"):
        if doc["approved_scope"]:
            errors.append("unapproved manifest cannot list approved_scope")
        if doc["signed_by"] is not None or doc["signed_at"] is not None:
            errors.append("unapproved manifest cannot be signed")
    if doc["state"] == "SIGNED":
        if not nonblank(doc["signed_by"]) or not nonblank(doc["signed_at"]):
            errors.append("SIGNED requires signed_by and signed_at")
        if not references(doc["approved_scope"]):
            errors.append("SIGNED requires a non-empty approved_scope")
    if doc["state"] == "ACTIVE":
        for key in ("business_id", "owner_ref", "phone_custodian_ref"):
            if not isinstance(doc[key], str) or not doc[key].strip():
                errors.append("ACTIVE requires nonblank " + key)
        for key in ("languages", "account_refs", "device_refs", "approver_refs", "handoff_routes"):
            value = doc[key]
            if not isinstance(value, list) or not value or any(not isinstance(item, str) or not item.strip() for item in value):
                errors.append("ACTIVE requires nonblank " + key + " references")
        if not doc["business_id"]:
            errors.append("ACTIVE requires business_id")
        if not nonblank(doc["signed_by"]) or not nonblank(doc["signed_at"]):
            errors.append("ACTIVE requires signed_by and signed_at")
        if not references(doc["approved_scope"]):
            errors.append("ACTIVE requires a non-empty approved_scope")
        if not nonblank(privacy.get("consent_reference")):
            errors.append("ACTIVE requires privacy.consent_reference")
        for key in ("source_commit", "apk_sha256", "signer_sha256"):
            if not nonblank(release.get(key)):
                errors.append("ACTIVE requires release." + key)
        for gate in ("G0", "G1", "G2"):
            if gates.get(gate) != "PASS":
                errors.append("ACTIVE requires " + gate + " PASS")
        if gates.get("G3") != "IN_PROGRESS" and gates.get("G3") != "PASS":
            errors.append("ACTIVE requires G3 IN_PROGRESS or PASS")
        for gate in GATES:
            if gates.get(gate) == "FAIL":
                errors.append("ACTIVE cannot have " + gate + " FAIL")
    return errors


def main(paths):
    failed = False
    for path in paths:
        try:
            with open(path, encoding="utf-8") as fh:
                doc = json.load(fh)
        except (OSError, ValueError) as exc:
            print("INVALID", path, "-", type(exc).__name__)
            failed = True
            continue
        errors = validate(doc)
        if errors:
            failed = True
            print("INVALID", path)
            for error in errors:
                print("  -", error)
        else:
            print("VALID  ", path)
    return 1 if failed else 0


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(2)
    sys.exit(main(sys.argv[1:]))
