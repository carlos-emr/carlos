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
import math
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
# N02's wording: a unit an added dose is written in ("and 1 tab at night"), written against the
# fraction ("1 and 1/2mL"). With a space ("1 and 1/2 tab"), or another unit ("1 and 1/2mg"), the mixed
# number was always read as one amount; a frequency dropped there is a hold or dose change (B07) or an
# intermittent course (B04, B05).
AND_FRACTION_AGAINST_UNIT = words(r'\b\d+\s+and\s+\d+/\d+(?:tab|cap|puff|ml|unit)')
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
NOTE_AMOUNT = r'\s*\d+(?:\.\d+)?(?:\s*-\s*\d+)?\s*(?:tab(?:let)?s?|caps?(?:ule)?s?|puffs?|drops?|gtts?|units?|mg|ml)\b'
# A later sentence that is a ceiling, a total or the strength: "Max. 2 tablets", "Total: 14 tablets".
LATER_SENTENCE_NOTE = words(SENTENCE_BREAK + r'\s*(?:max(?:imum)?\.?|total:?|strength:?)' + NOTE_AMOUNT)
# A later supply line with a count: "Qty:30-60 tablets".
LATER_SUPPLY_COUNT = words(SENTENCE_BREAK + r'\s*(?:qty:?|quantity:?)' + NOTE_AMOUNT)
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


EYE_CODE_SPELLING = re.compile(r'o\.?[us]\.?', re.IGNORECASE)


def base_route_is_eye_code(row):
    """The base parser saved an `ou` or `os` spelling as the route: ou, os, o.u., o.s. in any case, with
    the trailing full stop it kept ("OU.")."""
    return bool(EYE_CODE_SPELLING.fullmatch(row.base['route']))


def eye_code_is_a_word(row):
    """Since Task 11 the lexer reads the saved `ou` or `os` as a word, not a route, where it has no eye
    evidence: the base route is such a spelling on a named product that is not an eye product, in
    directions with no eye wording; or, on a blank drug form, a lower-case undotted one in directions
    with no eye wording, no capital eye code and no dotted eye code (any of those makes every spelling
    an eye site there). Eye wording is the lexer's (``EYE_PRODUCT`` over the directions), not
    ``has_eye_wording``, which also counts a capital code: on a named product a capital `OU` is a word
    too. Shared by B35 and by the rules (R2, R3) that must not take its rows."""
    if not base_route_is_eye_code(row) or EYE_PRODUCT.search(row.sig):
        return False
    if row.form != '':
        return not is_eye_product(row)
    route = row.base['route']
    return route == route.lower() and '.' not in route and not has_eye_wording(row) \
        and not DOTTED_EYE_CODE.search(row.sig)


# The route codes the route resolver ranks, in its priority order (SigVocabulary.ROUTE_CODE_ALTERNATIVES);
# an `OD` is never saved from them.
PRIORITY_ROUTE_CODES = r'PO|SL|IM|SC|PATCH|TOP\.|INH|SUPP|O\.D\.|OD'
PRIORITY_ROUTES = PRIORITY_ROUTE_CODES.replace('\\.', '.').split('|')
ROUTE_AT_END = words(r'\s(' + PRIORITY_ROUTE_CODES + r')$')
ROUTE_BETWEEN_SPACES = words(r'\s(' + PRIORITY_ROUTE_CODES + r')(?=\s)')
OD_SPELLING = words(r'(?<![\w.])o\.?d\.?(?![\w.])')


def priority_route(row):
    """The route the resolver saves when no `ou` or `os` is an eye site: a code ending the directions,
    else the first written code of the highest rank (never an `OD`), else `PO` for a written "p.o." or
    "per os" (B02), else none."""
    text = row.sig
    end = ROUTE_AT_END.search(text)
    if end and not OD_SPELLING.fullmatch(end.group(1)):
        return end.group(1)
    first = {}
    for found in ROUTE_BETWEEN_SPACES.finditer(text):
        first.setdefault(PRIORITY_ROUTES.index(found.group(1).upper()), found.group(1))
    for rank in sorted(first):
        if not OD_SPELLING.fullmatch(first[rank]):
            return first[rank]
    return 'PO' if DOTTED_PO.search(text) or PER_OS.search(text) else ''


def eye_code_route_replaced(row):
    """The route is now the one the priority order gives without the eye code (``priority_route``)."""
    return row.now['route'] == priority_route(row)


def eye_code_read_as_a_word(row):
    """B35's change: the saved `ou` or `os` (``eye_code_is_a_word``) is no longer the route. The fixed
    regressions R1, R2, R3 and N01 exclude these rows: their cause is not a note, a route order or a site
    count but the abbreviation read as a word, while a row that keeps its eye-code route is still theirs."""
    return eye_code_is_a_word(row) and eye_code_route_replaced(row)


def eye_code_written_as_a_word(row):
    """B35's rows, and the rows whose base parser read the `ou` or `os` as an eye site without saving it
    as the route (an `OU` or `OS` on a named product that is not an eye product, no eye wording)."""
    return eye_code_is_a_word(row) or eye_code_on_other_product(row)


def beside_the_step_question(row):
    """The base parser asked its per-eye step question ("one supported administration frequency for each
    dosing step"), which withheld the schedule."""
    return STEP_MESSAGE in row.base['viol']


def read_beside_the_step_question(name):
    """The base answer was withheld beside the per-eye step question; the answer now is a read one."""
    return lambda row: beside_the_step_question(row) and read(name)(row)


# An amount in a unit a product is not counted in: units, IU or mEq ("1/2 to 1 IU", "2 mEq", "one and a
# half international units").
UNCOUNTED_UNIT_AMOUNT = words(r'(?<![\w.,/#-])(?:(' + COUNT + r')\s+and\s+a\s+half|(' + COUNT + r')(?:\s*(?:-|to|or)\s*('
                              + COUNT + r'))?)\s*(?:units?|iu|international\s+units?|meq)\b')
LIQUID_PRODUCT = words(r'\b(?:solution|suspension|syrup|liquid|elixir|emulsion)\b')


def uncounted_unit_dose(row):
    """(lower, upper) of the first amount written in units, IU or mEq; None when there is none."""
    found = UNCOUNTED_UNIT_AMOUNT.search(row.sig)
    if found is None:
        return None
    if found.group(1):
        whole = count_value(found.group(1))
        return None if whole is None else (round(whole + 0.5, 6),) * 2
    lower = count_value(found.group(2))
    upper = count_value(found.group(3)) if found.group(3) else lower
    return None if lower is None or upper is None else (round(lower, 6), round(upper, 6))


def ordinary_unit_dose(name):
    """N14's dose: the base parser saved the amount written in units, IU or mEq as a per-eye dose; read by
    the ordinary rules it is no dose for a liquid product, and otherwise 1, or 1 to 2 for a range, as N10
    records for a mass amount (``mass_range_dose``)."""
    index = 0 if name in ('min', 'exmin') else 1

    def effect(row):
        written = uncounted_unit_dose(row)
        if written is None or amount(row.base[name]) is None or round(amount(row.base[name]), 6) != written[index]:
            return False
        if LIQUID_PRODUCT.search(row.form):
            return blank(row.now[name])
        expected = 1.0 if index == 0 or written[0] == written[1] else 2.0
        return amount(row.now[name]) == expected
    return effect


def quantity_doubled(row):
    """The quantity counts two sites where the base counted one: twice the base quantity, or in a taper
    (whose rounding is of the sum) exactly the taper's quantity for both eyes."""
    base_quantity, now_quantity = row.number(row.base, 'qty'), row.number(row.now, 'qty')
    if base_quantity <= 0:
        return False
    return now_quantity == 2 * base_quantity or (
        counted_sites(row) == 2 and taper_quantity(row) == now_quantity != base_quantity)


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
COURSE_LENGTH = words(r'(?:\bx|\bfor)\s*(\d+)\s*(days?|weeks?|wks?|mo|months?)\b')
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


def no_course(row):
    """No course at all: a zero length with no unit, as a schedule that is not read is saved. "0D",
    "0W" and "0M" are a schedule read with no course length, which ``course_written`` tests."""
    return bool(re.fullmatch(r'0+(?:\.0+)?', row.now['dur']))


def course_withheld(row):
    """A schedule that is not read keeps a written course, so it has no course at all only where the
    base parser read no course length either, or in a taper of two or more dosing steps, which no
    longer add up to one course; ``durSpec`` is then false."""
    return no_course(row) and row.now['durSpec'] == 'false' and (
        not duration_days(row.base['dur']) or len(taper_steps(row)) > 1)


def gone(name):
    """The answer is absent; for the course, absent altogether (``no_course``), never "0D"."""
    return no_course if name == 'dur' else lambda row: blank(row.now[name])


