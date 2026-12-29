# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Run from the repository with python3 scripts/test_ohip_outgoing.py."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

from ohip_outgoing import ADMISSION, MASTER, REFERRAL, inspect_claims, inventory, valid_card


def record(text):
    return text.encode('ascii').ljust(79)


HEADER = record('HEBV03P202604300001      000012345600')
CLAIM = record('HEH9876543217AB1980010112345678HCPP')
ITEM = record('HETA001A  0020020220260402401')
END = record('HEE0001000000001')


def batch(*lines):
    return b'\r\n'.join([HEADER, *lines, END]) + b'\r\n'


class OutgoingTest(unittest.TestCase):
    def test_manual_checks_are_opt_in_and_aggregate_only(self):
        raw = batch(CLAIM, ITEM)
        self.assertFalse(inspect_claims(raw)[0])
        self.assertEqual(inspect_claims(raw, spec=True)[0],
                         {'operator_not_zero_filled', 'missing_eof_marker'})
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / 'HD123456.001').write_bytes(raw)
            result = inventory(Path(folder), spec=True)
            self.assertEqual(result['files'], {'review': 1})
            self.assertFalse(result['structurally_accepted'])
            self.assertNotIn('123456', json.dumps(result))

    def test_manual_boundaries_and_independent_batch_dates(self):
        header = HEADER[:19] + b'000000' + HEADER[25:]
        raw = batch(CLAIM, ITEM).replace(HEADER, header)
        for end in (b'\x04', b'\x1a'):
            for sep in (b'\r', b'\r\n'):
                data = raw.replace(b'\r\n', sep) + end
                self.assertFalse(inspect_claims(data, spec=True)[0])
        self.assertFalse(inspect_claims(raw.replace(b'00200202', b'50000002') + b'\x04', spec=True)[0])
        self.assertFalse(inspect_claims(raw.replace(b'20260402', b'20260430') + b'\x04', spec=True)[0])
        for pair in (b'HCPS', b'WCBP'):
            self.assertFalse(inspect_claims(raw.replace(b'HCPP', pair) + b'\x04', spec=True)[0])
        for issue, bad in [
            ('missing_record_cr', raw.replace(b'\r\n', b'\n')),
            ('missing_record_cr', raw[:-2]),
            ('service_after_batch_date', raw + raw.replace(b'20260430', b'20260401')),
            ('service_code_format', raw.replace(b'A001A', b'I001A')),
            ('service_code_format', raw.replace(b'A001A', b'A001D')),
            ('unexpected_payee', raw.replace(b'HCPP', b'HCPX')),
            ('unexpected_payee', raw.replace(b'HCPP', b'WCBS')),
            ('fee_above_v62_limit', raw.replace(b'00200202', b'50000101')),
            ('uneven_unit_fee', raw.replace(b'00200202', b'00200302')),
            ('item_padding', raw.replace(b'A001A  ', b'A001A X')),
        ]:
            with self.subTest(issue=issue):
                self.assertEqual(inspect_claims(bad + b'\x1a', spec=True)[0], {issue})

    def test_manual_applies_to_second_service_as_well(self):
        second = ITEM[3:41].replace(b'20260402', b'20260501')
        raw = batch(CLAIM, ITEM[:41] + second).replace(b'      0000123456', b'0000000000123456')
        self.assertEqual(inspect_claims(raw + b'\x1a', spec=True)[0], {'service_after_batch_date'})

    def test_solo_amount_is_line_total_and_duplicates_are_local_only(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            raw = batch(CLAIM, ITEM)
            (root/'HD123456.001').write_bytes(raw)
            (root/'renamed').write_bytes(raw)
            (root/'other.html').write_bytes(raw)
            (root/'empty').write_bytes(b'')
            result = inventory(root)
            self.assertEqual(result['files'], dict(structure_ok=1, exact_copies_skipped=1, ignored=2))
            self.assertEqual(result['structurally_accepted']['service_lines'], 1)
            self.assertEqual(inventory(root, True)['local_only_submitted_cents'], 2002)
            for forbidden in ('123456', '19800101', '2002', '20260402', 'A001A', '401', folder, 'renamed'):
                self.assertNotIn(forbidden, json.dumps(result))
            self.assertEqual((root/'HD123456.001').read_bytes(), raw)

    def test_second_service_does_not_increment_trailer_count(self):
        item = ITEM[:41] + ITEM[3:41]
        errors, info, cents = inspect_claims(batch(CLAIM, item) * 2 + b'\x1a')
        self.assertFalse(errors)
        self.assertEqual((info['item_records'], info['service_lines'], cents), (2, 4, 8008))

    def test_reciprocal_header_must_immediately_follow_rmb(self):
        rmb = record('HEH            1980010112345678RMBP')
        extra = record('HER000000000000TEST     A    FAB')
        raw = batch(rmb, extra, ITEM).replace(b'HEE00010000', b'HEE00010001')
        self.assertFalse(inspect_claims(raw)[0])
        self.assertIn('missing_reciprocal_header', inspect_claims(batch(rmb, ITEM))[0])
        self.assertIn('unexpected_reciprocal_header', inspect_claims(batch(CLAIM, extra, ITEM))[0])

    def test_reject_malformed_cases_even_when_other_batches_pass(self):
        raw = batch(CLAIM, ITEM)
        for issue, bad in [
            ('record_width', batch(CLAIM, ITEM[:-1])),
            ('non_ascii_or_control', batch(CLAIM, ITEM[:-1] + b'\xff')),
            ('trailer_counts', raw.replace(b'HEE0001', b'HEE0002')),
            ('missing_trailer', raw[:-81]),
            ('unexpected_program', raw.replace(b'HCPP', b'PATP')),
            ('fee_or_units', raw.replace(b'00200202', b'00200200')),
            ('service_code_or_date', raw.replace(b'20260402', b'20260230')),
            ('unknown_record', batch(CLAIM, record('HEZ'), ITEM)),
            ('item_without_header', batch(ITEM)),
            ('claim_without_service', batch(CLAIM)),
        ]:
            with self.subTest(issue=issue):
                self.assertIn(issue, inspect_claims(raw + bad)[0])

    def test_separator_and_eof_are_reported_separately(self):
        for sep in (b'\r', b'\n', b'\r\n'):
            raw = batch(CLAIM, ITEM).replace(b'\r\n', sep)
            errors, info, _ = inspect_claims(raw)
            self.assertFalse(errors)
            self.assertEqual(info['files_without_eof_marker'], 1)
            self.assertEqual(info['files_with_lf_only_separators'], int(sep == b'\n'))
            self.assertFalse(inspect_claims(raw + b'\x04')[1]['files_without_eof_marker'])


def put(row, col, text):
    """Overwrite a field using the 1-based Ministry layout."""
    return row[:col-1] + text.encode('ascii') + row[col-1+len(text):]


SOLO = put(HEADER, 20, '000000')
RMB = record('HEH            1980010112345678RMBP')
EXTRA = record('HER000123456   TEST     ALPHA2AB')
R_END = record('HEE0001000100001')


def framed(*rows):
    return b'\r'.join(rows) + b'\r\x1a'


def strict(claim=CLAIM, item=ITEM):
    return inspect_claims(framed(SOLO, claim, item, END), spec=True)[0]


class PhysicianProfileTest(unittest.TestCase):
    def test_file_totals_span_batches_with_different_counts(self):
        first = framed(SOLO, RMB, EXTRA, ITEM, R_END)
        second = framed(put(SOLO, 16, '0002'), CLAIM, ITEM, CLAIM, ITEM, record('HEE0002000000002'))
        errors, counts, cents = inspect_claims(first[:-1] + second, spec=True)
        self.assertFalse(errors)
        self.assertEqual((counts['batches'], counts['claims'], counts['reciprocal_headers'],
                          counts['item_records'], counts['service_lines'], cents), (2, 3, 1, 3, 3, 6006))

    def test_master_number_accepts_ministry_alphanumeric_format(self):
        self.assertFalse(strict(put(CLAIM, 42, 'AB12')))
        self.assertIn('master_number', strict(put(CLAIM, 42, 'AB-2')))

    def test_rejected_file_amount_stays_out_of_report(self):
        data = framed(SOLO, CLAIM, ITEM, put(END, 4, '9'))
        errors, _, cents = inspect_claims(data, spec=True)
        self.assertEqual(errors, {'trailer_counts'})
        self.assertEqual(cents, 2002)
        with tempfile.TemporaryDirectory() as temp:
            path = Path(temp) / 'sample'
            path.write_bytes(data)
            result = inventory(path, local_totals=True, spec=True)
            self.assertEqual(result['local_only_submitted_cents'], 0)

    def test_reference_card_and_transcription_errors(self):
        self.assertTrue(valid_card(b'9876543217'))
        for index in range(10):
            bad = bytearray(b'9876543217')
            bad[index] = 48 + (bad[index]-47) % 10
            self.assertFalse(valid_card(bad))
        for value in (' A', 'A ', 'AA'):
            self.assertEqual(strict(put(CLAIM, 14, value)), set())

    def test_patient_fields_and_reserved_space(self):
        for col, value, error in [
            (4, '9876543218', 'health_number_format_or_mod10'),
            (4, '          ', 'health_number_format_or_mod10'),
            (14, 'A1', 'version_code'), (14, '  ', 'version_code'),
            (16, '20010229', 'birth_date'), (16, '20260403', 'service_before_birth'),
            (24, 'A!-', 'account_format'), (36, '01234X', 'referring_provider'),
            (42, '0 21', 'master_number'), (46, '20260431', 'admission_date'),
            (46, '20260403', 'service_before_admission'), (54, 'XX00', 'referring_lab'),
            (58, 'N', 'manual_review'), (59, ' HIP', 'service_location'),
            (59, 'ZZZ ', 'service_location'), (63, 'Z', 'header_ooc_authorization_required'),
            (79, 'X', 'header_padding'),
        ]:
            with self.subTest(col=col, value=value):
                self.assertIn(error, strict(put(CLAIM, col, value)))

    def test_bonus_identity_and_payee(self):
        bonus = put(CLAIM, 4, ' ' * 20)
        item = put(ITEM, 4, 'Q040A')
        errors, counts, _ = inspect_claims(framed(SOLO, bonus, item, END), spec=True)
        self.assertFalse(errors)
        self.assertEqual(counts['possible_non_patient_claims'], 1)
        self.assertIn('non_patient_payee', strict(put(bonus, 35, 'S'), item))
        self.assertIn('birth_date', strict(put(bonus, 32, 'WCB'), item))

    def test_reciprocal_fields_and_order(self):
        def run(extra, claim=RMB):
            return inspect_claims(framed(SOLO, claim, extra, ITEM, R_END), spec=True)[0]
        self.assertFalse(run(EXTRA))
        self.assertIn('reciprocal_identity_in_first_header', run(EXTRA, put(RMB, 4, '123')))
        for col, value, error in [
            (4, ' ', 'registration'), (16, 'A-A', 'last_name'), (25, 'A A', 'first_name'),
            (30, 'F', 'sex'), (31, '1A', 'province'), (33, 'X', 'padding'),
        ]:
            self.assertEqual(run(put(EXTRA, col, value)), {'reciprocal_' + error})
        duplicate = framed(SOLO, RMB, EXTRA, EXTRA, ITEM, record('HEE0001000200001'))
        self.assertIn('unexpected_reciprocal_header', inspect_claims(duplicate, spec=True)[0])

    def test_solo_batch_and_trailer(self):
        for col, value, error in [
            (4, 'V02', 'batch_header'), (7, '9', 'office_format'),
            (8, '20250229', 'batch_header'), (16, 'X', 'batch_header'),
            (26, 'A123', 'outside_solo_profile'), (30, '000000', 'provider_fields'),
            (36, 'A', 'provider_fields'), (38, 'X', 'batch_padding'),
        ]:
            raw = framed(put(SOLO, col, value), CLAIM, ITEM, END)
            self.assertIn(error, inspect_claims(raw, spec=True)[0])
        for col in (4, 8, 12):
            raw = framed(SOLO, CLAIM, ITEM, put(END, col, '1'))
            self.assertEqual(inspect_claims(raw, spec=True)[0], {'trailer_counts'})
        two = framed(SOLO, CLAIM, ITEM, END, put(SOLO, 30, '999998'), CLAIM, ITEM, END)
        self.assertEqual(inspect_claims(two, spec=True)[0], {'different_solo_provider'})

    def test_location_dependencies_and_numeric_location(self):
        for location in ('HIP ', 'RTF '):
            h = put(CLAIM, 59, location)
            self.assertEqual(strict(h), {'location_requires_master', 'location_requires_admission'})
            self.assertFalse(strict(put(h, 42, '111120260402')))
        for location in ('OTN ', 'OFF ', '1234', 'PDF ', 'IHF '):
            self.assertFalse(strict(put(CLAIM, 59, location)))
        self.assertEqual(strict(put(CLAIM, 59, 'HED ')), {'location_requires_master'})

    def test_code_relationships_and_optional_second_item(self):
        self.assertEqual((len(REFERRAL), len(MASTER), len(ADMISSION)), (356, 748, 314))
        self.assertEqual(strict(item=put(ITEM, 4, 'A005A')), {'service_requires_referral'})
        second = put(ITEM, 4, 'C002A')
        both = ITEM[:41] + second[3:41]
        self.assertEqual(strict(item=both), {'service_requires_master', 'service_requires_admission'})
        self.assertFalse(strict(put(CLAIM, 42, '111120260402'), both))
        self.assertIn('wcb_excluded_service', strict(put(CLAIM, 32, 'WCB'), put(ITEM, 4, 'V302A')))
        self.assertIn('referred_laboratory_code', strict(put(CLAIM, 54, '1234'), put(ITEM, 4, 'L700A')))

    def test_diagnosis_rules_and_exceptions(self):
        no_dx = put(ITEM, 27, '    ')
        referring = put(CLAIM, 36, '123456111120260401')
        for code in ('A001A', 'E102A', 'G805A', 'V302A', 'K013A', 'T100A', 'C002A'):
            self.assertIn('diagnosis_required', strict(referring, put(no_dx, 4, code)))
        for code in ('A330A', 'C110A', 'K999A', 'P008A', 'G806A', 'E360A', 'W990A'):
            self.assertFalse(strict(referring, put(no_dx, 4, code)))
        self.assertIn('diagnostic_format', strict(item=put(ITEM, 27, ' 401')))

    def test_unit_exceptions_and_amount_extremes(self):
        for code in ('G176B', 'X001C', 'J399B', 'J400C', 'J489C', 'J490B', 'Y889C', 'Z449B'):
            self.assertFalse(strict(item=put(put(ITEM, 4, code), 17, '01')))
        for code in ('G175B', 'J400B', 'J489B', 'Y890C', 'Z450B'):
            self.assertEqual(strict(item=put(put(ITEM, 4, code), 17, '01')),
                             {'suffix_requires_multiple_units'})
        self.assertFalse(strict(item=put(ITEM, 11, '00000099')))
        self.assertFalse(strict(item=put(ITEM, 11, '50000001')))
        self.assertIn('fee_or_units', strict(item=put(ITEM, 11, '-00001')))

    def test_every_service_column_mutation_is_checked_on_both_sides(self):
        for col, value, issue in [
            (4, 'U001A', 'service_code_format'), (9, 'X', 'item_padding'),
            (11, '500002', 'fee_above_v62_limit'), (17, '00', 'fee_or_units'),
            (19, '20250229', 'service_code_or_date'), (27, ' 123', 'diagnostic_format'),
            (31, 'X', 'item_ooc_authorization_required'), (41, 'X', 'item_padding'),
        ]:
            bad = put(ITEM, col, value)
            for both in (bad[:41] + ITEM[3:41], ITEM[:41] + bad[3:41]):
                self.assertIn(issue, strict(item=both))

    def test_ten_thousand_item_records_and_maximum_headers(self):
        rows = [SOLO] + [CLAIM, ITEM] * 9999 + [ITEM, record('HEE9999000010000')]
        errors, counts, cents = inspect_claims(framed(*rows), spec=True)
        self.assertFalse(errors)
        self.assertEqual((counts['claims'], counts['item_records'], cents), (9999, 10000, 20020000))
        rows.insert(-1, CLAIM)
        rows.insert(-1, ITEM)
        self.assertIn('trailer_counts', inspect_claims(framed(*rows), spec=True)[0])

    def test_control_bytes_and_illegal_sequences(self):
        valid = framed(SOLO, CLAIM, ITEM, END)
        for bad in (b'', b'\x1a', valid + b'\x04', valid + valid, valid.replace(b'\r', b'\r\r'),
                    framed(SOLO, END), framed(SOLO, ITEM, CLAIM, END),
                    framed(SOLO, CLAIM, SOLO, CLAIM, ITEM, END),
                    framed(SOLO, CLAIM, ITEM, END, ITEM), valid.replace(b'A001A', b'A00aA')):
            self.assertTrue(inspect_claims(bad, spec=True)[0])

    def test_cli_private_output_and_exit_status(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            path = root/'HD123456.001'
            def run(file, *flags):
                return subprocess.run([sys.executable, '-I', str(Path(__file__).with_name('ohip_outgoing.py')),
                                       str(file), *flags], capture_output=True, text=True, check=False)
            path.write_bytes(framed(SOLO, CLAIM, ITEM, END))
            self.assertEqual(run(path, '--check-name').returncode, 0)
            path.write_bytes(framed(SOLO, CLAIM, put(ITEM, 17, '00'), END))
            result = run(path, '--local-details')
            self.assertEqual(result.returncode, 1)
            self.assertEqual(json.loads(result.stdout)['local_only_details'],
                             [dict(issue='fee_or_units', record=3, columns=[11, 18])])
            for secret in (temp, path.name, '9876543217', 'A001A', '20260402', '2002', '401'):
                self.assertNotIn(secret, result.stdout + result.stderr)
            path.write_bytes(b'corrupt')
            self.assertEqual(run(path).returncode, 1)
            self.assertEqual(run(root/'absent').returncode, 1)
            path.write_bytes(batch(CLAIM, ITEM))
            self.assertEqual(run(path).returncode, 1)
            self.assertEqual(run(path, '--structure-only').returncode, 0)

    def test_filename_duplicates_links_and_empty_inputs(self):
        raw = framed(SOLO, CLAIM, ITEM, END)
        for name, error in [('HM123456.001', 'filename_format'), ('HA999999.002', 'filename_provider_mismatch')]:
            self.assertEqual(inspect_claims(raw, spec=True, filename=name)[0], {error})
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            (root/'HA123456.001').write_bytes(raw)
            (root/'HA777777.001').write_bytes(raw)
            (root/'link').symlink_to(root/'HA123456.001')
            result = inventory(root, spec=True, check_name=True)
            self.assertEqual(result['files'], dict(structure_ok=1, review=1, ignored=1))
            self.assertEqual(result['issues_by_file'], {'filename_provider_mismatch': 1})

    def test_check_name_counts_identical_valid_copies_once_in_either_order(self):
        raw = framed(SOLO, CLAIM, ITEM, END)
        names = ['HA123456.001', 'HA123456.002', 'HA777777.003']
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for name in names:
                (root / name).write_bytes(raw)
            for order in (names, names[::-1]):
                with self.subTest(order=order), patch('ohip_outgoing.os.walk', return_value=[(root, [], order)]):
                    result = inventory(root, local_totals=True, spec=True, check_name=True)
                    self.assertEqual(result['files'], dict(structure_ok=1, exact_copies_skipped=1, review=1))
                    self.assertEqual(result['issues_by_file'], {'filename_provider_mismatch': 1})
                    self.assertEqual(result['structurally_accepted']['claims'], 1)
                    self.assertEqual(result['local_only_submitted_cents'], 2002)

    def test_many_errors_have_bounded_diagnostics(self):
        details = []
        inspect_claims(b'X\r' * 5000, spec=True, details=details)
        self.assertEqual(len(details), 101)
        self.assertEqual(details[-1], {'issue': 'details_truncated'})


if __name__ == '__main__':
    unittest.main()
