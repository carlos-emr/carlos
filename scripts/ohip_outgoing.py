#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Read-only, offline Ontario V03 outgoing claim checks for solo physicians.

Use python3 -I scripts/ohip_outgoing.py FILE_OR_DIRECTORY
Keep even counts and record positions local. No network, database or external modules.
Ontario Interface to Health Care Systems v6.2, chapter 4, pp. 12–80
https://files.ontario.ca/moh-tech-spec-health-care-systems-manual-en-2023-06-12.pdf
"""
import argparse
from collections import Counter
from datetime import date
import hashlib
import json
import os
from pathlib import Path
import re
import stat

LIMIT = 32 * 1024 * 1024
NAME = re.compile(r"H[A-L]([0-9]{6})\.[0-9]{3}")
ARCHIVE = re.compile(r"H[A-L]\d{6}\.\d{3}(?:\.\d+)?", re.I | re.ASCII)
SLI = set(b'HDS HED HIP HOP HRP IHF OFF OTN PDF RTF'.split())
HOSPITAL = set(b'HDS HED HIP HOP HRP RTF'.split())

# §4.10, pp. 40–63, Yes columns. H985A occurs twice, H100A referral is
# marked "?", C998B/C and C999B/C expanded, T---A handled as a pattern.
# 356 explicit codes
REFERRAL = set(b"""
A005A A006A A015A A016A A020A A025A A026A A035A A036A A045A A046A A050A A055A A065A A066A A070A
A075A A076A A085A A086A A095A A096A A115A A135A A136A A145A A150A A155A A156A A160A A165A A166A
A175A A176A A180A A185A A186A A190A A191A A192A A195A A196A A197A A198A A205A A206A A215A A220A
A225A A226A A235A A236A A250A A253A A256A A265A A266A A275A A285A A286A A315A A316A A325A A330A
A332A A335A A345A A346A A355A A356A A365A A375A A385A A395A A400A A405A A415A A416A A425A A435A
A445A A446A A460A A465A A466A A470A A475A A476A A480A A485A A486A A515A A525A A545A A565A A575A
A585A A586A A595A A600A A605A A606A A615A A616A A625A A626A A635A A636A A645A A646A A655A A665A
A667A A675A A695A A735A A745A A765A A770A A775A A795A A800A A801A A802A A813A A815A A816A A835A
A845A A865A A895A A905A A911A A912A A935A A945A C005A C006A C015A C016A C025A C026A C035A C036A
C045A C046A C050A C055A C056A C065A C066A C075A C076A C085A C086A C095A C096A C097A C130A C135A
C136A C150A C155A C156A C160A C165A C166A C175A C176A C180A C185A C186A C190A C195A C196A C205A
C206A C215A C220A C223A C225A C226A C231A C235A C236A C245A C246A C255A C260A C265A C266A C275A
C285A C286A C315A C316A C325A C330A C332A C335A C345A C346A C355A C356A C365A C375A C384A C385A
C395A C400A C405A C415A C416A C425A C435A C445A C446A C460A C465A C466A C470A C475A C476A C485A
C486A C515A C525A C545A C565A C575A C585A C586A C590A C595A C600A C605A C606A C615A C616A C625A
C626A C635A C636A C645A C646A C655A C662A C665A C667A C675A C682A C695A C735A C745A C765A C770A
C775A C795A C800A C801A C802A C813A C815A C816A C835A C845A C865A C895A C905A C911A C912A C935A
C945A H055A H065A V844A V848A W025A W026A W035A W036A W045A W046A W055A W065A W066A W075A W076A
W085A W086A W095A W096A W105A W106A W130A W150A W155A W156A W160A W165A W166A W175A W176A W180A
W185A W186A W190A W196A W220A W225A W226A W231A W235A W236A W255A W265A W266A W275A W305A W306A
W310A W325A W345A W346A W355A W356A W375A W385A W395A W400A W405A W435A W445A W446A W460A W465A
W466A W515A W516A W535A W536A W565A W645A W646A W662A W667A W682A W695A W765A W770A W775A W795A
W845A W895A W911A W912A
""".split())
# 748 explicit codes
MASTER = set(b"""
A100A A933A C002A C003A C004A C005A C006A C007A C008A C009A C010A C012A C013A C014A C015A C016A
C017A C018A C019A C020A C022A C023A C024A C025A C026A C027A C028A C029A C032A C033A C034A C035A
C036A C037A C038A C039A C042A C043A C044A C045A C046A C047A C048A C049A C050A C051A C052A C053A
C054A C055A C056A C057A C058A C059A C062A C063A C064A C065A C066A C067A C068A C069A C071A C072A
C073A C074A C075A C076A C077A C078A C079A C082A C083A C084A C085A C086A C087A C088A C089A C092A
C093A C094A C095A C096A C097A C098A C099A C101A C102A C103A C104A C105A C106A C107A C108A C109A
C110A C121A C122A C123A C124A C130A C131A C132A C133A C134A C135A C136A C137A C138A C139A C142A
C143A C150A C151A C152A C153A C154A C155A C156A C157A C158A C159A C160A C161A C162A C163A C164A
C165A C166A C167A C168A C169A C172A C173A C174A C175A C176A C177A C178A C179A C180A C181A C182A
C183A C184A C185A C186A C187A C188A C189A C190A C192A C193A C194A C195A C196A C197A C198A C199A
C202A C203A C204A C205A C206A C207A C208A C209A C215A C220A C222A C223A C225A C226A C227A C229A
C231A C232A C233A C234A C235A C236A C237A C238A C239A C242A C243A C244A C245A C246A C247A C248A
C249A C250A C255A C260A C262A C263A C264A C265A C266A C268A C275A C283A C285A C286A C288A C311A
C312A C313A C314A C315A C316A C317A C318A C319A C325A C330A C332A C335A C341A C342A C343A C344A
C345A C346A C347A C348A C349A C352A C353A C354A C355A C356A C357A C358A C359A C365A C375A C384A
C385A C395A C400A C405A C411A C412A C413A C414A C415A C416A C417A C418A C419A C425A C435A C441A
C442A C443A C444A C445A C446A C447A C448A C449A C460A C461A C462A C463A C464A C465A C466A C467A
C468A C469A C470A C471A C472A C473A C474A C475A C476A C477A C478A C479A C480A C481A C482A C483A
C484A C485A C486A C487A C488A C489A C510A C511A C515A C525A C545A C565A C570A C575A C585A C586A
C590A C595A C600A C601A C602A C603A C604A C605A C606A C607A C608A C609A C611A C612A C613A C614A
C615A C616A C617A C618A C619A C621A C622A C623A C624A C625A C626A C627A C628A C629A C635A C636A
C642A C643A C644A C645A C646A C647A C648A C649A C655A C661A C662A C665A C667A C675A C680A C682A
C695A C735A C745A C760A C765A C770A C771A C775A C777A C795A C800A C801A C802A C813A C815A C816A
C835A C845A C865A C882A C895A C903A C904A C905A C911A C912A C933A C935A C945A C960A C961A C962A
C963A C964A C982A C983B C985C C987A C988B C989A C990A C991A C992A C993A C994A C995A C996A C997A
C998B C998C C999B C999C E032A E082A E083A E084A E101B E475A E515A E530A E986A G185A G254A G400A
G401A G402A G405A G406A G407A G408A G409A G412A G557A G558A G559A G600A G601A G602A G603A G604A
G610A G611A G620A G621A G790A G791A G792A H002A H003A H007A H055A H065A H100A H101A H102A H103A
H104A H105A H112A H113A H121A H122A H123A H124A H131A H132A H133A H134A H151A H152A H153A H154A
H262A H263A H267A H312A H317A H319A H960A H961A H962A H963A H964A H980A H981A H984A H985A H986A
H987A H988A H989A K061A K121A K191A K199A K705A K960A K961A K962A K963A K964A K990A K991A K992A
K993A K994A K995A K996A K997A K998A K999A R731A R766A R767A S152A S207A S752A S756A S785A S900C
T652A T657A U960A U961A U962A U963A U964A U990A U991A U992A U993A U994A U995A U996A U997A U998A
U999A V844A V848A W001A W002A W003A W004A W008A W010A W021A W022A W023A W025A W026A W028A W031A
W032A W033A W035A W036A W038A W045A W046A W055A W058A W061A W062A W063A W065A W066A W068A W071A
W072A W073A W074A W075A W076A W078A W085A W086A W095A W096A W102A W104A W105A W106A W107A W109A
W113A W121A W130A W131A W132A W133A W134A W138A W150A W151A W152A W153A W154A W155A W156A W158A
W160A W161A W162A W163A W164A W165A W166A W168A W171A W172A W173A W175A W176A W180A W181A W182A
W183A W184A W185A W186A W188A W190A W196A W220A W221A W222A W223A W224A W225A W226A W228A W231A
W232A W234A W235A W236A W237A W239A W252A W254A W255A W257A W261A W262A W265A W266A W269A W272A
W274A W275A W277A W279A W292A W294A W297A W299A W305A W306A W310A W311A W312A W313A W314A W318A
W325A W345A W346A W355A W356A W375A W385A W395A W400A W402A W404A W405A W407A W409A W419A W435A
W441A W442A W443A W444A W445A W446A W448A W460A W461A W462A W463A W464A W465A W466A W468A W510A
W511A W512A W514A W515A W516A W517A W535A W536A W562A W564A W565A W567A W645A W646A W662A W667A
W682A W695A W760A W765A W770A W771A W775A W777A W795A W842A W844A W845A W847A W849A W862A W864A
W865A W867A W869A W872A W882A W895A W903A W904A W911A W912A W960A W961A W962A W963A W964A W972A
W982A W990A W991A W992A W993A W994A W995A W996A W997A W998A W999A Z777A
""".split())
# 314 explicit codes
ADMISSION = set(b"""
A933A C002A C003A C004A C007A C008A C009A C010A C012A C013A C014A C017A C018A C019A C020A C022A
C023A C024A C027A C028A C029A C032A C033A C034A C037A C038A C039A C042A C043A C044A C047A C048A
C049A C051A C052A C053A C054A C055A C057A C058A C059A C062A C063A C064A C067A C068A C069A C071A
C072A C073A C074A C077A C078A C079A C082A C083A C084A C087A C088A C089A C092A C093A C094A C098A
C099A C113A C121A C122A C123A C124A C131A C132A C133A C134A C137A C138A C139A C142A C143A C151A
C152A C153A C154A C157A C158A C159A C161A C162A C163A C164A C167A C168A C169A C172A C173A C177A
C178A C179A C181A C182A C183A C184A C187A C188A C189A C192A C193A C194A C197A C198A C199A C202A
C203A C204A C207A C208A C209A C215A C222A C223A C227A C229A C232A C233A C234A C237A C238A C239A
C242A C243A C244A C247A C248A C249A C250A C262A C263A C264A C268A C283A C288A C311A C312A C313A
C314A C317A C318A C319A C341A C342A C343A C344A C347A C348A C349A C352A C353A C354A C357A C358A
C359A C365A C405A C411A C412A C413A C414A C417A C418A C419A C425A C441A C442A C443A C444A C447A
C448A C449A C461A C462A C463A C464A C467A C468A C469A C471A C472A C473A C474A C477A C478A C479A
C480A C481A C482A C483A C484A C487A C488A C489A C510A C511A C570A C586A C601A C602A C603A C604A
C607A C608A C609A C611A C612A C613A C614A C617A C618A C619A C621A C622A C623A C624A C627A C628A
C629A C642A C643A C644A C647A C648A C649A C661A C667A C680A C695A C760A C771A C775A C777A C795A
C800A C801A C802A C813A C815A C816A C835A C882A C903A C904A C933A C982A E082A E083A E084A E986A
G254A G600A G601A G602A G603A G604A G790A G791A G792A H312A H317A H319A K121A K191A K199A R731A
R766A R767A S152A T652A T657A W010A W102A W104A W107A W109A W168A W232A W234A W237A W252A W254A
W257A W272A W274A W277A W292A W294A W297A W402A W404A W442A W443A W512A W514A W517A W562A W564A
W567A W842A W844A W847A W849A W862A W864A W865A W867A W872A
""".split())


def numbers(ranges):
    result = set()
    for term in ranges.split():
        start, _, end = term.partition('-')
        result.update(range(int(start), int(end or start) + 1))
    return result


# §4.9 diagnostic requirements, solo providers. The Q-group rule is group-only.
DX_EXCEPT = {
    'A': numbers('330 331 332 335 338 585 960 962-964 990 994 996 998'),
    'B': {400},
    'C': numbers('101-110 330 332 335 585 903 960-964 986 987 989-997'),
    'H': numbers('1 7 112 113 261 267 350-355 400-408 960-964 980-989'),
    'K': numbers('17 18 21 35 36 38 50-56 61 112 130-132 267 269 960-964 990-999'),
    'P': numbers('1-8 16 18 20 25 30 41 42'),
    'W': numbers('10 109 239 269 279 419 903 960-964 990-999'),
}
DX_REQUIRED = {
    'E': numbers('77 78 102-359 687 985'),
    'G': numbers('390 391 395 400-402 405-407 423 424 460 461 521-523 557-559 '
                 '600-602 610 611 620 621 800-805 814 870-875 880'),
    'T': numbers('100-999'),
    'V': numbers('302-305 404-409 450 451 829 842-850'),
}
# §4.11 single-unit exceptions for B/C suffixes.
ONE_UNIT = {
    'CB': {983, 988, 998, 999}, 'CC': {985, 998, 999},
    'EB': numbers('101 400 401 450 451'),
    'EC': numbers('5 8 49 52 54-56 100 400 401 450 451 475 505'),
    'GB': numbers('176-179 249 254 261-263 265-267 286 288-292 294 296-301 '
                  '305 306 321 322 366 509 518 519'),
    'PC': {15}, 'ZB': numbers('431 434 439-443 448 449'),
}
Y_BOTH = numbers('602-689 802-889')
J_BOTH = numbers('100-399 402 403 405-408 422 425 427 428 435 438 459 462-464 '
                 '480 482 483 490-498 500-507') | Y_BOTH
ONE_UNIT.update(YB=Y_BOTH, YC=Y_BOTH, JB=J_BOTH | {894}, JC=J_BOTH | {400, 489})


def valid_day(field):
    if not field.isdigit() or len(field) != 8:
        return False
    try:
        date(int(field[:4]), int(field[4:6]), int(field[6:]))
        return True
    except ValueError:
        return False


def valid_card(field):
    if len(field) != 10 or not field.isdigit():
        return False
    total = 0
    for i, digit in enumerate(field):
        value = (digit - 48) * (2 if i % 2 == 0 else 1)
        total += value // 10 + value % 10
    return total % 10 == 0


def check_header(line, issue, info):
    hin, ver, dob = line[3:13], line[13:15], line[15:23]
    program, payee = line[31:34], line[34:35]
    if line[31:35] not in (b'HCPP', b'HCPS', b'WCBP', b'RMBP'):
        issue('unexpected_payee', 32, 35)
    if not line[3:23].strip() and program == b'HCP':
        # The file alone cannot establish eligibility for an incentive claim.
        info['possible_non_patient_claims'] += 1
        if payee != b'P':
            issue('non_patient_payee', 35, 35)
    else:
        if program == b'RMB':
            if hin.strip() or ver.strip():
                issue('reciprocal_identity_in_first_header', 4, 15)
        else:
            if not valid_card(hin):
                issue('health_number_format_or_mod10', 4, 13)
            if not re.fullmatch(rb'[A-Z]{2}| [A-Z]|[A-Z] ', ver):
                issue('version_code', 14, 15)
        if not valid_day(dob):
            issue('birth_date', 16, 23)
    if not re.fullmatch(rb'[A-Z0-9 ]{8}', line[23:31]):
        issue('account_format', 24, 31)
    for start, end, code in [(36, 41, 'referring_provider'), (54, 57, 'referring_lab')]:
        field = line[start-1:end]
        if field.strip() and not field.isdigit():
            issue(code, start, end)
    # Ministry v6.2 p. 24 specifies X/N for the four-position master number.
    if line[41:45].strip() and not line[41:45].isalnum():
        issue('master_number', 42, 45)
    if line[45:53].strip() and not valid_day(line[45:53]):
        issue('admission_date', 46, 53)
    if line[57:58] not in (b' ', b'Y'):
        issue('manual_review', 58, 58)
    sli = line[58:62]
    if sli.strip() and not sli.isdigit() and not (sli[:3] in SLI and sli[3:] == b' '):
        issue('service_location', 59, 62)
    if sli.strip() in HOSPITAL and line[41:45] in (b'    ', b'0000'):
        issue('location_requires_master', 42, 45)
    if sli.strip() in (b'HIP', b'RTF') and not line[45:53].strip():
        issue('location_requires_admission', 46, 53)
    if line[62:73].strip():
        issue('header_ooc_authorization_required', 63, 73)
    if line[73:].strip():
        issue('header_padding', 74, 79)


def check_reciprocal(line, issue):
    for start, end, pattern, code in (
        (4, 15, rb'[A-Z0-9]+ *', 'registration'),
        (16, 24, rb'[A-Z]+ *', 'last_name'),
        (25, 29, rb'[A-Z]+ *', 'first_name'),
        (30, 30, rb'[12]', 'sex'),
        (31, 32, rb'[A-Z]{2}', 'province'),
        (33, 79, rb' +', 'padding'),
    ):
        if not re.fullmatch(pattern, line[start-1:end]):
            issue('reciprocal_' + code, start, end)


def check_service(item, header, batch_day, start, issue):
    code, units, day, dx = item[:5], item[13:15], item[15:23], item[23:27]
    if item[5:7].strip() or item[37:].strip():
        issue('item_padding', start, start+37)
    if item[27:37].strip():
        issue('item_ooc_authorization_required', start+27, start+36)
    if dx.strip() and not re.fullmatch(rb'[A-Z0-9]{3}(?:[A-Z0-9]| )', dx):
        issue('diagnostic_format', start+23, start+26)
    if valid_day(day):
        if batch_day and day > batch_day:
            issue('service_after_batch_date', start+15, start+22)
        if header and valid_day(header[45:53]) and day < header[45:53]:
            issue('service_before_admission', start+15, start+22)
        if header and valid_day(header[15:23]) and day < header[15:23]:
            issue('service_before_birth', start+15, start+22)
    if not re.fullmatch(rb'[A-HJ-NP-TV-Z][0-9]{3}[ABC]', code):
        issue('service_code_format', start, start+4)
        return
    prefix, number, suffix = chr(code[0]), int(code[1:4]), chr(code[4])
    if suffix == 'A':
        requires_dx = (prefix in 'DFMNRSZ' or
                       (prefix in DX_EXCEPT and number not in DX_EXCEPT[prefix]) or
                       number in DX_REQUIRED.get(prefix, ()))
        if requires_dx and not dx.strip():
            issue('diagnosis_required', start+23, start+26)
    elif units == b'01' and prefix != 'X' and number not in ONE_UNIT.get(prefix+suffix, ()):
        issue('suffix_requires_multiple_units', start+13, start+14)
    if not header:
        return
    if code in REFERRAL and header[35:41] in (b'      ', b'000000'):
        issue('service_requires_referral', start, start+4)
    if (code in MASTER or prefix in 'CHW' or (prefix == 'T' and suffix == 'A')) and (
            header[41:45] in (b'    ', b'0000')):
        issue('service_requires_master', start, start+4)
    if code in ADMISSION and not header[45:53].strip():
        issue('service_requires_admission', start, start+4)
    if header[31:34] == b'WCB' and prefix in 'TV':
        issue('wcb_excluded_service', start, start+4)
    if header[53:57].strip() and (prefix != 'L' or suffix != 'A' or number == 700):
        issue('referred_laboratory_code', start, start+4)


def inspect_claims(raw, spec=False, *, details=None, filename=None):
    """Return unique review codes, counts and raw cents, even for rejected files.

    Raw amounts can be partial. Only use totals from files without findings
    for reporting, as inventory() does. The synthetic test also compares raw
    cents before and after correcting the two known framing differences.

    spec=False retains the legacy structural inventory API. The CLI defaults
    to the physician profile. Optional details contain positions only.
    """
    errors, info = set(), Counter()
    line_no = 0

    def issue(code, first=None, last=None):
        errors.add(code)
        if details is not None:
            if len(details) < 100:
                entry = dict(issue=code, record=line_no)
                if first is not None:
                    entry['columns'] = [first, last]
                details.append(entry)
            elif len(details) == 100:
                details.append(dict(issue='details_truncated'))

    name = NAME.fullmatch(filename) if filename is not None else None
    if filename is not None and not name:
        issue('filename_format')
    if raw.endswith((b'\x1a', b'\x04')):
        raw = raw[:-1]
    else:
        info['files_without_eof_marker'] += 1
        if spec:
            issue('missing_eof_marker')
    if not raw.endswith((b'\r', b'\n')):
        info['files_without_final_separator'] += 1
    if re.search(rb'(?<!\r)\n', raw):
        info['files_with_lf_only_separators'] += 1
    if spec and (info['files_without_final_separator'] or info['files_with_lf_only_separators']):
        issue('missing_record_cr')

    active = needs_r = False
    batch_day = header = None
    h = r = t = services = cents = 0
    provider = None
    # Iterate without allocating a list for millions of empty records in a corrupt file.
    for match in re.finditer(rb'[^\r\n]*(?:\r\n?|\n|\Z)', raw):
        if match.start() == len(raw):
            break
        line_no += 1
        line = match.group().rstrip(b'\r\n')
        if len(line) != 79:
            issue('record_width')
            continue
        if not re.fullmatch(rb'[ -~]{79}', line):
            issue('non_ascii_or_control')
            continue
        kind = line[:3]
        if spec and line.upper() != line:
            issue('lowercase_character')
        if needs_r and kind != b'HER':
            issue('missing_reciprocal_header')
            needs_r = False
        if kind in (b'HEH', b'HEE', b'HEB') and header and not services:
            issue('claim_without_service')
        if kind == b'HEB':
            if active:
                issue('missing_trailer')
            h = r = t = services = 0
            header = None
            active = True
            info['batches'] += 1
            batch_day = line[7:15] if valid_day(line[7:15]) else None
            if line[3:6] != b'V03' or not line[7:19].isdigit() or batch_day is None:
                issue('batch_header', 4, 19)
            if spec and line[6:7] != b' ' and not line[6:7].isalpha():
                issue('office_format', 7, 7)
            if spec and line[19:25] != b'000000':
                issue('operator_not_zero_filled', 20, 25)
            if spec and line[37:].strip():
                issue('batch_padding', 38, 79)
            if not line[29:37].isdigit() or (spec and line[29:35] == b'000000'):
                issue('provider_fields', 30, 37)
            if line[25:29] != b'0000':
                info['non_solo_batches'] += 1
                if spec:
                    issue('outside_solo_profile', 26, 29)
            if spec and provider and line[29:35] != provider:
                issue('different_solo_provider', 30, 35)
            provider = line[29:35]
            if name and name[1].encode('ascii') != provider:
                issue('filename_provider_mismatch', 30, 35)
            continue
        if not active:
            issue('outside_batch')
            continue
        if kind == b'HEH':
            h += 1
            header = line
            services = 0
            needs_r = line[31:34] == b'RMB'
            if line[31:34] not in (b'HCP', b'RMB', b'WCB'):
                issue('unexpected_program', 32, 34)
            if spec:
                check_header(line, issue, info)
            if not line[23:31].isdigit():
                info['claims_without_numeric_account'] += 1
        elif kind == b'HER':
            if not needs_r:
                issue('unexpected_reciprocal_header')
            needs_r = False
            r += 1
            if spec:
                check_reciprocal(line, issue)
        elif kind == b'HET':
            if not header:
                issue('item_without_header')
            t += 1
            for offset in (3, 41):
                item = line[offset:offset+38]
                if offset == 41 and not item.strip():
                    continue
                services += 1
                info['service_lines'] += 1
                fee, units = item[7:13], item[13:15]
                if spec:
                    check_service(item, header, batch_day, offset+1, issue)
                if not fee.isdigit() or not units.isdigit() or units == b'00':
                    issue('fee_or_units', offset+8, offset+15)
                else:
                    cents += int(fee)  # The field already contains the line total.
                    if spec and int(fee) > 500000:
                        issue('fee_above_v62_limit', offset+8, offset+13)
                    if spec and int(fee) % int(units):
                        issue('uneven_unit_fee', offset+8, offset+15)
                if not item[:5].strip() or not valid_day(item[15:23]):
                    issue('service_code_or_date', offset+1, offset+23)
        elif kind == b'HEE':
            if not h:
                issue('empty_batch')
            if line[3:16] != f'{h:04d}{r:04d}{t:05d}'.encode('ascii'):
                issue('trailer_counts', 4, 16)
            if line[16:].strip():
                issue('trailer_padding', 17, 79)
            info.update(claims=h, reciprocal_headers=r, item_records=t)
            active = False
            header = None
        else:
            issue('unknown_record', 1, 3)
    if active:
        issue('missing_trailer')
    if not info['batches']:
        issue('missing_batch')
    return errors, info, cents


def inventory(root, local_totals=False, spec=False, *, check_name=False, details=None):
    counts, issues, accepted, seen = Counter(), Counter(), Counter(), set()
    total = 0

    def unreadable(_):
        counts['unreadable'] += 1

    def candidates():
        if root.is_symlink():
            unreadable(None)
        elif root.is_dir():
            for base, _, files in os.walk(root, onerror=unreadable, followlinks=False):
                for name in files:
                    yield Path(base, name), False
        else:
            yield root, True

    for path, explicit in candidates():
        try:
            meta = path.lstat()
            if not stat.S_ISREG(meta.st_mode) or (
                    not explicit and path.suffix.lower() in ('.htm', '.html')):
                counts['ignored'] += 1
                continue
            with path.open('rb') as f:
                start = f.read(3)
                if not explicit and start != b'HEB' and not ARCHIVE.fullmatch(path.name):
                    counts['ignored'] += 1
                    continue
                data = start + f.read(LIMIT - len(start) + 1)
        except OSError as exc:
            unreadable(exc)
            continue
        if len(data) > LIMIT:
            counts['oversize'] += 1
            continue
        # Name checks require inspecting every copy under its own name.
        digest = hashlib.sha256(data).digest()
        if not check_name and digest in seen:
            counts['exact_copies_skipped'] += 1
            continue
        errors, info, cents = inspect_claims(
            data, spec=spec, details=details, filename=path.name if check_name else None)
        if errors:
            issues.update(errors)
            counts['review'] += 1
        elif digest in seen:
            counts['exact_copies_skipped'] += 1
        else:
            counts['structure_ok'] += 1
            accepted.update(info)
            total += cents
        # A rejected filename must not prevent a later valid copy from counting.
        if not check_name or not errors:
            seen.add(digest)
    result = dict(files=dict(counts), issues_by_file=dict(issues), structurally_accepted=dict(accepted))
    result['profile'] = 'Ontario v6.2 solo physician' if spec else 'structural inventory only'
    if local_totals:
        result['local_only_submitted_cents'] = total
    if details is not None:
        result['local_only_details'] = details
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('path', type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument('--spec', action='store_true', help='Use the v6.2 physician profile (default)')
    mode.add_argument('--structure-only', action='store_true', help='Tolerate legacy framing and skip field rules')
    parser.add_argument('--check-name', action='store_true', help='Check solo filename and provider on each copy')
    parser.add_argument('--local-details', action='store_true', help='First 100 locations for a single file')
    parser.add_argument('--local-totals', action='store_true', help='Include confidential accepted cents')
    args = parser.parse_args()
    try:
        if args.local_details and not args.path.is_file():
            parser.error('Record locations require a single regular file.')
        result = inventory(args.path, args.local_totals, spec=not args.structure_only,
                           check_name=args.check_name, details=[] if args.local_details else None)
    except (OSError, ValueError):
        parser.error('Unable to read input. Check the local path and permissions.')
    print(json.dumps(result, indent=2, sort_keys=True))
    files = result['files']
    return int(not files.get('structure_ok') or any(files.get(k) for k in ('review', 'oversize', 'unreadable')))


if __name__ == '__main__':
    raise SystemExit(main())