def read(name):
    """The answer is set to the value the directions write or imply; never merely "set".

    A dose is the amount written where a dose goes (the first amount that is not a course, frequency,
    total, time or condition; the lower bound for ``min``/``exmin``, the upper for ``max``/``ex``); a
    method a word written; a route a code or eye words written; a frequency the code of a written
    frequency phrase that no longer phrase contains; a course a length written (or the total of the
    written lengths), and no course only when none is written in a unit the parsers read;
    ``durSpec`` true exactly when a course has a length; ``prn``
    true exactly when "as needed" is written; a site count 1, or 2 for both eyes; a quantity the
    one the row's own schedule gives; ``whole`` (days 30 units last) and ``findDur`` (the course's
    days, or ``whole`` with no course) as the row's own answers give them.
    """
    if name in DOSE:
        return dose_written(name)
    exact = {'freq': frequency_written, 'route': route_written, 'qty': quantity_consistent,
             'meth': method_written, 'prn': prn_implied, 'dur': course_written, 'durSpec': course_specified,
             'sites': sites_consistent, 'whole': whole_follows, 'findDur': findDur_follows}
    test = exact[name]
    if name in ('freq', 'route', 'qty', 'meth', 'sites'):
        return lambda row: not blank(row.now[name]) and test(row)
    return test


def written_counts(row):
    """Every amount written in the directions, as numbers ("1 1/2", "½", "one", "0.25")."""
    values = set()
    for found in re.finditer(r'(?<![\w.])(' + COUNT + r')(?![\d])', row.sig, re.IGNORECASE):
        value = count_value(found.group(1))
        if value is not None:
            values.add(round(value, 6))
    return values


# A period after a count of times, as both parsers read it: "/day", " a week", " wkly", " monthly".
PERIOD_JOIN = r'\s*(?:(?:/|per|a|each|every|-)\s*)?'
PERIOD_WORD = r'(?:daily|day|weekly|wkly|week|wk|monthly|month)(?![a-z])'
# Numbers that are never the dose: a course ("x 7 days", "for 2 weeks", "x 3 mo", "5/7"), a frequency
# ("4 times", "2 x daily", "3x/day", "every 8 hrs", "q4h", "up to 3 times"), a total or other
# parenthesis ("(40 drops)"), a time or a date ("30 seconds", "8 AM", "2026-12-01") and a
# measurement condition ("BG < 4"). "N x" is a frequency only before a period ("2 x daily", "2x or
# 3x/day"): in "2 x tablets", "2 x 500 mg" and "1 x 7 days" the number before the "x" is the dose.
NOT_A_DOSE = words(
    r'(?:\bx|\bfor|\bover)\s*' + COUNT + r'\s*(?:d|days?|w|wks?|weeks?|m|mos?|months?|h|hrs?|hours?|min(?:ute)?s?'
    r'|s|secs?|seconds?|doses?)\b'
    r'|(?<![\w.])\d+/(?:52|7|12)\b'
    r'|' + COUNT + r'\s*times\b'
    r'|' + COUNT + r'\s*x(?=(?:\s*(?:-|to|or)\s*' + COUNT + r'\s*x)?' + PERIOD_JOIN + PERIOD_WORD + r')'
    r'|\b(?:every|each|q\.?)\s*' + COUNT + r'(?:\s*(?:-|to)\s*' + COUNT + r')?\s*(?:h|hrs?|hours?|d|days?|w|wks?|weeks?'
    r'|m|mos?|months?|min(?:ute)?s?)\b'
    r'|\bq\.?\s*\d+(?:-\d+)?\s*h\w*'
    r'|\([^)]*\)'
    r'|' + COUNT + r'\s*(?:s|secs?|seconds?|min(?:ute)?s?|hrs?|hours?)\b'
    r'|\d+(?::\d+)?\s*(?:am|pm)\b|\d{4}-\d{2}-\d{2}'
    r'|\b(?:bg|bs|inr|sbp|dbp|hr|bp|glucose|a1c|temp\w*)\s*(?:is\s+)?(?:<|>|<=|>=|below|above|under|over|less\s+than|greater\s+than)\s*\d+(?:\.\d+)?')
DOSE_RANGE = words(r'(?<![\w./])(' + COUNT + r')(?:\s*(?:-|to|or|ou)\s*(' + COUNT + r'))?(?![\d/])(\s*(?:mcg|mg|g)\b)?')


def first_amount(row):
    """(lower, upper, is_mass, mass unit) of the first amount in the directions that is not a course, frequency,
    total, time or condition ("Take 1 or 2 tabs" gives (1, 2, False, '')); None if there is none."""
    text = NOT_A_DOSE.sub(lambda found: ' ' * len(found.group(0)), row.sig.split(' | ')[0])
    for found in DOSE_RANGE.finditer(text):
        lower = count_value(found.group(1))
        if lower is None:
            continue
        upper = count_value(found.group(2)) if found.group(2) else lower
        unit = found.group(3).strip().lower() if found.group(3) else ''
        return round(lower, 6), round(upper if upper is not None else lower, 6), bool(unit), unit
    return None


def written_dose(row):
    """(lower, upper) of the dose written where a dose goes; None when there is none or it is a mass
    ("200 mcg"), which only a conversion by the product's strength (B06, B27, B31) makes a dose."""
    found = first_amount(row)
    return None if found is None or found[2] else found[:2]


def dose_written(name):
    """The dose is the amount written where a dose goes: ``min``/``exmin`` the lower bound of the
    first dose amount (or range), ``max``/``ex`` its upper bound."""
    index = 0 if name in ('min', 'exmin') else 1

    def effect(row):
        value, written = amount(row.now[name]), written_dose(row)
        return value is not None and value > 0 and written is not None and round(value, 6) == written[index]
    return effect


UNIT_GRAMS = {'g': 1.0, 'mg': 1e-3, 'mcg': 1e-6}
PRODUCT_STRENGTH = words(r'^(\d+(?:\.\d+)?)\s*(mcg|mg|g)\b')


def strength_counts(row):
    """(lower, upper) of the dose's mass ("200 mcg", the first amount where a dose goes) divided by the
    product's strength in mass ("100 mcg/act"); None when either is missing."""
    strength, found = PRODUCT_STRENGTH.match(row.input['dosage']), first_amount(row)
    if not strength or float(strength.group(1)) <= 0 or found is None or not found[2]:
        return None
    ratio = UNIT_GRAMS[found[3]] / (float(strength.group(1)) * UNIT_GRAMS[strength.group(2).lower()])
    return round(found[0] * ratio, 6), round(found[1] * ratio, 6)


def mass_range_dose(row):
    """N10's upper dose: 2 when a mass range ("5-10mg") is written, otherwise 1."""
    found = first_amount(row)
    return 2.0 if found is not None and found[1] != found[0] else 1.0


def dose_converted(name):
    """The dose answer is the dose's mass converted to a count of the product: ``min``/``exmin`` from
    the lower bound, ``max``/``ex`` from the upper."""
    index = 0 if name in ('min', 'exmin') else 1

    def effect(row):
        value, converted = amount(row.now[name]), strength_counts(row)
        return value is not None and converted is not None and round(value, 6) == converted[index]
    return effect


def method_written(row):
    return bool(re.search(r'(?<!\w)' + re.escape(row.now['meth']) + r'(?!\w)', row.sig, re.IGNORECASE))


PRN_WORDS = words(r'\bp\.?r\.?n\b|\b(?:as|when|if)\s+needed\b')


def prn_implied(row):
    return row.now['prn'] == ('true' if PRN_WORDS.search(row.sig) else 'false')


# A course as written. Both parsers read the units days?, weeks?, months?, mo, d, w and m ("x 3 mo"
# is saved as 3M); neither reads wk, wks or mos, which leave the course length at zero.
WRITTEN_COURSE = words(r'(?:\bx|\bfor)\s*(\d+(?:\.\d+)?)\s*(d|days?|w|wks?|weeks?|m|mos?|months?)\b|(\d+)/(52|7|12)\b')


def written_courses(row):
    """The course lengths written, in days, and their total (a taper's course)."""
    lengths = []
    for found in WRITTEN_COURSE.finditer(row.sig):
        if found.group(3):
            lengths.append(int(found.group(3)) * {'52': 7.0, '7': 1.0, '12': 30.0}[found.group(4)])
        else:
            unit = found.group(2).lower()
            lengths.append(float(found.group(1)) * (7 if unit.startswith('w') else 30 if unit.startswith('m') else 1))
    return set(lengths) | ({sum(lengths)} if lengths else set())


UNREAD_COURSE_UNIT = words(r'wks?|mos')


