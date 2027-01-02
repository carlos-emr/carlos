# SPDX-License-Identifier: AGPL-3.0-or-later
import csv
import json
import tempfile
import unittest
from pathlib import Path

from summarize import profile, reduce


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

    def test_match_trace_and_keep_actor_separate_from_provider_reads(self):
        with tempfile.TemporaryDirectory() as tmp:
            trace, batch, output = [Path(tmp) / name for name in ('trace', 'batch', 'results')]
            row = dict(id=7, requests=1, provider='999998', errors=0,
                       panels={f'panel{i}': i for i in range(25)})
            batch.write_text(json.dumps(dict(start=1, rows=[row])))
            trace.write_text('7 12 3000 2 provider/a provider/a\n')
            reduce(trace, [batch], output)
            with output.open() as f:
                saved = next(csv.DictReader(f))
            self.assertEqual(('999998', '2'), (saved['actor'], saved['provider']))
            trace.write_text(trace.read_text() * 2)
            with self.assertRaisesRegex(ValueError, 'Trace count mismatch'):
                reduce(trace, [batch], output)
