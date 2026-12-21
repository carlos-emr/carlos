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


def line(sig, answers, form='TABLET', dosage=''):
    """One dump line: the directions, seven input fields, then the answers."""
    inputs = '\t'.join([sig, form, dosage, '', '', '', '', ''])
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
        # Task 11 reads the `OU` as a word: the course is both steps' and nothing is asked (B35 the route,
        # B03 the dose); what is left is the frequency, saved as none without B21's taper question (N12).
        sig = '10 unit OU every 8 hrs x 7d then 1 tab daily x 7 days. Refill x 2'
        base = dict(NO_DOSE, min='10.0', max='10.0', ex='10/1', exmin='10/1', route='OU', freq='Q8H', dur='14D',
                    durSpec='true', qty='217', findDur='14')
        now = dict(base, min='0.0', max='0.0', ex='0/1', exmin='0/1', route='', freq='', qty='0')
        claims, _, unclassified = self.classify_full(sig, base, now, 'TABLET', '500.0mg')
        self.assertEqual((claims, unclassified), ({'N12': 1}, 0))
        # Until Task 11 the step question came with it; N12 no longer explains that.
        self.assertEqual(self.classify_full(sig, base, dict(now, viol='[%s]' % ledger.STEP_MESSAGE),
                                            'TABLET', '500.0mg')[2], 1)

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
        # Without a save blocker a withheld multiplier is not this rule's: with a number written it is
        # B37's (a number no parser read), and with none written it is explained by no rule.
        unblocked = dict(base, viol='[]', clar='<null>')
        self.assertEqual(self.classify_one(sig, unblocked, dict(unblocked, sites='0')), ({'B37': 1}, 0))
        self.assertEqual(self.classify_one('Qty: tabs', unblocked, dict(unblocked, sites='0')), ({}, 1))

    def test_no_suggestion_while_a_number_is_unread(self):
        sig = 'Take 1 tab 2 BID x 7 days'
        withheld = dict(PLAIN, qty='0', sites='0', findDur='<null>', whole='<null>')
        self.assertEqual(self.classify_one(sig, PLAIN, withheld), ({'B37': 1}, 0))
        # The quantity is withheld only while the dose and the frequency it is computed from are read.
        self.assertEqual(self.classify_one(sig, PLAIN, dict(withheld, freq='')), ({}, 1))
        self.assertEqual(self.classify_one(sig, PLAIN, dict(withheld, qty='14', findDur='14', whole='15',
                                                            sites='1')), ({}, 1))
        # A duration and a whole-unit count go only with the multiplier.
        self.assertEqual(self.classify_one(sig, PLAIN, dict(PLAIN, qty='0', findDur='<null>')), ({}, 1))
        # B37 changes no other answer.
        self.assertEqual(self.classify_one(sig, PLAIN, dict(withheld, route='')), ({}, 1))

    def classify_full(self, sig, base, now, form='TABLET', dosage=''):
        """(claims, shared, unclassified count) of one row, each map holding only the rules it names."""
        rows = ledger.pair_rows(ledger.read_dump_lines([line(sig, base, form, dosage)]),
                                ledger.read_dump_lines([line(sig, now, form, dosage)]))
        claims, shared, unclassified = ledger.classify(rows)
        return ({name: len(found) for name, found in claims.items() if found},
                {name: len(found) for name, found in shared.items() if found}, len(unclassified))

    # Task 11 rows: synthetic directions from the pinned set, with the answers the two parsers give.
    STEP_BASE = dict(NO_DOSE, ex='1/2', exmin='1/2', min='0.5', max='0.5', meth='Rub well in', route='OS', dur='3M',
                     durSpec='true', viol='[%s]' % ledger.STEP_MESSAGE, clar=ledger.STEP_MESSAGE, findDur='3')

    def test_fixed_regressions_keep_their_own_rows_but_not_an_eye_code_read_as_a_word(self):
        # R2: a route lost after a later-sentence note is still R2's; an `OU` on a cream is B35's.
        sig = 'Take 1 tablet PO every 6 hours for 7 days. Maximum 4 tablets per day.'
        base = dict(PLAIN, freq='Q6H', qty='28', dur='7D', findDur='7')
        now = dict(base, route='', freq='', qty='0', sites='0', whole='<null>')
        self.assertEqual(self.classify_one(sig, base, now), ({'R2': 1}, 0))
        sig = 'Use half tab OU daily. Maximum 4 tablets per day.'
        base = dict(NO_DOSE, ex='0/1', exmin='0/1', route='OU', freq='OD', dur='0D')
        self.assertEqual(self.classify_full(sig, base, dict(base, route=''), 'CREAM')[0], {'B35': 1})
        # R3: of two real routes, the one written first; `supp` saved in place of an `OS` word is B35's.
        sig = 'Inject 1 mL SC or IM daily x 14 days'
        self.assertEqual(self.classify_one(sig, dict(PLAIN, route='IM'), dict(PLAIN, route='SC')), ({'R3': 1}, 0))
        sig = 'Rub well in 1 - 2 supp Q1Week OS'
        self.assertEqual(self.classify_one(sig, dict(PLAIN, route='OS'), dict(PLAIN, route='supp')), ({'B35': 1}, 0))
        # R1: a bare `os` counted as a second eye; N01: a dotted `O.U.` kept as the route and counted twice.
        self.assertEqual(self.classify_one('Take 1 tab BID x 14 days os', dict(PLAIN, route=''),
                                           dict(PLAIN, route='', sites='2')), ({'R1': 1}, 0))
        self.assertEqual(self.classify_one('Take 1 tab O.U. BID x 14 days', dict(PLAIN, route='O.U.'),
                                           dict(PLAIN, route='O.U.', sites='2')), ({'N01': 1}, 0))
        # Neither takes a row whose `OS` or `O.U.` is now a word and no longer the route.
        sig = 'Rub well in 1/2 capsule OS 3 times a week x 3 mo; then reassess'
        now = dict(self.STEP_BASE, route='', freq='3 times weekly', qty='20', viol='[]', sites='1', clar='<null>',
                   whole='140')
        claims, shared, unclassified = self.classify_full(sig, self.STEP_BASE, now, 'SUSPENSION', '250.0mg/5.0ml')
        self.assertNotIn('R1', claims)
        self.assertEqual(unclassified, 0)
        sig = 'Apply 1 ou 2 O.U. 3 times a week prn for 7 days'
        base = dict(self.STEP_BASE, min='1.0', max='1.0', ex='1/1', exmin='1/1', meth='Apply', route='O.U.', dur='7D',
                    prn='true', findDur='7')
        now = dict(base, max='2.0', ex='2/1', route='', freq='3 times weekly', qty='6', viol='[]', sites='1',
                   clar='<null>', whole='35')
        claims, shared, unclassified = self.classify_full(sig, base, now)
        self.assertNotIn('N01', claims)
        self.assertEqual(unclassified, 0)

    def test_eye_code_read_as_a_word_changes_only_the_route(self):
        sig = 'Use half tab OU daily'
        base = dict(NO_DOSE, ex='0/1', exmin='0/1', route='OU', freq='OD', dur='0D')
        self.assertEqual(self.classify_full(sig, base, dict(base, route=''), 'CREAM'), ({'B35': 1}, {}, 0))
        # A route code that is not written is not explained, nor is the abbreviation on an eye product.
        self.assertEqual(self.classify_full(sig, base, dict(base, route='IM'), 'CREAM')[2], 1)
        self.assertEqual(self.classify_full(sig, base, dict(base, route=''), 'OPHTHALMIC SOLUTION')[2], 1)
        # A lower-case `ou` on a blank form is a word too; a capital `OU` there is still the eye.
        self.assertEqual(self.classify_full(sig.lower(), dict(base, route='ou'), dict(base, route=''), '')[0],
                         {'B35': 1})
        self.assertEqual(self.classify_full(sig, base, dict(base, route=''), '')[2], 1)
        # B35 explains no answer but the route.
        self.assertEqual(self.classify_full(sig, base, dict(base, route='', freq=''), 'CREAM')[2], 1)

    def test_eye_code_read_as_a_word_reads_the_schedule_the_step_question_withheld(self):
        sig = 'Give 1 1/2 tab. OS every other day for 10 days then stop'
        base = dict(NO_DOSE, viol='[%s]' % ledger.STEP_MESSAGE, clar=ledger.STEP_MESSAGE)
        now = dict(NO_DOSE, ex='0/1', exmin='0/1', dur='10D', durSpec='true', findDur='10')
        claims, shared, unclassified = self.classify_full(sig, base, now, 'TABLET', '500.0mg')
        self.assertEqual((claims, shared, unclassified), ({'B01': 1}, {'B36': 1}, 0))
        # Not on an eye product, and not a course the directions do not write.
        self.assertEqual(self.classify_full(sig, base, now, 'OPHTHALMIC SOLUTION', '500.0mg')[2], 1)
        self.assertEqual(self.classify_full(sig, base, dict(now, dur='5D', findDur='5'), 'TABLET', '500.0mg')[2], 1)
        # A frequency is read only where the base parser withheld it beside the step question.
        sig = 'Rub well in 1/2 capsule OS 3 times a week x 3 mo; then reassess'
        now = dict(self.STEP_BASE, route='', freq='3 times weekly', qty='20', viol='[]', sites='1', clar='<null>',
                   whole='140')
        claims, shared, unclassified = self.classify_full(sig, self.STEP_BASE, now, 'SUSPENSION', '250.0mg/5.0ml')
        self.assertEqual(unclassified, 0)
        self.assertIn('B36', shared)
        no_question = dict(self.STEP_BASE, viol='[]', clar='<null>')
        claims, shared, _ = self.classify_full(sig, no_question, dict(now, viol='[]', clar='<null>'), 'SUSPENSION',
                                               '250.0mg/5.0ml')
        self.assertNotIn('B36', claims)
        self.assertNotIn('B36', shared)

    def test_eye_code_read_as_a_word_takes_no_per_eye_dose_in_units(self):
        # On a tablet the ordinary reading of an amount in IU is 1 (1 to 2 for a range): N14's defect, as N10
        # records for a mass amount, not B36's intended change.
        sig = 'take one and a half international units OS 4 times a day x 90 d'
        base = dict(PLAIN, min='1.5', max='1.5', ex='3/2', exmin='3/2', meth='take', route='OS', freq='QID',
                    dur='90D', qty='540', findDur='90', whole='5')
        now = dict(base, min='1.0', max='1.0', ex='1/1', exmin='1/1', route='', qty='360', whole='7')
        self.assertEqual(self.classify_full(sig, base, now), ({'N14': 1}, {'B35': 1}, 0))
        self.assertEqual(self.classify_full(sig, base, dict(now, min='2.0', max='2.0', ex='2/1', exmin='2/1'))[2], 1)
        # On a liquid product it is no dose, and nothing is counted.
        sig = 'Take .5 IU O.S. od prn x 7 day'
        base = dict(PLAIN, min='0.5', max='0.5', ex='0.5/1', exmin='0.5/1', meth='Take', route='O.S.', freq='OD',
                    dur='7D', prn='true', qty='4', findDur='7', whole='60')
        now = dict(base, min='0.0', max='0.0', ex='0/1', exmin='0/1', route='', qty='0', whole='<null>')
        self.assertEqual(self.classify_full(sig, base, now, 'SOLUTION', '100.0unit/ml'), ({'N14': 1}, {'B35': 1}, 0))
        one = dict(now, min='1.0', max='1.0', ex='1/1', exmin='1/1')
        self.assertEqual(self.classify_full(sig, base, one, 'SOLUTION', '100.0unit/ml')[2], 1)
        # B36 no longer explains a dose: with N14 out of reach (no amount in units) the change is unexplained.
        sig = 'take one and a half tabs OS 4 times a day x 90 d'
        self.assertEqual(self.classify_full(sig, base, dict(base, min='1.0', max='1.0', ex='1/1', exmin='1/1',
                                                                 route=''))[2], 1)
        # Nor does N14 take an eye product's row, where the abbreviation is still an eye site.
        sig = 'take one and a half international units OS 4 times a day x 90 d'
        self.assertNotIn('N14', self.classify_full(sig, base, now, 'OPHTHALMIC SOLUTION')[0])

    def test_eye_code_is_a_word_only_without_eye_wording(self):
        # Eye wording makes the abbreviation an eye site on any product: not B35's, so unexplained here.
        base = dict(PLAIN, route='OU', freq='BID', meth='Instill')
        self.assertEqual(self.classify_full('Instill 1 drop OU BID x 14 days', base, dict(base, route=''),
                                            'CREAM')[2], 1)
        self.assertEqual(self.classify_full('Use 1 tab OU BID x 14 days', base, dict(base, route=''),
                                            'CREAM')[0], {'B35': 1})
        # On a blank form a lower-case `ou` is a word only where no capital or dotted code is written.
        lower = dict(base, route='ou')
        self.assertEqual(self.classify_full('use 1 tab ou BID x 14 days', lower, dict(lower, route=''), '')[0],
                         {'B35': 1})
        self.assertEqual(self.classify_full('use 1 tab ou BID x 14 days OS', lower, dict(lower, route=''), '')[2], 1)
        self.assertEqual(self.classify_full('use 1 tab ou BID x 14 days o.s.', lower, dict(lower, route=''),
                                            '')[2], 1)

    def test_eye_code_read_as_a_word_saves_the_route_the_priority_order_gives(self):
        # IM ranks before SC, whichever is written first; an end code ranks before both.
        sig = 'Take 1 tab OU SC or IM daily x 14 days'
        base = dict(PLAIN, route='OU', freq='OD')
        self.assertEqual(self.classify_full(sig, base, dict(base, route='IM'), 'CREAM')[0], {'B35': 1})
        self.assertEqual(self.classify_full(sig, base, dict(base, route='SC'), 'CREAM')[2], 1)
        self.assertEqual(self.classify_full(sig, base, dict(base, route=''), 'CREAM')[2], 1)
        sig = 'Take 1 tab OU IM daily x 14 days SC'
        self.assertEqual(self.classify_full(sig, base, dict(base, route='SC'), 'CREAM')[0], {'B35': 1})
        self.assertEqual(self.classify_full(sig, base, dict(base, route='IM'), 'CREAM')[2], 1)
        # A written "p.o." gives PO (B02 claims it, B35 explains it too); with no code the route is none.
        sig = 'Take 1 ou 2 g p.o. Q4H'
        lower = dict(base, route='ou')
        claims, shared, unclassified = self.classify_full(sig, lower, dict(lower, route='PO'), 'SUSPENSION')
        self.assertEqual((claims, 'B35' in shared, unclassified), ({'B02': 1}, True, 0))
        self.assertEqual(self.classify_full('Take 1 tab OU daily', base, dict(base, route='PO'), 'CREAM')[2], 1)

    def test_step_question_is_dropped_exactly(self):
        sig = 'Chew 1,000 IU OU three times a day on Monday, Wednesday and Friday'
        base = dict(NO_DOSE, route='OU', viol='[%s]' % ledger.STEP_MESSAGE, clar=ledger.STEP_MESSAGE)
        now = dict(base, route='', viol='[]', clar='<null>')
        claims, shared, unclassified = self.classify_full(sig, base, now, 'CAPSULE', '250.0mg')
        self.assertEqual(unclassified, 0)
        self.assertIn('B36', shared)
        # The step question replaced by the OD question, or by any other message, is not B36's.
        od = dict(now, viol='[%s Write the intended site and frequency before calculating the quantity.]'
                  % ledger.OD_MESSAGE)
        self.assertEqual(self.classify_full(sig, base, od, 'CAPSULE', '250.0mg')[2], 1)
        other = dict(now, viol='[Check the written dispensing quantity against the dose and course duration.]')
        self.assertEqual(self.classify_full(sig, base, other, 'CAPSULE', '250.0mg')[2], 1)
        # The taper question takes its place only where a taper is written.
        taper = dict(now, viol='[%s]' % ledger.TAPER_QUESTION)
        self.assertEqual(self.classify_full(sig, base, taper, 'CAPSULE', '250.0mg')[2], 1)
        sig = 'Chew 1,000 IU OU three times a day, then 2 tabs daily'
        self.assertEqual(self.classify_full(sig, base, taper, 'CAPSULE', '250.0mg')[2], 0)
        # A remaining base message stays, and may be the clarification.
        kept = '[%s, %s]' % (ledger.STEP_MESSAGE, ledger.ALLOCATION_MESSAGE)
        base = dict(base, viol=kept)
        now = dict(now, viol='[%s]' % ledger.ALLOCATION_MESSAGE, clar=ledger.ALLOCATION_MESSAGE)
        self.assertEqual(self.classify_full(sig, base, now, 'CAPSULE', '250.0mg')[2], 0)
        self.assertEqual(self.classify_full(sig, base, dict(now, viol='[]'), 'CAPSULE', '250.0mg')[2], 1)

    UNIT_TAPER = 'take 0.25 international units O.S. QHS until finished followed by 1 tab daily for 7 days'

    def test_unit_taper_is_not_read_as_a_taper(self):
        base = dict(NO_DOSE, viol='[%s]' % ledger.TAPER_QUESTION)
        now = dict(NO_DOSE, ex='0/1', exmin='0/1', meth='take', dur='7D', durSpec='true', findDur='7')
        claims, shared, unclassified = self.classify_full(self.UNIT_TAPER, base, now, 'SOLUTION', '100.0unit/ml')
        self.assertEqual((claims, unclassified), ({'N12': 1}, 0))
        # The course is the total of the written lengths; an "until finished" step adds none.
        longer = dict(now, dur='14D', findDur='14')
        self.assertNotIn('N12', self.classify_full(self.UNIT_TAPER, base, longer, 'SOLUTION', '100.0unit/ml')[0])
        # Another question asked is not this defect.
        asked = dict(now, viol='[Check the written dispensing quantity against the dose and course duration.]')
        self.assertNotIn('N12', self.classify_full(self.UNIT_TAPER, base, asked, 'SOLUTION', '100.0unit/ml')[0])
        # Nor is a taper with a dose read.
        dosed = dict(now, min='1.0', max='1.0', ex='1/1', exmin='1/1')
        self.assertNotIn('N12', self.classify_full(self.UNIT_TAPER, base, dosed, 'SOLUTION', '100.0unit/ml')[0])
        # The first N12 row: a units step with a frequency the base parser saved, both steps' course.
        sig = '10 unit OU every 8 hrs x 7d then 1 tab daily x 7 days. Refill x 2'
        base = dict(NO_DOSE, min='10.0', max='10.0', ex='10/1', exmin='10/1', route='OU', freq='Q8H', dur='14D',
                    durSpec='true', qty='217', findDur='14')
        now = dict(base, min='0.0', max='0.0', ex='0/1', exmin='0/1', route='', freq='', qty='0')
        claims, shared, unclassified = self.classify_full(sig, base, now, 'TABLET', '500.0mg')
        self.assertEqual((claims, unclassified), ({'N12': 1}, 0))
        self.assertEqual(self.classify_full(sig.replace(' then', ','), base, now, 'TABLET', '500.0mg')[0].get('N12'),
                         None)


if __name__ == '__main__':
    unittest.main()