def course_written(row):
    days = duration_days(row.now['dur'])
    if days is None:
        return False
    if days == 0:
        # "0D": a schedule read with no course length, when none is written, or when every course
        # written is in a unit neither parser reads ("x 2 wks"); never for "x 3 mo", which both read.
        return all(UNREAD_COURSE_UNIT.fullmatch(found.group(2) or '')
                   for found in WRITTEN_COURSE.finditer(row.sig))
    return any(abs(days - length) < 0.51 for length in written_courses(row))


def course_specified(row):
    days = duration_days(row.now['dur'])
    return row.now['durSpec'] == ('true' if days else 'false')


def sites_consistent(row):
    """One site, or two where the saved route or the wording names both eyes."""
    both = row.now['route'].upper().replace('.', '') == 'OU' or bool(EYE_SITE_WORDS['OU'].search(row.sig))
    return row.now['sites'] == ('2' if both else '1')


PER_DAY_WORDS = PERIOD_JOIN + r'(?:daily|day)(?![a-z])'
PER_WEEK_WORDS = PERIOD_JOIN + r'(?:weekly|wkly|week|wk)(?![a-z])'
PER_MONTH_WORDS = PERIOD_JOIN + r'(?:monthly|month)(?![a-z])'
# Whole frequency phrases with the code each one means. A code's own words found inside a longer
# phrase of another code ("daily" in "twice daily", "twice" in "twice weekly", "2x" in "2x/week"
# and "2x wkly") do not write it.
FREQUENCY_PHRASES = [(code, words(pattern)) for code, pattern in (
    ('OD', r'\b(?:once|1\s*(?:x|times?))' + PER_DAY_WORDS),
    ('BID', r'\b(?:twice|two\s+times|2\s*(?:x|times))' + PER_DAY_WORDS),
    ('TID', r'\b(?:three\s+times|3\s*(?:x|times))' + PER_DAY_WORDS),
    ('QID', r'\b(?:four\s+times|4\s*(?:x|times))' + PER_DAY_WORDS),
    ('5 TIMES DAILY', r'\b(?:five\s+times|5\s*(?:x|times))' + PER_DAY_WORDS),
    ('6 TIMES DAILY', r'\b(?:six\s+times|6\s*(?:x|times))' + PER_DAY_WORDS),
    ('Q1WEEK', r'\b(?:once|1\s*(?:x|times?))' + PER_WEEK_WORDS),
    ('TWICE WEEKLY', r'\b(?:twice|two\s+times|2\s*(?:x|times))' + PER_WEEK_WORDS),
    ('3 TIMES WEEKLY', r'\b(?:three\s+times|3\s*(?:x|times))' + PER_WEEK_WORDS),
    ('Q1MONTH', r'\b(?:once|1\s*(?:x|times?))' + PER_MONTH_WORDS),
    ('2 TIMES MONTHLY', r'\b(?:twice|two\s+times|2\s*(?:x|times))' + PER_MONTH_WORDS),
    ('Q2WEEK', r'\bevery\s+(?:other|2(?:nd)?|second)\s+week\b'))]


def frequency_phrases(text):
    """(code, start, end) of every frequency phrase that no longer phrase of another code contains."""
    table = FREQUENCY_PHRASES + list(FREQUENCY_WORDS.items())
    found = [(code, match.start(), match.end()) for code, pattern in table for match in pattern.finditer(text)]
    return [(code, start, end) for code, start, end in found
            if not any(other != code and o_start <= start and end <= o_end and (o_end - o_start) > (end - start)
                       for other, o_start, o_end in found)]


def frequency_written(row):
    code = row.now['freq'].upper()
    if code in FREQUENCY_WORDS or code in {phrase_code for phrase_code, _ in FREQUENCY_PHRASES}:
        return any(found == code for found, _, _ in frequency_phrases(row.sig))
    hourly = re.fullmatch(r'Q(\d+(?:-\d+)?)H', code)
    if hourly:
        every = r'|\bevery\s+hour\b' if hourly.group(1) == '1' else ''
        return bool(re.search(r'\bq\.?\s*' + hourly.group(1) + r'\s*h|\bevery\s+' + hourly.group(1) + r'\s*h' + every,
                              row.sig, re.IGNORECASE))
    # Any other code ("twice weekly", "Q2Week") must be written as it is saved.
    return re.sub(r'[\s.]', '', code.lower()) in re.sub(r'[\s.]', '', row.sig.lower())


EYE_SITE_WORDS = {'OU': words(r'\b(?:each|both)\s+eyes?\b'), 'OD': words(r'\bright\s+eye\b'),
                  'OS': words(r'\bleft\s+eye\b')}


def route_written(row, text=None):
    """The saved route is written in ``text`` (the directions by default): its code (any spelling
    this script knows), or eye words."""
    code = row.now['route'].upper()
    known = 'TOP.' if code == 'TOP.' else code.replace('.', '')
    text = row.sig if text is None else text
    if known in EYE_SITE_WORDS and EYE_SITE_WORDS[known].search(text):
        return True
    if known in ROUTE_WORD:
        return bool(ROUTE_WORD[known].search(text))
    return bool(re.search(r'(?<![\w.])' + re.escape(row.now['route']) + r'(?![\w])', text, re.IGNORECASE))


def doses_per_day(code):
    """Doses a day for a saved frequency code, or None for one this script does not know."""
    code = code.upper()
    if code in PER_DAY:
        return PER_DAY[code]
    for pattern, value in ((r'Q(\d+)(?:-\d+)?H', lambda n: 24 / n), (r'Q(\d+)WEEK', lambda n: 1 / (7 * n)),
                           (r'Q(\d+)MONTH', lambda n: 1 / (30 * n)), (r'(\d+) TIMES DAILY', lambda n: n),
                           (r'(\d+) TIMES WEEKLY', lambda n: n / 7), (r'(\d+) TIMES MONTHLY', lambda n: n / 30)):
        found = re.fullmatch(pattern, code)
        if found and int(found.group(1)):
            return value(int(found.group(1)))
    return {'TWICE WEEKLY': 2 / 7}.get(code)


def taper_steps(row):
    """Steps of a taper (a "then rinse mouth" is not a step); one step when there is no taper."""
    text = THEN_NON_DOSE.sub(' ', row.sig.split(' | ')[0])
    return [step for step in TAPER_JOIN.split(text) if step.strip()]


def schedule_quantity(row):
    """ceil(doses in the course x dose x sites) for a single-step schedule, with at least one dose in a
    course shorter than the interval; None if not computable."""
    per_day, days, dose = doses_per_day(row.now['freq']), duration_days(row.now['dur']), amount(row.now['max'])
    if None in (per_day, days, dose) or not days or len(taper_steps(row)) != 1:
        return None
    # A frequency less often than daily gives whole doses: "once weekly x 1.5 weeks" is 2 doses.
    doses = per_day * days if per_day >= 1 else math.ceil(round(per_day * days, 6))
    return math.ceil(round(max(doses, 1) * dose * counted_sites(row), 6))


def counted_sites(row):
    """The sites a quantity counts: the saved multiplier, or where a taper or cycle saves none (0),
    two for both eyes and otherwise the base parser's count or one."""
    if amount(row.now['sites']):
        return amount(row.now['sites'])
    if row.now['route'].upper().replace('.', '') == 'OU' or EYE_SITE_WORDS['OU'].search(row.sig):
        return 2
    return amount(row.base['sites']) or 1


def taper_quantity(row, first_dose=None):
    """ceil(sites x the sum over steps of dose x doses a day x course days): the first step's dose is
    the saved maximum (or ``first_dose``), a later step's the first amount it writes; None if a step
    has no frequency word, single course length or amount this script can read."""
    steps = taper_steps(row)
    if len(steps) < 2:
        return None
    total = 0.0
    for index, step in enumerate(steps):
        holder = type('Step', (), {'sig': step})()
        hourly = re.search(r'\bq\.?\s*(\d+)\s*h', step, re.IGNORECASE)
        per_day = 24 / int(hourly.group(1)) if hourly and int(hourly.group(1)) else next(
            (DOSES_PER_DAY[code] for code, pattern in FREQUENCY_WORDS.items()
             if code in DOSES_PER_DAY and pattern.search(step)), None)
        lengths = [length for found in WRITTEN_COURSE.finditer(step) for length in written_courses(
            type('Step', (), {'sig': found.group(0)})())]
        if index == 0:
            dose = amount(row.now['max']) if first_dose is None else first_dose
        else:
            found = re.search(r'(?<![\w.])(' + COUNT + r')(?![\d])', step, re.IGNORECASE)
            dose = count_value(found.group(1)) if found else None
        if per_day is None or len(lengths) != 1 or dose is None:
            return None
        total += dose * per_day * lengths[0]
    return math.ceil(round(total * counted_sites(row), 6))


