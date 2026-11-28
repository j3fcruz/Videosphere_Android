#!/usr/bin/env python3
"""Independent verifier for a PatronHubDevs APK + release manifest (schema v1). Does not depend on the Android app.

  python tools/verify_apk.py --apk app-release.apk --manifest release-manifest.json --trusted-cert-sha256 <64 hex from a source you trust>

The manifest next to an APK is NOT trusted by itself: VERIFIED requires --trusted-cert-sha256 (the publisher's fingerprint obtained
separately). Signature validity is checked by apksigner (real cryptographic verification), never by file name or metadata alone.
Exit codes: 0 verified, 2 manifest missing, 3 invalid manifest, 4 invalid apk, 5 app id mismatch, 6 version mismatch,
7 signature mismatch, 8 hash mismatch, 9 matches the manifest but identity not independently trusted, 10 tools missing.
"""
import argparse, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import integrity_lib as L


def finish(status, code, lines=()):
    for l in lines: print(l)
    print("RESULT: " + status)
    sys.exit(code)


def check(apk, manifest_path, trusted, tools_dir):
    if not os.path.isfile(manifest_path): finish("MANIFEST MISSING", 2)
    m, problems = L.validate_manifest_bytes(open(manifest_path, "rb").read())
    if problems: finish("INVALID MANIFEST", 3, ["  - " + p for p in problems])
    if not os.path.isfile(apk): finish("INVALID APK", 4, ["  APK not found: " + apk])
    apksigner, aapt2 = L.find_build_tools(tools_dir)
    if not apksigner: finish("BLOCKED - apksigner/aapt2 not found (set ANDROID_HOME or --tools-dir)", 10)
    rc, so, se = L.run([apksigner, "verify", "--verbose", "--print-certs", apk])
    if rc != 0: finish("INVALID APK", 4, ["  apksigner: " + (so + se).strip()[:400]])
    schemes, certs = L.parse_apksigner_verify(so)
    rc, bo, _ = L.run([aapt2, "dump", "badging", apk]); meta = L.parse_aapt2_badging(bo) if rc == 0 else None
    if not meta: finish("INVALID APK", 4, ["  aapt2 could not read the package metadata"])
    actual_hash = L.sha256_file(apk); size = os.path.getsize(apk)
    rows = [("package id", m["packageId"], meta["packageId"]), ("version name", m["versionName"], meta["versionName"]),
            ("version code", m["versionCode"], meta["versionCode"]), ("file name", m["apkFileName"], os.path.basename(apk)),
            ("size", m["apkSizeBytes"], size), ("apk sha256", m["apkSha256"], actual_hash),
            ("signing cert sha256", m["signingCertSha256"], certs[0] if len(certs) == 1 else "(%d signers)" % len(certs))]
    lines = ["  %-20s manifest=%s actual=%s %s" % (n, a, b, "OK" if a == b else "MISMATCH") for n, a, b in rows]
    lines.append("  signature schemes verified by apksigner: " + ", ".join(schemes))
    if meta["packageId"] != m["packageId"]: finish("APPLICATION ID MISMATCH", 5, lines)
    if meta["versionCode"] != m["versionCode"] or meta["versionName"] != m["versionName"]: finish("VERSION MISMATCH", 6, lines)
    if len(certs) != 1 or certs[0] != m["signingCertSha256"]: finish("SIGNATURE MISMATCH", 7, lines)
    if actual_hash != m["apkSha256"] or size != m["apkSizeBytes"] or os.path.basename(apk) != m["apkFileName"]:
        finish("HASH MISMATCH", 8, lines + ["  (a file-name-only difference means the file was renamed; hash/size differences mean different bytes)"])
    if not trusted:
        finish("NOT TRUSTED - the APK matches the manifest, but no --trusted-cert-sha256 was supplied, so the manifest itself proves nothing", 9, lines)
    if certs[0] != trusted.lower(): finish("SIGNATURE MISMATCH", 7, lines + ["  signing certificate differs from the trusted publisher fingerprint you supplied"])
    finish("VERIFIED — HASH AND SIGNATURE MATCH", 0, lines + ["  (manifest authenticity beyond the trusted certificate fingerprint is not checked: detached manifest signatures are not implemented)"])


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--apk", required=True); ap.add_argument("--manifest", required=True)
    ap.add_argument("--trusted-cert-sha256", help="publisher certificate SHA-256 (64 hex) obtained from a trusted source")
    ap.add_argument("--tools-dir")
    a = ap.parse_args()
    if a.trusted_cert_sha256 and not L.HEX64.match(a.trusted_cert_sha256.lower()): sys.exit("--trusted-cert-sha256 must be 64 hex characters")
    check(a.apk, a.manifest, a.trusted_cert_sha256, a.tools_dir)
