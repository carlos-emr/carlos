#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Record every difference between the base SIG parser and the current one as a named rule.

Reads two dumps written by ``SigPinnedOutputUnitTest`` with ``-Dcarlos.sig.dumpTo=<path>``: one from
the base parser (``RxUtil`` at the 2026.08 base commit) and one from the current tree. Each line is
``input<TAB>=><TAB>fields``. Each changed answer of a differing row must be explained by a rule
whose wording and change tests match the row and whose stated effect on that answer holds (see
``classify``); the row is claimed by the first rule that explains one of its answers. The ledger
carries a digest of each rule's claimed rows. ``--write`` regenerates the ledger document;
``--check`` exits 1 when a differing row is left unclassified or when the document differs from a
fresh one (a changed claimed row changes a digest). Standard library only.
"""
import argparse
import hashlib
import re
import sys
from pathlib import Path

FIELDS = ('min max ex exmin meth route freq dur durSpec prn qty unitName viol sites clar '
          'findDur whole').split()
INPUT_FIELDS = ('sig', 'form', 'dosage', 'unit', 'unitName', 'quantity', 'route', 'customNote')
DOSE = ('min', 'max', 'ex', 'exmin')
EXAMPLES_PER_RULE = 3
DOCUMENT_TITLE = 'SIG parser: behaviour changes from the 2026.08 base parser'


class Row:
    """One input with the base and current answers, and the set of fields that differ."""

    def __init__(self, raw_input, base, now):
        self.raw_input = raw_input
        parts = raw_input.rsplit('\t', len(INPUT_FIELDS) - 1)
        if len(parts) != len(INPUT_FIELDS):
            raise ValueError('Input has fewer than %d fields: %r' % (len(INPUT_FIELDS), raw_input))
        self.input = dict(zip(INPUT_FIELDS, parts))
        self.sig = self.input['sig']
        self.form = self.input['form']
        self.base = base
        self.now = now
        self.changed = frozenset(name for name in FIELDS if base[name] != now[name])

    def dose_read(self, side):
        return parse_number(side['max']) > 0

    def number(self, side, name):
        return parse_number(side[name])


def parse_number(text):
    try:
        return float(text)
    except ValueError:
        return 0.0


def parse_fields(line):
    """Splits ``name=value`` fields; values may hold spaces, so each `` name=`` marker is found in order."""
    starts = []
    position = 0
    for index, name in enumerate(FIELDS):
        marker = name + '=' if index == 0 else ' ' + name + '='
        found = line.find(marker, position)
        if found < 0 or (index == 0 and found != 0):
            raise ValueError('Field %s missing from %r' % (name, line))
        starts.append((name, found, found + len(marker)))
        position = found + len(marker)
    fields = {}
    for index, (name, _, value_start) in enumerate(starts):
        value_end = starts[index + 1][1] if index + 1 < len(starts) else len(line)
        fields[name] = line[value_start:value_end]
    return fields


def read_dump_lines(lines, source='dump'):
    """Parses dump lines into ``(input, answers)`` pairs; blank lines are skipped."""
    rows = []
    for number, line in enumerate(lines, 1):
        line = line.rstrip('\n')
        if not line:
            continue
        if '\t=>\t' not in line:
            raise ValueError('%s:%d has no "\\t=>\\t" separator' % (source, number))
        raw_input, fields = line.rsplit('\t=>\t', 1)
        rows.append((raw_input, parse_fields(fields)))
    return rows


def read_dump(path):
    with open(path, encoding='utf-8') as dump:
        return read_dump_lines(dump, path)


def pair_rows(base_rows, now_rows):
    if len(base_rows) != len(now_rows):
        raise ValueError('The dumps differ in length: %d base, %d now' % (len(base_rows), len(now_rows)))
    rows = []
    for index, ((base_input, base), (now_input, now)) in enumerate(zip(base_rows, now_rows), 1):
        if base_input != now_input:
            raise ValueError('Line %d has different inputs in the two dumps' % index)
        rows.append(Row(base_input, base, now))
    return rows


def words(pattern):
    return re.compile(pattern, re.IGNORECASE)


RULES = []


def rule(rule_id, title, reason, issue, feature, signature, effects):
    """Declares a rule. Rules are tried in declaration order.

    ``feature`` tests the input wording the title names and ``signature`` tests the change in the
    answers the title names; a rule matches a row when both hold. ``effects`` maps each answer the
    rule may change to a test of the effect the title names on that answer (for example "no
    frequency": the current frequency is blank). A changed answer is explained only by a matching
    rule whose effect on that answer holds, so an unrelated change to an answer a rule may touch is
    not absorbed.
    """
    RULES.append({'id': rule_id, 'title': title, 'reason': reason, 'issue': issue,
                  'feature': feature, 'signature': signature, 'effects': dict(effects)})


def explained_fields(entry, row):
    """The changed answers that ``entry`` explains on ``row``: none unless it matches the row."""
    if not (entry['feature'](row) and entry['signature'](row)):
        return frozenset()
    return frozenset(name for name in row.changed
                     if name in entry['effects'] and entry['effects'][name](row))


def classify(rows):
    """Returns ``(claims, shared, unclassified)``.

    A differing row is classified when every changed answer is explained by some matching rule. It
    is claimed by the first rule, in declaration order, that explains at least one changed answer;
    ``shared`` lists, per rule, the classified rows it also explains in part but does not claim.
    """
    claims = {entry['id']: [] for entry in RULES}
    shared = {entry['id']: [] for entry in RULES}
    unclassified = []
    for row in rows:
        if not row.changed:
            continue
        explaining = [(entry, explained_fields(entry, row)) for entry in RULES]
        explaining = [entry for entry, fields in explaining if fields]
        covered = frozenset().union(*(explained_fields(entry, row) for entry in explaining))
        if explaining and row.changed <= covered:
            claims[explaining[0]['id']].append(row)
            for entry in explaining[1:]:
                shared[entry['id']].append(row)
        else:
            unclassified.append(row)
    return claims, shared, unclassified


def output_line(side):
    return ' '.join('%s=%s' % (name, side[name]) for name in FIELDS)


def digest(rows):
    """A short SHA-256 over the sorted (input, current answers) pairs of ``rows``."""
    hashed = hashlib.sha256()
    for raw_input, line in sorted((row.raw_input, output_line(row.now)) for row in rows):
        hashed.update((raw_input + '\t=>\t' + line + '\n').encode('utf-8'))
    return hashed.hexdigest()[:12]


# ---------------------------------------------------------------------------------------------------
# Input features. Each names a wording that the rules below test; none decides a rule on its own.
# ---------------------------------------------------------------------------------------------------

# A sentence break as the dump writes it: a full stop and a space, or an escaped line break.
SENTENCE_BREAK = r'(?:\.\s+|\\n)'
COUNT = (r'(?:\d+\s+\d+/\d+|\d*[\u00bc-\u00be]|\d+(?:\.\d+)?(?:/\d+)?|\.\d+|[\u00bc-\u00be]|one|two|three|four|five|six|seven|eight'
         r'|nine|ten|half|a\s+half)')
RANGE = COUNT + r'(?:\s*(?:-|to|or|ou)\s*' + COUNT + r')?'
EYE_PRODUCT = words(r'\b(?:eyes?|ophthalmic|ocular|drops?|gtts?|instill)\b')
BARE_OU_OS = words(r'(?<![\w.])o[us](?![\w.])')
LOWER_OU_OS = re.compile(r'(?<![\w.])o[us](?![\w.])')
WRITTEN_IU = words(r'(\d+(?:\.\d+)?)\s*(?:iu|international\s+units?)\b')
LATER_SENTENCE_DOSE = words(SENTENCE_BREAK + r'\s*(?:take|use|apply|instill|inhale|inject|insert|give)\s+' + COUNT
                            + r'\s*(?:tab(?:let)?s?|caps?(?:ule)?s?|puffs?|drops?|gtts?|ml)\b')
COURSE_DROPS = words(r'\(\s*(?:total\s+)?\d+\s+drops?(?:\s+total)?\s*\)')
TAPER_JOIN = words(r'\bthen\b|\bfollowed\s+by\b')
OD_CODE = words(r'(?<![\w.])o\.?d\.?(?![\w.])')
STRENGTH_AMOUNT = words(r'(?<![\w.,/#-])' + RANGE + r'\s*(?:mg|mcg|g|gm|grams?|meq|mmol)\b')
MEASUREMENT_CONDITION = words(r'\b(?:inr|sbp|dbp|hr|bp|glucose|a1c)\b[^.;]*?\b(?:below|above|under|over|drops|rises|greater|less|higher|lower)\b'
                              r'|\b(?:inr|sbp|dbp|hr|bp|glucose)\b[^.;,<>]{0,20}[<>]')
EYE_WORD = words(r'\beyes?\b')
WORD_DOSE_BEFORE_FREQUENCY = words(r'\b(?:one|two|three|four)\s+(?:once|twice|three\s+times|daily|bid|tid|qid)\b')
AND_FRACTION = words(r'\b\d+\s+and\s+\d+/\d+')
TAKE_WITH_FOOD = words(r'\btake\s+with\s+food\b')
DOTTED_EYE_CODE = words(r'(?<![\w.])o\.[us]\.')
UPPER_EYE_CODE = re.compile(r'(?<![\w.])O\.?[US]\.?(?![\w])')
PER_OS = words(r'\bper\s+os\b')
# "1 ou 2" as an alternative; not "1 OU 2 times daily", where the second number is the frequency.
FRENCH_OR = words(r'(?<![\w.])(' + COUNT + r')\s+ou\s+(' + COUNT + r')(?![\d.])(?!\s*(?:x|times)\b)')
DOTTED_PO = words(r'\bp\.o\.(?!\w)')
TYPED_UNITS = words(r'(?<![\w.,/#-])' + RANGE
                    + r'\s*(?:units?|iu|international\s+units?)\b(?!\s*(?:/(?!\s*dose\b)|per\b(?!\s*(?:dose|os)\b)))')
UNIT_METHOD_BEFORE = words(r'\b(?:take|apply|rub\s+well\s+in)\s*$')
COUNTED_METHOD = words(r'\b(?:inhale|insert|use|inject)\b(?=\s+' + RANGE
                       + r'\s*(?:puffs?|inhalations?|suppositor(?:y|ies)|(?:(?:blood|glucose|ketone|urine|test)\s+)*strips?|lancets?'
                       + r'|sprays?|vials?|amp(?:oule)?s?|sachets?|packets?|patch(?:es)?|ml|mc?g)\b)')
MIXED_FRACTION = re.compile(r'(?<![\d/.])\d+\s+(\d+)/(\d+)(?![\d/])')
ZERO_DENOMINATOR = re.compile(r'(?<![\d/])\d+/0+(?![\d/])')


def has_malformed_fraction(row):
    """A zero denominator, or a mixed number whose fraction is not a proper one ("1 3/2", "1 0/2")."""
    if ZERO_DENOMINATOR.search(row.sig):
        return True
    return any(int(top) == 0 or int(top) >= int(bottom) for top, bottom in MIXED_FRACTION.findall(row.sig))

TOTAL_DROPS = words(r'\bdrops?\s+total\b|\btotal\s+(?:of\s+)?\d+\s+drops?\b')
# A test-supply or monitoring clause: a supply named, or a measurement with a verb; a bare `BP` or
# `glucose` (as in a hold condition) is not one.
TEST_SUPPLY = words(r'\b(?:test\s+)?strips?\b|\blancets?\b|\bcuff\b|\bglucomet(?:er|re)\b|\bmeter\b|\bdevice\b'
                    r'|\b(?:check|test|monitor|measure|record)\s+(?:your\s+|the\s+)?(?:blood\s+)?'
                    r'(?:glucose|sugars?|bp|blood\s+pressure)\b')
THEN_NON_DOSE = words(r'\bthen\s+(?:rinse|spit|gargle|stop|discontinue|swallow|wash|wipe|repeat|reassess)\b')
LAB_THRESHOLD = words(r'\b(?:inr|a1c|hba1c|glucose|potassium|k|sbp|dbp|hr|bp)\s*(?:==?|!=|<=?|>=?)\s*(\d+(?:\.\d+)?)')
LATER_SENTENCE_NOTE = words(SENTENCE_BREAK + r'\s*(?:max(?:imum)?\.?|total:?|strength:?|qty:?|quantity:?)'
                            r'\s*\d+(?:\.\d+)?(?:\s*-\s*\d+)?\s*(?:tab(?:let)?s?|caps?(?:ule)?s?|puffs?|drops?|gtts?|units?|mg|ml)\b')
# The route codes the base parser chose among, by its priority order; PO also as "p.o." and "per os".
ROUTE_WORD = {code: words(r'(?<![\w.])' + pattern + r'(?![\w])') for code, pattern in (
    ('PO', r'(?:po|p\.o\.|per\s+os|orally|by\s+mouth)'), ('SL', 'sl'), ('IM', 'im'), ('SC', 'sc'), ('PATCH', 'patch'),
    ('TOP.', r'top\.'), ('INH', 'inh'), ('SUPP', 'supp'), ('OD', r'o\.?d\.?'), ('OS', r'o\.?s\.?'),
    ('OU', r'o\.?u\.?'))}
HOLD_OR_CHANGE = words(r'\b(?:withhold|hold|skip|omit)\b|\b(?:increase|decrease|reduce|change|switch|titrate)\b'
                       r'|\b(?:double|halve)\s+(?:the\s+)?dose\b|\b(?:cut|split)\s+(?:the\s+)?dose\s+in\s+half\b'
                       r'|\b(?:extra|additional)\b|\bplus\s+' + COUNT + r'\s*(?:tab|cap|puff|drop|unit|mg|ml)')
CYCLE = words(r'\b(?:days?|weeks?|wks?)\s+on\b|\bon\s*/\s*off\b|\b(?:every\s+other|alternate)\s+weeks?\b'
              r'|\b\d+\s*(?:days?|x|times?)\s*(?:/|per|a)\s*(?:week|wk)\b|(?<![\d/])\d/7\b'
              r'|\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)s?\b')
DAYTIME = words(r'\b(?:during\s+(?:the\s+)?day(?:time)?|daytime|while\s+awake|when\s+awake'
                r'|between\s+\d+\s*(?:am|pm)?\s+and\s+\d+\s*(?:am|pm)?)\b')
PARENTHESISED_DOSE = words(r'\d\s*(?:mg|mcg|g|[\u00b5\u03bc]g|units?|iu|ml)\s*\(\s*(?:=\s*)?(' + COUNT + r')\s*(?:tab|cap|puff|drop|ml)')
EYE_MESSAGES = ('Check that the total drop count', 'Enter separate directions for different doses',
                'OD can mean right eye')
HOURLY_CODE = words(r'^Q\d+(?:-\d+)?H$')
TAPER_MESSAGE = 'Write the dose, frequency and duration for every dosing step'
ALLOCATION_MESSAGE = 'Check that the total drop count equals the sum of the doses for both eyes.'
COURSE_MESSAGE = 'Check that the total drop count agrees with the dose and course duration.'
OD_MESSAGE = 'OD can mean right eye or once daily.'
REVERSED_MESSAGE = 'The entered maximum dose is below the minimum.'
STEP_MESSAGE = 'Write one supported administration frequency for each dosing step.'


def is_eye_product(row):
    return bool(EYE_PRODUCT.search(row.form))


def has(pattern):
    return lambda row: bool(pattern.search(row.sig))


def has_eye_wording(row):
    return bool(is_eye_product(row) or EYE_PRODUCT.search(row.sig) or EYE_WORD.search(row.sig)
                or UPPER_EYE_CODE.search(row.sig))


def written_numbers(row):
    return {str(float(number)) for number in re.findall(r'\d+(?:\.\d+)?', row.sig)}


def threshold_values(row):
    return {str(float(value)) for value in LAB_THRESHOLD.findall(row.sig)}


def strength_converted_dose(row):
    """The written IU amount divided by the product's IU strength, or None when either is missing."""
    written = WRITTEN_IU.search(row.sig)
    strength = WRITTEN_IU.search(row.input['dosage'])
    if not written or not strength or float(strength.group(1)) <= 0:
        return None
    return float(written.group(1)) / float(strength.group(1))


def converted_by_strength(row):
    expected = strength_converted_dose(row)
    return expected is not None and row.number(row.now, 'max') == expected != row.number(row.base, 'max')


def units_without_method(row):
    """An amount in units or IU not directly after Take, Apply or Rub well in."""
    return any(not UNIT_METHOD_BEFORE.search(row.sig[:found.start()]) for found in TYPED_UNITS.finditer(row.sig))


def dose_dropped(row):
    return row.dose_read(row.base) and not row.dose_read(row.now)


def dose_gained(row):
    return row.dose_read(row.now) and not row.dose_read(row.base)


def frequency_dropped(row):
    return row.base['freq'] != '' and row.now['freq'] == ''


def route_dropped(row):
    return row.base['route'] != '' and row.now['route'] == ''


def route_position(row, route):
    pattern = ROUTE_WORD.get(route.upper().replace('.', '') if route.upper() != 'TOP.' else 'TOP.')
    found = pattern.search(row.sig) if pattern else None
    return found.start() if found else None


def first_written_route_saved(row):
    """Both parsers saved a written route code, and the current one saved the one written first."""
    if not row.base['route'] or not row.now['route'] or row.base['route'] == row.now['route']:
        return False
    base_at = route_position(row, row.base['route'])
    now_at = route_position(row, row.now['route'])
    return base_at is not None and now_at is not None and now_at < base_at


def quantity_doubled(row):
    base_quantity = row.number(row.base, 'qty')
    return base_quantity > 0 and abs(row.number(row.now, 'qty') - 2 * base_quantity) <= 1


def more_sites(row):
    return row.number(row.now, 'sites') > row.number(row.base, 'sites')


def eye_clarification_removed(row):
    return row.base['clar'] != row.now['clar'] and row.base['clar'].startswith(EYE_MESSAGES)


def eye_clarification_added(row):
    return row.now['clar'] != row.base['clar'] and row.now['clar'].startswith(EYE_MESSAGES)


# ---------------------------------------------------------------------------------------------------
# Effects. Each tests what a rule's title says happens to one answer; a rule lists one per answer.
# ---------------------------------------------------------------------------------------------------

SEPARATE_MESSAGE = 'Enter separate directions for different doses'
DISPENSING_MESSAGE = 'Check the written dispensing quantity against the dose and course duration.'
EYE_CHECKS = (SEPARATE_MESSAGE, ALLOCATION_MESSAGE, COURSE_MESSAGE, OD_MESSAGE)
# Checks that need a read schedule: they no longer apply once no single schedule is read.
SCHEDULE_CHECKS = EYE_CHECKS + (TAPER_MESSAGE, DISPENSING_MESSAGE)
WORD_VALUES = {'one': 1, 'two': 2, 'three': 3, 'four': 4, 'five': 5, 'six': 6, 'seven': 7, 'eight': 8,
               'nine': 9, 'ten': 10, 'half': 0.5, 'a half': 0.5}
VULGAR_VALUES = {'\u00bc': 0.25, '\u00bd': 0.5, '\u00be': 0.75}
PER_DAY = {'OD': 1, 'QD': 1, 'DAILY': 1, 'QAM': 1, 'QPM': 1, 'QHS': 1, 'BID': 2, 'TID': 3, 'QID': 4}
COURSE_LENGTH = words(r'(?:\bx|\bfor)\s*(\d+)\s*(days?|weeks?|wks?|months?)\b')
DAYS_ON_OFF = words(r'\b(\d+)\s*(days?|weeks?|wks?)\s+on\b[,\s]*(\d+)\s*(days?|weeks?|wks?)\s+off\b')
WEEKS_ALTERNATE = words(r'\b(?:every\s+other|alternate)\s+weeks?\b|\b1\s*weeks?\s+on\b[,\s]*1\s*weeks?\s+off\b')


def blank(value):
    """An absent answer: empty, null, the zero amount, a zero duration, no clarification."""
    return value in ('', '<null>', 'null/null', '0/1', '[]', 'false') or bool(re.fullmatch(r'0+(?:\.0+)?[DWM]?', value))


def amount(value):
    """A dose answer as a number: ``2.0``, ``5/2``; None when it is not one."""
    try:
        if '/' in value:
            top, bottom = value.split('/')
            return float(top) / float(bottom)
        return float(value)
    except (ValueError, ZeroDivisionError):
        return None


def count_value(text):
    text = ' '.join(text.lower().split())
    if text in WORD_VALUES:
        return WORD_VALUES[text]
    total = 0.0
    for part in text.split(' '):
        for vulgar, value in VULGAR_VALUES.items():
            if part.endswith(vulgar):
                total += value
                part = part[:-1]
        if not part:
            continue
        number = amount(part)
        if number is None:
            return None
        total += number
    return total


def gone(name):
    return lambda row: blank(row.now[name])


def read(name):
    """The answer is set; a frequency or route code must also be written in the directions when it is
    one this script knows how to find, and a quantity must agree with a plain schedule."""
    if name == 'freq':
        return lambda row: not blank(row.now['freq']) and frequency_written(row)
    if name == 'route':
        return lambda row: not blank(row.now['route']) and route_written(row)
    if name == 'qty':
        return lambda row: not blank(row.now['qty']) and quantity_agrees(row)
    return lambda row: not blank(row.now[name])


def frequency_written(row):
    pattern = FREQUENCY_WORDS.get(row.now['freq'].upper())
    return pattern is None or bool(pattern.search(row.sig))


EYE_SITE_WORDS = {'OU': words(r'\b(?:each|both)\s+eyes?\b'), 'OD': words(r'\bright\s+eye\b'),
                  'OS': words(r'\bleft\s+eye\b')}


def route_written(row):
    code = row.now['route'].upper()
    known = 'TOP.' if code == 'TOP.' else code.replace('.', '')
    if known in EYE_SITE_WORDS and EYE_SITE_WORDS[known].search(row.sig):
        return True
    return known not in ROUTE_WORD or route_position(row, row.now['route']) is not None


def schedule_quantity(row):
    """dose x doses a day x course days x sites for a plain daily schedule, or None."""
    hourly = re.fullmatch(r'Q(\d+)H', row.now['freq'].upper())
    per_day = 24 / int(hourly.group(1)) if hourly and int(hourly.group(1)) else PER_DAY.get(row.now['freq'].upper())
    days, dose = duration_days(row.now['dur']), amount(row.now['max'])
    sites = amount(row.now['sites']) or 1
    # A taper has more than one step; "then rinse mouth" (B16) is not a step.
    steps = len(TAPER_JOIN.findall(row.sig)) - len(THEN_NON_DOSE.findall(row.sig))
    if None in (per_day, days, dose) or row.now['prn'] == 'true' or steps > 0:
        return None
    return dose * per_day * days * sites


def quantity_agrees(row):
    """The quantity agrees with the schedule now read, where the schedule is a plain one."""
    expected = schedule_quantity(row)
    return expected is None or abs(amount(row.now['qty']) - expected) <= 1


def rises(name):
    return lambda row: amount(row.now[name]) is not None and amount(row.base[name]) is not None \
        and amount(row.now[name]) > amount(row.base[name])


def falls(name):
    return lambda row: amount(row.now[name]) is not None and amount(row.base[name]) is not None \
        and amount(row.now[name]) < amount(row.base[name])


def days_supply_falls(name):
    """``whole`` or ``findDur`` falls, or becomes zero, when the quantity per day rises."""
    return lambda row: falls(name)(row) or (row.now[name] == '0' and not blank(row.base[name]))


def each(names, effect):
    return {name: effect(name) for name in names}


def either(*effects):
    return lambda row: any(effect(row) for effect in effects)


def merge(*maps):
    """Combines effect maps; an answer named in two maps is explained when either effect holds."""
    combined = {}
    for effect_map in maps:
        for name, effect in effect_map.items():
            combined[name] = either(combined[name], effect) if name in combined else effect
    return combined


def message_added(messages):
    return lambda row: any(message in row.now['viol'] and message not in row.base['viol'] for message in messages)


def message_removed(messages):
    return lambda row: any(message in row.base['viol'] and message not in row.now['viol'] for message in messages)


def clarification_added(messages):
    return lambda row: row.now['clar'] != row.base['clar'] and row.now['clar'].startswith(messages)


def clarification_removed(messages):
    return lambda row: row.now['clar'] != row.base['clar'] and row.base['clar'].startswith(messages)


def messages(adds=(), removes=()):
    """The clarification answers (``viol`` and ``clar``) gain one of ``adds`` or lose one of ``removes``."""
    adds, removes = tuple(adds), tuple(removes)
    return {'viol': either(message_added(adds), message_removed(removes)),
            'clar': either(clarification_added(adds), clarification_removed(removes))}


def now_equals(name, expected):
    """The current answer equals the number ``expected(row)`` gives."""
    def effect(row):
        value, wanted = amount(row.now[name]), expected(row)
        return value is not None and wanted is not None and abs(value - wanted) < 1e-9
    return effect


NO_DOSE = each(DOSE, gone)
DOSE_READ = each(DOSE, read)
NO_COUNT = each(('qty', 'whole', 'findDur'), gone)
# A count is computed again: ``whole`` and ``findDur`` may be 0 (less than a day's supply).
COUNT_READ = merge({'qty': read('qty')}, each(('whole', 'findDur'), lambda name: lambda row: row.now[name] not in ('', '<null>')))
def course_read(name):
    """A course answer is set: a duration with its unit (``0D`` is a schedule with no length)."""
    return lambda row: row.now[name] not in ('', '0', 'false')


NO_SCHEDULE = merge(each(('freq', 'sites', 'dur', 'durSpec'), gone), NO_COUNT)
SCHEDULE_READ = merge(each(('freq', 'sites'), read), each(('dur', 'durSpec'), course_read), COUNT_READ)
# Another eye counted: a second site, a larger quantity and fewer days from it.
MORE_SITES = {'sites': lambda row: rises('sites')(row) and amount(row.now['sites']) >= 2, 'qty': rises('qty'), 'whole': days_supply_falls('whole'),
              'findDur': days_supply_falls('findDur')}
# A schedule withheld: no route or frequency, nothing counted, and the step clarification instead
# of any check that needed the schedule.
WITHHELD = merge({'route': gone('route')}, NO_SCHEDULE, messages(adds=(STEP_MESSAGE,), removes=SCHEDULE_CHECKS))


def french_bounds(row):
    found = FRENCH_OR.search(row.sig)
    return (count_value(found.group(1)), count_value(found.group(2))) if found else (None, None)


def parenthesised_count(row):
    found = PARENTHESISED_DOSE.search(row.sig)
    return count_value(found.group(1)) if found else None


def course_days(row):
    found = None
    for found in COURSE_LENGTH.finditer(row.sig):
        pass
    if not found:
        return None
    unit = found.group(2).lower()
    return int(found.group(1)) * (7 if unit.startswith('w') else 30 if unit.startswith('m') else 1)


def treatment_share(row):
    """The share of course days that are treatment days in a written cycle, or None."""
    found = DAYS_ON_OFF.search(row.sig)
    if found:
        on = int(found.group(1)) * (7 if found.group(2).lower().startswith('w') else 1)
        off = int(found.group(3)) * (7 if found.group(4).lower().startswith('w') else 1)
        return on / (on + off) if on + off else None
    if WEEKS_ALTERNATE.search(row.sig):
        return 0.5
    return None


def cycle_quantity(row):
    """The quantity the cycle rule gives: dose x doses a day x treatment days x sites, or None."""
    days, share = course_days(row), treatment_share(row)
    per_day = PER_DAY.get(row.now['freq'].upper())
    dose = amount(row.now['max'])
    # A cycle reports no sites multiplier (0) but still counts the sites written (both eyes: 2).
    sites = next((value for value in (amount(row.now['sites']), amount(row.base['sites'])) if value), 1)
    if None in (days, share, per_day, dose):
        return None
    return dose * per_day * days * share * sites


def cycle_course_read(row):
    """The current course is the written total course length ("x 4 weeks"), not the first cycle."""
    found = None
    for found in COURSE_LENGTH.finditer(row.sig):
        pass
    return bool(found) and row.now['dur'].upper() == found.group(1) + found.group(2)[0].upper()


def duration_days(value):
    found = re.fullmatch(r'(\d+(?:\.\d+)?)([DWM]?)', value)
    if not found:
        return None
    return float(found.group(1)) * {'D': 1, 'W': 7, 'M': 30, '': 1}[found.group(2)]


def course_shortened(row):
    """The course is now shorter (the first step's only) or absent."""
    base_days, now_days = duration_days(row.base['dur']), duration_days(row.now['dur'])
    return blank(row.now['dur']) or (None not in (base_days, now_days) and now_days < base_days)


FREQUENCY_WORDS = {code: words(pattern) for code, pattern in (
    ('OD', r'\bdaily\b|\bonce\s+(?:a\s+)?day\b|\bo\.?d\b|\bq\.?d\b|\bevery\s+day\b'),
    ('BID', r'\bb\.?i\.?d\b|\btwice\b|\b2\s*(?:x|times)\b'), ('TID', r'\bt\.?i\.?d\b|\bthree\s+times\b|\b3\s*(?:x|times)\b'),
    ('QID', r'\bq\.?i\.?d\b|\bfour\s+times\b|\b4\s*(?:x|times)\b'), ('QHS', r'\bq\.?h\.?s\b|\bat\s+bedtime\b'),
    ('Q1WEEK', r'\bweekly\b|\bevery\s+week\b|\bonce\s+a\s+week\b|\bq\s*1?\s*w(?:ee)?k\b'),
    ('Q1MONTH', r'\bmonthly\b|\bevery\s+month\b|\bq\s*1?\s*month\b'))}


def supply_split(row):
    found = TEST_SUPPLY.search(row.sig)
    return (row.sig[:found.start()], row.sig[found.start():]) if found else (row.sig, '')


def medication_dose(row):
    """The first amount written in the medication clause."""
    medication, _ = supply_split(row)
    found = re.search(r'(?<![\w/.])(' + COUNT + r')(?![\w/])', medication, re.IGNORECASE)
    return count_value(found.group(1)) if found else None


def medication_route_read(row):
    """A route is read now, none before, and it is written in the medication clause."""
    medication, supply = supply_split(row)
    position = route_position(row, row.now['route']) if not blank(row.now['route']) else None
    return bool(supply) and blank(row.base['route']) and position is not None and position < len(medication)


def medication_frequency_kept(row):
    """The frequency now read is written in the medication clause, before the supply clause."""
    medication, _ = supply_split(row)
    pattern = FREQUENCY_WORDS.get(row.now['freq'].upper())
    return blank(row.base['freq']) and bool(pattern and pattern.search(medication))


def supply_frequency_dropped(row):
    """The frequency the base parser read is written only in the supply clause, and none is read now."""
    medication, supply = supply_split(row)
    pattern = FREQUENCY_WORDS.get(row.base['freq'].upper())
    return blank(row.now['freq']) and bool(pattern and pattern.search(supply) and not pattern.search(medication))


def threshold_dose(name):
    """The dose answer is no longer a written measurement threshold."""
    return lambda row: amount(row.now[name]) is None or str(amount(row.now[name])) not in threshold_values(row)


def french_dose(name):
    """``min``/``exmin`` is the first amount of "N ou M", ``max``/``ex`` the second."""
    index = 0 if name in ('min', 'exmin') else 1
    return now_equals(name, lambda row: french_bounds(row)[index])


def outside_french_or(row):
    """The directions with every French "N ou M" alternative (B11) taken out."""
    return FRENCH_OR.sub(' ', row.sig)


def french_route(row):
    """`ou` is no longer the route: the route is none, or one written elsewhere (an eye code, "left
    eye", "both eyes", a route code)."""
    if row.base['route'].lower() != 'ou' and not blank(row.base['route']):
        return False
    found = FRENCH_OR.search(row.sig)
    elsewhere = row.sig[:found.start()] + ' ' + row.sig[found.end():] if found else row.sig
    return blank(row.now['route']) or row.now['route'].lower() != 'ou' or bool(EYE_WORD.search(row.sig)) \
        or bool(UPPER_EYE_CODE.search(elsewhere))


def french_sites(row):
    """No eye counted for `ou`: fewer sites, or the sites of the route now read."""
    if falls('sites')(row):
        return True
    eye_code = row.now['route'].upper().replace('.', '')
    return (eye_code == 'OU' and row.now['sites'] == '2') or (row.base['sites'] == '0' and row.now['sites'] == '1')


DAYS_PER_WEEK_FRACTION = re.compile(r'(?<![\d/])([1-7])/7(?![\d/])')
GRAM_RANGE = words(r'(?<![\w.])(' + COUNT + r')(?:\s*(?:-|to|or|ou)\s*(' + COUNT + r'))?\s*(?:g|gm|grams?)\b')
MG_STRENGTH = words(r'^(\d+(?:\.\d+)?)\s*mg$')


def supply_only(row):
    """Directions for a test supply alone: they start with "Use" and name the supply before any
    frequency, with no medication clause."""
    medication, supply = supply_split(row)
    return bool(supply) and bool(re.match(r'\s*use\b', medication, re.IGNORECASE)) \
        and not any(pattern.search(medication) for pattern in FREQUENCY_WORDS.values())


def gram_count(index):
    """The ``index``-th amount of "N g" or "N or M g" as a count of a product whose strength is in mg."""
    def expected(row):
        found, strength = GRAM_RANGE.search(row.sig), MG_STRENGTH.match(row.input['dosage'])
        if not found or not strength or float(strength.group(1)) <= 0:
            return None
        text = found.group(2) if index and found.group(2) else found.group(1)
        value = count_value(text)
        return None if value is None else value * 1000 / float(strength.group(1))
    return expected


# ---------------------------------------------------------------------------------------------------
# Rules, in claim order: regressions (R), defects (N), then intended changes (B).
# ---------------------------------------------------------------------------------------------------

rule('R1', 'A bare `ou` or `os` word on a product that is not an eye product, or in lower case on a '
     'blank drug form, is read as an eye site: the sites multiplier rises or an eye clarification '
     'appears',
     'Regression: outside eye directions `ou` is French "or" and `os` is "mouth". Fixed in Task 3.',
     '#7327 (fixed in Task 3)',
     lambda row: not EYE_PRODUCT.search(row.sig)
     and ((row.form != '' and not is_eye_product(row) and bool(BARE_OU_OS.search(outside_french_or(row))))
          or (row.form == '' and bool(LOWER_OU_OS.search(outside_french_or(row))))),
     lambda row: more_sites(row) or eye_clarification_added(row)
     or (quantity_doubled(row) and row.now['max'] == row.base['max']),
     # An eye site counted: a second site, or a check about the eyes (OD's own question is B22).
     merge(MORE_SITES, messages(adds=(SEPARATE_MESSAGE, ALLOCATION_MESSAGE, COURSE_MESSAGE)),
           # A bare `os` counts one eye where the base parser counted none.
           {'sites': lambda row: rises('sites')(row) and (amount(row.now['sites']) >= 2
                                                          or row.now['route'].upper().replace('.', '') == 'OS')}))

rule('R2', 'A note in a later sentence with a number and a unit ("Max. 2 tablets per 24 hours", '
     '"Total: 14 tablets", "Strength: 500 mg", "Qty: 10.0 mL") is read as a second dose: the route, '
     'frequency and quantity are dropped, or an eye product gets the frequency clarification',
     'Regression: the note limits or describes the course; it is not a dose. Fixed in Task 4.',
     '#7327 (fixed in Task 4)',
     has(LATER_SENTENCE_NOTE),
     lambda row: frequency_dropped(row) or route_dropped(row)
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     WITHHELD)

rule('R3', 'Two routes written ("SC or IM", "1 patch SL", "2 supp INH"): the first written is saved',
     'Regression: the base parser saved the route by its priority order (PO, SL, IM, SC, PATCH, TOP., '
     'INH, SUPP, then the eye codes); a prescriber reading the saved route expects the same. Fixed in '
     'Task 5.',
     '#7327 (fixed in Task 5)',
     lambda row: not (row.base['route'].lower() == 'ou' and FRENCH_OR.search(row.sig)),
     first_written_route_saved,
     {'route': first_written_route_saved})

rule('R4', 'Parse time grows with the square of a long whitespace run',
     'Regression in time only: no answer differs on this input set, so no row can match and the count '
     'is 0 by construction. Task 6 adds the bound-length budget tests that pin it.',
     '#7327 (fixed in Task 6)',
     lambda row: False, lambda row: False, {})

rule('N01', 'Defect: a dotted `O.U.` or `O.S.` on a product that is not an eye product doubles the '
     'quantity',
     'Not intended; to be fixed. The base parser saved the same route but counted one site for a '
     'tablet or capsule product; R1 covers only the bare words.',
     '#7327 (to be scheduled)',
     lambda row: row.form != '' and not is_eye_product(row) and not EYE_PRODUCT.search(row.sig)
     and bool(DOTTED_EYE_CODE.search(row.sig)),
     lambda row: more_sites(row) or (quantity_doubled(row) and row.now['max'] == row.base['max']),
     MORE_SITES)

rule('N02', 'Defect: a mixed number written with "and" ("1 and 1/2 mL") is read as a second dose: no '
     'route or frequency',
     'Not intended; to be fixed. "1 and 1/2 mL" is one amount, 1.5 mL; the base parser kept the '
     'route and frequency.',
     '#7327 (to be scheduled)',
     has(AND_FRACTION),
     frequency_dropped,
     WITHHELD)

rule('N03', 'Defect: on an eye product, "Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days" '
     'saves the first step\'s 1000 IU as the dose and course; every other product reads no dose for it',
     'Not intended; to be fixed. The same taper should give the same dose whatever the product; the '
     'unit step without a method makes the taper dose-less elsewhere (B03).',
     '#7327 (to be scheduled)',
     lambda row: is_eye_product(row) and bool(TAPER_JOIN.search(row.sig)) and units_without_method(row),
     lambda row: dose_gained(row) and row.base['ex'] == 'null/null',
     merge(DOSE_READ, each(('meth', 'dur', 'durSpec', 'findDur'), read),
           messages(adds=(STEP_MESSAGE,), removes=(TAPER_MESSAGE,))))

rule('N04', 'Defect: in an eye direction with a hold or dose change, the dose is dropped as well as the '
     'route and frequency',
     'Not intended; to be fixed. The hold withholds the schedule (B07) but the written dose stays the '
     'dose, as it does for "Instill 1 drop in each eye BID. Hold drops ..."; the cause of the dropped '
     'dose was not isolated from the hold.',
     '#7327 (to be scheduled)',
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row)
     and not units_without_method(row) and not STRENGTH_AMOUNT.search(row.sig),
     dose_dropped,
     merge(NO_DOSE, WITHHELD))