def scaled_quantity(row):
    """The base quantity scaled by the change in dose and sites: base x (now dose x sites) /
    (base dose x sites), or None when the base counted nothing."""
    base_qty, base_dose, now_dose = amount(row.base['qty']), amount(row.base['max']), amount(row.now['max'])
    base_sites, now_sites = amount(row.base['sites']) or 1, amount(row.now['sites']) or 1
    if not base_qty or not base_dose or now_dose is None:
        return None
    return base_qty * (now_dose * now_sites) / (base_dose * base_sites)


def quantity_consistent(row):
    """The quantity is the one the row's own schedule gives, or the base quantity scaled by the
    change in dose and sites; never just "set", "higher" or "lower"."""
    now_qty = amount(row.now['qty'])
    if now_qty is None:
        return False
    for expected in (schedule_quantity(row), taper_quantity(row), cycle_quantity(row), scaled_quantity(row)):
        if expected is not None:
            return now_qty == math.ceil(round(expected, 6))
    return False


def quantity_scaled(row):
    """The quantity is the base quantity scaled by the change in dose and sites."""
    expected, now_qty = scaled_quantity(row), amount(row.now['qty'])
    return expected is not None and now_qty == math.ceil(round(expected, 6))


def expected_whole(row):
    """Days that 30 units last: floor(floor(30 / (dose x sites)) / doses a day), or None."""
    per_day, dose = doses_per_day(row.now['freq']), amount(row.now['max'])
    sites = amount(row.now['sites']) or 1
    if not per_day or not dose:
        return None
    return math.floor(round(math.floor(round(30 / (dose * sites), 6)) / per_day, 6))


def interval_unit_days(code):
    """7 for a weekly-based frequency code, 30 for a monthly one, else 1."""
    code = code.upper()
    return 7 if 'WEEK' in code else 30 if 'MONTH' in code else 1


def whole_follows(row):
    expected = expected_whole(row)
    return expected is not None and amount(row.now['whole']) == expected


def findDur_follows(row):
    """``findDur`` is the course's number ("7D" gives 7, "4W" gives 4), or the supply's days when no
    course length is saved."""
    found = re.fullmatch(r'(\d+(?:\.\d+)?)([DWM])', row.now['dur'])
    value = amount(row.now['findDur'])
    if value is None:
        return False
    if found and float(found.group(1)) > 0:
        return value == float(found.group(1))
    # No course: the days the supply lasts (``whole`` for 30 units, or the quantity the prescriber
    # entered), in the unit of a written empty course ("x 0 days") or else the frequency's own unit
    # (weeks for a weekly code, months for monthly).
    supply = supply_days(row)
    unit = {'D': 1, 'W': 7, 'M': 30}[found.group(2)] if found and FIELD_COURSE_UNIT.search(row.sig) \
        else interval_unit_days(row.now['freq'])
    return supply is not None and value == math.floor(round(supply / unit, 6))


FIELD_COURSE_UNIT = words(r'(?:\bx|\bfor)\s*0\s*(?:d|days?|w|wks?|weeks?|m|mo|months?)\b')


def supply_days(row):
    """Days the supply lasts: ``whole`` (30 units), or with an entered quantity
    floor(floor(quantity / (dose x sites)) / doses a day)."""
    entered = amount(row.input.get('quantity', ''))
    if not entered:
        return amount(row.now['whole'])
    per_day, dose = doses_per_day(row.now['freq']), amount(row.now['max'])
    if not per_day or not dose:
        return None
    sites = amount(row.now['sites']) or 1
    return math.floor(round(math.floor(round(entered / (dose * sites), 6)) / per_day, 6))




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


TAPER_QUESTION = TAPER_MESSAGE + ' before calculating the quantity.'
MESSAGE_SEPARATOR = re.compile(r'(?<=\.), ')


def message_list(value):
    """The messages of a ``viol`` answer, in order: ``[a., b.]`` gives ``['a.', 'b.']``. A message may
    hold a comma ("Write the dose, frequency and ..."), never a full stop followed by one."""
    inner = value[1:-1] if value.startswith('[') and value.endswith(']') else value
    return [message for message in MESSAGE_SEPARATOR.split(inner) if message]


def without_questions(row, *questions):
    """The base messages without those starting with one of ``questions``, as a sorted list."""
    return sorted(message for message in message_list(row.base['viol']) if not message.startswith(questions))


def step_question_dropped(row):
    """B36's messages, exactly: the base ones without the step question, plus B21's taper question where
    a taper is written ("then", "followed by"); the base parser asked the step question."""
    if STEP_MESSAGE not in message_list(row.base['viol']):
        return False
    expected = without_questions(row, STEP_MESSAGE)
    now = sorted(message_list(row.now['viol']))
    return now == expected or (bool(TAPER_JOIN.search(row.sig)) and TAPER_QUESTION not in expected
                               and now == sorted(expected + [TAPER_QUESTION]))


def step_clarification_dropped(row):
    """The base clarification was the step question; the current one is none (the taper and dispensing
    questions carry none), or one of the remaining base messages."""
    if row.base['clar'] != STEP_MESSAGE or not step_question_dropped(row):
        return False
    return row.now['clar'] == '<null>' or row.now['clar'] in without_questions(row, STEP_MESSAGE)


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
COUNT_READ = merge({'qty': read('qty')}, each(('whole', 'findDur'), read))
# No schedule: no frequency, sites or count. A written course stays (see ``course_withheld``).
NO_SCHEDULE = merge(each(('freq', 'sites'), gone), {'dur': course_withheld, 'durSpec': course_withheld}, NO_COUNT)
SCHEDULE_READ = merge(each(('freq', 'sites'), read), each(('dur', 'durSpec'), read), COUNT_READ)
# Another eye counted: a second site, a larger quantity and fewer days from it.
MORE_SITES = {'sites': lambda row: row.now['sites'] == '2' and row.base['sites'] != '2',
              'qty': lambda row: quantity_consistent(row), 'whole': read('whole'), 'findDur': read('findDur')}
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
    """The course is now absent altogether, or a shorter length written in the directions (the first
    step's). "0D" is neither, unless no course is written in a unit the parsers read or the first
    course written is itself zero ("x 0 days, then ...")."""
    if no_course(row):
        return True
    base_days, now_days = duration_days(row.base['dur']), duration_days(row.now['dur'])
    if now_days == 0:
        first = WRITTEN_COURSE.search(row.sig)
        return course_written(row) or bool(first and first.group(1) and float(first.group(1)) == 0)
    return None not in (base_days, now_days) and now_days < base_days and course_written(row)


def findDur_follows_course(row):
    """``findDur`` is the number of the course now saved ("7D" gives 7)."""
    found = re.fullmatch(r'(\d+(?:\.\d+)?)[DWM]', row.now['dur'])
    return bool(found) and amount(row.now['findDur']) == float(found.group(1))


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
    return blank(row.now['route']) or route_written(row, elsewhere)


def french_sites(row):
    """No eye counted for `ou`: fewer sites, or the sites of the route now read."""
    return sites_consistent(row)


DAYS_PER_WEEK_FRACTION = re.compile(r'(?<![\d/])([1-7])/7(?![\d/])')
GRAM_RANGE = words(r'(?<![\w.])(' + COUNT + r')(?:\s*(?:-|to|or|ou)\s*(' + COUNT + r'))?\s*(?:g|gm|grams?)\b')
MG_STRENGTH = words(r'^(\d+(?:\.\d+)?)\s*mg$')


DOSES_PER_DAY = {'OD': 1, 'BID': 2, 'TID': 3, 'QID': 4, 'QHS': 1, 'Q1WEEK': 1 / 7, 'Q1MONTH': 1 / 30}


def taper_undoubled_quantity(row):
    """Half the base quantity (one eye, not two), plus the first step's extra doses from its new upper
    bound: first-step doses = doses a day x the first step's written course; None if not computable."""
    join = TAPER_JOIN.search(row.sig)
    base_qty, base_dose, now_dose = amount(row.base['qty']), amount(row.base['max']), amount(row.now['max'])
    if not join or None in (base_qty, base_dose, now_dose):
        return None
    step = row.sig[:join.start()]
    per_day = next((DOSES_PER_DAY[code] for code, pattern in FREQUENCY_WORDS.items()
                    if code in DOSES_PER_DAY and pattern.search(step)), None)
    courses = [length for length in written_courses(type('Step', (), {'sig': step})())]
    if per_day is None or len(courses) != 1:
        return None
    return base_qty / 2 + (now_dose - base_dose) * per_day * courses[0]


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
     lambda row: not EYE_PRODUCT.search(row.sig) and not eye_code_read_as_a_word(row)
     and ((row.form != '' and not is_eye_product(row) and bool(BARE_OU_OS.search(outside_french_or(row))))
          or (row.form == '' and bool(LOWER_OU_OS.search(outside_french_or(row))))),
     lambda row: more_sites(row) or eye_clarification_added(row)
     or (quantity_doubled(row) and row.now['max'] == row.base['max']),
     # An eye site counted: a second site, or a check about the eyes (OD's own question is B22).
     merge(MORE_SITES, messages(adds=(SEPARATE_MESSAGE, ALLOCATION_MESSAGE, COURSE_MESSAGE)),
           # A bare `os` counts one eye where the base parser counted none.
           {'sites': lambda row: row.now['sites'] != row.base['sites'] and (
               row.now['sites'] == '2' or (row.now['sites'] == '1' and row.now['route'].upper().replace('.', '') == 'OS'))}))

