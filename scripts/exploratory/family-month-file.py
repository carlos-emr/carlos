# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 CARLOS Contributors
"""Read two local demo exports, reconcile every claim, and print only aggregate CSV."""
import csv
import hashlib
import json
import sys
from collections import Counter, defaultdict
from decimal import Decimal
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from ohip_outgoing import inspect_claims, valid_card  # noqa: E402


def check(ok, message):
    if not ok:
        raise ValueError(message)


def cents(value):
    return int(Decimal(value) * 100)


def read(folder):
    def load(name):
        return json.loads((folder / (name + '.json')).read_text())

    receipt = load('download')
    [disk] = load('disks')
    [file] = folder.glob('H[A-L]960728.[0-9][0-9][0-9]')
    raw = file.read_bytes()
    check(file.name == disk[0] and receipt['identical'] and receipt['http'] == 200 and
          len(raw) == receipt['fileBytes'] == receipt['downloadBytes'], 'Download differs')
    issues, info, total = inspect_claims(raw, spec=True, filename=file.name)
    structure, _, _ = inspect_claims(raw, spec=False, filename=file.name)
    check(not structure, 'Record structure or counts failed')
    check(disk[4] == '376/468' and cents(disk[5]) == total, 'Provider file summary differs')
    before, after = load('before'), load('after')
    check(len(before) == len(after) == 492, 'Unexpected number of service rows')
    by_account = defaultdict(list)
    for row, saved in zip(before, after):
        if row[5] == 'PAT':
            check(saved == row, 'Private item changed')
            continue
        check(row[5] in ('WCB', 'HCP') and row[6] in ('O', 'W'), 'Unexpected payer or status')
        check(saved[6] == 'B' and int(saved[7]) > 0, 'Batch linkage missing')
        check(row[:6] + row[8:] == saved[:6] + saved[8:], 'Unrelated service data changed')
        by_account[int(row[0])].append(row)
    check(len(by_account) == 376, 'Expected 376 unique accounts')
    lines = raw.rstrip(b'\x1a\x04').splitlines()
    check(len(lines) == 846 and all(len(line) == 79 for line in lines), 'Record width or count')
    check(lines[0][:7] == b'HEBV03N' and lines[0][25:37] == b'000096072800', 'Solo batch')
    check(lines[-1][:16] == b'HEE0376000000468', 'Unexpected trailer')
    # Compare each account to its own installation, then replace only local account
    # numbers and prices in memory for the independent cross-application check.
    normalized = []
    order = []
    expected = []
    bad_card = 0
    amounts = Counter()
    payers = Counter()
    for line in lines:
        if line.startswith(b'HEH'):
            check(not expected, 'Missing service')
            group = by_account.pop(int(line[23:31]))
            row = group[0]
            order.append(row[1])
            check(line[3:23].decode() == ''.join(row[8:11]), 'Patient fields')
            bad_card += int(not valid_card(line[3:13]))
            program = row[5]
            payers[program] += 1
            check(line[31:35].decode() == program + 'P', 'Claim program/payee')
            check(line[35:41].decode().strip() == row[11] and line[41:45].decode() == row[12] and
                  line[58:62].decode().strip() == row[13].strip(), 'Referral, facility or SLI')
            check(sum(cents(s[15]) for s in group) == cents(row[20]), 'Header sum')
            expected = [(s[14], cents(s[15]), int(s[16]), s[17].replace('-', ''), s[18]) for s in group]
            line = line[:23] + b' ' * 8 + line[31:]
        elif line.startswith(b'HET'):
            check(bool(expected) and not line[41:].strip(), 'Unexpected service slot')
            item = (line[3:8].decode(), int(line[10:16]), int(line[16:18]),
                    line[18:26].decode(), line[26:30].decode().strip())
            check(item == expected.pop(0), 'Code, fee, count, date or diagnosis')
            amounts[program] += item[1]
            line = line[:10] + b' ' * 6 + line[16:]
        normalized.append(line)
    check(not expected and not by_account and len(set(order)) == 376, 'Missing or duplicate claim')
    check(sum(amounts.values()) == total and payers == {'HCP': 356, 'WCB': 20}, 'Payer mismatch')
    # Attribute the synthetic checksum findings independently. No file is rewritten.
    probe = raw[:19] + b'000000' + raw[25:]
    if not probe.endswith((b'\x04', b'\x1a')):
        probe += b'\x1a'
    remaining, _, control_total = inspect_claims(probe, spec=True, filename=file.name)
    check(remaining == {'health_number_format_or_mod10'} and control_total == total, 'Check control')
    summary = dict(filename=file.name, sha256=hashlib.sha256(raw).hexdigest(), bytes=len(raw),
                   download_matches_disk=receipt['identical'], records=len(lines), crlf=raw.count(b'\r\n'),
                   claims=info['claims'], services=info['service_lines'], private_excluded=24,
                   HCP_claims=payers['HCP'], WCB_claims=payers['WCB'], HCP_cents=amounts['HCP'],
                   WCB_cents=amounts['WCB'], service_cents=total, failed_demo_checksums=bad_card,
                   trailer=lines[-1][:16].decode(), findings=' / '.join(sorted(issues)))
    return summary, normalized, order, raw


def main(root):
    c, o = [read(root / app) for app in ('CARLOS', 'OSCAR19')]
    check(c[2] == o[2], 'Appointments in different order')
    check(c[1] == o[1], 'Other record differences remain after masking fees and account IDs')
    left, right = c[3], o[3]
    check(len(left) == len(right), 'Different file lengths')
    writer = csv.writer(sys.stdout, lineterminator='\n')
    writer.writerow(['Metric', 'CARLOS', 'OSCAR19'])
    for key in c[0]:
        writer.writerow([key, c[0][key], o[0][key]])
    print('Differing bytes:', sum(a != b for a, b in zip(left, right)), file=sys.stderr)


if __name__ == '__main__':
    main(Path(sys.argv[1]))
