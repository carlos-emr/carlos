#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Cross-check only OhipOutgoingSyntheticIntegrationTest's disposable H2 output."""
from collections import Counter
from pathlib import Path

from ohip_outgoing import inspect_claims


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def exercise_bad_records(framed):
    """Change one field at a time on the clean, synthetic in-memory copy."""
    for before, after, finding in (
        (b'HCPP', b'PATP', 'unexpected_program'),
        (b'9876543217', b'9876543218', 'health_number_format_or_mod10'),
        (b'A001A', b'I001A', 'service_code_format'),
        (b'401 ', b'    ', 'diagnosis_required'),
        (b'ALPHA2AB', b'ALPHAFAB', 'reciprocal_sex'),
    ):
        require(before in framed, 'Missing synthetic mutation case for ' + finding)
        damaged = framed.replace(before, after, 1)
        require(finding in inspect_claims(damaged, spec=True)[0], 'Missed mutation for ' + finding)


def verify(folder):
    expected = {f'HC999997.{day:03d}' for day in range(1, 11)}
    require(folder.is_dir() and not folder.is_symlink(), 'Missing H2 output')
    require({p.name for p in folder.iterdir()} == expected, 'Expected exactly ten synthetic files')
    deviations = Counter()
    total = 0
    for day, name in enumerate(sorted(expected), 1):
        path = folder / name
        require(not path.is_symlink() and path.is_file() and path.stat().st_size < 250000,
                'Invalid synthetic output')
        raw = path.read_bytes()
        errors, counts, cents = inspect_claims(raw, spec=True, filename=name)
        allowed = {'missing_eof_marker', 'operator_not_zero_filled'}
        require(errors <= allowed, 'Unexpected v6.2 findings: ' + ', '.join(sorted(errors - allowed)))
        deviations.update(errors)
        # Never patch an on-disk file. Check only the two precise historic encodings.
        framed = raw
        if 'operator_not_zero_filled' in errors:
            require(raw[19:25] == b'      ', 'Unexpected operator encoding')
            framed = framed[:19] + b'000000' + framed[25:]
        if 'missing_eof_marker' in errors:
            framed += b'\x1a'
        strict, fixed_counts, fixed_cents = inspect_claims(framed, spec=True, filename=name)
        require(not strict, 'Unexpected findings on the in-memory v6.2 test copy')
        for key, value in dict(batches=1, claims=1000, reciprocal_headers=100,
                               item_records=1300, service_lines=1300,
                               possible_non_patient_claims=100).items():
            require(counts[key] == fixed_counts[key] == value, 'Unexpected synthetic count for ' + key)
        # Each cycle has 114 units. The 100 cycle offsets (0, 10, ..., 990)
        # average 495. Within a cycle the unit-weighted offsets sum to 874:
        # 15 for types 0–5, 44 for 6, 23 for 7, 792 for 8, zero for 9.
        require(cents == fixed_cents == 100 * (114 * (100 + 495 + day) + 874), 'Synthetic amount mismatch')
        total += cents
        if day == 1:
            exercise_bad_records(framed)
        # Detect a valid-width, single-byte corruption late in a large batch.
        trailer = framed.rfind(b'HEE')
        require(trailer > 0, 'No synthetic trailer')
        damaged = framed[:trailer+15] + b'1' + framed[trailer+16:]
        require(inspect_claims(damaged, spec=True)[0] == {'trailer_counts'},
                'Trailer corruption went undetected')
    if deviations:
        print('::warning::CARLOS raw V03 files differ from Ministry v6.2. Files by finding:',
              dict(sorted(deviations.items())))
    print(f'Validated 10 synthetic H2 batches, 10000 claims, 1000 HER, 13000 HET, {total} cents.')


if __name__ == '__main__':
    verify(Path('target/ohip-synthetic'))
