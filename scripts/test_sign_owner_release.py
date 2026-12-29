import unittest
from sign_owner_release import hex_fingerprint, verify_apk_report
class SigningTest(unittest.TestCase):
    fp="ab"*32
    def test_exact_single_signer(self):
        verify_apk_report("Signer #1 certificate SHA-256 digest: "+self.fp,self.fp)
    def test_refuses_another_or_debug_signer(self):
        for report in ("","Signer #1 certificate SHA-256 digest: "+"ac"*32,
                       "Signer #1 certificate SHA-256 digest: "+self.fp+"\nSigner #2 certificate SHA-256 digest: "+self.fp,
                       "Signer #1 certificate SHA-256 digest: "+self.fp+"\nSigner #1 certificate DN: CN=Android Debug, O=Android"):
            with self.assertRaises(ValueError):verify_apk_report(report,self.fp)
    def test_fingerprint_normalization(self):
        self.assertEqual(self.fp,hex_fingerprint(":".join(["AB"]*32)))
        with self.assertRaises(ValueError):hex_fingerprint("abc")