rule('N05', 'Defect: "Rub well in 2 mEq in each eye 3x/day x 1.5 weeks. Increase to 2 tabs if needed" on '
     'a tablet product saves a dose of 1, a number the directions do not give',
     'Not intended; to be fixed. With the schedule withheld for the dose change (B07), the dose should '
     'be the written amount or none.',
     '#7327 (to be scheduled)',
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row),
     lambda row: row.dose_read(row.now) and row.dose_read(row.base)
     and row.now['min'] != row.base['min'] and row.now['min'] not in written_numbers(row),
     merge(each(DOSE, lambda name: now_equals(name, lambda row: 1.0)), WITHHELD))

rule('N06', 'Defect: a taper whose first step names two routes ("Inject ½ supp po b.i.d. PRN x 3 days, '
     'then 2 tabs OD x 5 days") saves no route',
     'Not intended; to be fixed. The base parser saved po; R3 covers a route that is replaced, this '
     'row loses it.',
     '#7327 (to be scheduled)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and route_position(row, 'PO') is not None
     and route_position(row, 'SUPP') is not None,
     route_dropped,
     merge({'route': gone('route')}, messages(removes=(OD_MESSAGE,))))

rule('N07', 'Defect: "Inhale 0.25mg IV every month PRN for 5 days only, then 2 tabs OD x 5 days" on a '
     'tablet product with no strength saves a dose of 1 and one 10-day schedule',
     'Not intended; to be fixed. Neither step writes a dose of 1, and the two steps have different '
     'doses and frequencies; the base parser asked for every step\'s dose, frequency and duration.',
     '#7327 (to be scheduled)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and bool(STRENGTH_AMOUNT.search(row.sig))
     and bool(COUNTED_METHOD.search(row.sig) or re.match(r'\s*inhale\b', row.sig, re.IGNORECASE)),
     lambda row: dose_gained(row) and row.now['min'] not in written_numbers(row)
     and TAPER_MESSAGE in row.base['viol'],
     merge(each(DOSE, lambda name: now_equals(name, lambda row: 1.0)),
           each(('meth', 'freq', 'prn', 'qty'), read), each(('dur', 'durSpec'), course_read),
           {'findDur': read('findDur')}, messages(removes=(TAPER_MESSAGE,))))

