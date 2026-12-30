# SPDX-FileCopyrightText: 2026 CARLOS Contributors
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Cross-check MariaDB's loaded records and the files actually served by CARLOS."""
from base64 import b64decode
from collections import Counter
from datetime import date, datetime
from pathlib import Path
import sys

from pypdf import PdfReader


def verify(folder, lines, total):
    counts = Counter()
    charts, documents, histories, notes = {}, {}, {}, {}
    previous, referrals, guardians, treated = set(), set(), set(), set()
    appointments, specialists, visits, contacts, vaccines = set(), set(), set(), set(), set()
    for raw in lines:
        kind, patient, *values = raw.rstrip('\n').split('\t')
        counts[kind] += 1
        if kind == 'chart':
            first, last, birth, joined, province, email, hin, doctor, n, v, allergy, profile = values
            assert int(patient) == len(charts)+1
            assert first.startswith('FAKE-') and last.startswith('FAKE-') and doctor.startswith('FAKE-')
            assert birth <= joined and '2011-08-31' <= joined <= '2026-08-31'
            assert province == 'ON' and email.endswith('@example.invalid') and not hin
            assert int(n) >= 3 and int(v) >= 1 and allergy == '1' and profile == '3'
            charts[patient] = (first, last, birth, joined)
            continue
        first, last, birth, joined = charts[patient]
        if kind == 'visit':
            day, time, provider, owner, observed, signer, signed, role, text = values
            assert patient == owner and observed == day and signer == provider and signed == role == '1'
            assert (provider, day, time) not in appointments and (patient, day) not in visits
            notes[patient, day] = text
            visits.add((patient, day))
            appointments.add((provider, day, time))
        elif kind == 'history':
            day, history = values
            assert day == joined and patient not in histories
            histories[patient] = history
            intake = notes[patient, joined]
            if 'Prior record reviewed at intake' in history:
                assert 'Prior record reviewed at intake' in intake
            else:
                assert 'History unconfirmed.' in history and 'History unconfirmed.' in intake
                month = history.split('recalls a visit in ')[1].split('.')[0]
                assert birth[:7] <= datetime.strptime(month, '%B %Y').strftime('%Y-%m') < joined[:7]
                assert month in intake
        elif kind == 'medication':
            day, end, drug = values
            assert drug == 'Amlodipine 5 mg' and 'amlodipine' in histories[patient]
            assert (patient, day) in visits and '2026-08-31' <= end
            assert 'amlodipine' in notes[patient, day].lower() or 'Hypertension review' in notes[patient, day]
            assert 0 < (date.fromisoformat(end) - date.fromisoformat(day)).days <= 365
            treated.add(patient)
        elif kind == 'prevention':
            day, item = values
            assert (patient, day, item) not in vaccines
            age = (date.fromisoformat(day) - date.fromisoformat(birth)).days / 365.25
            low, high = {'RZV': (65, 71), 'Pneu-C-20': (64.99, 110),
                         'MAM': (50, 75), 'FOBT': (50, 75), 'HPV-CERVIX': (25, 65),
                         'Rota-1': (.15, .5), 'DTaP-IPV-Hib': (.15, 2),
                         'Inf': (.5, 110), 'MMR-Var': (4, 5)}.get(item, (0, 110))
            assert low - .005 <= age < high + .005, (patient, day, item)
            vaccines.add((patient, day, item))
        elif kind == 'contact':
            other, role, day = values
            assert other != patient and charts[other][3] <= day
            if role in ('Parent', 'Father'):
                gap = (date.fromisoformat(birth) - date.fromisoformat(charts[other][2])).days
                assert 22*365 < gap < 42*366
                guardians.add(patient)
            contacts.add((patient, other, role))
        elif kind == 'document':
            filename, day, received, reviewed, doctype = values
            assert filename not in documents and Path(filename).name == filename
            assert day <= received <= reviewed and (patient, reviewed) in visits
            reader = PdfReader(folder / filename)
            assert len(reader.pages) == 1
            body = ' '.join(reader.pages[0].extract_text().split())
            assert f'{first} {last}' in body and birth in body and day in body and received in body
            assert 'SIMULATION ONLY' in body and 'Page 1 of 1' in body
            documents[filename] = body
            if doctype == 'oldchart':
                assert birth <= day < joined == received == reviewed
                assert patient not in previous and day in histories[patient] and day in notes[patient, joined]
                summary = body.split('PREVIOUS CARE ')[1].split(' AT TRANSFER')[0]
                assert summary in histories[patient] and summary in notes[patient, joined], (patient, summary)
                previous.add(patient)
                continue
        elif kind == 'enclosure':
            day, filename, sent, reviewed, owner = values
            assert owner == patient == '1' and filename in documents and reviewed < day == sent
            assert filename == 'FAKE-0001-imaging-2024-01-18.pdf'
        elif kind == 'consult':
            (day, seen, time, spec, reviewed, owner, sent, matched, specialty,
             form, attached, question, saved, linked) = values
            assert attached == sent and linked == '1' and question in saved and patient not in referrals
            referrals.add(patient)
            if spec in ('44', '185', '188'):
                assert form == 'FAKE focused specialist referral'
            else:
                assert form == 'Rich Text Letter' and '&lt;p&gt;' in saved and first in saved
                counts['rtl'] += 1
            assert patient == owner and day == sent and int(matched) > 0
            assert (patient, day) in visits and (patient, reviewed) in visits and day < seen < reviewed
            assert (spec, seen, time) not in specialists
            specialists.add((spec, seen, time))
            body = documents[f'FAKE-{int(patient):04}-consult-{seen}.pdf']
            assert question in body and 'Consultation review' in notes[patient, reviewed]
            assert specialty in body and 'FAKE-Consult'+spec in body and day in body
        elif kind == 'lab':
            day, test, result, encoded, reviewed = values
            message = b64decode(encoded).decode()
            assert f'|{last}^{first}||{birth.replace("-", "")}|' in message
            assert f'|{test}^{test}|1|{result}|' in message and (patient, reviewed) in visits
            assert f'{test} {result} ' in documents[f'FAKE-{int(patient):04}-lab-{day}.pdf']
        else:
            raise ValueError(kind)
        assert joined <= day <= '2026-08-31', (patient, kind, day)
    assert len(charts) == len(histories) == total
    assert previous == {n for n, text in histories.items() if 'Prior record reviewed at intake' in text}
    assert treated == {n for n, text in histories.items() if 'amlodipine' in text}
    assert guardians == {n for n, record in charts.items() if record[2] > '2008-08-31'}
    assert counts['enclosure'] == 1
    assert counts['consult'] == sum('-consult-' in name for name in documents)
    assert counts['lab'] == sum('-lab-' in name and 'Newborn screen' not in text
                                for name, text in documents.items())
    counts['oldchart'] = len(previous)
    assert all((patient, record[3]) in visits for patient, record in charts.items())
    assert set(documents) == {p.name for p in folder.glob('FAKE-*.pdf')}
    reverse = {'Parent': 'Child', 'Child': 'Parent', 'Father': 'Son', 'Son': 'Father'}
    for patient, other, role in contacts:
        assert (other, patient, reverse[role]) in contacts
    assert total < 2 or ('2', '1', 'Father') in contacts
    assert counts['consult'] >= min(total, 2) and counts['lab'] >= 1
    print(dict(counts))


if __name__ == '__main__':
    if not __debug__:
        raise RuntimeError('Run without Python optimization so checks are active')
    verify(Path(sys.argv[1]), sys.stdin, int(sys.argv[2]) if len(sys.argv) > 2 else 3000)
