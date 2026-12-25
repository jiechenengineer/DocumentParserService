import hashlib
import json
from pathlib import Path
import tempfile
import unittest
from evaluate_bank_phase18 import load_manifest


class BankManifestTest(unittest.TestCase):
    def test_review_and_split_requirements(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            sample=root/"fixture.pdf"
            sample.write_bytes(b"synthetic manifest test fixture")
            base={"id":"test-a","type":"BANK_STATEMENT","split":"development",
                "institution":"Example","accountType":"checking","layout":"table",
                "originalDocumentGroup":"original-a","templateGroup":"template-a",
                "sourceKind":"REAL_ANONYMIZED","provenance":"test metadata only",
                "reviewers":["reviewer-a","reviewer-b"],"labelReview":"APPROVED",
                "file":sample.name,"sha256":hashlib.sha256(sample.read_bytes()).hexdigest(),
                "scalars":{},"transactions":[]}
            manifest=root/"manifest.json"
            def write(docs): manifest.write_text(json.dumps({"version":"test","documents":docs}))
            write([base])
            self.assertEqual(len(load_manifest(manifest,"development")[1]),1)
            write([{**base,"reviewers":["same","same"]}])
            with self.assertRaises(ValueError): load_manifest(manifest,"development")
            write([base,{**base,"id":"test-b","split":"holdout"}])
            with self.assertRaises(ValueError): load_manifest(manifest,"development")


if __name__=="__main__": unittest.main()