rule('N08', 'Defect: a days-per-week fraction ("5/7", five days a week) is read as the dose',
     'Not intended; to be fixed. "Use 1 ou 2 drop orally 5/7 QID" doses 1 or 2 drops on five days '
     'a week; the base parser read no dose.',
     '#7327 (to be scheduled)',
     lambda row: bool(DAYS_PER_WEEK_FRACTION.search(row.sig)),
     lambda row: any(abs(row.number(row.now, 'max') - int(found.group(1)) / 7) < 1e-6
                     for found in DAYS_PER_WEEK_FRACTION.finditer(row.sig)),
     each(DOSE, lambda name: lambda row: any(abs((amount(row.now[name]) or 0) - int(found.group(1)) / 7) < 1e-6
                                             for found in DAYS_PER_WEEK_FRACTION.finditer(row.sig))))

rule('N09', 'Defect: a taper with a step in units and a later `OD` step ("Use 0.25 IU at bedtime, then 2 '
     'tabs OD x 5 days") reads `OD` as once daily without asking',
     'Not intended; to be fixed. B22 asks whether OD means the right eye or once daily in a taper '
     'step; here the later step\'s OD is saved as the frequency for the whole taper.',
     '#7327 (to be scheduled)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and units_without_method(row)
     # Only the directions: some literal fixture inputs carry " | "-separated expected columns.
     and bool(OD_CODE.search(row.sig.split(' | ')[0][TAPER_JOIN.search(row.sig).end():])),
     lambda row: row.now['freq'] == 'OD' and blank(row.base['freq']) and OD_MESSAGE not in row.now['viol'],
     merge({'freq': lambda row: row.now['freq'] == 'OD'}, each(('dur', 'durSpec'), course_read),
           {'findDur': read('findDur')}, messages(removes=(TAPER_MESSAGE,))))

