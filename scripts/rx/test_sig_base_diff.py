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

    def classify_one(self, sig, base, now):
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base)]), ledger.read_dump_lines([line(sig, now)]))
        claims, _, unclassified = ledger.classify(rows)
        return {name: len(found) for name, found in claims.items() if found}, len(unclassified)

    def test_read_method_must_be_a_word_written_in_the_directions(self):
        sig = 'Take 1 tab daily for 7 days then stop!'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='7D',
                   durSpec='true', qty='7', sites='1', findDur='7', whole='30')
        self.assertEqual(self.classify_one(sig, base, now), ({'B16': 1}, 0))
        # B16 reads the method: "Inject" is not written, so the row is no longer explained.
        self.assertEqual(self.classify_one(sig, base, dict(now, meth='Inject')), ({}, 1))

    def test_read_dose_must_be_the_amount_written_where_a_dose_goes(self):
        sig = 'Take 1 tab daily for 7 days then stop!'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='7D',
                   durSpec='true', qty='7', sites='1', findDur='7', whole='30')
        # 7 is written, but as the course; a dose of 7 with the quantity and days that follow from it
        # is still not the dose the directions give.
        seven = dict(now, min='7.0', max='7.0', ex='7/1', exmin='7/1', qty='49', whole='4')
        self.assertEqual(self.classify_one(sig, base, seven), ({}, 1))

    def test_read_frequency_must_be_the_code_of_the_longest_phrase(self):
        sig = 'Take 1 tab twice daily for 7 days then stop!'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='BID', dur='7D',
                   durSpec='true', qty='14', sites='1', findDur='7', whole='15')
        self.assertEqual(self.classify_one(sig, base, now), ({'B16': 1}, 0))
        # "daily" inside "twice daily" does not write OD.
        once = dict(now, freq='OD', qty='7', whole='30')
        self.assertEqual(self.classify_one(sig, base, once), ({}, 1))

    def test_read_course_cannot_drop_a_written_course(self):
        sig = 'Take 1 tab daily for 7 days then stop!'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='7D',
                   durSpec='true', qty='7', sites='1', findDur='7', whole='30')
        # The base saved dur=0 only because the taper question blocked it; "for 7 days" is written.
        dropped = dict(now, dur='0D', durSpec='false', qty='0', findDur='30')
        self.assertEqual(self.classify_one(sig, base, dropped), ({}, 1))

    def test_read_course_in_months_is_read_and_cannot_be_dropped(self):
        sig = 'Take 1 tab daily x 3 mo then stop!'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='3M',
                   durSpec='true', qty='90', sites='1', findDur='3', whole='30')
        # Both parsers save "x 3 mo" as 3M, so it is a written course.
        self.assertEqual(self.classify_one(sig, base, now), ({'B16': 1}, 0))
        # And a schedule read with no course length ("0D") drops it.
        dropped = dict(now, dur='0D', durSpec='false', qty='0', findDur='30')
        self.assertEqual(self.classify_one(sig, base, dropped), ({}, 1))

    def test_withheld_schedule_keeps_a_written_month_course(self):
        sig = 'Take 1 tab daily x 3 mo. Hold if BG < 4.'
        base = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='3M',
                    durSpec='true', qty='90', sites='1', findDur='3', whole='30')
        now = dict(base, freq='', qty='0', sites='0', whole='<null>')
        self.assertEqual(self.classify_one(sig, base, now), ({'B07': 1}, 0))
        # The hold withholds the frequency and the count; the written course is still 3M. "0D" is a
        # schedule read with no course length, not a schedule withheld.
        self.assertEqual(self.classify_one(sig, base, dict(now, dur='0D', durSpec='false')), ({}, 1))
        # Nor does a withheld schedule drop a written course altogether, or unmark it as written.
        self.assertEqual(self.classify_one(sig, base, dict(now, dur='0', durSpec='false')), ({}, 1))
        self.assertEqual(self.classify_one(sig, base, dict(now, durSpec='false')), ({}, 1))

    def test_withheld_schedule_has_no_course_where_none_was_read(self):
        sig = 'Take 1 tab daily. Hold if BG < 4.'
        base = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='OD', dur='0D',
                    sites='1', findDur='30', whole='30')
        now = dict(base, freq='', dur='0', sites='0', findDur='<null>', whole='<null>')
        # No course is written: the base parser saved "0D" and the withheld schedule saves no course.
        self.assertEqual(self.classify_one(sig, base, now), ({'B07': 1}, 0))

    def test_read_dose_before_x_and_a_unit_is_the_dose(self):
        sig = 'Take 2 x tablets daily for 7 days then stop! Check INR in 3 days'
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='2.0', max='2.0', ex='2/1', exmin='2/1', meth='Take', freq='OD', dur='7D',
                   durSpec='true', qty='14', sites='1', findDur='7', whole='15')
        # "2 x tablets" is a dose of 2; only "2 x daily" would be a frequency.
        self.assertEqual(self.classify_one(sig, base, now), ({'B16': 1}, 0))
        # So the next number, the 3 of "in 3 days", is not the dose, whatever follows from it.
        three = dict(now, min='3.0', max='3.0', ex='3/1', exmin='3/1', qty='21', whole='10')
        self.assertEqual(self.classify_one(sig, base, three), ({}, 1))

    def test_read_frequency_of_times_a_week_is_not_twice_daily(self):
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_MESSAGE)
        now = dict(NO_DOSE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Take', freq='twice weekly',
                   dur='4W', durSpec='true', qty='8', sites='1', findDur='4', whole='105')
        twice_daily = dict(now, freq='BID', qty='56', whole='15')
        # "2x/week" is also a days-per-week cycle, so B04 comes first to explain that row's frequency.
        for sig, claimant in (('Take 1 tab 2x/week for 4 weeks then stop!', 'B04'),
                              ('Take 1 tab 2x wkly for 4 weeks then stop!', 'B16')):
            with self.subTest(sig=sig):
                self.assertEqual(self.classify_one(sig, base, now), ({claimant: 1}, 0))
                # "2x" inside "2x/week" or "2x wkly" does not write BID.
                self.assertEqual(self.classify_one(sig, base, twice_daily), ({}, 1))

    def test_quantity_must_equal_the_scaled_base_quantity_exactly(self):
        sig = 'Take 1 tab. p.o. b.i.d. x 14 days'
        base = dict(PLAIN, route='')
        self.assertEqual(self.classify_one(sig, base, PLAIN), ({'B02': 1}, 0))
        # B02 keeps the quantity at base x (dose x sites) / (base dose x sites): 28, never 27.
        self.assertEqual(self.classify_one(sig, base, dict(PLAIN, qty='27')), ({}, 1))
        # And `whole` is the days 30 units last at that schedule: 15, never 16.
        self.assertEqual(self.classify_one(sig, base, dict(PLAIN, whole='16')), ({}, 1))

    def test_stale_check_names_the_rules_whose_count_or_digest_changed(self):
        sig = 'Take 1 tab. p.o. b.i.d. x 14 days'
        base, now = [line(sig, dict(PLAIN, route=''))], [line(sig, PLAIN)]
        status, errors = self.run_ledger(base, now, tamper=[line(sig, dict(PLAIN, route='po'))])
        self.assertEqual(status, 1)
        self.assertIn('stale: B02 digest\n', errors)
        status, errors = self.run_ledger(base, now, tamper=[line(sig, dict(PLAIN, qty='27'))])
        self.assertEqual(status, 1)
        self.assertIn('stale: B02 count 1->0, UNCLASSIFIED count 0->1\n', errors)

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


    def test_eye_code_on_a_product_that_is_not_an_eye_product_raises_no_step_question(self):
        sig = 'Inject 1 mL O.S. five times daily if needed. Increase to 2 tabs if needed'
        step = ledger.STEP_MESSAGE
        base = dict(NO_DOSE, ex='0/1', exmin='0/1', route='O.S.', viol='[%s]' % step, clar=step)
        now = dict(NO_DOSE, ex='0/1', exmin='0/1')
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base, 'CAPSULE')]),
                                ledger.read_dump_lines([line(sig, now, 'CAPSULE')]))
        claims, _, unclassified = ledger.classify(rows)
        self.assertEqual((len(claims['B32']), unclassified), (1, []))
        # On an eye product or a blank drug form the abbreviation is still an eye site: B32 does not apply.
        for form in ('OPHTHALMIC SOLUTION', ''):
            with self.subTest(form=form):
                rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base, form)]),
                                        ledger.read_dump_lines([line(sig, now, form)]))
                self.assertEqual(len(ledger.classify(rows)[2]), 1)

    def test_units_taper_with_an_eye_code_on_a_tablet_is_a_recorded_defect(self):
        sig = '10 unit OU every 8 hrs x 7d then 1 tab daily x 7 days'
        base = dict(NO_DOSE, min='10.0', max='10.0', ex='10/1', exmin='10/1', route='OU', freq='Q8H', dur='14D',
                    durSpec='true', qty='217', findDur='14')
        now = dict(NO_DOSE, ex='0/1', exmin='0/1', route='OU', dur='7D', durSpec='true',
                   viol='[%s]' % ledger.STEP_MESSAGE, findDur='7')
        self.assertEqual(self.classify_one(sig, base, now), ({'N12': 1}, 0))
        # N12 says the course is the first step's: a course that is not written is not explained.
        self.assertEqual(self.classify_one(sig, base, dict(now, dur='5D', findDur='5')), ({}, 1))

    def test_later_sentence_ceiling_beside_a_hold_is_the_hold(self):
        sig = 'Take 1 tablet PO every 6 hours for 7 days. Maximum 4 tablets per day. Hold if HR < 60'
        base = dict(PLAIN, freq='Q6H', qty='28', dur='7D', findDur='7')
        now = dict(base, route='', freq='', qty='0', sites='0', whole='<null>')
        # A hold anywhere withholds the schedule (B07); R2 is only the note read as a dose.
        self.assertEqual(self.classify_one(sig, base, now), ({'B07': 1}, 0))
        self.assertEqual(self.classify_one(sig.rsplit('.', 1)[0] + '.', base, now), ({'R2': 1}, 0))

    def test_supply_count_on_an_eye_product_is_a_recorded_defect(self):
        sig = 'Take as directed\\nQty:30-60 tablets Repeats:0'
        step = ledger.STEP_MESSAGE
        base = dict(NO_DOSE, meth='Take', ex='0/1', exmin='0/1', sites='1')
        now = dict(base, sites='0', viol='[%s]' % step, clar=step)
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base, 'OPHTHALMIC SOLUTION')]),
                                ledger.read_dump_lines([line(sig, now, 'OPHTHALMIC SOLUTION')]))
        claims, _, unclassified = ledger.classify(rows)
        self.assertEqual((len(claims['N13']), unclassified), (1, []))
        # N13 says no eye site is counted: a second site is not explained.
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base, 'OPHTHALMIC SOLUTION')]),
                                ledger.read_dump_lines([line(sig, dict(now, sites='2'), 'OPHTHALMIC SOLUTION')]))
        self.assertEqual(len(ledger.classify(rows)[2]), 1)

    def test_mixed_number_with_and_is_a_defect_only_with_its_unit_against_the_fraction(self):
        base = dict(PLAIN, min='1.5', max='1.5', ex='3/2', exmin='3/2', qty='42')
        now = dict(base, route='', freq='', qty='0', sites='0', whole='<null>')
        glued = 'Take 1 and 1/2mL PO BID x 14 days'
        self.assertEqual(self.classify_one(glued, base, now), ({'N02': 1}, 0))
        # With a space the mixed number was always one amount: the frequency goes for the hold (B07).
        spaced = 'Take 1 and 1/2 tab PO BID x 14 days, hold if HR < 60'
        self.assertEqual(self.classify_one(spaced, base, now), ({'B07': 1}, 0))

    def test_fraction_over_seven_is_never_the_dose(self):
        sig = 'Place 10 gtts in each eye 5/7 q2week'
        base = dict(PLAIN, min='0.71428573', max='0.71428573', ex='5/7', exmin='5/7', qty='0')
        now = dict(base, min='0.0', max='0.0', ex='0/1', exmin='0/1', findDur='<null>', whole='<null>')
        self.assertEqual(self.classify_one(sig, base, now), ({'B33': 1}, 0))
        # B33 says no dose is read from the fraction: another number read in its place is not explained.
        self.assertEqual(self.classify_one(sig, base, dict(now, min='2.0', max='2.0', ex='2/1', exmin='2/1')),
                         ({}, 1))

    def test_fraction_over_seven_does_not_explain_another_dose_dropped(self):
        sig = 'Take 2 tabs 5/7 QID'
        # The base parser read "2 tabs" as the dose, not the fraction, and saved no course.
        base = dict(PLAIN, min='2.0', max='2.0', ex='2/1', exmin='2/1', freq='QID', dur='0', durSpec='false',
                    qty='0', findDur='7', whole='7')
        now = dict(base, min='0.0', max='0.0', ex='0/1', exmin='0/1', dur='0D', findDur='<null>', whole='<null>')
        row = ledger.pair_rows(ledger.read_dump_lines([line(sig, base)]), ledger.read_dump_lines([line(sig, now)]))[0]
        b33 = next(found for found in ledger.RULES if found['id'] == 'B33')
        # B33 explains the 0D course (the fraction before the frequency is not a course), never the lost dose.
        self.assertEqual(sorted(ledger.explained_fields(b33, row)), ['dur'])
        # "x 5/7" is a course both parsers read: a 0D course there is not explained either.
        course = ledger.pair_rows(ledger.read_dump_lines([line('Take 2 tabs QID x 5/7', base)]),
                                  ledger.read_dump_lines([line('Take 2 tabs QID x 5/7', now)]))[0]
        self.assertEqual(ledger.explained_fields(b33, course), set())

    def test_no_suggestion_while_saving_is_blocked(self):
        sig = 'Qty:30 tabs,30,NONE'
        question = 'Write one supported administration frequency for each dosing step.'
        base = dict(NO_DOSE, ex='0/1', exmin='0/1', viol='[' + question + ']', sites='1', clar=question)
        self.assertEqual(self.classify_one(sig, base, dict(base, sites='0')), ({'B34': 1}, 0))
        # Without a save blocker a withheld multiplier is not this rule's.
        unblocked = dict(base, viol='[]', clar='<null>')
        self.assertEqual(self.classify_one(sig, unblocked, dict(unblocked, sites='0')), ({}, 1))

if __name__ == '__main__':
    unittest.main()
