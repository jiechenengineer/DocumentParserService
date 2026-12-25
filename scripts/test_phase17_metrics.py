import unittest
from evaluate_phase17 import tx_score, payroll_score, evaluate
from confidence_phase17 import measures
from field_breakdown_phase17 import breakdown

def expected(date,amount=10):
    return {"transactionDate":date,"description":"Market","amount":amount,"direction":"DEBIT"}

def actual(date,amount=10):
    return {k:{"value":v} for k,v in expected(date,amount).items()}

class TransactionMetricsTest(unittest.TestCase):
    def test_confidence_does_not_calibrate_without_other_documents(self):
        result=measures([{"kind":"scalar","score":1,"correct":True,"document":"a"}])
        self.assertIsNone(result["scalar"]["leaveOneDocumentOut"]["brier"])

    def test_field_breakdown_keeps_failed_documents_in_denominator(self):
        docs=[{"id":"a","scalars":{"name":"Alex"}},{"id":"b","scalars":{"name":"Sam"}}]
        snapshots={"a":{"response":{"extractedDocument":{"name":{"value":"Alex"}}}},
                   "b":{"response":{"error":"FAILED"}}}
        self.assertEqual(breakdown(docs,snapshots)["name"],{"expected":2,"correct":1,"missing":1})

    def test_payroll_multiset_preserves_repeated_rows(self):
        truth={"description":"Regular", "amount":10, "yearToDateAmount":20}
        actual_row={k:{"value":v} for k,v in truth.items()}
        result=payroll_score([truth,truth],[actual_row])
        self.assertEqual((result["tp"],result["fp"],result["fn"]),(1,0,1))

    def test_match_exact_rows_before_partial_rows(self):
        result=tx_score([expected("2025-01-01"),expected("2025-01-02")],[actual("2025-01-02")])
        self.assertEqual((result["tp"],result["fp"],result["fn"]),(1,0,1))
        self.assertAlmostEqual(result["f1"],2/3)
    def test_multiplicity_preserves_real_repeated_transactions(self):
        result=tx_score([expected("2025-01-01")]*2,[actual("2025-01-01")]*3)
        self.assertEqual((result["tp"],result["fp"],result["duplicateCount"]),(2,1,1))
    def test_no_predictions_has_zero_f1(self):
        result=tx_score([expected("2025-01-01")],[])
        self.assertIsNone(result["precision"])
        self.assertEqual(result["f1"],0)
    def test_unknown_completeness_is_never_complete(self):
        doc={"id":"a","type":"BANK_STATEMENT","scalars":{},"transactions":[expected("2025-01-01")]}
        snap={"a":{"httpStatus":200,"response":{"documentType":"BANK_STATEMENT","extractedDocument":{}},
                   "collectionAssessment":{"status":"UNKNOWN"}}}
        result=evaluate([doc],snap,"test")
        self.assertEqual(result["transactions"]["verifiedCompletenessRate"],0)
        self.assertEqual(result["transactions"]["collectionDiscoveryRecall"],0)

if __name__=="__main__":
    unittest.main()