rule('B02', 'Dotted `p.o.` and `per os` save route `PO`; `os` in "per os" is not an eye site',
     'Intended: both are the oral route; the base parser saved nothing or read `os` as the left eye.',
     'PR #7327 item 3',
     lambda row: bool(DOTTED_PO.search(row.sig) or PER_OS.search(row.sig)),
     lambda row: row.now['route'].upper() == 'PO' and row.base['route'].upper() != 'PO',
     merge({'route': lambda row: row.now['route'].upper() == 'PO', 'sites': falls('sites'), 'qty': falls('qty'),
            'whole': rises('whole'), 'findDur': rises('findDur')}, messages(removes=EYE_CHECKS)))

rule('B03', 'An amount in units or IU with no Take, Apply or Rub well in before it is not the dose: no '
     'dose and no quantity',
     'Intended, OSCAR 19 alignment: insulin and heparin are written this way and dispensed in mL, pens '
     'or vials, so a total of units is not a dispense quantity. Owner decision D4 keeps it; pending '
     '#7335.',
     '#7335 (pending)',
     units_without_method,
     dose_dropped,
     merge(NO_DOSE, NO_COUNT))

rule('B06', '`Inject`, `Insert`, `Inhale` and `Use` before a counted amount (vials, ampoules, sachets, '
     'packets, patches, mL, mg, mcg, puffs) are read as the method, with their dose and quantity',
     'Intended: these are administration methods; the base parser read only Take, Apply, Rub well in, '
     'Instill and a narrower counted list.',
     'PR #7327 item 2',
     has(COUNTED_METHOD),
     lambda row: row.now['meth'] != row.base['meth']
     and row.now['meth'].lower() in ('inject', 'insert', 'inhale', 'use'),
     merge({'meth': lambda row: row.now['meth'].lower() in ('inject', 'insert', 'inhale', 'use')},
           DOSE_READ, COUNT_READ, messages(adds=(DISPENSING_MESSAGE,))))

