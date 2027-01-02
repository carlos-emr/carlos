# SPDX-License-Identifier: AGPL-3.0-or-later
import unittest

from summarize import profile


class TraceTest(unittest.TestCase):
    def test_distinguish_request_duplicates_from_shared_reads(self):
        rows = [['10', '3000000', '1', 'provider/a', 'provider/b', 'provider/a'],
                ['12', '2000000', '2', 'provider/a', 'provider/a', 'secrole/c'],
                ['1', '0', '0', 'provider/a']]
        result = profile(rows)
        self.assertEqual((7, 2, 2), (result['selects'], result['within'], result['across']))
        self.assertEqual((6, 1), (result['provider'], result['role']))
        self.assertEqual((23, 5, 3), (result['allocation'], result['threadMs'], result['commits']))

    def test_reject_missing_instrumentation(self):
        with self.assertRaises(ValueError):
            profile([])
