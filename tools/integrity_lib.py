"""PatronHubDevs APK Integrity Identity - shared helpers (Python 3 standard library only).

Schema v1 has exactly 13 fields. Nothing here trusts a manifest: validation is syntax only; the verifier compares it with the
real APK (hash, size, signature via apksigner, metadata via aapt2) and with a SEPARATELY supplied trusted certificate fingerprint.
"""
import hashlib, json, os, re, shutil, subprocess, sys, glob
from datetime import datetime, timezone

PUBLISHER = "PatronHubDevs IT Services"
FIELDS = {"apkFileName": str, "apkSha256": str, "apkSizeBytes": int, "applicationName": str, "buildTimestampUtc": str,
          "packageId": str, "publisher": str, "releaseChannel": str, "schemaVersion": int, "signatureScheme": str,
          "signingCertSha256": str, "versionCode": int, "versionName": str}
CHANNELS = {"stable", "beta", "internal"}
SCHEMES = {"v1", "v2", "v3", "v3.1", "v4"}
HEX64 = re.compile(r"^[0-9a-f]{64}$")
TS = re.compile(r"^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z$")
PKG = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+$")
MAX_MANIFEST_BYTES = 64 * 1024


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def _reject_dupes(pairs):
    d = {}
    for k, v in pairs:
        if k in d:
            raise ValueError("duplicate field %r" % k)
        d[k] = v
    return d


def validate_manifest_bytes(raw):
    """Returns (manifest_dict or None, [problems])."""
    if len(raw) > MAX_MANIFEST_BYTES:
        return None, ["manifest larger than 64 KiB"]
    try:
        text = raw.decode("utf-8-sig")
        obj = json.loads(text, object_pairs_hook=_reject_dupes,
                         parse_float=lambda s: (_ for _ in ()).throw(ValueError("only whole numbers allowed")),
                         parse_constant=lambda s: (_ for _ in ()).throw(ValueError("invalid constant")))
    except Exception as e:
        return None, ["not valid JSON: %s" % e]
    if not isinstance(obj, dict):
        return None, ["JSON root must be an object"]
    return obj, validate_manifest(obj)


def validate_manifest(o):
    p = []
    for k in sorted(set(o) - set(FIELDS)):
        p.append("unknown field: %s" % k[:40])
    for k in sorted(set(FIELDS) - set(o)):
        p.append("missing field: %s" % k)
    for k, t in FIELDS.items():
        if k in o and (not isinstance(o[k], t) or isinstance(o[k], bool)):
            p.append("%s must be %s" % (k, "an integer" if t is int else "a string"))
    if p:
        return p
    if o["schemaVersion"] != 1: p.append("unsupported schemaVersion %s" % o["schemaVersion"])
    if not HEX64.match(o["apkSha256"]): p.append("apkSha256 must be 64 lowercase hex characters")
    if not HEX64.match(o["signingCertSha256"]): p.append("signingCertSha256 must be 64 lowercase hex characters")
    if o["apkSizeBytes"] <= 0: p.append("apkSizeBytes must be positive")
    if not (1 <= o["versionCode"] <= 2147483647): p.append("versionCode out of range")
    n = o["apkFileName"]
    if not n or len(n) > 255 or "/" in n or "\\" in n or ".." in n or not n.endswith(".apk"): p.append("apkFileName must be a plain file name ending in .apk")
    if not PKG.match(o["packageId"]): p.append("packageId is not a valid Android package name")
    if o["publisher"] != PUBLISHER: p.append("publisher must be %r" % PUBLISHER)
    if o["releaseChannel"] not in CHANNELS: p.append("releaseChannel must be stable, beta or internal")
    if o["signatureScheme"] not in SCHEMES: p.append("signatureScheme must be one of %s" % sorted(SCHEMES))
    if not o["applicationName"].strip() or len(o["applicationName"]) > 100: p.append("applicationName must be 1-100 characters")
    if not o["versionName"].strip() or len(o["versionName"]) > 100: p.append("versionName must be 1-100 characters")
    if not TS.match(o["buildTimestampUtc"]): p.append("buildTimestampUtc must look like 2026-11-27T05:33:04Z")
    else:
        try: datetime.strptime(o["buildTimestampUtc"], "%Y-%m-%dT%H:%M:%SZ")
        except ValueError: p.append("buildTimestampUtc is not a real date/time")
    return p


def canonical_json(m):
    """Deterministic: sorted keys, 2-space indent, UTF-8, trailing newline."""
    return json.dumps(m, indent=2, sort_keys=True, ensure_ascii=False) + "\n"


# ---------- Android SDK tools ----------
def find_build_tools(explicit=None):
    """Returns (apksigner, aapt2) paths. Looks in --tools-dir, ANDROID_HOME/ANDROID_SDK_ROOT, local.properties; newest build-tools first."""
    roots = []
    if explicit: roots.append(explicit)
    for v in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        if os.environ.get(v): roots.append(os.path.join(os.environ[v], "build-tools"))
    lp = "local.properties"
    if os.path.exists(lp):
        for line in open(lp, encoding="utf-8", errors="replace"):
            if line.startswith("sdk.dir="):
                roots.append(os.path.join(line.split("=", 1)[1].strip().replace("\\:", ":").replace("\\\\", "\\"), "build-tools"))
    for r in roots:
        cands = [r] + sorted(glob.glob(os.path.join(r, "*")), key=lambda d: [int(x) if x.isdigit() else 0 for x in re.split(r"[.-]", os.path.basename(d))], reverse=True)
        for d in cands:
            a = next((os.path.join(d, n) for n in ("apksigner.bat", "apksigner") if os.path.isfile(os.path.join(d, n))), None)
            b = next((os.path.join(d, n) for n in ("aapt2.exe", "aapt2") if os.path.isfile(os.path.join(d, n))), None)
            if a and b: return a, b
    return None, None


def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    return r.returncode, r.stdout, r.stderr


def parse_apksigner_verify(out):
    """-> (schemes_verified: list like ['v2','v3'], cert_sha256s: list). Input = `apksigner verify --verbose --print-certs` stdout."""
    schemes = []
    for label, name in (("v1 scheme (JAR signing)", "v1"), ("v2 scheme (APK Signature Scheme v2)", "v2"), ("v3 scheme (APK Signature Scheme v3)", "v3"),
                        ("v3.1 scheme (APK Signature Scheme v3.1)", "v3.1"), ("v4 scheme (APK Signature Scheme v4)", "v4")):
        if re.search(r"Verified using %s: true" % re.escape(label), out): schemes.append(name)
    certs = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})", out)
    return schemes, [c.lower() for c in certs]


def parse_aapt2_badging(out):
    """-> dict(packageId, versionCode, versionName, applicationName or None)."""
    m = re.search(r"package: name='([^']*)' versionCode='(\d+)' versionName='([^']*)'", out)
    if not m: return None
    label = re.search(r"^application-label:'([^']*)'", out, re.M) or re.search(r"application: label='([^']*)'", out)
    return {"packageId": m.group(1), "versionCode": int(m.group(2)), "versionName": m.group(3), "applicationName": label.group(1) if label else None}


def utc_now():
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