rule('B09', 'A laboratory or vital-sign value in a condition (`INR = 3`, `A1C = 7`, `SBP != 140`) is a '
     'threshold, not a dose',
     'Intended: a measurement threshold is not an amount to administer; the base parser saved it as '
     'the dose.',
     '#7223',
     has(LAB_THRESHOLD),
     lambda row: row.base['min'] in threshold_values(row) and row.now['min'] != row.base['min'],
     merge(each(DOSE, threshold_dose),
           {'qty': either(falls('qty'), gone('qty')), 'whole': either(rises('whole'), gone('whole')),
            'findDur': gone('findDur')}))

rule('B11', 'French `ou` between two amounts ("1 ou 2") is an alternative, not an eye site: the dose '
     'is the range, `ou` is not the route, and the eye checks go',
     'Intended: "1 ou 2 comprimés" is "1 or 2 tablets"; the base parser saved `ou` as the route and '
     'could double the quantity for both eyes.',
     '#7223',
     has(FRENCH_OR),
     lambda row: (row.base['route'].lower() == 'ou' and row.now['route'] != row.base['route'])
     or row.number(row.now, 'max') > row.number(row.base, 'max')
     or row.number(row.now, 'sites') < row.number(row.base, 'sites')
     or eye_clarification_removed(row),
     merge(each(DOSE, french_dose), {'route': french_route, 'sites': french_sites},
           # With the eye checks gone, the schedule is read and counted again; a larger upper bound
           # gives a larger quantity and fewer days from it.
           {'freq': read('freq')}, each(('dur', 'durSpec'), course_read),
           {'qty': either(rises('qty'), lambda row: blank(row.base['qty']) and read('qty')(row),
                          lambda row: row.base['route'].lower() == 'ou' and falls('qty')(row)),
            'whole': either(days_supply_falls('whole'), lambda row: row.base['whole'] in ('', '<null>')),
            'findDur': either(days_supply_falls('findDur'), lambda row: row.base['findDur'] in ('', '<null>'))},
           messages(adds=(DISPENSING_MESSAGE,), removes=EYE_CHECKS + (STEP_MESSAGE,))))

