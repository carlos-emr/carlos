#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Negative controls for the ten verified H2 files. Run after check_bc_teleplan_synthetic.py."""
import runpy
import shutil
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import check_bc_teleplan_synthetic as checker

OUTPUT = Path('target/bc-teleplan-synthetic')


class TeleplanSyntheticChecks(unittest.TestCase):
    def test_missing_output_fails_the_command(self):
        with patch.object(Path, 'is_dir', return_value=False):
            with self.assertRaisesRegex(SystemExit, 'missing synthetic H2 output'):
                runpy.run_path(checker.__file__, run_name='__main__')

    def test_unreadable_output_fails_without_disclosing_files(self):
        with patch.object(Path, 'iterdir', side_effect=OSError('fictional path')):
            with self.assertRaisesRegex(SystemExit, 'verification failed: unreadable output$'):
                runpy.run_path(checker.__file__, run_name='__main__')

    def test_missing_extra_linked_and_incomplete_batches(self):
        with tempfile.TemporaryDirectory() as root:
            folder = Path(root) / 'copy'
            folder.symlink_to(OUTPUT.resolve())
            with self.assertRaisesRegex(ValueError, 'missing synthetic H2 output'):
                checker.verify(folder)
            folder.unlink()
            folder.mkdir()
            with self.assertRaisesRegex(ValueError, 'exactly ten'):
                checker.verify(folder)
            for day in range(1, 10):
                shutil.copyfile(OUTPUT / f'batch-{day:02d}.msp', folder / f'batch-{day:02d}.msp')
            with self.assertRaisesRegex(ValueError, 'exactly ten'):
                checker.verify(folder)
            last = folder / 'batch-10.msp'
            last.symlink_to((OUTPUT / last.name).resolve())
            with self.assertRaisesRegex(ValueError, 'file type or size'):
                checker.verify(folder)
            last.unlink()
            last.write_bytes((OUTPUT / last.name).read_bytes()[:-2])
            with self.assertRaisesRegex(ValueError, 'file type or size'):
                checker.verify(folder)
            (folder / 'stale.msp').touch()
            with self.assertRaisesRegex(ValueError, 'exactly ten'):
                checker.verify(folder)

    def test_duplicate_batch_and_reused_folio_across_practitioners(self):
        first = (OUTPUT / 'batch-01.msp').read_bytes()
        second = (OUTPUT / 'batch-02.msp').read_bytes()
        checker.expect_failure(first, 2, 'data centre or sequence')
        folios = set()
        checker.check_batch(first, 1, folios)
        # First C02 follows the 200-byte VS1 and its CRLF.
        start = 202 + 139
        damaged = second[:start] + first[start:start + 7] + second[start + 7:]
        with self.assertRaisesRegex(ValueError, 'duplicate P54'):
            checker.check_batch(damaged, 2, folios)

    def test_byte_changes_even_when_width_and_record_counts_are_unchanged(self):
        raw = (OUTPUT / 'batch-01.msp').read_bytes()
        rows = raw.split(b'\r\n')
        for fee, offset, replacement, reason in (
            (b'00100', 15, b'0', 'payee or practitioner'),
            (b'00100', 41, b'X', 'P20 or P27 digits'),
            (b'00100', 43, b'2', 'unexpected fee, units or amount'),
            (b'00100', 51, b'9', 'unexpected fee, units or amount'),
            (b'00100', 64, b'1', 'service date, diagnosis or location'),
            (b'00100', 106, b'X', 'service date, diagnosis or location'),
            (b'00100', 147, b'X', 'P58 comment'),
            (b'00100', 263, b'X', 'P64–P80'),
            (b'00100', 264, b'X', 'unused reciprocal fields'),
            (b'00101', 146, b'0', 'P56 correspondence'),
            (b'00102', 25, b'9', 'reciprocal identity'),
            (b'00110', 48, b'0', 'P22–P25'),
            (b'00110', 107, b'B', 'referral or times'),
            (b'00120', 131, b'1', 'birth date'),
        ):
            with self.subTest(fee=fee, position=offset + 1):
                row = next(r for r in rows if r[:3] == b'C02' and r[51:56] == fee)
                changed = row[:offset] + replacement + row[offset + 1:]
                self.assertNotEqual(row, changed)
                checker.expect_failure(raw.replace(row, changed, 1), 1, reason)

    def test_bc_phn_and_suffix_mutations(self):
        raw = (OUTPUT / 'batch-01.msp').read_bytes()
        for registration, damaged in (
            (b'PP901237217300', b'PP009012372173'),
            (b'PP901237217366', b'PP901237217300'),
            (b'WC901237217300', b'WC901237217366'),
        ):
            with self.subTest(registration=registration):
                self.assertEqual(raw.count(registration), 20)
                checker.expect_failure(raw.replace(registration, damaged, 1), 1, 'BC registration or suffix')

    def test_mutations_must_fail_for_the_expected_reason(self):
        raw = (OUTPUT / 'batch-01.msp').read_bytes()
        with self.assertRaisesRegex(ValueError, 'missed mutation'):
            checker.expect_failure(raw, 1, 'VS1 header')
        with self.assertRaisesRegex(ValueError, 'unexpected finding'):
            checker.expect_failure(raw[:-1], 1, 'VS1 header')


if __name__ == '__main__':
    unittest.main()