rule('R2', 'A note in a later sentence with a number and a unit ("Max. 2 tablets per 24 hours", '
     '"Total: 14 tablets", "Strength: 500 mg") is read as a second dose: the route, frequency and '
     'quantity are dropped, or an eye product gets the frequency clarification',
     'Regression: the note limits or describes the course; it is not a dose. Fixed in Task 4. A hold or '
     'dose change written beside the note still withholds the schedule (B07); a supply line with a '
     'count ("Qty:30-60 tablets") is N13.',
     '#7327 (fixed in Task 4)',
     lambda row: bool(LATER_SENTENCE_NOTE.search(row.sig)) and not HOLD_OR_CHANGE.search(row.sig)
     and not eye_code_read_as_a_word(row),
     lambda row: frequency_dropped(row) or route_dropped(row)
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE),
     WITHHELD)

rule('R3', 'Two routes written ("SC or IM", "1 patch SL", "2 supp INH"): the first written is saved',
     'Regression: the base parser saved the route by its priority order (PO, SL, IM, SC, PATCH, TOP., '
     'INH, SUPP, then the eye codes); a prescriber reading the saved route expects the same. Fixed in '
     'Task 5.',
     '#7327 (fixed in Task 5)',
     lambda row: not (row.base['route'].lower() == 'ou' and FRENCH_OR.search(row.sig))
     and not eye_code_read_as_a_word(row),
     first_written_route_saved,
     {'route': first_written_route_saved})

rule('R4', 'Parse time grows with the square of a long whitespace run',
     'Regression in time only: no answer differs on this input set, so no row can match and the count '
     'is 0 by construction. Task 6 adds the bound-length budget tests that pin it.',
     '#7327 (fixed in Task 6)',
     lambda row: False, lambda row: False, {})

rule('N01', 'Defect: a dotted `O.U.` or `O.S.` on a product that is not an eye product doubles the '
     'quantity',
     'Not intended. The base parser saved the same route but counted one site for a tablet or capsule '
     'product; R1 covers only the bare words. Fixed in Task 3: with no eye wording, the abbreviation is '
     'an eye site only on a blank drug form.',
     '#7327 (fixed in Task 3)',
     lambda row: row.form != '' and not is_eye_product(row) and not EYE_PRODUCT.search(row.sig)
     and bool(DOTTED_EYE_CODE.search(row.sig)) and not eye_code_read_as_a_word(row),
     lambda row: more_sites(row) or (quantity_doubled(row) and row.now['max'] == row.base['max']),
     MORE_SITES)

rule('N02', 'Defect: a mixed number written with "and" and its unit (tab, cap, puff, mL or unit) against the '
     'fraction ("1 and 1/2mL") is read as a second dose: no route or frequency',
     'Not intended. "1 and 1/2mL" is one amount, 1.5 mL; the base parser kept the route and frequency. '
     'Fixed in Task 6b: the mixed number is read to its last digit, so the unit after it no longer reads '
     'as an added dose ("and 1 tab at night"). With mL or units against the fraction the dose is 1.5; with '
     'tab or cap against it no dose is read, as for "1tablet" and "1/2tab", and never its whole part.',
     '#7327 (fixed in Task 6b)',
     has(AND_FRACTION_AGAINST_UNIT),
     frequency_dropped,
     WITHHELD)

rule('N03', 'Defect: on an eye product, "Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days" '
     'saves the first step\'s 1000 IU as the dose and course; every other product reads no dose for it',
     'Not intended. The same taper should give the same dose whatever the product; the unit step '
     'without a method makes the taper dose-less elsewhere (B03). Fixed in Task 6c: a sequence dosed in '
     'units keeps the question its whole reading asks but no dose from that reading, so an eye product '
     'reads no dose and asks for one frequency per step (B15).',
     '#7327 (fixed in Task 6c)',
     lambda row: is_eye_product(row) and bool(TAPER_JOIN.search(row.sig)) and units_without_method(row),
     lambda row: dose_gained(row) and row.base['ex'] == 'null/null',
     merge(DOSE_READ, each(('meth', 'dur', 'durSpec', 'findDur'), read),
           messages(adds=(STEP_MESSAGE,), removes=(TAPER_MESSAGE,))))

rule('N04', 'Defect: in an eye direction with a hold or dose change, the dose is dropped as well as the '
     'route and frequency',
     'Not intended. The hold withholds the schedule (B07) but the written dose stays the dose, as it '
     'does for "Instill 1 drop in each eye BID. Hold drops ...". Fixed in Task 6c for one dosing step: '
     'the dose is read against the written route and frequency, as the base parser read it. Left for a '
     'taper with a held step (the rows below): an eye taper is refused at the step clarification before '
     'any step is read (SigParser.parseInternal), and without eye wording the same taper is refused with '
     'the taper question and no dose; whether a taper with a withheld step keeps its first step\'s dose is '
     'a question for the step documents (Tasks 9 and 12).',
     '#7327 (taper rows to be scheduled)',
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row)
     and not units_without_method(row) and not STRENGTH_AMOUNT.search(row.sig),
     dose_dropped,
     merge(NO_DOSE, WITHHELD))

rule('N05', 'Defect: "Rub well in 2 mEq in each eye 3x/day x 1.5 weeks. Increase to 2 tabs if needed" on '
     'a tablet product saves a dose of 1, a number the directions do not give',
     'Not intended. With the schedule withheld for the dose change (B07), the dose should be the written '
     'amount or none. Fixed in Task 6c with N04, its cause: the withheld schedule dropped the eye route '
     'the 2 mEq is read against, so the mass was counted as one unit.',
     '#7327 (fixed in Task 6c)',
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row),
     lambda row: row.dose_read(row.now) and row.dose_read(row.base)
     and row.now['min'] != row.base['min'] and row.now['min'] not in written_numbers(row),
     merge(each(DOSE, lambda name: now_equals(name, lambda row: 1.0)), WITHHELD))

rule('N06', 'Defect: a taper whose first step names two routes and ends "b.i.d. PRN" ("Inject ½ supp po '
     'b.i.d. PRN x 3 days, then 2 tabs OD x 5 days") is read as two sentences with two doses: the `OD` '
     'question of the second step is not asked',
     'Not intended. "PRN" after "b.i.d." goes on with the same step, and the base parser asked whether '
     '`OD` meant the right eye or once daily. Since Task 4 the first step\'s route is kept, and since '
     'Task 5 it is the base parser\'s po (R3). Fixed in Task 6c: "as needed" in any case after a dotted '
     'schedule abbreviation does not end the sentence.',
     '#7327 (fixed in Task 6c)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and route_position(row, 'PO') is not None
     and route_position(row, 'SUPP') is not None,
     lambda row: OD_MESSAGE in row.base['viol'] and OD_MESSAGE not in row.now['viol'],
     messages(removes=(OD_MESSAGE,)))

rule('N07', 'Defect: "Inhale 0.25mg IV every month PRN for 5 days only, then 2 tabs OD x 5 days" on a '
     'tablet product with no strength saves a dose of 1 and one 10-day schedule',
     'Not intended. Neither step writes a dose of 1, and the two steps have different doses and '
     'frequencies; the base parser asked for every step\'s dose, frequency and duration. Fixed in Task 6b '
     'with N10, its cause: without a strength the first step\'s 0.25 mg is no dose, so the taper again '
     'asks for every step\'s dose.',
     '#7327 (fixed in Task 6b)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and bool(STRENGTH_AMOUNT.search(row.sig))
     and bool(COUNTED_METHOD.search(row.sig) or re.match(r'\s*inhale\b', row.sig, re.IGNORECASE)),
     lambda row: dose_gained(row) and row.now['min'] not in written_numbers(row)
     and TAPER_MESSAGE in row.base['viol'],
     merge(each(DOSE, lambda name: now_equals(name, lambda row: 1.0)),
           each(('meth', 'freq', 'prn', 'qty'), read), each(('dur', 'durSpec'), read),
           {'findDur': read('findDur')}, messages(removes=(TAPER_MESSAGE,))))