rule('B08', 'Bare upper-case `OU`, `O.U.`, `OS` or `O.S.` with a blank drug form is an eye site',
     'Intended: with no product to say otherwise, the upper-case abbreviation is the eye; the quantity '
     'counts each eye. Task 3 narrows this to upper case on a blank form.',
     '#7223',
     lambda row: row.form == '' and bool(UPPER_EYE_CODE.search(row.sig)),
     more_sites,
     MORE_SITES)

rule('B05', 'Hourly dosing restricted to daytime, and on/off or weekly cycles in eye directions: no '
     'frequency, and a clarification asks for one supported frequency per step',
     'Intended: "Q2H during daytime" is not twelve doses a day, and an eye cycle has no single '
     'frequency to multiply; the base parser counted the unrestricted frequency.',
     '#7223',
     lambda row: bool(DAYTIME.search(row.sig) or CYCLE.search(row.sig)),
     lambda row: (bool(DAYTIME.search(row.sig)) and bool(HOURLY_CODE.match(row.base['freq']))
                  and row.now['freq'] == '')
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     merge(NO_SCHEDULE, messages(adds=(STEP_MESSAGE,), removes=SCHEDULE_CHECKS)))

rule('B04', 'Days per week, on/off cycles, alternate or every other week: no sites multiplier, and the '
     'frequency is withheld, or the course is the written total and the quantity counts only the '
     'treatment days',
     'Intended: the base parser multiplied the daily frequency over every day of the course; a cycle '
     'is counted only when its treatment days are whole, otherwise the prescriber enters the quantity.',
     '#7223',
     has(CYCLE),
     lambda row: frequency_dropped(row) or cycle_course_read(row)
     or now_equals('qty', cycle_quantity)(row) or (row.now['sites'] == '0' and row.base['sites'] != '0'),
     merge(NO_SCHEDULE, messages(adds=(STEP_MESSAGE,), removes=(STEP_MESSAGE, DISPENSING_MESSAGE)),
           {'freq': lambda row: read('freq')(row) and (now_equals('qty', cycle_quantity)(row)
                                                         or ('qty' not in row.changed and blank(row.now['qty']))),
            'dur': cycle_course_read, 'durSpec': cycle_course_read,
            'qty': now_equals('qty', cycle_quantity),
            'findDur': lambda row: cycle_course_read(row) and row.now['findDur'] == row.now['dur'][:-1]}))

rule('B07', 'A hold, a dose change or an extra dose anywhere in the directions: no route or frequency',
     'Intended: "Hold if INR > 3.5", "Increase to 2 tabs" and "1 additional puff before sports" make '
     'the schedule conditional, so no single frequency can be multiplied; eye directions get the '
     'step clarification instead of any check that needed the schedule.',
     '#7223',
     has(HOLD_OR_CHANGE),
     lambda row: frequency_dropped(row) or route_dropped(row)
     or (OD_MESSAGE in row.base['viol'] and OD_MESSAGE not in row.now['viol'])
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     WITHHELD)

rule('B10', 'A dose restated in parentheses ("10 mg (2 tablets PO BID)") is one dose: the dose, '
     'frequency and sites are read from it',
     'Intended: the parenthesis restates the strength in product units; the base parser read neither or '
     'counted no administration site.',
     'PR #7327',
     has(PARENTHESISED_DOSE),
     lambda row: now_equals('max', parenthesised_count)(row) or (blank(row.base['sites']) and not blank(row.now['sites'])),
     merge(each(DOSE, lambda name: now_equals(name, parenthesised_count)),
           each(('freq', 'sites'), read), COUNT_READ))

