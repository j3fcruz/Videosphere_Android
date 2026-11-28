#!/usr/bin/env python3
"""Generates the PatronHubDevs APK Integrity Manifest (schema v1) and a human-readable report for FINAL, SIGNED APKs.

  python tools/release_manifest.py --apk-dir app/build/outputs/apk/release --out release --channel stable
  python tools/release_manifest.py --apk path/to/app-release.apk --out release --channel beta

It refuses (exit 2) to hash an APK that apksigner cannot verify, so unsigned/intermediate APKs never get a manifest.
The hash is computed from the exact file that was verified, after signing. Needs the Android SDK build-tools (apksigner, aapt2).
Never reads or prints keystore passwords.
"""
import argparse, glob, os, shutil, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import integrity_lib as L


def make(apk, out, channel, apksigner, aapt2):
    rc, so, se = L.run([apksigner, "verify", "--verbose", "--print-certs", apk])
    if rc != 0:
        sys.exit("REFUSED: apksigner could not verify %s (is it signed?)\n%s" % (apk, (so + se).strip()[:600]))
    schemes, certs = L.parse_apksigner_verify(so)
    if not schemes or len(certs) != 1:
        sys.exit("REFUSED: expected exactly one signer and at least one verified scheme; got schemes=%s signers=%d" % (schemes, len(certs)))
    rc, bo, be = L.run([aapt2, "dump", "badging", apk])
    meta = L.parse_aapt2_badging(bo) if rc == 0 else None
    if not meta or not meta["applicationName"]:
        sys.exit("REFUSED: aapt2 could not read package metadata/label from %s" % apk)
    # Highest verified scheme that is a pure APK scheme (v4 needs an .idsig and is not a property of the APK bytes).
    order = [s for s in ("v1", "v2", "v3", "v3.1") if s in schemes]
    manifest = {
        "apkFileName": os.path.basename(apk), "apkSha256": L.sha256_file(apk), "apkSizeBytes": os.path.getsize(apk),
        "applicationName": meta["applicationName"], "buildTimestampUtc": L.utc_now(), "packageId": meta["packageId"],
        "publisher": L.PUBLISHER, "releaseChannel": channel, "schemaVersion": 1, "signatureScheme": order[-1],
        "signingCertSha256": certs[0], "versionCode": meta["versionCode"], "versionName": meta["versionName"],
    }
    problems = L.validate_manifest(manifest)
    if problems: sys.exit("REFUSED: generated manifest is invalid: %s" % problems)
    os.makedirs(out, exist_ok=True)
    dest = os.path.join(out, os.path.basename(apk))
    if os.path.abspath(dest) != os.path.abspath(apk): shutil.copy2(apk, dest)
    if L.sha256_file(dest) != manifest["apkSha256"]: sys.exit("REFUSED: copied APK differs from the hashed APK")
    stem = os.path.splitext(os.path.basename(apk))[0]
    mpath = os.path.join(out, stem + ".manifest.json")
    open(mpath, "w", encoding="utf-8", newline="\n").write(L.canonical_json(manifest))
    report = os.path.join(out, stem + ".report.txt")
    with open(report, "w", encoding="utf-8", newline="\n") as f:
        f.write("PatronHubDevs Release Integrity Report\n=====================================\n")
        for k in sorted(manifest): f.write("%-18s %s\n" % (k, manifest[k]))
        f.write("\nAll signature schemes verified by apksigner: %s\n" % ", ".join(schemes))
        f.write("\nThe APK SHA-256 and the signing certificate SHA-256 identify different things.\n"
                "This report is not a signature: distribute the manifest through an official channel and\n"
                "verify with tools/verify_apk.py --trusted-cert-sha256 <publisher fingerprint>.\n")
    print("OK %s\n   sha256 %s\n   manifest %s\n   report   %s" % (apk, manifest["apkSha256"], mpath, report))
    return mpath, manifest


def main():
    ap = argparse.ArgumentParser()
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--apk"); g.add_argument("--apk-dir")
    ap.add_argument("--out", default="release"); ap.add_argument("--channel", choices=sorted(L.CHANNELS), default="stable")
    ap.add_argument("--tools-dir", help="Android SDK build-tools directory (default: ANDROID_HOME / local.properties)")
    a = ap.parse_args()
    apksigner, aapt2 = L.find_build_tools(a.tools_dir)
    if not apksigner: sys.exit("BLOCKED: apksigner/aapt2 not found. Set ANDROID_HOME or pass --tools-dir.")
    apks = [a.apk] if a.apk else sorted(glob.glob(os.path.join(a.apk_dir, "*.apk")))
    if not apks: sys.exit("No APK found")
    first = None
    for apk in apks:
        mpath, m = make(apk, a.out, a.channel, apksigner, aapt2)
        if "universal" in os.path.basename(apk) or len(apks) == 1: first = mpath
    if first: shutil.copy2(first, os.path.join(a.out, "release-manifest.json"))


if __name__ == "__main__":
    main()
