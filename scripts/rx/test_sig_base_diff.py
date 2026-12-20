# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Tests for sig-base-diff.py. Run by hand: python3 -m unittest discover -s scripts/rx -p 'test_*.py'"""
import contextlib
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest

spec = importlib.util.spec_from_file_location('sig_base_diff', Path(__file__).with_name('sig-base-diff.py'))
ledger = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ledger)

NO_DOSE = {'min': '0.0', 'max': '0.0', 'ex': 'null/null', 'exmin': '<null>', 'meth': '', 'route': '', 'freq': '',
           'dur': '0', 'durSpec': 'false', 'prn': 'false', 'qty': '0', 'unitName': '<null>', 'viol': '[]',
           'sites': '0', 'clar': '<null>', 'findDur': '<null>', 'whole': '<null>'}
PLAIN = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', route='PO', freq='BID', dur='14D',
             durSpec='true', qty='28', sites='1', findDur='14', whole='15')
UNITS = dict(PLAIN, min='20.0', max='20.0', ex='20/1', exmin='20/1', route='', freq='QHS', dur='30D', qty='600',
             findDur='30', whole='1')


def line(sig, answers, form='TABLET'):
    """One dump line: the directions, seven input fields, then the answers."""
    inputs = '\t'.join([sig, form, '', '', '', '', '', ''])
    return inputs + '\t=>\t' + ' '.join('%s=%s' % (name, answers[name]) for name in ledger.FIELDS)


class SigBaseDiffTest(unittest.TestCase):
    def run_ledger(self, base_lines, now_lines, *, tamper=None):
        """Writes the ledger from the two dumps, optionally replaces the current dump, then checks."""
        with tempfile.TemporaryDirectory() as temporary:
            folder = Path(temporary)
            base, now, document = folder / 'base.tsv', folder / 'now.tsv', folder / 'ledger.md'
            base.write_text('\n'.join(base_lines) + '\n', encoding='utf-8')
            now.write_text('\n'.join(now_lines) + '\n', encoding='utf-8')
            with contextlib.redirect_stdout(io.StringIO()):
                ledger.main([str(base), str(now), '--write', str(document)])
            if tamper is not None:
                now.write_text('\n'.join(tamper) + '\n', encoding='utf-8')
            errors = io.StringIO()
            with contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(errors):
                status = ledger.main([str(base), str(now), '--check', str(document)])
            return status, errors.getvalue()

    def test_parse_fields_keeps_values_with_spaces(self):
        answers = dict(PLAIN, viol='[Check the total. Twice daily]')
        fields = ledger.parse_fields(line('x', answers).split('\t=>\t')[1])
        self.assertEqual(fields['viol'], '[Check the total. Twice daily]')
        self.assertEqual(fields['whole'], '15')

    def test_check_passes_on_a_fresh_ledger_of_classified_rows(self):
        base = [line('Take 1 tab. p.o. b.i.d. x 14 days', dict(PLAIN, route=''))]
        now = [line('Take 1 tab. p.o. b.i.d. x 14 days', PLAIN)]
        self.assertEqual(self.run_ledger(base, now), (0, ''))

    def test_check_fails_on_an_unclassified_row(self):
        base = [line('Take 1 tablet PO BID x 14 days', PLAIN)]
        now = [line('Take 1 tablet PO BID x 14 days', dict(PLAIN, freq='TID'))]
        status, errors = self.run_ledger(base, now)
        self.assertEqual(status, 1)
        self.assertIn('UNCLASSIFIED: 1', errors)

    def test_check_fails_when_a_claimed_row_changes_but_stays_classified(self):
        sig = 'Take 1 tab. p.o. b.i.d. x 14 days'
        base = [line(sig, dict(PLAIN, route=''))]
        now = [line(sig, PLAIN)]
        # "po" still satisfies B02's effect (route PO), so only the digest can notice the change.
        status, errors = self.run_ledger(base, now, tamper=[line(sig, dict(PLAIN, route='po'))])
        self.assertEqual(status, 1)
        self.assertNotIn('UNCLASSIFIED', errors)
        self.assertIn('differs from a freshly generated ledger', errors)

    def test_contradicted_effect_leaves_the_row_unclassified(self):
        sig = '20 IU QHS x 30 days'
        no_dose = dict(UNITS, min='0.0', max='0.0', ex='0/1', exmin='0/1', qty='0', whole='<null>')
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, UNITS, 'SOLUTION')]),
                                ledger.read_dump_lines([line(sig, no_dose, 'SOLUTION')]))
        claims, _, unclassified = ledger.classify(rows)
        self.assertEqual(len(claims['B03']), 1)
        # B03 says "no quantity": a quantity of 7 contradicts it.
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, UNITS, 'SOLUTION')]),
                                ledger.read_dump_lines([line(sig, dict(no_dose, qty='7'), 'SOLUTION')]))
        claims, _, unclassified = ledger.classify(rows)
        self.assertEqual(len(unclassified), 1)
        self.assertEqual(claims['B03'], [])

    def test_row_is_claimed_by_the_first_rule_that_explains_one_of_its_changes(self):
        sig = 'Take p.o. daily'
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, NO_DOSE)]),
                                ledger.read_dump_lines([line(sig, dict(NO_DOSE, route='PO', ex='0/1', exmin='0/1'))]))
        claims, shared, unclassified = ledger.classify(rows)
        self.assertEqual(unclassified, [])
        # B02 explains only the route and comes first; B01 explains ex and exmin.
        self.assertEqual(len(claims['B02']), 1)
        self.assertEqual(len(shared['B01']), 1)
        self.assertEqual(claims['B01'], [])


if __name__ == '__main__':
    unittest.main()