rule('B12', 'A malformed fraction ("1 1/0", "1 3/2", "1 0/2 tablet") is not an amount: no dose and no '
     'quantity',
     'Intended: the base parser read the whole number before it and dropped the broken fraction, '
     'saving a dose the prescriber did not write.',
     'PR #7327',
     has_malformed_fraction,
     dose_dropped,
     merge(NO_DOSE, NO_COUNT))

rule('B13', 'A total drop count that disagrees with the per-eye doses: no frequency, and a '
     'clarification asks to check the total',
     'Intended: "2 drops total, 1 drop each eye, 3 drops total" cannot all be true; the base parser '
     'counted one of them.',
     '#7223',
     has(TOTAL_DROPS),
     lambda row: row.now['clar'] == ALLOCATION_MESSAGE != row.base['clar'],
     merge(NO_SCHEDULE, messages(adds=(ALLOCATION_MESSAGE,))))

rule('B14', 'The schedule of a test-supply or monitoring clause (lancets, strips, "check blood glucose") '
     'is not the medication\'s: the medication clause\'s frequency is read, or none',
     'Intended: in "Take 1 tab BID x 30 days, use 1 lancet QID" the QID belongs to the lancet; the '
     'base parser saw two frequencies or took the monitoring one.',
     '#7223',
     has(TEST_SUPPLY),
     lambda row: medication_frequency_kept(row) or supply_frequency_dropped(row) or medication_route_read(row),
     merge({'freq': either(medication_frequency_kept, supply_frequency_dropped)},
           {name: lambda row, name=name: (medication_frequency_kept(row) and read(name)(row))
            or (supply_frequency_dropped(row) and gone(name)(row))
            for name in ('sites', 'dur', 'durSpec', 'qty', 'whole', 'findDur')},
           # The base parser took the supply clause's "Use 1 strip" as the method and dose.
           {'meth': lambda row: row.base['meth'].lower() == 'use' and gone('meth')(row)},
           each(DOSE, lambda name: now_equals(name, medication_dose)), {'route': medication_route_read},
           messages(removes=(STEP_MESSAGE,))))

rule('B15', 'A taper whose steps are dosed in units or IU: the method, route, frequency and course are '
     'read, with no dose; an eye product gets the step clarification instead of a frequency',
     'Intended with B03: each step\'s amount is a product amount, not a dose, so the steps no longer '
     'need a dose each; pending #7335.',
     '#7335 (pending)',
     units_without_method,
     lambda row: not row.dose_read(row.now) and TAPER_MESSAGE in row.base['viol']
     and TAPER_MESSAGE not in row.now['viol'],
     merge(each(('meth', 'route', 'freq', 'dur', 'durSpec', 'findDur', 'sites'), read),
           messages(adds=(STEP_MESSAGE,), removes=(TAPER_MESSAGE,))))

rule('B16', '"then" before an instruction that is not a dose ("then rinse mouth", "then spit", '
     '"then stop") does not start a dosing step: the one step is read',
     'Intended: the base parser read a second step with no dose and asked for every step\'s dose, '
     'frequency and duration; the directions are read as one step.',
     'PR #7327',
     has(THEN_NON_DOSE),
     lambda row: (TAPER_MESSAGE in row.base['viol'] and TAPER_MESSAGE not in row.now['viol'])
     or (row.base['sites'] == '0' and row.now['sites'] != '0'),
     merge(DOSE_READ, each(('meth', 'route'), read), SCHEDULE_READ,
           messages(removes=(TAPER_MESSAGE,))))

rule('B17', 'A dose range ("2 - 4", "1 or 2") keeps its lower bound as the minimum',
     'Intended: the base parser saved the upper bound as both minimum and maximum.',
     'PR #7327',
     has(re.compile(COUNT + r'\s*(?:-|or|to)\s*' + COUNT, re.IGNORECASE)),
     lambda row: 0 < row.number(row.now, 'min') < row.number(row.base, 'min') == row.number(row.now, 'max'),
     {'min': falls('min'), 'exmin': falls('exmin')})

rule('B18', 'An oral dose in international units with a product strength in international units is '
     'converted to a count of tablets or capsules',
     'Intended: "Take 2000 international units" of a 1000 international unit tablet is 2 tablets; the '
     'base parser saved 1.',
     'PR #7327',
     lambda row: bool(WRITTEN_IU.search(row.sig)) and 'international unit' in row.input['dosage'].lower(),
     converted_by_strength,
     merge(each(DOSE, lambda name: now_equals(name, strength_converted_dose)),
           {'qty': rises('qty'), 'whole': falls('whole')}))

rule('B19', 'A later sentence with its own dose ("Take 1 tab daily. Take 2 tabs at night."): no '
     'frequency',
     'Intended: the two sentences give two schedules, and no single frequency can be multiplied; eye '
     'directions get the step clarification.',
     '#7223',
     has(LATER_SENTENCE_DOSE),
     lambda row: frequency_dropped(row) or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     merge(NO_SCHEDULE, messages(adds=(STEP_MESSAGE,))))

rule('B20', 'A course drop count that agrees with the dose and course ("1 drop OU BID x 10 days (40 '
     'drops)") is accepted and the directions are read',
     'Intended: the base parser asked to check a total that was right.',
     '#7223',
     has(COURSE_DROPS),
     lambda row: COURSE_MESSAGE in row.base['viol'] and COURSE_MESSAGE not in row.now['viol'],
     merge(DOSE_READ, each(('meth', 'route'), read), SCHEDULE_READ, messages(removes=(COURSE_MESSAGE,))))

rule('B21', 'A taper ("then", "followed by") with a step whose amount is not a dose of the product '
     '("1 drop" of a capsule, units): no dose, route or frequency, the course is the first step\'s, '
     'and the taper clarification',
     'Intended: every step needs a dose, frequency and duration before a quantity is calculated; the '
     'base parser added up amounts of different kinds or gave no clarification.',
     '#7223',
     has(TAPER_JOIN),
     lambda row: row.now['clar'].startswith(TAPER_MESSAGE) and not row.base['clar'].startswith(TAPER_MESSAGE),
     merge(NO_DOSE, WITHHELD, {'dur': course_shortened, 'findDur': either(gone('findDur'), falls('findDur'))},
           messages(adds=(TAPER_MESSAGE,))))

rule('B22', '`OD` in a taper step or in eye wording asks whether it means the right eye or once daily, '
     'and no step is read until it is answered',
     'Intended: OD is ambiguous; the base parser read it as once daily in a later step.',
     '#7223',
     has(OD_CODE),
     lambda row: (OD_MESSAGE in row.now['viol'] and OD_MESSAGE not in row.base['viol'])
     or (row.now['clar'].startswith(OD_MESSAGE) and not row.base['clar'].startswith(OD_MESSAGE)),
     merge(NO_DOSE, NO_SCHEDULE, {'route': gone('route'), 'meth': gone('meth'), 'dur': course_shortened,
                                  'findDur': either(gone('findDur'), falls('findDur'))},
           messages(adds=(OD_MESSAGE,), removes=(TAPER_MESSAGE, ALLOCATION_MESSAGE, COURSE_MESSAGE))))

rule('B24', '"Take with food" after the dose is a note, not the dosing method',
     'Intended: the method is the verb that gives the dose ("Give 1 or 2 gtts"); the base parser took '
     '"take" from the food note.',
     'PR #7327',
     has(TAKE_WITH_FOOD),
     lambda row: row.base['meth'].lower() == 'take' and row.now['meth'] == '',
     {'meth': gone('meth')})

rule('B25', 'A reversed range in units or IU ("20-10IU IM BID") no longer blocks the schedule: no '
     'dose (B03), and the route, frequency and course are read',
     'Intended with B03: the amount is not a dose, so the reversed-bounds refusal no longer applies; '
     'pending #7335.',
     '#7335 (pending)',
     units_without_method,
     lambda row: REVERSED_MESSAGE in row.base['viol'] and REVERSED_MESSAGE not in row.now['viol']
     and not row.dose_read(row.now),
     merge(NO_DOSE, each(('route', 'freq', 'dur', 'durSpec', 'findDur'), read),
           messages(removes=(REVERSED_MESSAGE,))))

rule('B26', 'An amount in a strength unit (mg, g, mcg, mEq, or IU of an IU-strength product) that '
     'cannot be counted in the product\'s units is not the dose: no dose and no quantity',
     'Intended: with no product strength, or a liquid or cream product, "100-150 mg" or "1 g" is not a '
     'number of capsules or mL; the base parser saved the bare number as a count.',
     'PR #7327',
     lambda row: bool(STRENGTH_AMOUNT.search(row.sig))
     or (bool(TYPED_UNITS.search(row.sig)) and 'iu' in row.input['dosage'].lower()),
     dose_dropped,
     merge(NO_DOSE, NO_COUNT))

