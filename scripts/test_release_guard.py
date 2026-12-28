import tempfile
import unittest
import zipfile
from pathlib import Path
from release_guard import manifest_gate, aab_gate

GOOD = """package: name='com.ojunny.nexora' versionCode='11' versionName='0.11.0' platformBuildVersionName='15'
minSdkVersion:'26'
targetSdkVersion:'35'
application-label:'Nexora Assistant'
"""

class ReleaseGuardTest(unittest.TestCase):
    def test_expected(self):
        self.assertEqual(manifest_gate(GOOD)["versionCode"],11)
        self.assertEqual(manifest_gate(GOOD.replace("minSdkVersion", "sdkVersion"))["minSdk"],26)
    def test_rejects_preview_debug_and_wrong_version(self):
        cases = [
          GOOD.replace("com.ojunny.nexora", "com.ojunny.nexora.preview11"),
          GOOD + "application-debuggable\n",
          GOOD.replace("Nexora Assistant", "Nexora Preview"),
          GOOD.replace("0.11.0", "0.11.0-preview"),
          GOOD.replace("versionCode='11'", "versionCode='10'"),
          GOOD.replace("targetSdkVersion:'35'", "targetSdkVersion:'34'"),
          GOOD.replace("minSdkVersion:'26'", "minSdkVersion:'25'"),
        ]
        for value in cases:
            with self.subTest(value=value):
                with self.assertRaises(ValueError):
                    manifest_gate(value)
    def test_bundle(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp)/"release.aab"
            with zipfile.ZipFile(p, "w") as z:
                for n in ("BundleConfig.pb", "base/manifest/AndroidManifest.xml", "base/dex/classes.dex"):
                    z.writestr(n, b"fixture")
            aab_gate(p)
            with zipfile.ZipFile(p, "a") as z:
                z.writestr("META-INF/DEBUG.RSA", b"fixture")
            with self.assertRaises(ValueError):
                aab_gate(p)

if __name__ == "__main__":
    unittest.main()
