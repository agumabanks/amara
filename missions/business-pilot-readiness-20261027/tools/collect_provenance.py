#!/usr/bin/env python3
"""Read-only provenance collector for BP-01.

Collects source identity, APK identity, physical-device identity and pulled
SQLite schema versions. It never installs, clears data, sends a message or
copies customer content into the repository.

Usage:
  python3 collect_provenance.py --out <evidence-dir> \
      [--mission-repo <path>] [--canonical-repo <path>] \
      [--apk-dir <pulled-apk-dir>] [--db-dir <pulled-db-dir>]
"""
import argparse
import hashlib
import json
import os
import re
import shutil
import sqlite3
import subprocess
import sys
import time

AAPT = "/usr/lib/android-sdk/build-tools/36.0.0/aapt"
APKSIGNER = "/usr/lib/android-sdk/build-tools/36.0.0/apksigner"


def run(args, cwd=None, timeout=120):
    try:
        return subprocess.run(args, cwd=cwd, timeout=timeout, capture_output=True, text=True)
    except (OSError, subprocess.TimeoutExpired) as exc:
        return subprocess.CompletedProcess(args, 1, "", str(exc))


def git(repo, *args, timeout=120):
    return run(["git", "-C", repo, *args], timeout=timeout)


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def source_identity(repo, label):
    head = git(repo, "rev-parse", "HEAD").stdout.strip()
    branch = git(repo, "rev-parse", "--abbrev-ref", "HEAD").stdout.strip()
    status = git(repo, "status", "--porcelain").stdout.splitlines()
    diff = git(repo, "diff", "HEAD", "--binary").stdout
    h = hashlib.sha256(diff.encode("utf-8", "replace"))
    untracked = git(repo, "ls-files", "--others", "--exclude-standard", "-z").stdout.split("\0")
    untracked = sorted(p for p in untracked if p)
    for rel in untracked:
        h.update(rel.encode("utf-8"))
        full = os.path.join(repo, rel)
        if os.path.isfile(full):
            h.update(bytes.fromhex(sha256_file(full)))
    tree = git(repo, "ls-tree", "-r", "HEAD").stdout
    tree_hash = hashlib.sha256(tree.encode("utf-8")).hexdigest()
    version_code = version_name = None
    gradle = os.path.join(repo, "app", "build.gradle")
    if os.path.isfile(gradle):
        text = open(gradle, encoding="utf-8", errors="replace").read()
        m = re.search(r"versionCode\s+(\d+)", text)
        n = re.search(r"versionName\s+['\"]([^'\"]+)['\"]", text)
        version_code = int(m.group(1)) if m else None
        version_name = n.group(1) if n else None
    return {
        "label": label,
        "repo": os.path.abspath(repo),
        "head": head,
        "branch": branch,
        "dirty_files": len(status),
        "dirty_patch_sha256": h.hexdigest(),
        "dirty_status": status,
        "untracked_files": untracked,
        "tracked_tree_sha256": tree_hash,
        "version_code": version_code,
        "version_name": version_name,
        "collected_at": int(time.time() * 1000),
    }


def apk_identity(path, label):
    if not os.path.isfile(path):
        return {"label": label, "path": path, "state": "MISSING"}
    info = {
        "label": label,
        "path": path,
        "size": os.path.getsize(path),
        "sha256": sha256_file(path),
        "state": "PRESENT",
    }
    if shutil.which(AAPT) or os.path.isfile(AAPT):
        badging = run([AAPT, "dump", "badging", path], timeout=180)
        if badging.returncode == 0:
            first = badging.stdout.splitlines()[0] if badging.stdout else ""
            vc = re.search(r"versionCode='(\d+)'", first)
            vn = re.search(r"versionName='([^']*)'", first)
            abi = re.search(r"native-code: '([^']*)'", badging.stdout)
            info["version_code"] = int(vc.group(1)) if vc else None
            info["version_name"] = vn.group(1) if vn else None
            info["native_code"] = abi.group(1).split() if abi else []
    if os.path.isfile(APKSIGNER):
        certs = run([APKSIGNER, "verify", "--print-certs", path], timeout=180)
        if certs.returncode == 0:
            m = re.search(r"certificate SHA-256 digest: ([0-9a-f]+)", certs.stdout)
            dn = re.search(r"certificate DN: (.+)", certs.stdout)
            info["signer_sha256"] = m.group(1) if m else None
            info["signer_dn"] = dn.group(1).strip() if dn else None
    return info