rule('N08', 'Defect: a days-per-week fraction ("5/7", five days a week) is read as the dose, and no '
     'course is read',
     'Not intended. "Use 1 ou 2 drop orally 5/7 QID" doses 1 or 2 drops on five days a week; the '
     'base parser read no dose. Fixed in Task 6b: a fraction over seven is never a dose (B33).',
     '#7327 (fixed in Task 6b)',
     lambda row: bool(DAYS_PER_WEEK_FRACTION.search(row.sig)),
     lambda row: any(abs(row.number(row.now, 'max') - int(found.group(1)) / 7) < 1e-6
                     for found in DAYS_PER_WEEK_FRACTION.finditer(row.sig)),
     merge(each(DOSE, lambda name: lambda row: any(abs((amount(row.now[name]) or 0) - int(found.group(1)) / 7) < 1e-6
                                                   for found in DAYS_PER_WEEK_FRACTION.finditer(row.sig))),
           # The fraction taken as the dose is not read as a course either: no course length.
           {'dur': lambda row: row.now['dur'] == '0D' and all(
               DAYS_PER_WEEK_FRACTION.fullmatch(found.group(0)) for found in WRITTEN_COURSE.finditer(row.sig))}))

rule('N09', 'Defect: a taper with a step in units and a later `OD` step ("Use 0.25 IU at bedtime, then 2 '
     'tabs OD x 5 days") reads `OD` as once daily without asking',
     'Not intended. B22 asks whether OD means the right eye or once daily in a taper step; here the '
     'later step\'s OD is saved as the frequency for the whole taper. Fixed in Task 6c: a sequence dosed '
     'in units saves a frequency only when every step reads it, so this taper asks for every step\'s '
     'dose, frequency and duration, as the base parser did.',
     '#7327 (fixed in Task 6c)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and units_without_method(row)
     # Only the directions: some literal fixture inputs carry " | "-separated expected columns.
     and bool(OD_CODE.search(row.sig.split(' | ')[0][TAPER_JOIN.search(row.sig).end():])),
     lambda row: row.now['freq'] == 'OD' and blank(row.base['freq']) and OD_MESSAGE not in row.now['viol'],
     merge({'freq': lambda row: row.now['freq'] == 'OD'}, each(('dur', 'durSpec'), read),
           {'findDur': read('findDur')}, messages(removes=(TAPER_MESSAGE,))))

rule('N10', 'Defect: a mass amount in digits (mg or mcg) after `Inhale`, `Inject`, `Insert` or `Use` on a '
     'product with no strength in mass saves a dose of 1, or 1 to 2 for a range ("Use 0.25 mcg p.o.", '
     '"Inhale 5-10mg" on a tablet)',
     'Not intended. Without a strength the amount cannot be counted (B26), so no dose should be read. '
     'A mass is not a count: "1 mg" is a mass of 1 mg, not a count of 1. Fixed in Task 6b: after these '
     'methods a mass is converted by the product strength only.',
     '#7327 (fixed in Task 6b)',
     lambda row: bool(STRENGTH_AMOUNT.search(row.sig)) and not PRODUCT_STRENGTH.match(row.input['dosage'])
     and bool(COUNTED_METHOD.search(row.sig)),
     lambda row: dose_gained(row) and first_amount(row) is not None and first_amount(row)[2],
     merge(each(('min', 'exmin'), lambda name: now_equals(name, lambda row: 1.0)),
           each(('max', 'ex'), lambda name: now_equals(name, mass_range_dose)),
           messages(adds=(DISPENSING_MESSAGE,))))

WORD_MASS = words(r'(?<![\w.])(?:one|two|three|four|five|six|seven|eight|nine|ten|half|a\s+half)\s*(?:mcg|mg|g)\b')


def word_mass_dose(name):
    """N11: the dose is the number the word says ("two mg" gives 2)."""
    index = 0 if name in ('min', 'exmin') else 1
    return now_equals(name, lambda row: first_amount(row)[index] if first_amount(row) else None)


rule('N11', 'Defect: a mass amount written as a word ("two mg", "one mcg") after `Inhale`, `Inject`, '
     '`Insert` or `Use` saves that number as a count of the product, whatever its strength ("Insert two '
     'mg BID" of a 250 mg/5 mL suspension saves 2)',
     'Not intended. A mass is not a count: it should be converted by the product strength (B06) or, '
     'with no strength in mass, give no dose (B26). Fixed in Task 6b: after these methods "two mg" is '
     'read as a mass, as "2 mg" is.',
     '#7327 (fixed in Task 6b)',
     lambda row: bool(WORD_MASS.search(row.sig)) and bool(re.match(r'\s*(?:inhale|inject|insert|use)\b', row.sig,
                                                                   re.IGNORECASE)),
     lambda row: dose_gained(row) and first_amount(row) is not None and first_amount(row)[2],
     merge(each(DOSE, word_mass_dose), messages(adds=(DISPENSING_MESSAGE,))))

def eye_code_on_other_product(row):
    """An `OU` or `OS`, bare or dotted, in directions with no eye wording for a named product that is
    not an eye product: since Task 3 the abbreviation is not an eye site there."""
    return row.form != '' and not is_eye_product(row) and not EYE_PRODUCT.search(row.sig) \
        and bool(BARE_OU_OS.search(row.sig) or DOTTED_EYE_CODE.search(row.sig))


def written_course_total(row):
    """The total of the course lengths written, in days; 0 with none ("until finished" writes none)."""
    total = 0.0
    for found in WRITTEN_COURSE.finditer(row.sig):
        if found.group(3):
            total += int(found.group(3)) * {'52': 7.0, '7': 1.0, '12': 30.0}[found.group(4)]
        else:
            unit = found.group(2).lower()
            total += float(found.group(1)) * (7 if unit.startswith('w') else 30 if unit.startswith('m') else 1)
    return total


def course_is_written_total(row):
    """The saved course is the total of the written step lengths (none when none is written)."""
    return abs((duration_days(row.now['dur']) or 0.0) - written_course_total(row)) < 1e-9


def taper_questions_dropped(row):
    """The messages are exactly the base ones without the step and taper questions."""
    return sorted(message_list(row.now['viol'])) == without_questions(row, STEP_MESSAGE, TAPER_MESSAGE)


def unit_taper_not_read(row):
    """N12's change: a taper ("then", "followed by") with a step amount in units or IU and no dose read
    now saves no frequency, asks nothing the base parser did not ask besides dropping its step or taper
    question, and saves the total of the written step lengths; the base parser saved a frequency or asked
    one of the two questions."""
    base = message_list(row.base['viol'])
    asked = STEP_MESSAGE in base or TAPER_QUESTION in base
    return not row.dose_read(row.now) and blank(row.now['freq']) and (frequency_dropped(row) or asked) \
        and taper_questions_dropped(row) and course_is_written_total(row)


rule('N12', 'Defect: a taper step that writes its amount in units or IU, not read as a dose, leaves the '
     'directions unread as a taper: no frequency is saved and B21\'s taper question is not asked, while the '
     'saved course is the total of the written step lengths ("10 unit OU every 8 hrs x 7d then 1 tab daily x '
     '7 days" on a tablet; "take 0.25 international units O.S. QHS until finished followed by 1 tab daily '
     'for 7 days" on a solution in units)',
     'Not intended; to be scheduled. The steps differ in dose and frequency, so no one frequency can be '
     'saved, but B21\'s taper question, which says why, is not asked; an "until finished" step adds no '
     'length to the course. Until Task 11 the eye code hid this: the base parser read it as an eye site, '
     'asked for one supported frequency per step or the taper question, and read only the first step\'s '
     'course. Task 11 reads the abbreviation as a word (B35, B36); the same directions without it read the '
     'same way on the base parser and on Task 11.',
     '#7327 (exposed by Task 11; to be scheduled)',
     lambda row: bool(TAPER_JOIN.search(row.sig)) and bool(TYPED_UNITS.search(row.sig)),
     unit_taper_not_read,
     merge({'freq': gone('freq'), 'meth': read('meth'), 'findDur': read('findDur'),
            'dur': course_is_written_total, 'durSpec': read('durSpec')},
           {'viol': taper_questions_dropped,
            'clar': lambda row: taper_questions_dropped(row) and blank(row.now['clar'])}))

