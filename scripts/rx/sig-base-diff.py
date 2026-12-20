#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Record every difference between the base SIG parser and the current one as a named rule.

Reads two dumps written by ``SigPinnedOutputUnitTest`` with ``-Dcarlos.sig.dumpTo=<path>``: one from
the base parser (``RxUtil`` at the 2026.08 base commit) and one from the current tree. Each line is
``input<TAB>=><TAB>fields``. Every row whose fields differ must be explained by the rules whose
wording and change tests match it (see ``classify``), and is claimed by one of them. ``--write``
regenerates the ledger document; ``--check`` exits 1 when a differing row is left unclassified or
when the document differs from a fresh one. Standard library only.
"""
import argparse
import re
import sys
from pathlib import Path

FIELDS = ('min max ex exmin meth route freq dur durSpec prn qty unitName viol sites clar '
          'findDur whole').split()
INPUT_FIELDS = ('sig', 'form', 'dosage', 'unit', 'unitName', 'quantity', 'route', 'customNote')
DOSE = {'min', 'max', 'ex', 'exmin'}
# Fields that follow from the dose, frequency, course and sites rather than from the text itself.
COUNTS = {'qty', 'sites', 'findDur', 'whole'}
COURSE = {'dur', 'durSpec'}
CLARIFICATION = {'viol', 'clar'}
ALL = set(FIELDS)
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


def read_dump(path):
    rows = []
    with open(path, encoding='utf-8') as dump:
        for number, line in enumerate(dump, 1):
            line = line.rstrip('\n')
            if not line:
                continue
            if '\t=>\t' not in line:
                raise ValueError('%s:%d has no "\\t=>\\t" separator' % (path, number))
            raw_input, fields = line.rsplit('\t=>\t', 1)
            rows.append((raw_input, parse_fields(fields)))
    return rows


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


def rule(rule_id, title, reason, issue, fields, feature, signature):
    """Declares a rule. Rules are tried in declaration order.

    ``feature`` tests the input wording the title names, ``signature`` tests the change in the
    answers the title names, and ``fields`` lists every answer the rule may change. A rule matches a
    row when its feature and signature both hold. A row is classified only when every changed field
    is one that some matching rule may change; otherwise it stays UNCLASSIFIED, so a later unrelated
    change in another field cannot be absorbed. See ``claimant`` for which matching rule claims it.
    """
    RULES.append({'id': rule_id, 'title': title, 'reason': reason, 'issue': issue,
                  'fields': frozenset(fields), 'feature': feature, 'signature': signature})


def matching_rules(row):
    return [entry for entry in RULES if entry['feature'](row) and entry['signature'](row)]


def claimant(row, matched):
    """The first matching regression or defect rule; else the first intended-change rule that alone
    may change every changed field; else the first matching rule."""
    for entry in matched:
        if entry['id'][0] in 'RN':
            return entry
    for entry in matched:
        if row.changed <= entry['fields']:
            return entry
    return matched[0]


def classify(rows):
    """Returns ``(claims, shared, unclassified)``: rule id to the rows it claims, rule id to the
    classified rows it also matches but another rule claims, and the rows no rule claims."""
    claims = {entry['id']: [] for entry in RULES}
    shared = {entry['id']: [] for entry in RULES}
    unclassified = []
    for row in rows:
        if not row.changed:
            continue
        matched = matching_rules(row)
        explained = frozenset().union(*(entry['fields'] for entry in matched))
        if matched and row.changed <= explained:
            owner = claimant(row, matched)
            claims[owner['id']].append(row)
            for entry in matched:
                if entry is not owner:
                    shared[entry['id']].append(row)
        else:
            unclassified.append(row)
    return claims, shared, unclassified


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
MEASUREMENT_CONDITION = words(r'\b(?:inr|sbp|dbp|hr|bp|glucose|a1c)\b[^.;]*?\b(?:below|above|under|over|drops|rises)\b'
                              r'|\b(?:inr|sbp|dbp|hr|bp|glucose)\s*[<>]')
EYE_WORD = words(r'\beyes?\b')
WORD_DOSE_BEFORE_FREQUENCY = words(r'\b(?:one|two|three|four)\s+(?:once|twice|three\s+times|daily|bid|tid|qid)\b')
AND_FRACTION = words(r'\b\d+\s+and\s+\d+/\d+')
TAKE_WITH_FOOD = words(r'\btake\s+with\s+food\b')
DOTTED_EYE_CODE = words(r'(?<![\w.])o\.[us]\.')
UPPER_EYE_CODE = re.compile(r'(?<![\w.])O\.?[US]\.?(?![\w])')
PER_OS = words(r'\bper\s+os\b')
FRENCH_OR = words(r'(?<![\w.])' + COUNT + r'\s+ou\s+' + COUNT + r'(?![\d.])')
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
TEST_SUPPLY = words(r'\btest\s+strips?\b|\blancets?\b|\bstrips?\s+to\s+test\b|\b(?:blood\s+)?glucose\b'
                    r'|\bcuff\b|\bBP\b|\bblood\s+pressure\b')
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
PARENTHESISED_DOSE = words(r'\d\s*(?:mg|mcg|g|[\u00b5\u03bc]g|units?|iu|ml)\s*\(\s*(?:=\s*)?' + COUNT + r'\s*(?:tab|cap|puff|drop|ml)')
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


def converted_by_strength(row):
    written = float(WRITTEN_IU.search(row.sig).group(1))
    strength = float(WRITTEN_IU.search(row.input['dosage']).group(1))
    return strength > 0 and row.number(row.now, 'max') == written / strength != row.number(row.base, 'max')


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
# Rules, in claim order: regressions (R), defects (N), then intended changes (B).
# ---------------------------------------------------------------------------------------------------

rule('R1', 'A bare `ou` or `os` word on a product that is not an eye product, or in lower case on a '
     'blank drug form, is read as an eye site: the sites multiplier rises or an eye clarification '
     'appears',
     'Regression: outside eye directions `ou` is French "or" and `os` is "mouth". Fixed in Task 3.',
     '#7327 (fixed in Task 3)',
     COUNTS | CLARIFICATION | {'route'},
     lambda row: not EYE_PRODUCT.search(row.sig)
     and ((row.form != '' and not is_eye_product(row) and bool(BARE_OU_OS.search(row.sig)))
          or (row.form == '' and bool(LOWER_OU_OS.search(row.sig)))),
     lambda row: more_sites(row) or eye_clarification_added(row) or quantity_doubled(row))

rule('R2', 'A note in a later sentence with a number and a unit ("Max. 2 tablets per 24 hours", '
     '"Total: 14 tablets", "Strength: 500 mg", "Qty: 10.0 mL") is read as a second dose: the route, '
     'frequency and quantity are dropped, or an eye product gets the frequency clarification',
     'Regression: the note limits or describes the course; it is not a dose. Fixed in Task 4.',
     '#7327 (fixed in Task 4)',
     {'route', 'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(LATER_SENTENCE_NOTE),
     lambda row: frequency_dropped(row) or route_dropped(row)
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE))

rule('R3', 'Two routes written ("SC or IM", "1 patch SL", "2 supp INH"): the first written is saved',
     'Regression: the base parser saved the route by its priority order (PO, SL, IM, SC, PATCH, TOP., '
     'INH, SUPP, then the eye codes); a prescriber reading the saved route expects the same. Fixed in '
     'Task 5.',
     '#7327 (fixed in Task 5)',
     {'route'} | COUNTS,
     lambda row: not (row.base['route'].lower() == 'ou' and FRENCH_OR.search(row.sig)),
     first_written_route_saved)

rule('R4', 'Parse time grows with the square of a long whitespace run',
     'Regression in time only: no answer differs on this input set, so no row can match and the count '
     'is 0 by construction. Task 6 adds the bound-length budget tests that pin it.',
     '#7327 (fixed in Task 6)',
     set(), lambda row: False, lambda row: False)

rule('N01', 'Defect: a dotted `O.U.` or `O.S.` on a product that is not an eye product doubles the '
     'quantity',
     'Not intended; to be fixed. The base parser saved the same route but counted one site for a '
     'tablet or capsule product; R1 covers only the bare words.',
     '#7327 (to be scheduled)',
     COUNTS,
     lambda row: row.form != '' and not is_eye_product(row) and not EYE_PRODUCT.search(row.sig)
     and bool(DOTTED_EYE_CODE.search(row.sig)),
     lambda row: more_sites(row) or quantity_doubled(row))

rule('N02', 'Defect: a mixed number written with "and" ("1 and 1/2 mL") is read as a second dose: no '
     'frequency',
     'Not intended; to be fixed. "1 and 1/2 mL" is one amount, 1.5 mL; the base parser kept the '
     'frequency.',
     '#7327 (to be scheduled)',
     {'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(AND_FRACTION),
     lambda row: frequency_dropped(row))

rule('N03', 'Defect: on an eye product, "Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days" '
     'saves the first step\'s 1000 IU as the dose; every other product reads no dose for it',
     'Not intended; to be fixed. The same taper should give the same dose whatever the product; the '
     'unit step without a method makes the taper dose-less elsewhere (B03).',
     '#7327 (to be scheduled)',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'meth'},
     lambda row: is_eye_product(row) and bool(TAPER_JOIN.search(row.sig)) and units_without_method(row),
     lambda row: dose_gained(row) and row.base['ex'] == 'null/null')

rule('N04', 'Defect: in an eye direction with a hold or dose change, the dose is dropped as well as the '
     'route and frequency',
     'Not intended; to be fixed. The hold withholds the schedule (B07) but the written dose stays the '
     'dose, as it does for "Instill 1 drop in each eye BID. Hold drops ..."; the cause of the dropped '
     'dose was not isolated from the hold.',
     '#7327 (to be scheduled)',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'route', 'freq'},
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row)
     and not units_without_method(row) and not STRENGTH_AMOUNT.search(row.sig),
     dose_dropped)

rule('N05', 'Defect: "Rub well in 2 mEq in each eye 3x/day x 1.5 weeks. Increase to 2 tabs if needed" on '
     'a tablet product saves a dose of 1, a number the directions do not give',
     'Not intended; to be fixed. With the schedule withheld for the dose change (B07), the dose should '
     'be the written amount or none.',
     '#7327 (to be scheduled)',
     DOSE | COUNTS | CLARIFICATION | {'route', 'freq'},
     lambda row: bool(HOLD_OR_CHANGE.search(row.sig)) and has_eye_wording(row),
     lambda row: row.dose_read(row.now) and row.dose_read(row.base)
     and row.now['min'] != row.base['min'] and row.now['min'] not in written_numbers(row))

rule('N06', 'Defect: a taper whose first step names two routes ("Inject ½ supp po b.i.d. PRN x 3 days, '
     'then 2 tabs OD x 5 days") saves no route',
     'Not intended; to be fixed. The base parser saved po; R3 covers a route that is replaced, this '
     'row loses it.',
     '#7327 (to be scheduled)',
     {'route'} | CLARIFICATION,
     lambda row: bool(TAPER_JOIN.search(row.sig)) and route_position(row, 'PO') is not None
     and route_position(row, 'SUPP') is not None,
     route_dropped)

rule('B02', 'Dotted `p.o.` and `per os` save route `PO`',
     'Intended: both are the oral route; the base parser saved nothing or read `os` as the left eye.',
     'PR #7327 item 3',
     {'route', 'sites', 'whole'},
     lambda row: bool(DOTTED_PO.search(row.sig) or PER_OS.search(row.sig)),
     lambda row: row.now['route'].upper() == 'PO' and row.base['route'].upper() != 'PO')

rule('B03', 'An amount in units or IU with no Take, Apply or Rub well in before it is not the dose: no '
     'dose and no quantity',
     'Intended, OSCAR 19 alignment: insulin and heparin are written this way and dispensed in mL, pens '
     'or vials, so a total of units is not a dispense quantity. Owner decision D4 keeps it; pending '
     '#7335.',
     '#7335 (pending)',
     DOSE | COUNTS,
     units_without_method,
     dose_dropped)

rule('B06', '`Inject`, `Insert`, `Inhale` and `Use` before a counted amount (vials, ampoules, sachets, '
     'packets, patches, mL, mg, mcg, puffs) are read as the method, with their dose',
     'Intended: these are administration methods; the base parser read only Take, Apply, Rub well in, '
     'Instill and a narrower counted list.',
     'PR #7327 item 2',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'meth', 'freq', 'prn'},
     has(COUNTED_METHOD),
     lambda row: row.now['meth'] != row.base['meth']
     and row.now['meth'].lower() in ('inject', 'insert', 'inhale', 'use'))

rule('B09', 'A laboratory or vital-sign value in a condition (`INR = 3`, `A1C = 7`, `SBP != 140`) is a '
     'threshold, not a dose',
     'Intended: a measurement threshold is not an amount to administer; the base parser saved it as '
     'the dose.',
     '#7223',
     DOSE | COUNTS,
     has(LAB_THRESHOLD),
     lambda row: row.base['min'] in threshold_values(row) and row.now['min'] != row.base['min'])

rule('B11', 'French `ou` between two amounts ("1 ou 2") is an alternative, not an eye site',
     'Intended: "1 ou 2 comprimés" is "1 or 2 tablets"; the base parser saved `ou` as the route and '
     'could double the quantity for both eyes.',
     '#7223',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'route', 'freq'},
     has(FRENCH_OR),
     lambda row: (row.base['route'].lower() == 'ou' and row.now['route'] != row.base['route'])
     or row.number(row.now, 'max') > row.number(row.base, 'max')
     or row.number(row.now, 'sites') < row.number(row.base, 'sites')
     or eye_clarification_removed(row))

rule('B08', 'Bare upper-case `OU`, `O.U.`, `OS` or `O.S.` with a blank drug form is an eye site',
     'Intended: with no product to say otherwise, the upper-case abbreviation is the eye; the quantity '
     'counts each eye. Task 3 narrows this to upper case on a blank form.',
     '#7223',
     COUNTS,
     lambda row: row.form == '' and bool(UPPER_EYE_CODE.search(row.sig)),
     more_sites)

rule('B05', 'Hourly dosing restricted to daytime, and on/off or weekly cycles in eye directions: no '
     'frequency, and a clarification asks for one supported frequency per step',
     'Intended: "Q2H during daytime" is not twelve doses a day, and an eye cycle has no single '
     'frequency to multiply; the base parser counted the unrestricted frequency.',
     '#7223',
     {'freq'} | COUNTS | COURSE | CLARIFICATION,
     lambda row: bool(DAYTIME.search(row.sig) or CYCLE.search(row.sig)),
     lambda row: (bool(DAYTIME.search(row.sig)) and bool(HOURLY_CODE.match(row.base['freq']))
                  and row.now['freq'] == '')
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE))

rule('B04', 'Days per week, on/off cycles, alternate or every other week: frequency and quantity as the '
     'cycle rules give',
     'Intended: the base parser multiplied the daily frequency over every day of the course; a cycle '
     'is counted only when its treatment days are whole, otherwise the prescriber enters the quantity.',
     '#7223',
     {'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(CYCLE),
     lambda row: bool(row.changed & {'freq', 'qty', 'dur', 'sites'}))

rule('B07', 'A hold, a dose change or an extra dose anywhere in the directions: no route or frequency',
     'Intended: "Hold if INR > 3.5", "Increase to 2 tabs" and "1 additional puff before sports" make '
     'the schedule conditional, so no single frequency can be multiplied; eye directions get the '
     'step clarification.',
     '#7223',
     {'route', 'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(HOLD_OR_CHANGE),
     lambda row: frequency_dropped(row) or route_dropped(row)
     or (OD_MESSAGE in row.base['viol'] and OD_MESSAGE not in row.now['viol'])
     or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE))

rule('B10', 'A dose restated in parentheses ("10 mg (2 tablets PO BID)") is one dose: the dose, '
     'frequency and sites are read from it',
     'Intended: the parenthesis restates the strength in product units; the base parser read neither or '
     'counted no administration site.',
     'PR #7327',
     DOSE | COUNTS | {'freq'},
     has(PARENTHESISED_DOSE),
     lambda row: bool(row.changed & ({'sites'} | DOSE)))

rule('B12', 'A malformed fraction ("1 1/0", "1 3/2", "1 0/2 tablet") is not an amount: no dose and no '
     'quantity',
     'Intended: the base parser read the whole number before it and dropped the broken fraction, '
     'saving a dose the prescriber did not write.',
     'PR #7327',
     DOSE | COUNTS,
     has_malformed_fraction,
     dose_dropped)

rule('B13', 'A total drop count that disagrees with the per-eye doses: no frequency, and a '
     'clarification asks to check the total',
     'Intended: "2 drops total, 1 drop each eye, 3 drops total" cannot all be true; the base parser '
     'counted one of them.',
     '#7223',
     {'freq', 'route'} | COUNTS | COURSE | CLARIFICATION,
     has(TOTAL_DROPS),
     lambda row: row.now['clar'] == ALLOCATION_MESSAGE != row.base['clar'])

rule('B14', 'The schedule of a test-supply or monitoring clause (lancets, strips, glucose, blood '
     'pressure cuff) is not the medication\'s',
     'Intended: in "Take 1 tab BID x 30 days, use 1 lancet QID" the QID belongs to the lancet; the '
     'base parser saw two frequencies or took the monitoring one.',
     '#7223',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'freq', 'meth', 'route'},
     has(TEST_SUPPLY),
     lambda row: bool(row.changed & {'freq', 'dur', 'route'}))

rule('B15', 'A taper whose steps are dosed in units or IU: the route, frequency and course are read, '
     'with no dose',
     'Intended with B03: each step\'s amount is a product amount, not a dose, so the steps no longer '
     'need a dose each; pending #7335.',
     '#7335 (pending)',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'route', 'freq', 'meth'},
     units_without_method,
     lambda row: not row.dose_read(row.now) and TAPER_MESSAGE in row.base['viol']
     and TAPER_MESSAGE not in row.now['viol'])

rule('B16', '"then" before an instruction that is not a dose ("then rinse mouth", "then spit", '
     '"then stop") does not start a dosing step',
     'Intended: the base parser read a second step with no dose and asked for every step\'s dose, '
     'frequency and duration; the directions are read as one step.',
     'PR #7327',
     ALL - {'prn', 'unitName'},
     has(THEN_NON_DOSE),
     lambda row: (TAPER_MESSAGE in row.base['viol'] and TAPER_MESSAGE not in row.now['viol'])
     or (row.base['sites'] == '0' and row.now['sites'] != '0'))

rule('B17', 'A dose range ("2 - 4", "1 or 2") keeps its lower bound as the minimum',
     'Intended: the base parser saved the upper bound as both minimum and maximum.',
     'PR #7327',
     {'min', 'exmin'},
     has(re.compile(COUNT + r'\s*(?:-|or|to)\s*' + COUNT, re.IGNORECASE)),
     lambda row: 0 < row.number(row.now, 'min') < row.number(row.base, 'min') == row.number(row.now, 'max'))

rule('B18', 'An oral dose in international units with a product strength in international units is '
     'converted to a count of tablets or capsules',
     'Intended: "Take 2000 international units" of a 1000 international unit tablet is 2 tablets; the '
     'base parser saved 1.',
     'PR #7327',
     DOSE | COUNTS,
     lambda row: bool(WRITTEN_IU.search(row.sig)) and 'international unit' in row.input['dosage'].lower(),
     converted_by_strength)

rule('B19', 'A later sentence with its own dose ("Take 1 tab daily. Take 2 tabs at night."): no '
     'frequency',
     'Intended: the two sentences give two schedules, and no single frequency can be multiplied; eye '
     'directions get the step clarification.',
     '#7223',
     {'route', 'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(LATER_SENTENCE_DOSE),
     lambda row: frequency_dropped(row) or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE))

rule('B20', 'A course drop count that agrees with the dose and course ("1 drop OU BID x 10 days (40 '
     'drops)") is accepted and the directions are read',
     'Intended: the base parser asked to check a total that was right.',
     '#7223',
     ALL - {'prn', 'unitName'},
     has(COURSE_DROPS),
     lambda row: COURSE_MESSAGE in row.base['viol'] and COURSE_MESSAGE not in row.now['viol'])

rule('B21', 'A taper ("then", "followed by") with a step whose amount is not a dose of the product '
     '("1 drop" of a capsule, units): no dose, and the taper clarification',
     'Intended: every step needs a dose, frequency and duration before a quantity is calculated; the '
     'base parser added up amounts of different kinds or gave no clarification.',
     '#7223',
     DOSE | {'route', 'freq', 'meth'} | COUNTS | COURSE | CLARIFICATION,
     has(TAPER_JOIN),
     lambda row: row.now['clar'].startswith(TAPER_MESSAGE) and not row.base['clar'].startswith(TAPER_MESSAGE))

rule('B22', '`OD` in a taper step or in eye wording asks whether it means the right eye or once daily, '
     'and no step is read until it is answered',
     'Intended: OD is ambiguous; the base parser read it as once daily in a later step.',
     '#7223',
     DOSE | {'route', 'freq', 'meth'} | COUNTS | COURSE | CLARIFICATION,
     has(OD_CODE),
     lambda row: (OD_MESSAGE in row.now['viol'] and OD_MESSAGE not in row.base['viol'])
     or (row.now['clar'].startswith(OD_MESSAGE) and not row.base['clar'].startswith(OD_MESSAGE)))

rule('B24', '"Take with food" after the dose is a note, not the dosing method',
     'Intended: the method is the verb that gives the dose ("Give 1 or 2 gtts"); the base parser took '
     '"take" from the food note.',
     'PR #7327',
     {'meth'},
     has(TAKE_WITH_FOOD),
     lambda row: row.base['meth'].lower() == 'take' and row.now['meth'] == '')

rule('B25', 'A reversed range in units or IU ("20-10IU IM BID") no longer blocks the schedule: no '
     'dose (B03), and the route, frequency and course are read',
     'Intended with B03: the amount is not a dose, so the reversed-bounds refusal no longer applies; '
     'pending #7335.',
     '#7335 (pending)',
     DOSE | COUNTS | COURSE | CLARIFICATION | {'route', 'freq'},
     units_without_method,
     lambda row: REVERSED_MESSAGE in row.base['viol'] and REVERSED_MESSAGE not in row.now['viol']
     and not row.dose_read(row.now))

rule('B26', 'An amount in a strength unit (mg, g, mcg, mEq, or IU of an IU-strength product) that '
     'cannot be counted in the product\'s units is not the dose: no dose and no quantity',
     'Intended: with no product strength, or a liquid or cream product, "100-150 mg" or "1 g" is not a '
     'number of capsules or mL; the base parser saved the bare number as a count.',
     'PR #7327',
     DOSE | COUNTS,
     lambda row: bool(STRENGTH_AMOUNT.search(row.sig))
     or (bool(TYPED_UNITS.search(row.sig)) and 'iu' in row.input['dosage'].lower()),
     dose_dropped)

rule('B27', 'A schedule after a measurement condition ("INR drops below 2.0, BID") makes the rate '
     'conditional: no frequency',
     'Intended: the second rate applies only under the condition, so no single frequency can be '
     'multiplied; the base parser kept the first.',
     '#7223',
     {'route', 'freq'} | COUNTS | COURSE | CLARIFICATION,
     has(MEASUREMENT_CONDITION),
     lambda row: frequency_dropped(row) or (row.now['clar'] == STEP_MESSAGE and row.base['clar'] != STEP_MESSAGE))

rule('B28', 'A dose written as a word with no unit before a frequency ("one twice daily") is read',
     'Intended: "one" is the count of the product per dose, as "1" is.',
     'PR #7327',
     DOSE | COUNTS,
     has(WORD_DOSE_BEFORE_FREQUENCY),
     dose_gained)

rule('B01', '`ex` and `exmin` are `0/1`, were `null`, when no dose is read',
     'Representation only: an absent dose is now the exact amount zero. No quantity or duration '
     'changes with it.',
     'PR #7327',
     {'ex', 'exmin'},
     lambda row: not row.dose_read(row.base) and not row.dose_read(row.now),
     lambda row: row.base['ex'] == 'null/null' and row.now['ex'] == '0/1'
     and row.base['exmin'] == '<null>' and row.now['exmin'] == '0/1')


def cell(text):
    return text.replace('\\', '\\\\').replace('|', '\\|').replace('\n', ' ')


def describe_input(row):
    context = [name + ' ' + row.input[name] for name in INPUT_FIELDS[1:]
               if row.input[name] and name != 'customNote']
    if row.input['customNote']:
        context.append('custom note')
    sig = '`' + row.sig.replace('`', "'") + '`'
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
        'rule tests both the wording its title names and the change in the answers it names, and lists',
        'the answers it may change. A differing input is classified only when every changed answer is',
        'one that a matching rule may change. It is then claimed by the first matching `R` or `N` rule;',
        'else by the first matching `B` rule that alone may change every changed answer; else by the',
        'first matching rule. *Rows* counts the inputs a rule claims; *Also* counts the classified',
        'inputs it matches that another rule claims; a rule that claims none shows examples of those.',
        'All directions are synthetic.',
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
        '| Id | Change | Reason | Issue | Rows | Also | Examples (input / base / now) |',
        '| --- | --- | --- | --- | ---: | ---: | --- |',
    ]
    for entry in RULES:
        claimed = claims[entry['id']]
        lines.append('| %s | %s | %s | %s | %d | %d | %s |' % (
            entry['id'], cell(entry['title']), cell(entry['reason']), cell(entry['issue']),
            len(claimed), len(shared[entry['id']]), examples(claimed or shared[entry['id']])))
    lines.append('| UNCLASSIFIED | Claimed by no rule | | | %d | | %s |' % (
        len(unclassified), examples(unclassified) if unclassified else ''))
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