def prop(serial, name):
    return run(["adb", "-s", serial, "shell", "getprop", name], timeout=30).stdout.strip()


def shell(serial, *args, timeout=60):
    return run(["adb", "-s", serial, "shell", *args], timeout=timeout).stdout.strip()


def device_ref(serial):
    """Pseudonymous device reference; raw adb serials stay out of Git."""
    return hashlib.sha256(serial.encode("utf-8")).hexdigest()[:16]


def device_identity(serial, apks):
    package = shell(serial, "dumpsys", "package", "co.sanaa.agent")
    version_code = re.search(r"versionCode=(\d+)", package)
    version_name = re.search(r"versionName=(\S+)", package)
    first_install = re.search(r"firstInstallTime=(.+)", package)
    last_update = re.search(r"lastUpdateTime=(.+)", package)
    code_path = re.search(r"codePath=(.+)", package)
    flags = re.search(r"pkgFlags=\[(.*?)\]", package)
    base_apk = shell(serial, "pm", "path", "co.sanaa.agent").strip()
    accessibility = shell(serial, "settings", "get", "secure", "enabled_accessibility_services")
    battery = shell(serial, "dumpsys", "battery")
    level = re.search(r"level: (\d+)", battery)
    status = re.search(r"status: (\d+)", battery)
    matching = next((a for a in apks if a.get("installed_serial") == serial), None)
    return {
        "device_ref": device_ref(serial),
        "model": prop(serial, "ro.product.model"),
        "device": prop(serial, "ro.product.device"),
        "android_release": prop(serial, "ro.build.version.release"),
        "sdk": prop(serial, "ro.build.version.sdk"),
        "abi": prop(serial, "ro.product.cpu.abi"),
        "package": "co.sanaa.agent",
        "version_code": int(version_code.group(1)) if version_code else None,
        "version_name": version_name.group(1) if version_name else None,
        "first_install_time": first_install.group(1).strip() if first_install else None,
        "last_update_time": last_update.group(1).strip() if last_update else None,
        "code_path": code_path.group(1).strip() if code_path else None,
        "pkg_flags": flags.group(1) if flags else None,
        "debuggable": bool(flags and "DEBUGGABLE" in flags.group(1)),
        "base_apk": base_apk,
        "pulled_apk_sha256": matching.get("sha256") if matching else None,
        "accessibility_service_enabled": "co.sanaa.agent" in (accessibility or ""),
        "accessibility_setting": accessibility,
        "battery_level": int(level.group(1)) if level else None,
        "battery_status": int(status.group(1)) if status else None,
        "database_schema": "INACCESSIBLE_NON_DEBUGGABLE" if not flags or "DEBUGGABLE" not in (flags.group(1) if flags else "") else "SEE_SEPARATE_INVENTORY",
    }