rule('N13', 'Defect: on an eye product, a supply line with a count after directions with no schedule '
     '("Take as directed", then "Qty:30-60 tablets" on the next line) is read as a second dosing step: '
     'the save asks for one supported frequency per step and no eye site is counted',
     'Not intended. The count is a supply, not a dose; the base parser asked nothing and counted one '
     'site. Task 4 made the later-sentence ceilings, totals and strengths notes (R2); reading every '
     'supply line as a note instead moves about 260 other rows away from the base parser\'s answers. '
     'Fixed in Task 6c at the cause: after punctuation an extra dose is one amount, as in the base '
     'parser, so the range "30-60 tablets" is not one; a single count ("Qty:30 tabs") still reads as a '
     'dose in both parsers.',
     '#7327 (fixed in Task 6c)',
     lambda row: is_eye_product(row) and bool(LATER_SUPPLY_COUNT.search(row.sig)),
     lambda row: blank(row.base['freq']) and blank(row.now['freq'])
     and row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE,
     merge({'sites': lambda row: row.now['sites'] == '0' and row.base['sites'] != '0'},
           messages(adds=(STEP_MESSAGE,))))

rule('N14', 'Defect: an amount in units, IU or mEq beside an `ou` or `os` read as a word, on a product that is '
     'not an eye product, saves a dose of 1, or 1 to 2 for a range, and the count from it; none on a liquid '
     'product ("Take ½ international units O.S. once a week for 2/52" on a tablet saves 1, was 0.5)',
     'Not intended; to be scheduled. An amount in units is not a count of the product: without a strength '
     'in that unit it cannot be counted (B26), as N10 records for a mass amount. The base parser kept the '
     'written amount as a dose for each eye only because it read the abbreviation as an eye site; Task 11 '
     'reads it as a word (B35, B36), and the ordinary reading N10 calls a defect takes over. The same '
     'directions without the abbreviation read the same way on the base parser.',
     '#7327 (exposed by Task 11; to be scheduled)',
     lambda row: eye_code_written_as_a_word(row) and bool(UNCOUNTED_UNIT_AMOUNT.search(row.sig)),
     lambda row: any(ordinary_unit_dose(name)(row) for name in DOSE if name in row.changed),
     merge({name: ordinary_unit_dose(name) for name in DOSE},
           # The count follows the dose: none with no dose, the row's own count with a dose of 1 or 1 to 2.
           {name: lambda row, name=name: any(ordinary_unit_dose(dose)(row) for dose in DOSE)
            and (gone(name)(row) if LIQUID_PRODUCT.search(row.form) else read(name)(row))
            for name in ('qty', 'whole', 'findDur')}))

rule('B02', 'Dotted `p.o.` and `per os` save route `PO`; `os` in "per os" is not an eye site',
     'Intended: both are the oral route; the base parser saved nothing or read `os` as the left eye. '
     'When another route code is written before a dotted `p.o.` ("2 supp p.o."), the base parser saved '
     'that code; `PO` is saved now because PO comes first in the base priority order (Task 5).',
     'PR #7327 item 3',
     lambda row: bool(DOTTED_PO.search(row.sig) or PER_OS.search(row.sig)),
     lambda row: row.now['route'].upper() == 'PO' and row.base['route'].upper() != 'PO',
     merge({'route': lambda row: row.now['route'].upper() == 'PO', 'sites': sites_consistent, 'qty': quantity_scaled,
            'whole': read('whole'), 'findDur': read('findDur')}, messages(removes=EYE_CHECKS)))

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
     'packets, patches, mL, mg, mcg, puffs) are read as the method, with their dose (a mass amount '
     'divided by the product strength) and quantity',
     'Intended: these are administration methods; the base parser read only Take, Apply, Rub well in, '
     'Instill and a narrower counted list.',
     'PR #7327 item 2',
     has(COUNTED_METHOD),
     lambda row: row.now['meth'] != row.base['meth']
     and row.now['meth'].lower() in ('inject', 'insert', 'inhale', 'use'),
     merge({'meth': lambda row: row.now['meth'].lower() in ('inject', 'insert', 'inhale', 'use') and method_written(row)},
           DOSE_READ, each(DOSE, dose_converted), COUNT_READ, messages(adds=(DISPENSING_MESSAGE,))))

rule('B09', 'A laboratory or vital-sign value in a condition (`INR = 3`, `A1C = 7`, `SBP != 140`) is a '
     'threshold, not a dose',
     'Intended: a measurement threshold is not an amount to administer; the base parser saved it as '
     'the dose.',
     '#7223',
     has(LAB_THRESHOLD),
     lambda row: row.base['min'] in threshold_values(row) and row.now['min'] != row.base['min'],
     merge(each(DOSE, threshold_dose),
           {'qty': either(quantity_scaled, gone('qty')), 'whole': either(read('whole'), gone('whole')),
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
           {'freq': read('freq')}, each(('dur', 'durSpec'), read),
           {'qty': read('qty'),
            'whole': read('whole'), 'findDur': read('findDur')},
           messages(adds=(DISPENSING_MESSAGE,), removes=EYE_CHECKS + (STEP_MESSAGE,))))

rule('B08', 'Bare upper-case `OU`, `O.U.`, `OS` or `O.S.` with a blank drug form is an eye site',
     'Intended: with no product to say otherwise, the upper-case abbreviation is the eye; the quantity '
     'counts each eye. Since Task 3 only this spelling on a blank form counts; on a named product that '
     'is not an eye product, and in lower case, the abbreviation is not an eye site (R1, N01).',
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
            'dur': cycle_course_read,
            'durSpec': lambda row: cycle_course_read(row) and row.now['durSpec'] == 'true',
            'qty': now_equals('qty', cycle_quantity),
            'findDur': lambda row: cycle_course_read(row) and row.now['findDur'] == row.now['dur'][:-1]}))

rule('B32', 'A hold or dose change (B07) with an `OU` or `OS` on a named product that is not an eye '
     'product, and no eye wording: no route, and no step clarification; no frequency or quantity either way',
     'Intended with Task 3 and B07: on such a product the abbreviation is not an eye site, and B07 '
     'withholds the route and frequency of a direction that is not an eye direction without asking. The '
     'base parser asked for one frequency per step only because it saved the abbreviation as an eye route.',
     '#7327',
     lambda row: eye_code_on_other_product(row) and bool(HOLD_OR_CHANGE.search(row.sig)),
     lambda row: route_dropped(row) and row.base['route'].upper().replace('.', '') in ('OU', 'OS')
     and clarification_removed((STEP_MESSAGE,))(row) and blank(row.now['clar'])
     and row.base['freq'] == row.now['freq'] == '' and blank(row.base['qty']) and blank(row.now['qty']),
     merge({'route': gone('route')}, messages(removes=(STEP_MESSAGE,))))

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
     {'min': read('min'), 'exmin': read('exmin')})

rule('B18', 'An oral dose in international units with a product strength in international units is '
     'converted to a count of tablets or capsules',
     'Intended: "Take 2000 international units" of a 1000 international unit tablet is 2 tablets; the '
     'base parser saved 1.',
     'PR #7327',
     lambda row: bool(WRITTEN_IU.search(row.sig)) and 'international unit' in row.input['dosage'].lower(),
     converted_by_strength,
     merge(each(DOSE, lambda name: now_equals(name, strength_converted_dose)),
           {'qty': quantity_scaled, 'whole': read('whole')}))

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
     merge(NO_DOSE, WITHHELD, {'dur': course_shortened, 'findDur': either(gone('findDur'), findDur_follows_course)},
           messages(adds=(TAPER_MESSAGE,))))

