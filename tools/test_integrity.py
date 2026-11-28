"""Tests for integrity_lib / release_manifest / verify_apk. apksigner and aapt2 are SIMULATED by shell stubs that print real-format
output; this checks our parsing and decision logic, NOT the real Android tools (those need the Android SDK)."""
import hashlib, json, os, stat, subprocess, sys, tempfile, unittest
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import integrity_lib as L

HERE = os.path.dirname(os.path.abspath(__file__))
CERT = "b" * 64


def good(**kw):
    m = {"apkFileName": "app-release.apk", "apkSha256": "a" * 64, "apkSizeBytes": 10, "applicationName": "PatronHubDevs VideoSphere",
         "buildTimestampUtc": "2026-11-27T05:33:04Z", "packageId": "com.patronhubdevs.videosphere", "publisher": L.PUBLISHER, "releaseChannel": "stable",
         "schemaVersion": 1, "signatureScheme": "v3", "signingCertSha256": CERT, "versionCode": 4, "versionName": "0.2.0"}
    m.update(kw); return m


class Validation(unittest.TestCase):
    def v(self, m): return L.validate_manifest(m)
    def test_good(self): self.assertEqual(self.v(good()), [])
    def test_exactly_13_fields(self): self.assertEqual(len(L.FIELDS), 13)
    def test_missing_unknown(self):
        m = good(); del m["versionName"]; self.assertTrue(any("missing field" in p for p in self.v(m)))
        self.assertTrue(any("unknown field" in p for p in self.v(good(extra="x"))))
    def test_types(self):
        for k, bad in (("apkSizeBytes", "5"), ("versionCode", 4.5), ("schemaVersion", True), ("versionName", 7)):
            self.assertTrue(self.v(good(**{k: bad})), k)
    def test_schema_and_formats(self):
        self.assertTrue(self.v(good(schemaVersion=2)))
        for bad in ("A" * 64, "a" * 63, "g" * 64): self.assertTrue(self.v(good(apkSha256=bad)))
        self.assertTrue(self.v(good(publisher="Other"))); self.assertTrue(self.v(good(releaseChannel="nightly")))
        self.assertTrue(self.v(good(buildTimestampUtc="2027-02-29T00:00:00Z"))); self.assertTrue(self.v(good(apkFileName="../a.apk")))
        self.assertTrue(self.v(good(packageId="nodots"))); self.assertTrue(self.v(good(versionCode=0)))
    def test_bytes_level(self):
        for raw in (b"", b"[]", b"{", b"not json", b'{"a":1,"a":2}', b"x" * (L.MAX_MANIFEST_BYTES + 1), b'{"apkSizeBytes": 1.5}'):
            self.assertTrue(L.validate_manifest_bytes(raw)[1], raw[:20])
        m, p = L.validate_manifest_bytes(L.canonical_json(good()).encode()); self.assertEqual(p, [])
        self.assertEqual(m, good())
    def test_canonical_is_deterministic_and_sorted(self):
        a = L.canonical_json(good()); self.assertEqual(a, L.canonical_json(dict(reversed(list(good().items())))))
        self.assertEqual(list(json.loads(a)), sorted(L.FIELDS))


class Parsing(unittest.TestCase):
    SIGNER = ("Verifies\nVerified using v1 scheme (JAR signing): false\nVerified using v2 scheme (APK Signature Scheme v2): true\n"
              "Verified using v3 scheme (APK Signature Scheme v3): true\nVerified using v3.1 scheme (APK Signature Scheme v3.1): false\n"
              "Verified using v4 scheme (APK Signature Scheme v4): false\nNumber of signers: 1\n"
              "Signer #1 certificate DN: CN=x\nSigner #1 certificate SHA-256 digest: %s\n" % CERT.upper())
    BADGING = ("package: name='com.patronhubdevs.videosphere' versionCode='4' versionName='0.2.0' platformBuildVersionName='16'\n"
               "application-label:'PatronHubDevs VideoSphere'\napplication: label='PatronHubDevs VideoSphere' icon='res/x.png'\n")
    def test_apksigner(self): self.assertEqual(L.parse_apksigner_verify(self.SIGNER), (["v2", "v3"], [CERT]))
    def test_aapt2(self):
        self.assertEqual(L.parse_aapt2_badging(self.BADGING), {"packageId": "com.patronhubdevs.videosphere", "versionCode": 4, "versionName": "0.2.0", "applicationName": "PatronHubDevs VideoSphere"})
        self.assertIsNone(L.parse_aapt2_badging("garbage"))


