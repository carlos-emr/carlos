#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Independently verify only BcTeleplanOutgoingSyntheticIntegrationTest's H2 output."""
from collections import Counter
from pathlib import Path

# Teleplan 4.8 §§2.2.4–2.2.5 and 2.4–2.6. One VS1, 1,000 C02 and 200 N01.
FILE_SIZE = 202 + 1000 * 426 + 200 * 428
FEES = (b'00100', b'00101', b'00102', b'00103', b'00120',
        b'00190', b'00110', b'00123', b'00122', b'03333')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_batch(raw, day, folios):
    """Check field positions in bytes. Invoice order and H2 identity values can vary."""
    records = raw.split(b'\r\n')
    require(len(records) == 1202 and records[-1] == b'', 'CRLF framing')
    records.pop()
    header = records[0]
    require(len(header) == 200 and header[:3] == b'VS1' and header[15:20] == b'V6242'
            and header[20:45] == b'OSCAR_MCMASTER'.ljust(25) and header[45:55] == b'V1.1'.ljust(10)
            and header[55:63] == b'20030930' and header[63:103] == b'OSCAR MCMASTER'.ljust(40)
            and header[103:118] == b'(905) 575-1300 ' and header[118:] == b' ' * 82, 'VS1 header')
    expected = Counter()
    for n in range(1000):
        fee = FEES[n % 10]
        units = {b'00101': 2, b'00122': 999}.get(fee, 1)
        cents = 0 if fee == b'03333' else (100 + day + n) * units
        expected[fee, units, cents] += 1

    provider = f'81234{91000 + day}'.encode()
    service_date = f'202604{day:02d}'.encode()
    total = 0
    note = None
    for i, row in enumerate(records):
        # Include headers and notes in the continuous seven-digit counter.
        sequence = (9_999_997 + (day - 1) * 1201 + i) % 9_999_999 + 1
        require(row[3:15] == b'A1234' + b'%07d' % sequence, 'data centre or sequence')
        if i == 0:
            continue
        require(row[15:25] == provider, 'payee or practitioner')
        if note is not None:
            require(len(row) == 426 and row[:3] == b'N01' and row[25:] == b'A' + note.ljust(400),
                    'N01 pairing or text')
            note = None
            continue

        require(len(row) == 424 and row[:3] == b'C02', 'C02 framing')
        fee = row[51:56]
        require(row[41:44].isdigit() and row[56:63].isdigit(), 'P20 or P27 digits')
        units, cents = int(row[41:44]), int(row[56:63])
        key = (fee, units, cents)
        require(expected[key] > 0, 'unexpected fee, units or amount')
        expected[key] -= 1
        total += cents

        # The fixture amount identifies the original example independently of the DAO order.
        n = cents // units - 100 - day
        variant = n % 50 if fee == b'00102' else None
        birth = b'20260401' if fee == b'00120' or variant == 22 else b'19800229'
        bc = {12: b'PP901237217300', 22: b'PP901237217366', 32: b'WC901237217300'}.get(variant)
        insurer = {b'00102': b'AB', b'00123': b'NU'}.get(fee)
        if insurer:
            require(row[25:41] == b'0' * 16, 'reciprocal identity')
            if bc:
                require(row[264:278] == bc, 'BC registration or suffix')
                address = b'BC'.ljust(25) + b'V8V8V8'
            else:
                require(row[264:278] == insurer + b'000012345678', 'reciprocal extension')
                address = (b'ALBERTA'.ljust(25) + b'T2T2T2' if insurer == b'AB'
                           else b'NUNAVUT'.ljust(25) + b'X0A0H0')
            require(row[278:286] == birth
                    and row[286:318] == b'ALPHA'.ljust(13) + b'TEST'.ljust(18) + b'F'
                    and row[318:393] == b'1 TEST ST'.ljust(50) + b'TEST CITY'.ljust(25)
                    and row[393:] == address, 'reciprocal extension')
        else:
            require(row[25:41] == b'9012372173ABTE' + (b'66' if fee == b'00120' else b'00'),
                    'local identity')
            require(row[264:] == b' ' * 160, 'unused reciprocal fields')
        require(row[44:51] == (b'00  E00' if fee == b'00110' else b'00  000'), 'P22–P25')
        require(row[63:76] == b'0' + service_date + b'000 ' and row[76:107] == b'010'.ljust(30) + b'E',
                'service date, diagnosis or location')
        referral = b'T99996' if fee in (b'00110', b'03333') else b'000000'
        require(row[107:131] == referral + b'0' * 18, 'referral or times')
        require(row[131:139] == birth, 'birth date')
        folio = row[139:146]
        require(folio.isdigit() and int(folio) > 0 and folio not in folios, 'invalid or duplicate P54')
        folios.add(folio)
        correspondence = {b'00101': b'N', b'00190': b'B'}.get(fee, b'0')
        require(row[146:147] == correspondence, 'P56 correspondence')
        if correspondence != b'0':
            note = f'TEST NOTE {day} {n}'.encode()
        require(row[147:167] == (b'TEST COMMENT' if fee == b'00100' else b'').ljust(20), 'P58 comment')
        require(row[167:176] == (b'YLU005213' if fee == b'00103' else b'N00000000'), 'ICBC fields')
        require(row[176:264] == b'0' * 30 + b' ' * 58, 'P64–P80')
    require(note is None and not any(expected.values()), 'missing claim or note')
    return total