rule('B22', '`OD` in a taper step or in eye wording asks whether it means the right eye or once daily, '
     'and no step is read until it is answered',
     'Intended: OD is ambiguous; the base parser read it as once daily in a later step.',
     '#7223',
     has(OD_CODE),
     lambda row: (OD_MESSAGE in row.now['viol'] and OD_MESSAGE not in row.base['viol'])
     or (row.now['clar'].startswith(OD_MESSAGE) and not row.base['clar'].startswith(OD_MESSAGE)),
     merge(NO_DOSE, NO_SCHEDULE, {'route': gone('route'), 'meth': gone('meth'), 'dur': course_shortened,
                                  'findDur': either(gone('findDur'), findDur_follows_course)},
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
     lambda row: row.base['route'].lower() != 'ou' and now_equals('qty', taper_undoubled_quantity)(row),
     {'qty': now_equals('qty', taper_undoubled_quantity)})

rule('B31', 'An amount in grams of a product whose strength is in milligrams is converted to a count '
     '("1 ou 2g" of a 250 mg capsule is 4 to 8 capsules)',
     'Intended: the base parser saved the bare number of grams as the count of capsules.',
     'PR #7327',
     lambda row: bool(GRAM_RANGE.search(row.sig)) and bool(MG_STRENGTH.match(row.input['dosage'])),
     lambda row: now_equals('max', gram_count(1))(row),
     {name: now_equals(name, gram_count(0 if name in ('min', 'exmin') else 1)) for name in DOSE})

# A course written with x or for ("x 5/7", "for 3/7"), which both parsers read as days.
COURSE_FRACTION = words(r'(?:\bx|\bfor)\s*\d+/7\b')


def fraction_dose(side):
    """The dose answer on ``side`` ('base' or 'now') is a fraction over seven (``5/7``)."""
    return lambda row: any(abs(row.number(getattr(row, side), 'max') - int(found.group(1)) / 7) < 1e-6
                           for found in DAYS_PER_WEEK_FRACTION.finditer(row.sig))


def base_fraction_dose_gone(name):
    """The answer is absent, on a row where the base parser read the fraction over seven as the dose."""
    return lambda row: fraction_dose('base')(row) and gone(name)(row)


def days_per_week_not_a_course(row):
    """"0D": the only course-like text is a fraction over seven with no x or for before it ("5/7 QID"),
    which neither parser reads as a course ("Take 1 tab PO 3/7 BID" saves 0D on both)."""
    return row.now['dur'] == '0D' and not COURSE_FRACTION.search(row.sig) and all(
        DAYS_PER_WEEK_FRACTION.fullmatch(found.group(0)) for found in WRITTEN_COURSE.finditer(row.sig))


rule('B33', 'A fraction over seven ("5/7", five days a week) is not the dose; written with no x or for '
     'before the frequency it is not a course either',
     'Intended (Task 6b, N08): "5/7" is the days-a-week or course shorthand, never an amount to '
     'administer; the base parser read it as the dose where no other amount came before the frequency. '
     'Neither parser reads "5/7 QID" as a course, so with the schedule read the course is 0D.',
     '#7327',
     has(DAYS_PER_WEEK_FRACTION),
     lambda row: (fraction_dose('base')(row) and not fraction_dose('now')(row))
     or (row.base['dur'] != row.now['dur'] and days_per_week_not_a_course(row)),
     # The dose and the counts from it go only where the base parser read the fraction as the dose.
     merge(each(DOSE, base_fraction_dose_gone), {'dur': days_per_week_not_a_course},
           each(('whole', 'findDur'), base_fraction_dose_gone)))

def saving_blocked(row):
    """The current parser blocks the save: it asks a question before the directions are saved."""
    return not blank(row.now['clar'])


def no_suggestion_while_blocked(row):
    """No suggestion multiplier (``sites=0``) on a row whose save is blocked."""
    return row.now['sites'] == '0' and saving_blocked(row)


rule('B34', 'No quantity suggestion while saving is blocked: the suggestion multiplier is 0 whenever the '
     'save asks a question',
     'Intended (Task 8): the save blocker and the suggestion multiplier are read from the one parse, so '
     'the page is never offered a quantity for directions it may not save. The base parser answered the '
     'two from separate readings and could offer a multiplier of 1 while blocking the save.',
     '#7327',
     saving_blocked,
     lambda row: row.base['sites'] != '0' and no_suggestion_while_blocked(row),
     {'sites': no_suggestion_while_blocked})

rule('B01', '`ex` and `exmin` are `0/1`, were `null`, when no dose is read',
     'Representation only: an absent dose is now the exact amount zero. No quantity or duration '
     'changes with it.',
     'PR #7327',
     lambda row: not row.dose_read(row.base) and not row.dose_read(row.now),
     lambda row: row.base['ex'] == 'null/null' and row.now['ex'] == '0/1',
     {'ex': lambda row: row.base['ex'] == 'null/null' and row.now['ex'] == '0/1',
      'exmin': lambda row: row.base['exmin'] == '<null>' and row.now['exmin'] == '0/1'})

rule('B35', '`ou` or `os` as a word is not a route: on a named product that is not an eye product, or in '
     'lower case on a blank drug form, the saved `OU`, `OS`, `O.U.` or `O.S.` becomes no route, or the other '
     'route code written',
     'Intended (Task 11): the SIG lexer alone decides whether `ou` or `os` is an eye site, the French '
     '"or" or a plain word. With no eye product and no eye wording it is not an eye site, so it cannot '
     'be the route; the base parser saved it by its route priority order. Declared last, so it takes no '
     'row from an earlier rule.',
     '#7327',
     eye_code_is_a_word,
     eye_code_route_replaced,
     {'route': eye_code_route_replaced})

rule('B36', 'On a product that is not an eye product, directions with `ou` or `os` are read by the ordinary '
     'rules, not the eye rules: no per-eye step question, and the schedule it withheld is read',
     'Intended (Task 11): a word cannot be "not an eye site" for the route (B35) and still an eye site for '
     'the step question. The same directions without the abbreviation already read this way on the base '
     'parser, which asked for one frequency per step only because it read the abbreviation as an eye site. '
     'The questions are exactly the base parser\'s without the step question, with B21\'s taper question '
     'where a taper is written. An amount in units, IU or mEq read by the ordinary rules is N14\'s defect, '
     'not this rule\'s. Declared last, so it takes no row from an earlier rule.',
     '#7327',
     eye_code_written_as_a_word,
     step_question_dropped,
     merge({'viol': step_question_dropped, 'clar': step_clarification_dropped},
           {name: read_beside_the_step_question(name)
            for name in ('freq', 'sites', 'dur', 'durSpec', 'findDur', 'qty', 'whole', 'meth')}))


def quantity_withheld(row):
    """No quantity, where one was suggested, although the dose and the frequency are still read: the
    quantity was withheld, not lost with the reading it is computed from."""
    return (blank(row.now['qty']) and not blank(row.base['qty'])
            and row.dose_read(row.now) and not blank(row.now['freq']))


def multiplier_withheld(row):
    """A suggestion multiplier of 0 where there was one."""
    return row.now['sites'] == '0' and row.base['sites'] != '0'


def suggestion_withheld(row):
    """The current parser offers no suggestion: the quantity or the multiplier is withheld."""
    return quantity_withheld(row) or multiplier_withheld(row)


def follows_the_multiplier(name):
    """No duration or whole-unit count, which the page derives from the multiplier, once it is 0."""
    return lambda row: gone(name)(row) and row.now['sites'] == '0'


rule('B37', 'No quantity suggestion while a number in the directions is unread: no quantity, a suggestion '
     'multiplier of 0, and no duration or whole-unit count derived from it',
     'Intended (Task 13, rule R8, owner decision D2): a number written in the dosing clause that no parser '
     'read (not a dose, rate, course, cycle, ceiling, condition, strength, concentration, vehicle, date or '
     'dispensing count, and not prose) means the reading set aside something the prescriber wrote, so no '
     'quantity is computed from it ("Take 1 tab 2 BID x 7 days", "Rub well in 1-2 OD every 4 to 6 hours"). '
     'Every other answer is unchanged. The dump does not carry the unread numbers, so the wording test is '
     'only that a number is written; the effects are exact. Declared last, so it takes no row from an '
     'earlier rule.',
     '#7327',
     lambda row: bool(written_counts(row)),
     suggestion_withheld,
     merge({'qty': quantity_withheld, 'sites': multiplier_withheld},
           each(('whole', 'findDur'), follows_the_multiplier)))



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
        'Rules `R1` to `R4` are regressions that later tasks fix; their counts must reach zero, and a',
        'fixed rule stays listed with a count of 0. Rules `N…` are defects found while building this',
        'ledger; the Issue column says when one is fixed (count 0). Rules `B…` are',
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


TABLE_CELL = re.compile(r'(?<!\\)\|')


def table_counts(document):
    """Map each rule id in a ledger document's table to its (Rows, Digest) cells."""
    found = {}
    for text in document.splitlines():
        cells = [cell.strip() for cell in TABLE_CELL.split(text)]
        if len(cells) > 8 and re.fullmatch(r'[A-Z]+\d*|UNCLASSIFIED', cells[1]) and cells[5].isdigit():
            found[cells[1]] = (int(cells[5]), cells[7].strip('`'))
    return found


def stale_rules(old_document, new_document):
    """Name the rules whose row count or digest differs between two ledger documents."""
    old, new = table_counts(old_document), table_counts(new_document)
    changes = []
    for name in list(new) + [name for name in old if name not in new]:
        before, after = old.get(name), new.get(name)
        if before is None or after is None:
            changes.append('%s %s' % (name, 'added' if before is None else 'removed'))
        elif before[0] != after[0]:
            changes.append('%s count %d->%d' % (name, before[0], after[0]))
        elif before[1] != after[1]:
            changes.append('%s digest' % name)
    return changes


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
    old_document = target.read_text(encoding='utf-8') if target.is_file() else ''
    if old_document != document:
        print('%s differs from a freshly generated ledger; run --write' % arguments.check, file=sys.stderr)
        changes = stale_rules(old_document, document)
        print('stale: %s' % (', '.join(changes) if changes else 'text outside the rule counts and digests'),
              file=sys.stderr)
        failed = True
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())