class EndToEnd(unittest.TestCase):
    """Runs the real scripts against stub apksigner/aapt2 and a fake .apk file."""
    def setUp(self):
        self.d = tempfile.mkdtemp(); self.tools = os.path.join(self.d, "bt"); os.makedirs(self.tools)
        self.write_stub("apksigner", 'if [ "$FAKE_RC" != "0" ]; then echo "DOES NOT VERIFY" >&2; exit 1; fi\n'
                        'echo "Verified using v3 scheme (APK Signature Scheme v3): true"\necho "Signer #1 certificate SHA-256 digest: $FAKE_CERT"\n')
        self.write_stub("aapt2", 'echo "package: name=\'$FAKE_PKG\' versionCode=\'$FAKE_VC\' versionName=\'0.2.0\'"\necho "application-label:\'PatronHubDevs VideoSphere\'"\n')
        self.env = dict(os.environ, FAKE_RC="0", FAKE_CERT=CERT, FAKE_PKG="com.patronhubdevs.videosphere", FAKE_VC="4")
        self.apk = os.path.join(self.d, "app-release.apk"); open(self.apk, "wb").write(b"PK-fake-apk-bytes" * 10)
        self.out = os.path.join(self.d, "release")
    def write_stub(self, name, body):
        p = os.path.join(self.tools, name); open(p, "w").write("#!/bin/sh\n" + body); os.chmod(p, os.stat(p).st_mode | stat.S_IEXEC)
    def run_py(self, script, *args, env=None):
        r = subprocess.run([sys.executable, os.path.join(HERE, script), *args], capture_output=True, text=True, env=env or self.env); return r.returncode, r.stdout + r.stderr
    def gen(self, **kw):
        rc, out = self.run_py("release_manifest.py", "--apk", self.apk, "--out", self.out, "--tools-dir", self.tools, "--channel", "stable", env=kw.get("env"))
        return rc, out
    def verify(self, manifest=None, trusted=CERT, apk=None, env=None):
        args = ["--apk", apk or self.apk, "--manifest", manifest or os.path.join(self.out, "release-manifest.json"), "--tools-dir", self.tools]
        if trusted: args += ["--trusted-cert-sha256", trusted]
        return self.run_py("verify_apk.py", *args, env=env)

    def test_generate_then_verify(self):
        rc, out = self.gen(); self.assertEqual(rc, 0, out)
        m = json.load(open(os.path.join(self.out, "release-manifest.json")))
        self.assertEqual(m["apkSha256"], hashlib.sha256(open(self.apk, "rb").read()).hexdigest()); self.assertEqual(m["apkSizeBytes"], os.path.getsize(self.apk))
        self.assertEqual(L.validate_manifest(m), []); self.assertTrue(os.path.exists(os.path.join(self.out, "app-release.report.txt")))
        rc, out = self.verify(); self.assertEqual(rc, 0, out); self.assertIn("VERIFIED", out)
    def test_generator_refuses_unsigned(self):
        rc, out = self.gen(env=dict(self.env, FAKE_RC="1")); self.assertEqual(rc, 1); self.assertIn("REFUSED", out); self.assertFalse(os.path.exists(os.path.join(self.out, "release-manifest.json")))
    def test_modified_apk_fails_hash(self):
        self.gen(); open(self.apk, "ab").write(b"x"); rc, out = self.verify(); self.assertEqual(rc, 8, out); self.assertIn("HASH MISMATCH", out)
    def test_other_certificate_fails_signature(self):
        self.gen(); rc, out = self.verify(env=dict(self.env, FAKE_CERT="c" * 64)); self.assertEqual(rc, 7, out); self.assertIn("SIGNATURE MISMATCH", out)
    def test_untrusted_manifest_is_not_verified(self):
        self.gen(); rc, out = self.verify(trusted=None); self.assertEqual(rc, 9, out); self.assertNotIn("VERIFIED", out.split("RESULT:")[1])
    def test_wrong_trusted_fingerprint(self):
        self.gen(); rc, out = self.verify(trusted="d" * 64); self.assertEqual(rc, 7, out)
    def test_wrong_package_and_version(self):
        self.gen(); rc, out = self.verify(env=dict(self.env, FAKE_PKG="com.other.app")); self.assertEqual(rc, 5, out)
        rc, out = self.verify(env=dict(self.env, FAKE_VC="9")); self.assertEqual(rc, 6, out)
    def test_missing_invalid_manifest_and_invalid_apk(self):
        self.gen(); self.assertEqual(self.verify(manifest=os.path.join(self.d, "nope.json"))[0], 2)
        bad = os.path.join(self.d, "bad.json"); open(bad, "w").write("{not json"); self.assertEqual(self.verify(manifest=bad)[0], 3)
        self.assertEqual(self.verify(apk=os.path.join(self.d, "missing.apk"))[0], 4)
        self.assertEqual(self.verify(env=dict(self.env, FAKE_RC="1"))[0], 4)


if __name__ == "__main__":
    unittest.main(verbosity=1)