def exercise_bad_records(raw):
    """Require specific failures for in-memory changes to the first valid batch."""
    for before, after, reason in (
        (b'\r\n', b'\n', 'CRLF framing'),
        (b'VS1', b'VS2', 'VS1 header'),
        (b'A12340000001', b'A12340000000', 'data centre or sequence'),
        (b'9012372173ABTE', b'9012372174ABTE', 'local identity'),
        (b'AB000012345678', b'AB000012345679', 'reciprocal extension'),
        (b'YLU005213', b'YLU005214', 'ICBC fields'),
        (b'TEST NOTE', b'TEST NOTF', 'N01 pairing or text'),
    ):
        require(before in raw, 'missing synthetic mutation case')
        expect_failure(raw.replace(before, after, 1), 1, reason)
    rows = raw.split(b'\r\n')
    first, second = [i for i, row in enumerate(rows) if row.startswith(b'C02')][:2]
    rows[second] = rows[second][:139] + rows[first][139:146] + rows[second][146:]
    expect_failure(b'\r\n'.join(rows), 1, 'invalid or duplicate P54')


def expect_failure(raw, day, reason):
    try:
        check_batch(raw, day, set())
    except ValueError as error:
        require(str(error) == reason, 'unexpected finding for ' + reason)
        return
    raise ValueError('missed mutation for ' + reason)


def verify(folder):
    names = [f'batch-{day:02d}.msp' for day in range(1, 11)]
    require(folder.is_dir() and not folder.is_symlink(), 'missing synthetic H2 output')
    require(sorted(p.name for p in folder.iterdir()) == names, 'expected exactly ten synthetic files')
    folios = set()
    total = 0
    for day, name in enumerate(names, 1):
        path = folder / name
        require(not path.is_symlink() and path.is_file() and path.stat().st_size == FILE_SIZE,
                'unexpected file type or size')
        raw = path.read_bytes()
        total += check_batch(raw, day, folios)
        if day == 1:
            exercise_bad_records(raw)
        # A valid-width one-cent change at the last claim must fail in every batch.
        offset = raw.rindex(b'C02A1234') + 62
        damaged = raw[:offset] + bytes([raw[offset] ^ 1]) + raw[offset + 1:]
        expect_failure(damaged, day, 'unexpected fee, units or amount')
    require(len(folios) == 10_000 and total == 613_325_000, 'aggregate claim count or cents')
    print('BC Teleplan verified 10 VS1, 10,000 C02, 2,000 N01 and 613,325,000 cents. '
          'All 18 corruption checks passed.')


if __name__ == '__main__':
    try:
        verify(Path('target/bc-teleplan-synthetic'))
    except (OSError, ValueError) as error:
        raise SystemExit('BC Teleplan verification failed: ' +
                         (str(error) if isinstance(error, ValueError) else 'unreadable output')) from None
