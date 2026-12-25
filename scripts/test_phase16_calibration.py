import unittest
from evaluate_phase16 import calibration, apply_calibration, exact

class CalibrationTest(unittest.TestCase):
    def test_unknown_is_separate_and_document_is_held_out(self):
        rows=[{"document":"a","correct":True,"signals":{"ocr":"UNKNOWN"}},
              {"document":"b","correct":False,"signals":{"ocr":"VERIFIED"}}]
        result=calibration(rows)
        self.assertEqual(result["bins"]["ocr/UNKNOWN"]["observedAccuracy"],1)
        self.assertEqual(result["bins"]["ocr/VERIFIED"]["observedAccuracy"],0)
        self.assertEqual(result["leaveOneDocumentOut"],{})
    def test_holdout_uses_only_development_bins(self):
        reference={"calibration":{"bins":{"ocr/VERIFIED":{"count":3,"observedAccuracy":0.75}}}}
        rows=[{"document":"new","correct":False,"signals":{"ocr":"VERIFIED"}},
              {"document":"other","correct":True,"signals":{"ocr":"UNKNOWN"}}]
        result=apply_calibration(rows,reference)
        self.assertEqual(result["evaluated"]["ocr"]["count"],1)
        self.assertEqual(result["evaluated"]["ocr"]["brier"],0.5625)
    def test_exact_values(self):
        self.assertTrue(exact(1.0,1))
        self.assertFalse(exact(None,None))
        self.assertFalse(exact("12",12))

if __name__=="__main__":
    unittest.main()