rule('B27', 'A schedule after a measurement condition ("INR drops below 2.0, BID") makes the rate '
     'conditional: no route or frequency',
     'Intended: the second rate applies only under the condition, so no single frequency can be '
     'multiplied; the base parser kept the first.',
     '#7223',
     has(MEASUREMENT_CONDITION),
     lambda row: frequency_dropped(row) or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     WITHHELD)

rule('B28', 'A dose written as a word with no unit before a frequency ("one twice daily") is read',
     'Intended: "one" is the count of the product per dose, as "1" is.',
     'PR #7327',
     has(WORD_DOSE_BEFORE_FREQUENCY),
     dose_gained,
     merge(DOSE_READ, COUNT_READ))

rule('B29', 'Directions for a test supply alone ("Use 1 to 2 test strips to check blood glucose twice '
     'daily x 7 days") read the supply\'s frequency and course',
     'Intended: when the supply is the product prescribed, its schedule is the one to count; the '
     'base parser read none.',
     '#7223',
     supply_only,
     lambda row: blank(row.base['freq']) and not blank(row.now['freq']),
     SCHEDULE_READ)

rule('B30', 'In a taper, a French `ou` no longer doubles the quantity of the steps for both eyes',
     'Intended with B11: "1 ou 2 spray po monthly x 90 d then 1 drop BID x 7 days" counts each step '
     'once; the base parser counted both eyes for `ou` though it saved route `po`.',
     '#7223',
     lambda row: bool(FRENCH_OR.search(row.sig)) and bool(TAPER_JOIN.search(row.sig)),
     lambda row: row.base['route'].lower() != 'ou' and falls('qty')(row),
     {'qty': falls('qty')})

rule('B31', 'An amount in grams of a product whose strength is in milligrams is converted to a count '
     '("1 ou 2g" of a 250 mg capsule is 4 to 8 capsules)',
     'Intended: the base parser saved the bare number of grams as the count of capsules.',
     'PR #7327',
     lambda row: bool(GRAM_RANGE.search(row.sig)) and bool(MG_STRENGTH.match(row.input['dosage'])),
     lambda row: now_equals('max', gram_count(1))(row),
     {name: now_equals(name, gram_count(0 if name in ('min', 'exmin') else 1)) for name in DOSE})

rule('B01', '`ex` and `exmin` are `0/1`, were `null`, when no dose is read',
     'Representation only: an absent dose is now the exact amount zero. No quantity or duration '
     'changes with it.',
     'PR #7327',
     lambda row: not row.dose_read(row.base) and not row.dose_read(row.now),
     lambda row: row.base['ex'] == 'null/null' and row.now['ex'] == '0/1',
     {'ex': lambda row: row.base['ex'] == 'null/null' and row.now['ex'] == '0/1',
      'exmin': lambda row: row.base['exmin'] == '<null>' and row.now['exmin'] == '0/1'})



def cell(text):
    return text.replace('\\', '\\\\').replace('|', '\\|').replace('\n', ' ')


def describe_input(row):
    context = [name + ' ' + row.input[name] for name in INPUT_FIELDS[1:]
               if row.input[name] and name != 'customNote']
    if row.input['customNote']:
        context.append('custom note')
    # Display only: fixture padding is collapsed so the table stays readable.
    sig = '`' + re.sub(r' {2,}', ' ', row.sig.replace('`', "'")) + '`'
    return sig + (' (' + ', '.join(context) + ')' if context else '')


def describe_side(row, side):
    return '; '.join('%s=%s' % (name, side[name]) for name in FIELDS if name in row.changed)


def examples(rows):
    chosen = []
    seen = set()
    for row in rows:
        if row.sig in seen:
            continue
        seen.add(row.sig)
        chosen.append(row)
        if len(chosen) == EXAMPLES_PER_RULE:
            break
    return '<br>'.join('%s<br>base: %s<br>now: %s' % (describe_input(row), describe_side(row, row.base),
                                                       describe_side(row, row.now))
                       for row in chosen)


def render(rows, claims, shared, unclassified):
    differing = sum(1 for row in rows if row.changed)
    lines = [
        '<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later -->',
        '<!-- Generated by scripts/rx/sig-base-diff.py. Do not edit by hand. -->',
        '# ' + DOCUMENT_TITLE,
        '',
        'Every place where the CARLOS prescription-directions (SIG) parser answers differently from the',
        'release 2026.08 base parser, on the fixed inputs pinned by `SigPinnedOutputUnitTest`. Each',
        'rule tests the wording its title names and the change in the answers it names, and states, for',
        'each answer it may change, the effect its title gives that answer. A changed answer is',
        'explained only by a matching rule whose stated effect on that answer holds, and a differing',
        'input is classified only when every changed answer is explained. It is claimed by the first',
        'rule below that explains at least one of its changed answers. *Rows* counts the inputs a rule',
        'claims; *Also* counts the classified inputs it explains in part but another rule claims; a',
        'rule that claims none shows examples of those. *Digest* is a SHA-256 prefix over the claimed',
        'inputs and their current answers, so any change to a claimed input\'s answers makes this page',
        'stale until it is regenerated and reviewed. Example directions have runs of spaces collapsed.',
        'Rule id `B23` is retired (it explained no input) and is not reused. All directions are',
        'synthetic.',
        '',
        '- Inputs compared: %d' % len(rows),
        '- Inputs whose answers differ: %d' % differing,
        '- Inputs no rule claims (UNCLASSIFIED): %d' % len(unclassified),
        '',
        'Rules `R1` to `R4` are regressions that later tasks fix; their counts must reach zero.',
        'Rules `N…` are defects found while building this ledger, not yet fixed. Rules `B…` are',
        'intended changes. An example shows the input (directions, then the product and prescription',
        'fields that are set) and only the answers that changed.',
        '',
        'Regenerate after any change that rewrites the pinned output digests:',
        '',
        '```bash',
        'python3 scripts/rx/sig-base-diff.py <base.tsv> <head.tsv> --write docs/rx/sig-parser-behaviour-changes.md',
        'python3 scripts/rx/sig-base-diff.py <base.tsv> <head.tsv> --check docs/rx/sig-parser-behaviour-changes.md',
        '```',
        '',
        'The two dumps come from `mvn test -Dtest=SigPinnedOutputUnitTest -Dcarlos.sig.dumpTo=<file>`,',
        'run once on a checkout of the base commit (with the pinned-output test files copied in) and once',
        'on the current tree.',
        '',
        '| Id | Change | Reason | Issue | Rows | Also | Digest | Examples (input / base / now) |',
        '| --- | --- | --- | --- | ---: | ---: | --- | --- |',
    ]
    for entry in RULES:
        claimed = claims[entry['id']]
        lines.append('| %s | %s | %s | %s | %d | %d | `%s` | %s |' % (
            entry['id'], cell(entry['title']), cell(entry['reason']), cell(entry['issue']),
            len(claimed), len(shared[entry['id']]), digest(claimed), examples(claimed or shared[entry['id']])))
    lines.append('| UNCLASSIFIED | Claimed by no rule | | | %d | | `%s` | %s |' % (
        len(unclassified), digest(unclassified), examples(unclassified)))
    return '\n'.join(lines) + '\n'


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('base', help='dump from the base parser')
    parser.add_argument('now', help='dump from the current parser')
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--write', metavar='DOCUMENT', help='regenerate the ledger document')
    mode.add_argument('--check', metavar='DOCUMENT',
                      help='exit 1 on an unclassified row or a stale document')
    arguments = parser.parse_args(argv)

    rows = pair_rows(read_dump(arguments.base), read_dump(arguments.now))
    claims, shared, unclassified = classify(rows)
    document = render(rows, claims, shared, unclassified)
    differing = sum(1 for row in rows if row.changed)
    print('%d inputs, %d differ, %d unclassified' % (len(rows), differing, len(unclassified)))
    if arguments.write:
        Path(arguments.write).write_text(document, encoding='utf-8')
        return 0
    failed = False
    if unclassified:
        print('UNCLASSIFIED: %d differing rows match no rule' % len(unclassified), file=sys.stderr)
        failed = True
    target = Path(arguments.check)
    if not target.is_file() or target.read_text(encoding='utf-8') != document:
        print('%s differs from a freshly generated ledger; run --write' % arguments.check, file=sys.stderr)
        failed = True
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
