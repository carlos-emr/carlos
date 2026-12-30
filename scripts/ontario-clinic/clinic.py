# SPDX-FileCopyrightText: 2026 CARLOS Contributors
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Generate a fictional Ontario training practice from deterministic scenarios."""
import argparse
from base64 import b64encode
from collections import Counter
from enum import Enum
from html import escape
import random
from shutil import copyfile
from datetime import date, timedelta
from pathlib import Path
from uuid import uuid5, NAMESPACE_URL

from reportlab.pdfgen.canvas import Canvas
from textwrap import wrap

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
AS_OF = date(2026, 8, 31)
DAY = timedelta(days=1)
DOC = '810000'
FORM = 'FAKE focused specialist referral'
RTL = 'Rich Text Letter'
SPECIALISTS = {142: 'Respirology', 44: 'Dermatology', 185: 'Ophthalmology',
               199: 'Pediatrics', 16: 'Cardiology', 188: 'Otolaryngology',
               186: 'Orthopedic Surgery'}


def roster(limit):
    # The first two charts are an authored father and son. Sample the rest
    # independently from the clinical scenarios so edits do not shift birthdays.
    yield 1, date(1988, 11, 23), 'M'
    if limit >= 2:
        yield 2, date(2026, 1, 12), 'M'
    rng = random.Random('Ontario training practice 2026')
    for n in range(3, limit + 1):
        # Seed enough possible guardians before introducing more children.
        if n <= 12:
            age = rng.randint(33, 48)
        else:
            band = rng.choices([(2, 17), (18, 39), (40, 64), (65, 84), (85, 94)],
                               weights=[17, 28, 33, 19, 3])[0]
            age = rng.randint(*band)
        start = AS_OF.replace(year=AS_OF.year-age-1)
        end = AS_OF.replace(year=AS_OF.year-age)
        born = start + rng.randint(1, (end-start).days)*DAY
        yield n, born, rng.choices(['F', 'M', 'O'], weights=[50, 49, 1])[0]


DAY_MINUTES = 495


def slot(slots, provider, day, minutes):
    key = (provider, day)
    offset = slots[key]*minutes
    slots[key] += 1
    if offset + minutes > DAY_MINUTES:
        raise ValueError(f'Overbooked {key}')
    def clock(t):
        return f'{8+t//60:02}:{t%60:02}:00'
    return clock(offset), clock(offset+minutes)


def weekday(d):
    while d.weekday() >= 5 or (d.month, d.day) in {(1, 1), (7, 1), (12, 25), (12, 26)}:
        d += DAY
    return d


def years(d, born):
    return d.year - born.year - ((d.month, d.day) < (born.month, born.day))


class FormId(Enum):
    RTL = '@rtl_fid'
    FOCUSED = '@focused_fid'


def quote(value):
    if isinstance(value, FormId):
        return value.value
    if isinstance(value, int):
        return str(value)
    if value is None:
        return 'NULL'
    return "'" + str(value).replace(chr(92), chr(92)*2).replace("'", "''") + "'"


def insert(table, **fields):
    cols = ','.join(f'`{key}`' for key in fields)
    vals = ','.join(map(quote, fields.values()))
    return f'INSERT INTO `{table}` ({cols}) VALUES ({vals});'


def setup(split):
    yield """SET NAMES utf8mb4 COLLATE utf8mb4_general_ci;
DELIMITER //
BEGIN NOT ATOMIC
IF EXISTS(SELECT 1 FROM demographic) OR EXISTS(SELECT 1 FROM casemgmt_note)
 OR EXISTS(SELECT 1 FROM document) OR NOT EXISTS(SELECT 1 FROM provider WHERE provider_no='999998')
 OR NOT EXISTS(SELECT 1 FROM consultationServices WHERE serviceId=142 AND serviceDesc='Internal Medicine, Respirology')
THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Requires an empty Ontario demo schema';
END IF;
END//
DELIMITER ;
START TRANSACTION;
"""
    yield insert('program', id=10034, facilityId=1, name='OSCAR',
                 type='Bed', maxAllowed=99999, programStatus='active', transgender=0,
                 firstNation=0, alcohol=0, physicalHealth=0, mentalHealth=0, housing=0,
                 exclusiveView='no', ageMin=0, ageMax=200,
                 enableEncounterTime=0, enableEncounterTransportationTime=0)
    # Split installs run CARLOS's guarded link scripts after the core
    # artifact. The package excludes both link tables from bulk imports.
    if not split:
        yield insert('program_provider', program_id=10034, provider_no='999998', role_id=1)
    for number, name in enumerate(['Cedar', 'Willow', 'Spruce', 'Elm', 'Ash', 'Pine'], 810000):
        yield insert('provider', provider_no=str(number), first_name='FAKE-River',
                     last_name='FAKE-' + name, provider_type='doctor', specialty='Family Medicine',
                     sex='', status='1', lastUpdateDate='2011-08-31')
        if not split:
            yield insert('provider_facility', provider_no=str(number), facility_id=1)
            yield insert('program_provider', program_id=10034, provider_no=str(number), role_id=1)
    for provider in ['999998', *range(810000, 810006)]:
        yield insert('provider_default_program', provider_no=provider, program_id=10034)
    for sid, specialty in SPECIALISTS.items():
        yield insert('professionalSpecialists', specId=sid, fName='FAKE-Aster',
                     lName=f'FAKE-Consult{sid}', specType=specialty, province='ON',
                     address='0 Imaginary Lane, Hamilton ON', institutionId=0,
                     departmentId=0, hideFromView=0, lastUpdated='2011-08-31')
        yield insert('serviceSpecialists', serviceId=sid, specId=sid)


def form_setup():
    # The native template belongs to CARLOS. Read the installed copy, after
    # the release's RTL migrations have finished assigning the form ID.
    yield """SET @rtl_fid = (SELECT MIN(fid) FROM eform WHERE form_name='Rich Text Letter'
                AND status=1 HAVING COUNT(*)=1);
SET @rtl = (SELECT form_html FROM eform WHERE fid=@rtl_fid);
DELIMITER //
BEGIN NOT ATOMIC
IF @rtl IS NULL OR LOCATE('display: none;"></textarea>', @rtl)=0
 OR LOCATE('id="subject" size="40"', @rtl)=0 OR LOCATE('id="user_id"', @rtl)=0
 OR LOCATE('id="doctor_provider_no"', @rtl)=0
THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Requires one active, compatible CARLOS Rich Text Letter eForm';
END IF;
END//
DELIMITER ;"""
    yield insert('eform', form_name=FORM, subject=FORM, form_date='2011-08-31',
                 form_time='09:00:00', form_creator=DOC, status=1, showLatestFormOnly=0,
                 patient_independent=0, form_html=letter('', '', '', '', ''))
    yield 'SET @focused_fid = LAST_INSERT_ID();'


def letter(patient, sent, consultant, reason, sender):
    return f"""<!doctype html><html><body><form method="post" action="">
<h2>{FORM} | Simulation only</h2>
<p>Hamilton ON | Referring clinician <input size="38" name="sender" value="{escape(sender)}"></p>
<label>Patient <input size="70" name="patient" value="{escape(patient)}"></label>
<label>Date <input name="sent" value="{sent}"></label>
<p>To <input size="55" name="consultant" value="{escape(consultant)}"></p>
<label>Clinical question and relevant history<br>
<textarea name="reason" rows="6" cols="72">{escape(reason)}</textarea></label>
<p>Simulated dispatch only. Do not transmit.</p></form></body></html>"""


def pdf(path, title, lines):
    page = Canvas(str(path), pagesize=(612, 792), invariant=1)
    page.setTitle(title)
    page.setAuthor('2026 CARLOS Contributors')
    page.setSubject('Synthetic Ontario training report | AGPL-3.0-or-later')
    page.setKeywords('AGPL-3.0-or-later https://www.gnu.org/licenses/agpl-3.0.html')
    page.setFillColorRGB(.02, .28, .32)
    page.rect(0, 678, 612, 114, fill=1, stroke=0)
    page.setFillColorRGB(1, 1, 1)
    page.setFont('Helvetica-Bold', 11)
    page.drawString(46, 746, 'FAKE    /    ONTARIO TRAINING CLINIC                             SIMULATION ONLY')
    page.setFont('Helvetica-Bold', 21)
    page.drawString(46, 704, title)
    page.setFillColorRGB(.09, .16, .22)
    y = 632
    for label, body in lines:
        page.setFont('Helvetica-Bold', 10)
        page.drawString(46, y, label.upper())
        page.setFont('Helvetica', 12)
        for line in wrap(body, 73):
            y -= 18
            page.drawString(46, y, line)
        y -= 28
    if y < 60:
        raise ValueError('PDF overflow')
    page.setFont('Helvetica', 10)
    page.drawString(46, 40, 'Fictitious patient and provider    /    No clinical use    /    Page 1 of 1')
    page.save()


class Chart:
    def __init__(self, n, born, sex, joined, folder, slots):
        self.n, self.born, self.sex, self.joined = n, born, sex, joined
        self.folder = folder
        self.slots = slots
        index = 0 if n <= 2 else n % 6
        self.provider = str(810000 + index)
        self.surname = ['Cedar', 'Willow', 'Spruce', 'Elm', 'Ash', 'Pine'][index]
        self.first = f'FAKE-Patient{n:04}'
        self.last = f'FAKE-Maple{1 if n == 2 else n:04}'
        self.name = self.first + ' ' + self.last
        self.age = years(AS_OF, born)
        self.rows, self.visits, self.shots, self.labs = [], [], [], []
        self.allergy = 'No Known Drug Allergies'
        self.meds = 'None'
        self.referral = None
        self.referral_rows = []
        self.add('demographic', demographic_no=n, first_name=self.first, last_name=self.last,
                 middleNames=f'FAKE-Middle{n:04}' if n % 4 == 0 else '',
                 address=f'{1 if n == 2 else n} Fictional Way', city='Hamilton', province='ON',
                 phone='905-555-0100', email=f'fake{n}@example.invalid', pref_name=self.first,
                 year_of_birth=str(born.year), month_of_birth=f'{born.month:02}',
                 date_of_birth=f'{born.day:02}', sex=sex, gender=sex if sex in 'MF' else '',
                 hin='', ver='', hc_type='ON', patient_status='AC', patient_status_date=joined,
                 roster_status='RO', roster_date=joined, roster_enrolled_to=self.provider,
                 provider_no=self.provider, chart_no=f'FAKE{n}', date_joined=joined,
                 lastUpdateUser=self.provider, lastUpdateDate=joined, official_lang='English')
        self.add('admission', client_id=n, program_id=10034, provider_no=self.provider,
                 admission_date=joined, admission_from_transfer=0, discharge_from_transfer=0,
                 admission_status='current', lastUpdateDate=joined)

    def add(self, table, **fields):
        self.rows.append(insert(table, **fields))

    def add_referral(self, table, **fields):
        self.referral_rows.append(insert(table, **fields))

    def next_visit(self, day):
        day = weekday(day)
        while day in self.visits or self.slots[self.provider, day] >= DAY_MINUTES // 15:
            day = weekday(day + DAY)
        return day

    def visit(self, day, reason, story):
        if day == self.joined:
            story += ' ' + self.past
        self.visits.append(day)
        start, end = slot(self.slots, self.provider, day, 15)
        stamp = f'{day} {start}'
        appt = self.n * 100 + len(self.visits)
        self.add('appointment', appointment_no=appt, provider_no=self.provider, appointment_date=day,
                 start_time=start, end_time=end, name=self.last + ', ' + self.first,
                 demographic_no=self.n, program_id=10034, reason=reason, status='B',
                 creator=self.provider, lastupdateuser=self.provider, createdatetime=stamp,
                 updatedatetime=f'{day} {end}')
        note = f'[FAKE | {day} | {reason}] {story}'
        self.add('casemgmt_note', demographic_no=self.n, provider_no=self.provider, note=note,
                 signed=1, signing_provider_no=self.provider, history=note, observation_date=stamp,
                 update_date=stamp, program_no=10034, reporter_caisi_role=1, reporter_program_team=0,
                 encounter_type='Progress Note', archived=0, locked=0, appointmentNo=appt,
                 uuid=uuid5(NAMESPACE_URL, f'fake.on/{self.n}/{day}/{reason}'))

    def measure(self, day, kind, value, instruction, comment=''):
        self.add('measurements', type=kind, demographicNo=self.n, providerNo=self.provider,
                 dataField=str(value), measuringInstruction=instruction, comments=comment,
                 dateObserved=f'{day} 09:00:00', dateEntered=f'{day} 13:00:00', appointmentNo=0)

    def prevention(self, day, kind):
        self.shots.append((day, kind))
        self.add('preventions', demographic_no=self.n, creation_date=day, prevention_date=day,
                 provider_no=self.provider, prevention_type=kind, deleted=0, refused=0, never=0,
                 creator=self.provider, lastUpdateDate=day, programNo=10034, restrictToProgram=0)

    def report(self, day, received, reviewed, source, title, sections, kind='consult'):
        filename = f'FAKE-{self.n:04}-{kind}-{day}.pdf'
        pdf(self.folder / filename, title, [
            ('Patient', f'{self.name}   /   DOB {self.born}   /   Chart FAKE{self.n}'),
            ('From', source + ', Ontario'),
            ('Observed and received', f'{day}   /   {received}'), *sections])
        # The filename distinguishes report workflows. The viewer only
        # offers document types present in the Ontario ctl_doctype list.
        doctype = kind
        if kind == 'imaging' or title == 'Screening mammogram':
            doctype = 'radiology'
        elif kind == 'screening':
            doctype = 'lab'
        self.add('document', doctype=doctype, docdesc=title, docfilename=filename,
                 doccreator=self.provider, responsible=self.provider, source=source, program_id=10034,
                 updatedatetime=received, status='A', contenttype='application/pdf',
                 contentdatetime=received, observationdate=day, reviewer=self.provider,
                 reviewdatetime=reviewed, number_of_pages=1, restrictToProgram=0,
                 receivedDate=received)
        self.rows.append(f"INSERT INTO ctl_document (module,module_id,document_no,status) "
                         f"VALUES ('demographic',{self.n},LAST_INSERT_ID(),'A');")

    def intake_history(self, summary, source=None):
        """The historical event and local documentation have different dates."""
        if self.n == 2:
            previous = date(2026, 1, 13)
        elif self.n == 1:
            previous = date(2022, 5, 17)
        else:
            previous = weekday(self.joined - (60 + self.n % 244)*DAY)
        if not self.born <= previous < self.joined:
            raise ValueError(f'Invalid previous care date for {self.n}')
        if self.n in (1, 2) or self.n % 5 == 0:
            source = source or 'FAKE Willow Community Practice'
            title = 'Birth discharge summary' if self.n == 2 else 'Transferred chart summary'
            self.report(previous, self.joined, self.joined, source, title,
                        [('Previous care', summary),
                         ('At transfer', 'No outstanding investigations reported by the sending practice.'
                          if self.n != 2 else 'Metabolic screen pending. Repeat left hearing screen arranged.')],
                        'oldchart')
            self.past = f'Prior record reviewed at intake ({source}, {previous}). {summary}'
        else:
            informant = 'Caregiver' if years(self.joined, self.born) < 16 else 'Patient'
            self.past = (f'{informant} recalls a visit in {previous:%B %Y}. {summary} '
                         'Outside record unavailable. History unconfirmed.')

    def profile(self, social, family, medical):
        medical += ' ' + self.past
        for issue, text in [(66, social), (70, family), (67, medical)]:
            key = self.n*100 + issue
            self.add('casemgmt_issue', id=key, demographic_no=self.n, issue_id=issue,
                     program_id=10034, type='nurse', update_date=self.joined)
            self.add('casemgmt_note', demographic_no=self.n, provider_no=self.provider,
                     signing_provider_no=self.provider, signed=1, note=text, history=text,
                     observation_date=self.joined, update_date=self.joined, program_no=10034,
                     include_issue_innote=1, reporter_caisi_role=1, reporter_program_team=0,
                     archived=0, locked=0, appointmentNo=0, encounter_type='',
                     uuid=uuid5(NAMESPACE_URL, f'fake.on/profile/{key}'))
            self.rows.append(f'INSERT INTO casemgmt_issue_notes (id,note_id) VALUES ({key},LAST_INSERT_ID());')

    def hl7(self, day, review, kind, value, units, reference):
        # The GDML reader uses PID-3 for accession and OBX-10 for status.
        accession = f'FAKE-ON-{self.n}-{day}'
        stamp = day.strftime('%Y%m%d')
        message = '\r\n'.join([
            f'MSH|^~\\&|GDML|FAKE-BIRCH|||{stamp}130000||ORU^R01|{accession}|T|2.3',
            f'PID|1||{accession}||{self.last}^{self.first}||{self.born:%Y%m%d}|{self.sex}',
            f'OBR|1|||{kind}^{kind}^FAKE^{kind}|R|{stamp}0900|{stamp}0900|||||||||'
            f'{self.provider}^FAKE-{self.surname}||||||{stamp}130000',
            f'OBX|1|NM|{kind}^{kind}|1|{value}|{units}|{reference}|N||F|F', ''])
        received = f'{day} 13:00:00'
        self.add('fileUploadCheck', id=self.n, provider_no=self.provider,
                 filename=accession+'.hl7', date_time=received)
        self.add('hl7TextMessage', lab_id=self.n, fileUploadCheck_id=self.n,
                 message=b64encode(message.encode()).decode(), type='GDML',
                 serviceName='InsideLabUploadAction', created=received)
        self.add('hl7TextInfo', lab_no=self.n, sex=self.sex, health_no='', result_status='N',
                 final_result_count=1, obr_date=f'{day} 09:00:00', priority='R',
                 requesting_client='FAKE-'+self.surname, discipline=kind, last_name=self.last,
                 first_name=self.first, report_status='F', accessionNum=accession,
                 sending_facility='FAKE-BIRCH', label=kind)
        self.add('patientLabRouting', demographic_no=self.n, lab_no=self.n, lab_type='HL7',
                 created=received, dateModified=received)
        self.add('providerLabRouting', provider_no=self.provider, lab_no=self.n, status='A',
                 timestamp=review, lab_type='HL7', mrpDemographicNo=self.n)

    def lab(self, day, review, kind, value, instruction, units, reference, indication):
        self.hl7(day, review, kind, value, units, reference)
        self.labs.append((day, review))
        result = f'{kind} {value} {units} (reference {reference} {units})'
        self.measure(day, kind, value, instruction, 'FAKE lab | ' + result)
        self.report(day, day, review, 'FAKE Birch Laboratory', f'{kind} | Final result',
                    [('Indication', indication), ('Result', result),
                     ('Accession', f'FAKE-ON-{self.n}-{day}')], 'lab')
        return result

    def consult(self, sid, sent, seen, received, review, question, findings, plan, outcome):
        self.referral = (sent, seen, received, review)
        to = f'FAKE-Aster FAKE-Consult{sid}, {SPECIALISTS[sid]}'
        sender = 'FAKE-River FAKE-' + self.surname
        identity = f'{self.name} / DOB {self.born}'
        allergies = 'Penicillin (hives)' if self.allergy == 'Penicillin' else self.allergy
        context = {
            142: 'January 2024 chest films were clear. Never smoked. Seasonal rhinitis.',
            188: ('Term infant. Right ear passed screening. Repeat left screen abnormal.'
                  if self.n == 2 else 'Please assess for conductive loss and advise on surveillance.'),
            44: 'Please advise on diagnosis and skin care for recurrent flares.',
            185: 'Please assess visual function and whether surgery would be helpful.',
            16: 'Please advise whether ambulatory monitoring is indicated.',
            186: 'Pain affects daily activity. Please advise on conservative and surgical options.',
            199: 'Please review growth and advise on the need for investigations.',
        }[sid]
        reason = f'{question} {context} Medications: {self.meds}. Allergies: {allergies}.'
        subject = f'Simulated referral | {SPECIALISTS[sid]}'
        # Structured referral forms for focused skin, eye and hearing assessments.
        # Use the native Rich Text Letter for narrative referrals.
        if sid in (44, 185, 188):
            fid = FormId.FOCUSED
            values = dict(patient=identity, sent=sent, consultant=to, reason=reason, sender=sender)
            self.add_referral('eform_data', fdid=self.n, fid=fid, form_name=FORM, subject=subject,
                     demographic_no=self.n, status=1, form_date=sent, form_time='16:45:00',
                     form_provider=self.provider, form_data=letter(**values),
                     showLatestFormOnly=0, patient_independent=0)
        else:
            fid = FormId.RTL
            paragraphs = ['FAKE Ontario training clinic | Simulation only', f'{sent} | Hamilton ON',
                          f'To {to}', f'Re: {identity}', question, context,
                          f'Medications: {self.meds}. Allergies: {allergies}.',
                          'Please send your assessment to the referring practice.',
                          f'{sender}, family medicine', 'Simulated correspondence. Do not transmit.']
            content = ''.join(f'<p>{escape(line)}</p>' for line in paragraphs)
            # saveRTL escapes markup in eform_values, then HTML serialization
            # escapes the textarea contents again in the saved form.
            body = escape(content)
            values = dict(Letter=body, subject=subject, user_id=self.provider,
                          doctor_provider_no=self.provider)
            html = '@rtl'
            for old, new in [
                    ('display: none;"></textarea>', 'display: none;">' + escape(body) + '</textarea>'),
                    ('id="subject" size="40"', f'id="subject" value="{subject}" size="40"'),
                    ('id="user_id"', f'id="user_id" value="{self.provider}"'),
                    ('id="doctor_provider_no"', f'id="doctor_provider_no" value="{self.provider}"')]:
                html = f'REPLACE({html},{quote(old)},{quote(new)})'
            self.referral_rows.append(
                'INSERT INTO eform_data (fdid,fid,form_name,subject,demographic_no,status,form_date,'
                'form_time,form_provider,form_data,showLatestFormOnly,patient_independent) VALUES '
                f"({self.n},{quote(fid)},{quote(RTL)},{quote(subject)},{self.n},1,{quote(sent)},"
                f"'16:45:00',{quote(self.provider)},{html},0,0);")
        for key, value in values.items():
            self.add_referral('eform_values', fdid=self.n, fid=fid, demographic_no=self.n,
                     var_name=key, var_value=value)
        self.add_referral('consultationRequests', requestId=self.n, referalDate=sent, serviceId=sid, specId=sid,
                 appointmentDate=seen, appointmentTime=slot(self.slots, sid, seen, 30)[0], reason=question,
                 clinicalInfo=context, currentMeds=self.meds, allergies=allergies,
                 providerNo=self.provider, demographicNo=self.n, status='4', urgency='2', sendTo='-1',
                 followUpDate=review, lastUpdateDate=review, fdid=self.n)
        self.add_referral('consultdocs', requestId=self.n, document_no=self.n, doctype='E',
                 attach_date=sent, provider_no=self.provider)
        if self.n == 1:
            # Only the previously reviewed chest film belongs in this referral.
            self.referral_rows.append(
                "INSERT INTO EFormDocs (fdid,document_no,doctype,attach_date,provider_no) "
                f"SELECT 1,document_no,'D',{quote(sent)},{quote(self.provider)} FROM document "
                "WHERE docfilename='FAKE-0001-imaging-2024-01-18.pdf';")
        self.report(seen, received, review, to, SPECIALISTS[sid] + ' | Consultation',
                    [('Referral', f'{sent} - {question}'), ('Assessment', findings), ('Plan', plan)])
        self.visit(review, 'Consultation review', f'{to} reported {findings} {plan} {outcome}')

    def check(self):
        self.add('allergies', demographic_no=self.n, entry_date=self.joined,
                 DESCRIPTION=self.allergy, reaction="Hives" if self.allergy == "Penicillin" else "", TYPECODE=0, archived=0, position=0,
                 lastUpdateDate=self.joined, providerNo=self.provider)
        days = self.visits + [d for d, _ in self.shots]
        for pair in self.labs + ([self.referral] if self.referral else []):
            if list(pair) != sorted(set(pair)) or pair[-1] not in self.visits:
                raise ValueError(f'Unreconciled result for {self.n}')
            days.extend(pair)
        if (len(set(self.visits)) != len(self.visits)
                or not max(self.born, date(2011, 8, 31)) <= self.joined == min(days)
                or max(days) > AS_OF or len(self.visits) < 3
                or len(set(self.shots)) != len(self.shots)
                or self.referral and self.referral[0] not in self.visits):
            raise ValueError(f'Invalid chronology for {self.n}')


def first(c):
    c.intake_history('Spring sneezing and itchy eyes improved with pollen avoidance. '
                     'No wheeze or previous inhaler use.')
    c.profile('Print shop worker. Cycles and has never smoked.', 'Father has high cholesterol.',
              'Seasonal rhinitis. No surgical history.')
    c.visit(c.joined, 'Intake', 'New to Hamilton. Works in a print shop, cycles to work. '
            'Never smoked. Seasonal rhinitis, no surgery, no daily medication or drug allergies. '
            'Father treated for high cholesterol. Review vaccine record.')
    c.measure(c.joined, 'BP', '122/76', 'sitting position')
    c.measure(c.joined, 'HT', 178, 'in cm')
    c.measure(c.joined, 'WT', 78, 'in kg')
    c.prevention(date(2023, 8, 10), 'Tdap')
    c.visit(date(2024, 1, 16), 'Persistent cough', 'Six weeks of cough after a cold. Afebrile, '
            'oxygen saturation 98%, chest clear. No haemoptysis or weight loss. Chest film requested.')
    c.report(date(2024, 1, 18), date(2024, 1, 18), date(2024, 1, 22),
             'FAKE Harbour Imaging', 'Chest radiographs', [('PA and lateral',
             'Lungs clear. No effusion or focal opacity. Normal heart size.')], 'imaging')
    c.visit(date(2024, 1, 22), 'Imaging review', 'Reassuring films discussed. Cough settling. '
            'Return for dyspnoea, fever or persistent cough.')
    c.visit(date(2025, 3, 3), 'Cold air symptoms', 'Cough recurred with winter cycling. '
            'No resting symptoms. Normal chest examination. Refer for spirometry and assessment.')
    c.consult(142, date(2025, 3, 3), date(2025, 4, 22), date(2025, 4, 24), date(2025, 5, 1),
              'Recurrent exertional cough in cold air. Assess for asthma.',
              'Normal spirometry without significant bronchodilator response. Nasal congestion.',
              'Try saline nasal rinses. Consider airway challenge if symptoms persist.',
              'Cough gone as weather warmed. Agreed to return if it recurs.')
    c.prevention(date(2024, 11, 6), 'Inf')
    c.rows.append("INSERT INTO preventionsExt (prevention_id,keyval,val) VALUES "
                  "(LAST_INSERT_ID(),'comments','FAKE seasonal influenza vaccination. Tolerated well.');")
    c.prevention(date(2025, 11, 4), 'Inf')
    c.visit(date(2026, 6, 2), 'Prevention', 'Now caring for infant son. Still cycling. No further cough. '
            'Discussed sleep and sharing night feeds. Lipid screen requested given family history.')
    result = c.lab(date(2026, 6, 5), date(2026, 6, 12), 'LDL', 2.6,
                   'monitor every 1-3 year', 'mmol/L', '0-3.5', 'Cardiovascular risk assessment')
    c.measure(date(2026, 6, 2), 'BP', '120/74', 'sitting position')
    c.visit(date(2026, 6, 12), 'Results', result + '. Discussed fibre intake and ongoing exercise. '
            'Review risk in primary care and offer influenza vaccine in autumn.')


    c.visit(date(2026, 8, 20), 'Telephone follow-up', 'No cough during bike rides. '
            'Reviewed return precautions for new breathing difficulty.')


def relationship(c, other, role, day, guardian=False):
    c.add('DemographicContact', facilityId=1, creator=DOC, created=day, updateDate=day,
          deleted=0, demographicNo=c.n, contactId=str(other), role=role, type=1,
          category='personal', consentToContact=int(guardian), ec='1' if guardian else '',
          active=1, mrp=0, programNo=10034)


def infant(c):
    c.intake_history('Born at 39 weeks on 2026-01-12, weight 3.42 kg. Feeding established. '
                     'Right ear passed screening. Left ear requires repeat testing.',
                     'FAKE Lakeshore Birth Centre')
    c.profile('Lives with parents. Breastfed.', 'Father has seasonal rhinitis.',
              'Term infant. Birth weight 3.42 kg.')
    c.meds = 'Vitamin D 400 IU daily'
    relationship(c, 1, 'Father', c.joined, True)
    c.visit(c.joined, 'Newborn visit', 'Term birth at 39 weeks, 3.42 kg. Home with parents. '
            'Breastfeeding at least eight times daily. Normal urine and stool output. '
            'No known drug allergies. Vitamin D 400 IU daily. Reviewed safe sleep and urgent fever assessment.')
    c.measure(c.joined, 'WT', 3.26, 'in kg')
    c.measure(c.joined, 'HT', 50, 'in cm')
    c.report(date(2026, 1, 16), date(2026, 1, 22), date(2026, 1, 26),
             'FAKE Provincial Newborn Laboratory', 'Newborn screen',
             [('Dried blood spot', 'Screen negative. No repeat specimen requested.')], 'lab')
    c.visit(date(2026, 1, 26), 'Weight check', 'Above birth weight. Newborn metabolic screen '
            'reported negative. Left ear referred twice on hearing screen. Arrange diagnostic audiology with ENT.')
    c.measure(date(2026, 1, 26), 'WT', 3.57, 'in kg')
    c.consult(188, date(2026, 1, 26), date(2026, 2, 18), date(2026, 2, 19), date(2026, 2, 23),
              'Left ear did not pass repeat newborn hearing screen. Please assess.',
              'Normal otoscopy and diagnostic auditory brainstem responses in both ears.',
              'Monitor response to sound and subsequent speech development.',
              'Father informed by phone. No additional testing planned unless concerns arise.')
    for month, kg, cm, head, story in [
        (3, 5.4, 57, 39, 'Social smile, follows faces. Reviewed tummy time and vaccine reactions.'),
        (5, 6.8, 63, 41, 'Laughs and reaches for toys. Responds to voices. Discussed rolling and fall prevention.'),
        (7, 7.9, 68, 43, 'Sits supported and babbles. Introduce iron-rich foods and common allergens safely. '
                         'Book influenza series in autumn and return for nine-month review.')]:
        day = date(2026, month, 13)
        c.visit(day, f'{month-1} month visit', f'Head circumference {head} cm. Growth tracking. '
                + story + ' Immunizations given with parental consent.')
        c.measure(day, 'WT', kg, 'in kg')
        c.measure(day, 'HT', cm, 'in cm')
        c.prevention(day, 'DTaP-IPV-Hib')
        if month != 7:
            c.prevention(day, 'Pneu-C-15')
            c.prevention(day, 'Rota-1')


# Synthetic story fragments. Each referral bundles the question, specialist
# impression, recommendation and the response at the primary care follow-up.
EAR = (188, 'Persistent middle ear effusion after several colds. Check hearing.',
       'Effusions have cleared. Hearing within expected range.',
       'Recheck if speech or hearing concerns develop.', 'Caregiver reports better response to quiet sounds.')
SKIN = (44, 'Recurrent itchy patches in elbow creases despite fragrance avoidance.',
        'Mild flexural eczema without secondary infection.',
        'Use thick emollient after bathing and avoid scented soap.', 'Less scratching with regular skin care.')
EYE = (185, 'Glare affects evening vision despite updated glasses. Assess lens opacity.',
       'Early bilateral cataracts. Retinal exam reassuring.',
       'Defer surgery and repeat eye exam in one year.', 'Has help with evening transport and understands the review plan.')
HEART = (16, 'Brief palpitations without syncope or chest pain. Resting ECG in sinus rhythm.',
         'Ambulatory monitor shows isolated atrial ectopy without sustained arrhythmia.',
         'Reduce caffeine and return for exertional symptoms or syncope.', 'Episodes less frequent on decaf.')
KNEE = (186, 'Medial knee pain on stairs persists after home exercises.',
        'Mild degenerative changes. Stable joint without effusion.',
        'Continue quadriceps strengthening. No operative indication.', 'Stairs easier with physiotherapy.')
GROWTH = (199, 'Family concerned about height compared with peers. Please review growth trajectory.',
          'Proportionate growth without evidence of faltering.',
          'Plot height in six months.', 'Family reassured. Growth check arranged.')

# Visit reason, initial assessment, follow-up, laboratory test if indicated.
BACK = ('Back strain', 'Mechanical lumbar pain after lifting. Normal strength and sensation. '
        'No bladder change or fever. Stay active as tolerated and review red flags.',
        'Back to usual activities. Reviewed safe lifting.', None)
SLEEP = ('Sleep onset difficulty', 'Late screens and irregular bedtime. No snoring or daytime sleep attacks. '
         'Trial a consistent bedtime with screens off beforehand.',
         'Falling asleep more readily with a predictable routine.', None)
FATIGUE = ('Low energy', 'Fatigue without bleeding or weight loss. Check haemoglobin and review sleep.',
           'Energy improved with regular sleep. Reassess if fatigue returns.', 'Hb')
BOWEL = ('Constipation', 'Hard stools without bleeding or abdominal tenderness. Increase fluids and dietary fibre.',
         'Regular soft stools now. Continue current routine.', None)
URI = ('Upper respiratory infection', 'Runny nose and mild cough. Drinking well, lungs clear. '
       'Supportive care. Return for difficult breathing or poor intake.',
       'Cough resolved. Appetite back to baseline.', None)
THYROID = ('Cold intolerance', 'New cold sensitivity. No goitre. Check thyroid function.',
           'Symptoms settling. No thyroid medication indicated.', 'TSH')
RISK = ('Risk review', 'Reviewed activity, diet and blood pressure. Check lipid profile for risk assessment.',
        'Discussed replacing saturated fats with unsaturated fats. Continue regular walking.', 'LDL')
ANKLE = ('Ankle sprain', 'Inversion injury. Weight bearing with no bony tenderness. '
         'Compression and gentle range of motion advised.', 'Walking comfortably. Gradually resume sport.', None)


def routine(c, day, rng):
    age = years(day, c.born)
    if age < 5:
        story = rng.choice(['Language progressing. Read together daily and arrange dental care.',
                            'Active play daily. Discussed car seat use and water safety.',
                            'Growth follows previous curve. Reviewed choking hazards and bedtime routines.'])
    elif age < 13:
        story = rng.choice(['Doing well in class. Reviewed helmet fit and safe cycling.',
                            'Discussed screen breaks, sleep duration and activity after school.',
                            'Regular dental visits. Vision and hearing concerns denied.'])
    elif age < 18:
        story = rng.choice(['Private discussion offered. Mood stable and no vaping reported.',
                            'Reviewed sleep, peer support and sports safety. No concussion history.',
                            'School going well. Discussed consent and confidential care.'])
    elif age < 65:
        story = rng.choice(['Reviewed activity goals and sleep quality. Agreed to add a walk after lunch.',
                            'Mood stable. Reviewed sun protection and changing moles.',
                            'Discussed dietary sodium and home blood pressure technique.',
                            'Reviewed family history and occupational ergonomics. No new concerns.'])
    else:
        story = rng.choice(['No recent falls. Reviewed footwear, railings and home lighting.',
                            'Independent with meals and shopping. Discussed advance care wishes.',
                            'Reviewed medication list, hearing and vision. No new functional limits.',
                            'Discussed balance exercises and dietary calcium. No interval fractures.'])
    c.visit(day, 'Interval review', story)


def primary_care(c, rng):
    age = years(c.joined, c.born)
    if age < 18:
        background = rng.choice(['Term delivery. No admissions. Lives with family in a smoke-free home.',
                                 'Uncomplicated early development. Lives with parents and an older sibling.',
                                 'Born at 38 weeks. Milestones on track. No previous surgery.'])
    elif age < 65:
        background = rng.choice(['Lives alone and works in retail. Never smoked. Prior appendectomy.',
                                 'Shares a home with family. Works in food service. No prior surgery.',
                                 'Works in an office. Commutes by bus. No tobacco use. Seasonal rhinitis.',
                                 'Works in a warehouse. Walks a dog daily. Previous wrist fracture healed.'])
    else:
        background = rng.choice(['Retired teacher, lives with partner. Remote cholecystectomy.',
                                 'Retired machinist, lives independently. Former smoker. Uses reading glasses.',
                                 'Retired clerk, lives near family. Uses one hearing aid. No prior surgery.'])
    family = rng.choice(['Maternal history of migraine.', 'Father has hypertension.',
                         'Sibling has asthma.', 'No known early cardiac disease in family.',
                         'Grandparent had type 2 diabetes.'])
    if c.n % 11 == 0:
        c.allergy = 'Penicillin'
    allergy = 'Penicillin caused hives.' if c.allergy == 'Penicillin' else 'No known drug allergies.'
    hypertensive = age >= 50 and rng.random() < (0.58 if age >= 65 else 0.27)
    if hypertensive:
        c.meds = 'Amlodipine 5 mg daily'
    history = 'Established hypertension. Continue amlodipine 5 mg daily.' if hypertensive else 'No regular medications.'
    if hypertensive:
        previous = ('Hypertension already treated with amlodipine 5 mg daily. '
                    f'Last reported office pressure {122+c.n%10}/{70+c.n%9} mmHg. No ankle swelling.')
    elif age < 18:
        previous = ['Hearing check reassuring after an ear infection. No persistent ear pain.',
                    'Mild dry skin settled with moisturizer. No skin infection.',
                    'Routine developmental review was reassuring. No feeding problems.'][c.n % 3]
    elif 'appendectomy' in background:
        previous = 'Appendectomy before transfer. Recovery uncomplicated. No ongoing abdominal symptoms.'
    elif 'wrist' in background:
        previous = 'Previous wrist fracture treated with a cast. Full motion returned after exercises.'
    elif 'rhinitis' in background:
        previous = 'Seasonal nasal symptoms in spring. Saline rinses were helpful.'
    elif 'cholecystectomy' in background:
        previous = 'Postoperative review after cholecystectomy. Wounds healed and biliary pain resolved.'
    elif 'hearing aid' in background:
        previous = 'Audiology follow-up. One hearing aid fitted and useful in conversation.'
    elif 'Former smoker' in background:
        previous = 'Reviewed smoking cessation. Remained abstinent without medication.'
    else:
        previous = ['Mechanical neck pain improved with stretching. No arm symptoms.',
                    'Minor ankle sprain treated with a brace. Returned to usual activity.',
                    'Intermittent heartburn resolved after avoiding late meals. No dysphagia.'][c.n % 3]
    c.intake_history(previous)
    c.profile(background, family, history + ' ' + allergy)
    c.visit(c.joined, 'New patient', f'{background} {family} {allergy} {history} '
            'Reviewed immunization record and agreed on follow-up.')
    if age >= 18:
        height = rng.randint(155, 181) if c.sex == 'F' else rng.randint(162, 190)
        c.measure(c.joined, 'HT', height, 'in cm')
        c.measure(c.joined, 'WT', round(rng.uniform(20, 30) * (height/100)**2, 1), 'in kg')
    day = c.joined
    while day <= AS_OF:
        a = years(day, c.born)
        if day != c.joined:
            if hypertensive:
                c.visit(day, 'Hypertension review', rng.choice([
                    'Home readings stable. No ankle swelling. Continue amlodipine and review in six months.',
                    'No dizziness on standing. Reviewed low sodium choices and continued current dose.',
                    'Adherence confirmed. No exertional symptoms. Maintain treatment and record home readings.']))
            else:
                routine(c, day, rng)
        if a >= 18:
            systolic = rng.randint(119, 132) if hypertensive else rng.randint(108, 128)
            c.measure(day, 'BP', f'{systolic}/{rng.randint(66, 80)}', 'sitting position')
        elif a >= 1:
            # Consistent centile within a chart, with growth slowing after puberty.
            y = (day-c.born).days/365.25
            height = min(168 + (c.n % 9), 75 + 6.1*(y-1) + min(6, (y-1)*3) + c.n%7 - 3)
            c.measure(day, 'HT', round(height, 1), 'in cm')
            c.measure(day, 'WT', round((16 + max(0, y-7)*0.46)*(height/100)**2, 1), 'in kg')
        interval = 175 if hypertensive or a < 4 else 360 if a < 18 or a >= 65 else 470
        day = c.next_visit(day + rng.randint(interval-30, interval+30)*DAY)

    if hypertensive:
        # Reconciled continuing medication, not a single multi-year prescription.
        last_review = c.visits[-1]
        c.add('drugs', provider_no=c.provider, demographic_no=c.n, rx_date=last_review,
              written_date=last_review, create_date=last_review, end_date=last_review + 364*DAY,
              customName='Amlodipine 5 mg', special='Amlodipine 5 mg by mouth once daily',
              long_term=1, non_authoritative=1, position=0, lastUpdateDate=last_review, dispenseInternal=0)

    # One recent problem with documented resolution. Referrals occur only
    # where clinically indicated, and are distributed across the panel.
    start = c.next_visit(AS_OF - rng.randint(88, min(390, (AS_OF-c.joined).days-10))*DAY)
    a = years(start, c.born)
    if a < 5:
        options = [URI, BOWEL, SLEEP, EAR, SKIN]
    elif a < 13:
        options = [URI, BOWEL, SLEEP, ANKLE, FATIGUE, SKIN, GROWTH]
    elif a < 18:
        options = [FATIGUE, SKIN, ANKLE, SLEEP, URI]
    elif a < 40:
        options = [FATIGUE, BACK, THYROID, SLEEP, ANKLE, HEART, SKIN]
    elif a < 65:
        options = [RISK, THYROID, BACK, FATIGUE, HEART, SKIN, KNEE]
    else:
        options = [EYE, KNEE, HEART, BOWEL, FATIGUE, THYROID]
    episode = rng.choice(options)
    review = c.next_visit(start + rng.randint(16, 28)*DAY)
    if isinstance(episode[0], int):
        sid, question, findings, plan, outcome = episode
        c.visit(start, SPECIALISTS[sid] + ' referral', question + ' Referral sent (simulation).')
        seen = weekday(start + rng.randint(30, 62)*DAY)
        received = weekday(seen + rng.randint(1, 5)*DAY)
        review = c.next_visit(received + rng.randint(3, 12)*DAY)
        c.consult(sid, start, seen, received, review, question, findings, plan, outcome)
    else:
        reason, assessment, response, test = episode
        c.visit(start, reason, assessment)
        if test:
            specs = {'Hb': (rng.randint(136, 149) if a >= 16 else rng.randint(122, 135),
                            'in g/L', 'g/L', '135-175' if a >= 16 and c.sex == 'M' else '120-155'),
                     'TSH': (round(rng.uniform(1, 3.5), 2), 'null', 'mIU/L', '0.4-4.0'),
                     'LDL': (round(rng.uniform(1.8, 3.2), 1), 'monitor every 1-3 year', 'mmol/L', '0-3.5')}
            result = c.lab(weekday(start+4*DAY), review, test, *specs[test], reason)
            response = result + '. ' + response
        c.visit(review, reason + ' follow-up', response)

    for year in range(c.joined.year, 2026):
        autumn = weekday(date(year, 11, rng.randint(1, 25)))
        if autumn >= c.joined and (year == 2025 or rng.random() < .65):
            c.prevention(autumn, 'Inf')
    for months, kinds in [(12, ['MMR', 'Men-C-C', 'Pneu-C-13']),
                          (15, ['Var']), (18, ['DTaP-IPV-Hib'])]:
        year, month = divmod(c.born.month-1+months, 12)
        day = weekday(date(c.born.year+year, month+1, min(c.born.day, 28)) + 12*DAY)
        if c.joined <= day <= AS_OF:
            for kind in kinds:
                if kind == 'Pneu-C-13' and day.year >= 2025:
                    kind = 'Pneu-C-15'
                c.prevention(day, kind)
    for birthday, types in [(4, ['MMR-Var', 'Tdap-IPV']), (14, ['Tdap']), (65, ['RZV'])]:
        day = weekday(date(c.born.year+birthday, c.born.month, min(c.born.day, 28)) + 21*DAY)
        if c.joined <= day <= AS_OF and (birthday != 65 or date(2021, 1, 1) <= day <= AS_OF-75*DAY):
            for kind in types:
                c.prevention(day, kind)
            if birthday == 65:
                c.prevention(weekday(day+70*DAY), 'RZV')
    if c.age >= 65 and years(date(2026, 1, 1), c.born) >= 65 and c.n % 3:
        c.prevention(weekday(date(2026, 2, rng.randint(2, 24))), 'Pneu-C-20')
    if not c.shots:
        c.prevention(c.joined, 'PHV')


def screening(c, rng):
    # Record only accepted screening, with its result and review, never a
    # completed prevention for a test that was merely offered.
    day = weekday(AS_OF - rng.randint(28, min((AS_OF-c.joined).days-8, 300))*DAY)
    age = years(day, c.born)
    choices = []
    if 50 <= age <= 74:
        choices.append(('FOBT', 'FIT', 'No occult blood detected.', 'Repeat FIT in two years if eligible.'))
        if c.sex == 'F':
            choices.append(('MAM', 'Screening mammogram', 'BI-RADS 1. No suspicious finding.',
                            'Return to routine screening in two years if eligible.'))
    if c.sex == 'F' and 25 <= age <= 64:
        choices.append(('HPV-CERVIX', 'Cervical screening', 'High-risk HPV not detected.',
                        'Review eligibility for repeat screening in five years.'))
    if not choices or rng.random() < .25:
        return
    kind, title, result, plan = rng.choice(choices)
    received = weekday(day+7*DAY)
    review = c.next_visit(received+4*DAY)
    c.prevention(day, kind)
    c.rows.append("INSERT INTO preventionsExt (prevention_id,keyval,val) VALUES "
                  f"(LAST_INSERT_ID(),'comments',{quote(result)});")
    c.report(day, received, review, 'FAKE Lakeside Screening', title,
             [('Result', result), ('Recommendation', plan)], 'screening')
    c.visit(review, title, f'Average-risk screening result reviewed with patient. {result} {plan}')


def household(c, adults):
    if c.age >= 18:
        adults.append((c.n, c.born, c.joined))
        return
    for entry in adults:
        n, born, joined = entry
        if 23 <= years(c.born, born) <= 40:
            adults.remove(entry)
            day = max(joined, c.joined)
            relationship(c, n, 'Parent', day, True)
            c.add('DemographicContact', facilityId=1, creator=DOC, created=day, updateDate=day,
                  deleted=0, demographicNo=n, contactId=str(c.n), role='Child', type=1,
                  category='personal', consentToContact=0, active=1, mrp=0, programNo=10034)
            return
    raise ValueError(f'No suitable guardian for chart {c.n}')


def build(folder, limit, split=False):
    referrals = []
    slots = Counter()
    adults = []
    folder.mkdir(parents=True, exist_ok=True)
    if any(folder.iterdir()):
        raise ValueError('Choose an empty output directory to avoid stale reports')
    # A standalone export must carry the same notices as the source tree.
    (folder / 'LICENSES').mkdir()
    name = 'AGPL-3.0-or-later.txt'
    copyfile(ROOT / 'LICENSES' / name, folder / 'LICENSES' / name)
    copyfile(HERE / 'training.toml', folder / 'REUSE.toml')
    header = (HERE / 'clinic-header.sql').read_text(encoding='utf-8')
    with (folder / 'clinic.sql.partial').open('w', encoding='utf-8') as out:
        out.write(header)
        print(*setup(split), sep=chr(10), file=out)
        for n, born, sex in roster(limit):
            if n == 1:
                c = Chart(n, born, sex, date(2023, 7, 25), folder, slots)
                first(c)
                if limit >= 2:
                    relationship(c, 2, 'Son', date(2026, 1, 15))
            elif n == 2:
                c = Chart(n, born, sex, date(2026, 1, 15), folder, slots)
                infant(c)
            else:
                rng = random.Random(n)
                earliest = max(date(2011, 9, 1), born + 370*DAY)
                latest = min(AS_OF - 180*DAY, date(2025, 10, 15))
                joined = weekday(earliest + rng.randint(0, max(0, (latest-earliest).days))*DAY)
                c = Chart(n, born, sex, joined, folder, slots)
                primary_care(c, rng)
                screening(c, rng)
                household(c, adults)
            c.check()
            print(*c.rows, sep=chr(10), file=out)
            referrals.extend(c.referral_rows)
        if not split:
            print(*form_setup(), *referrals, sep='\n', file=out)
        print('COMMIT;', file=out)
    if split:
        # The Debian loader installs native forms between the provincial
        # artifact and the Ontario-only companion. Never run DDL mid-transaction.
        with (folder / 'referrals.sql').open('w', encoding='utf-8') as forms:
            forms.write(header)
            print('START TRANSACTION;', *form_setup(), *referrals, 'COMMIT;', sep='\n', file=forms)
    (folder / 'clinic.sql.partial').rename(folder / 'clinic.sql')


if __name__ == '__main__':
    args = argparse.ArgumentParser()
    args.add_argument('folder', type=Path)
    args.add_argument('--limit', type=int, default=3000, choices=range(1, 3001), metavar='N')
    args.add_argument('--split', action='store_true',
                      help='write referrals.sql separately for the two-stage installer')
    opts = args.parse_args()
    build(opts.folder, opts.limit, opts.split)