def database_inventory(db_dir):
    if not os.path.isdir(db_dir):
        return {"state": "MISSING", "databases": []}
    out = []
    for name in sorted(os.listdir(db_dir)):
        if not name.endswith(".db"):
            continue
        path = os.path.join(db_dir, name)
        entry = {"name": name, "size": os.path.getsize(path)}
        try:
            con = sqlite3.connect("file:" + path + "?mode=ro", uri=True)
            entry["user_version"] = con.execute("PRAGMA user_version").fetchone()[0]
            entry["tables"] = [r[0] for r in con.execute(
                "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")]
            con.close()
        except Exception as exc:  # noqa: BLE001 - report, never fabricate
            entry["state"] = "UNREADABLE"
            entry["error"] = type(exc).__name__
        out.append(entry)
    return {"state": "PRESENT", "databases": out}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--mission-repo", default="/var/www/cards.sanaa.ug/Sanaa-Agent")
    parser.add_argument("--canonical-repo", default="/var/www/cards.sanaa.ug/amara-canonical")
    parser.add_argument("--apk-dir", default="/tmp/opencode/bp01-apks")
    parser.add_argument("--db-dir", default="/tmp/opencode/bp01-db")
    args = parser.parse_args()
    os.makedirs(args.out, exist_ok=True)

    sources = []
    for label, repo in (("mission_checkout", args.mission_repo), ("canonical_device_source", args.canonical_repo)):
        if os.path.isdir(os.path.join(repo, ".git")):
            sources.append(source_identity(repo, label))
        else:
            sources.append({"label": label, "repo": repo, "state": "MISSING"})

    apks = []
    known = [
        ("installed_oppo_311", "oppo-311.apk", "adb-7aef1a4c-zWDYI7._adb-tls-connect._tcp"),
        ("installed_tps_298", "tps-298.apk", "192.168.1.65:5555"),
        ("workspace_debug_250", None, None),
    ]
    for label, filename, serial in known:
        if filename:
            path = os.path.join(args.apk_dir, filename)
        else:
            path = os.path.join(args.mission_repo, "app/build/outputs/apk/debug/app-debug.apk")
        entry = apk_identity(path, label)
        if serial:
            entry["installed_serial"] = serial
        apks.append(entry)

    device_lines = run(["adb", "devices"], timeout=30).stdout.splitlines()[1:]
    serials = [line.split("\t")[0] for line in device_lines if "\tdevice" in line]
    devices = [device_identity(s, apks) for s in serials]

    source_manifest = {
        "schema_version": 1,
        "collector": os.path.basename(__file__),
        "generated_at": int(time.time() * 1000),
        "sources": sources,
        "artifacts": apks,
        "notes": [
            "HEAD alone does not identify a dirty build.",
            "The mission checkout is code 250 and is older than both installed builds.",
            "Installed 311 and 298 share one debug signer; a forward build must use versionCode > 311 and the same key.",
            "The exact composition of the OPPO 311 dirty build is UNKNOWN; versionCode 311 is first declared at canonical commit 00f127a.",
            "The canonical device-source checkout is clean at d04b744 and declares versionCode 311 / 0.10.293, matching the installed OPPO version, but no build record or reproducible rebuild proves the installed APK was composed from that commit.",
        ],
    }
    inventory = {
        "schema_version": 1,
        "collector": os.path.basename(__file__),
        "generated_at": int(time.time() * 1000),
        "devices": devices,
        "databases": database_inventory(args.db_dir),
        "device_scope": "Raw adb serials are replaced by a pseudonymous device_ref. No contact, chat or account content is collected.",
        "database_scope": "Read-only schema inventory from the debuggable TPS device only. No rows or customer content are exported; file hashes are omitted because they are derived from customer data.",
    }

    for name, payload in (("source-manifest.json", source_manifest), ("device-inventory.json", inventory)):
        path = os.path.join(args.out, name)
        with open(path, "w", encoding="utf-8") as fh:
            json.dump(payload, fh, indent=2, sort_keys=True)
            fh.write("\n")
        print(path)
    with open(os.path.join(args.out, "MANIFEST.sha256"), "w", encoding="utf-8") as fh:
        for name in ("source-manifest.json", "device-inventory.json"):
            fh.write(f"{sha256_file(os.path.join(args.out, name))}  {name}\n")
    print(os.path.join(args.out, "MANIFEST.sha256"))


if __name__ == "__main__":
    sys.exit(main())
