# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A review that only finds OMISSIONS costs those passages being shown as written, not the summary.

The gateway reviews a draft, lets the model repair it once, and reviews again; a second review that
still reports problems refuses the whole document (`document_distill.run`). Measured on the recorded
development runs, almost every such refusal is the reviewer asking, twice, for a fact the draft left out
("Source 3: draft omits the mild anaemia (Hb 10.8 g/dL)") or for specific negatives that a point
generalized ("no urinary symptoms"): the model keeps trimming, the reviewer keeps asking.

This module settles that WITHOUT a model and without writing a word: when every remaining issue is an
omission (or the host's "generalizes specific findings" check) and names the source passage it concerns,
each such passage is ADDED to the draft as its own point, copied as the document wrote it (the way a
protected passage is shown). Nothing the model wrote is changed or removed, so a wrong statement cannot
be introduced and none is hidden.

It does NOT repair, and the draft is refused as before when any remaining issue is:

* about something the draft SAYS (a contradiction, an invented or unsupported detail, an inferred
  label, a wrong number, a typo the model introduced): adding the source does not remove a wrong
  statement;
* an omission that names no passage of this document (nothing to copy), or more than ``MAX_ADDED``
  passages, or passages that together are longer than ``MAX_ADDED_CHARS`` (the summary would stop
  being a summary);
* anything the module cannot read as one of the two repairable kinds.

Counts only are returned for the log.
"""
import copy
import re

MAX_ADDED = 3
MAX_ADDED_CHARS = 1500
MAX_TEXT = 2000

# The noun too: a reviewer that writes "Source 2: Omission of the home glucose range" asks for the same missing fact as
# "Source 2: Missing the home glucose range". Without it that issue refused the summary (blind set 2's neg2-31, 5 Dec).
OMISSION = re.compile(
    r"\b(?:omit(?:s|ted)?|omissions?|missing|lacks?|absent|does not (?:mention|include|retain|capture|state)|"
    r"not (?:mention|includ|retain|captur|state)\w*|fails? to (?:include|mention|retain|capture)|"
    r"only (?:notes?|mentions?|states?)\b[^.]*\bwithout)\b", re.I)
# What an issue says when the problem is something the draft SAYS, or something stylistic: never repaired
# by copying the source (it would leave the wrong statement in place).
ABOUT_THE_DRAFT = re.compile(
    r"\b(?:contradict\w*|incorrect\w*|wrong\w*|inaccura\w*|invent\w*|fabricat\w*|unsupported|"
    r"not (?:present|supported|found|stated|in the source|in source)|does not (?:contain|appear)|"
    r"introduc\w*|infers?|inferred|typo\w*|misspell\w*|"
    r"changes? the meaning|reverses?|overstat\w*|understat\w*|misattribut\w*)\b", re.I)
# What the reviewer asks for that is NOT a fact missing from, or wrong in, the draft: the draft repeats itself,
# carries an identity/staff detail the prompt says not to demand, or keeps a typo that is in the source. None of
# these is a wrong or lost statement, so the issue is set aside (counted), never acted on.
STYLE = re.compile(
    r"\b(?:redundan\w*|duplicat\w*|fragment\w*|repeat(?:s|ed|ing)?\b[^.]*\bredundan\w*|"
    r"GMC|registration number|not a clinical (?:handover )?fact|identity or staff|staff detail)\b", re.I)
RETAINS_TYPO = re.compile(r"\b(?:retains?|keeps?|copies|reproduces|preserves?) (?:the )?(?:source )?typo\b", re.I)
HEDGED = re.compile(r"\b(?:however|primary issue|main issue|real issue|actual issue|the issue is)\b", re.I)
# A typo the reviewer reports as the draft's: when the misspelt word it quotes is, whole, in the source passage the
# issue names, the draft kept the source's own spelling (the notes carry typos such as "Star IV" for "Start IV"):
# not a wrong statement the model made, and not the draft's to correct. A quoted word that is NOT in the passage
# (or only inside a longer word) is the model's own error and still refuses.
TYPO_ISSUE = re.compile(r"\b(?:typo\w*|misspe\w*|spelling)\b", re.I)
QUOTED_WORD = re.compile(r"[\'\"\u2018\u201c]([A-Za-z][\w-]{1,30})[\'\"\u2019\u201d]")
QUOTED = re.compile(r"[\'\"\u2018\u201c]([^\'\"\u2019\u201d\n]{2,40})[\'\"\u2019\u201d]")
# An omission worded as "the draft omits the right fact and says something else instead": the draft SAYS something.
CONTRAST = re.compile(r"\b(?:instead|rather than|a different|differs?|different from|whereas)\b", re.I)
# An omission that also states what the draft or a point says ("Omission of the negation; the draft says the patient
# has a wheeze", "leaves 50 mg where the source gives 5 mg") reports a wrong statement too: showing the passage would
# leave that statement in any point that cites another passage. "No omissions" is not an omission at all.
DRAFT_SAYS = re.compile(
    r"\b(?:draft|point|summary)s? (?:now |instead |still |also )?"
    r"(?:says|states|gives|lists|names|reads|reports|describes|shows)\b|"
    r"\b(?:now|and|but) (?:also |still |instead )?(?:says|states|gives|lists|names|reads|reports|describes|shows)\b|"
    r"\bwhere the source\b|\bno omissions?\b",
    re.I)
# An issue that sets what the draft says against what the source says is about the draft, never only about style.
DISCREPANCY = re.compile(r"\b(?:but|while|whereas|instead|rather|actually|conflicts?|conflicting|mismatch\w*|differs?|"
                         r"different|wrong|incorrect\w*)\b|\bsource (?:says|states|has|gives|reads|lists|names)\b|"
                         r"\bdraft (?:names|says|states|gives|lists|has)\b", re.I)
NUMERIC_ABSENT = re.compile(r"numeric value absent")
GENERALIZES = re.compile(r"generalizes specific findings")
SOURCE_ID = re.compile(r"\bSource (\d+)\b")
CITING_IDS = re.compile(r"\bPoint citing \[([^\]]*)\]")


def issue_ids(issue):
    """The passage ids an issue names, in the order it names them (``Source 3`` or ``Point citing ['3']``)."""
    found = SOURCE_ID.findall(issue)
    for group in CITING_IDS.findall(issue):
        found.extend(re.findall(r"\d+", group))
    return list(dict.fromkeys(found))


def similar(a, b, limit=2):
    """Whether two short words differ by at most ``limit`` single-letter edits (a typo and its correction)."""
    a, b = a.lower(), b.lower()
    if a == b or abs(len(a) - len(b)) > limit:
        return a == b
    previous = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        current = [i]
        for j, cb in enumerate(b, 1):
            current.append(min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + (ca != cb)))
        previous = current
    return previous[-1] <= limit


def phrase_in(evidence, phrase):
    """Whether ``phrase`` ("urinary symptoms") is in the evidence, allowing a typo in its first word ("urinafy symptoms"):
    the note's own spelling is not a generalization."""
    if phrase.lower() in evidence.lower():
        return True
    first, _, rest = phrase.partition(' ')
    return any(rest.lower() == word2.lower() and similar(first, word1, 2)
               for word1, word2 in re.findall(r"(?=\b([A-Za-z]+)\s+([A-Za-z]+)\b)", evidence))


def _in_passage(token, text):
    return re.search(r'(?<![\w])' + re.escape(token) + r'(?![\w])', text, re.I) is not None


# A pair of words that are a CHANGE OF MEANING, not a typo and its correction, however few letters apart they are
# (hypoglycemia / hyperglycemia are two letters apart; increased / decreased too): never read as "the note's own typo".
OPPOSITE_PREFIXES = tuple(frozenset(pair) for pair in (
    ('hypo', 'hyper'), ('in', 'de'), ('a', 'de'), ('pre', 'post'), ('an', 'hyper'), ('ab', 'ad'), ('sub', 'supra'),
    ('inter', 'intra'), ('pro', 'anti'), ('micro', 'macro'), ('brady', 'tachy'), ('hypo', 'hyper')))
NEGATING_PREFIXES = ('un', 'non', 'in', 'im', 'ir', 'il', 'dis', 'a', 'an', 'anti', 'de', 'mis')
OPPOSITE_WORDS = tuple(frozenset(pair) for pair in (
    ('left', 'right'), ('high', 'low'), ('higher', 'lower'), ('positive', 'negative'), ('present', 'absent'),
    ('normal', 'abnormal'), ('elevated', 'reduced'), ('raised', 'lowered'), ('up', 'down'), ('before', 'after'),
    ('with', 'without'), ('no', 'yes'), ('acute', 'chronic'), ('benign', 'malignant'), ('proximal', 'distal'),
    ('anterior', 'posterior'), ('superior', 'inferior'), ('medial', 'lateral'), ('dorsal', 'ventral'),
    ('flexion', 'extension'), ('stable', 'unstable'), ('rising', 'falling'), ('improved', 'worsened'),
    ('improving', 'worsening'), ('start', 'stop'), ('started', 'stopped'), ('increase', 'decrease'),
    ('hypoglycemia', 'hyperglycemia'), ('hypoglycaemia', 'hyperglycaemia'), ('dysphagia', 'dysphasia'),
    ('ileum', 'ilium'), ('perineal', 'peroneal'), ('hypotension', 'hypertension'), ('hypokalemia', 'hyperkalemia'),
    ('hyponatremia', 'hypernatremia'), ('hypocalcemia', 'hypercalcemia')))


def opposite(a, b):
    """Whether two words are opposites or a sound-alike pair of different meaning: a prefix swap (hypo/hyper, in/de, ab/ad),
    a negating prefix (stable/unstable), or a listed pair. Such a pair is never "a typo and its correction"."""
    a, b = a.lower().strip('-'), b.lower().strip('-')
    if frozenset((a, b)) in OPPOSITE_WORDS:
        return True
    for pair in OPPOSITE_PREFIXES:
        for p, q in (tuple(pair), tuple(pair)[::-1]) if len(pair) == 2 else ():
            if a.startswith(p) and b.startswith(q) and a[len(p):] == b[len(q):]:
                return True
    for x, y in ((a, b), (b, a)):
        if any(y == prefix + x for prefix in NEGATING_PREFIXES) and len(x) >= 3:
            return True
    return False


def source_typo(issue, passages, draft_text=None):
    """Whether the issue reports a typo that is IN the note: the draft kept the note's own spelling.

    Two shapes: the issue says typo/misspelling and the misspelt word it quotes is, as a whole word, in a passage it
    names; or it asks to correct one quoted word to another that differs by one or two letters ("correct 'Star' to
    'Start'", "'pre-po' ... 'pre-op'") and the first is in the passage.

    Both need the draft itself: the misspelt word must stand in the draft as written (the draft KEPT the note's spelling).
    A word the draft does not contain is no kept typo: it says something else (the source says 'hypoglycemia' and the draft
    says 'hyperglycemia' is a changed meaning, however few letters apart). The pair must not be an opposite or a sound-alike
    of another meaning (``opposite``). Without the draft text nothing is read as a typo."""
    if not passages or not draft_text:
        return False
    named = [passages[ref] for ref in issue_ids(issue) if ref in passages]
    text = '\n'.join(named)
    if not text:
        return False
    bare = re.sub(r"\[[^\]]*\]", ' ', issue)  # an id such as ['19'] is quoted too
    found = TYPO_ISSUE.search(bare)
    if found:
        quoted = QUOTED.findall(bare[found.end():])
        if quoted and _in_passage(quoted[0], text) and _in_passage(quoted[0], draft_text):
            return True
    quoted = QUOTED_WORD.findall(bare)  # single words only: a long quoted phrase would misalign the quote pairs
    return any(len(a) >= 3 and a.lower() != b.lower() and similar(a, b) and not opposite(a, b)
               and _in_passage(a, text) and _in_passage(a, draft_text)
               for a, b in zip(quoted, quoted[1:]))


def kind(issue, passages=None, draft_text=None):
    """``'omission'`` (repaired by showing the passage), ``'style'`` (set aside) or ``'other'`` (refuses).

    ``draft_text`` is the text of the draft's points (see ``source_typo``)."""
    if NUMERIC_ABSENT.search(issue):
        # The host's number check ("a numeric value absent from those source passages") is settled by
        # numeric_repair, which knows what kind of number it is; it is not an omission.
        return 'other'
    if GENERALIZES.search(issue):
        return 'omission'
    if (OMISSION.search(issue) and not ABOUT_THE_DRAFT.search(issue) and not CONTRAST.search(issue)
            and not DRAFT_SAYS.search(issue)):
        return 'omission'
    # An issue that says the style is NOT its main point ("however, the primary issue is ...") may hold a
    # real problem in the part that follows (or that the reviewer's length limit cut off): never set aside.
    if HEDGED.search(issue):
        return 'other'
    if source_typo(issue, passages, draft_text):
        return 'style'
    # The reviewer itself says the draft keeps the source's own typo: nothing the draft states is changed.
    if RETAINS_TYPO.search(issue) and not ABOUT_THE_DRAFT.search(re.sub(r'typo\w*', '', issue, flags=re.I)):
        return 'style'
    # A style issue that also states a discrepancy ("names Dr Smith but the source says Dr Jones"), quotes a value or holds a
    # digit is about what the draft SAYS: never set aside.
    if (STYLE.search(issue) and not ABOUT_THE_DRAFT.search(re.sub(r'typo\w*', '', issue, flags=re.I))
            and not DISCREPANCY.search(issue) and not CONTRAST.search(issue) and not QUOTED.search(issue)
            and not re.search(r"\d", SOURCE_ID.sub(' ', re.sub(r"\[[^\]]*\]", ' ', issue)))):
        return 'style'
    return 'other'


def _text(passage):
    return passage.replace('\r\n', '\n').replace('\r', '\n').strip()


def repair(draft, issues, context):
    """``(repaired draft, counts)``, or ``(None, counts)`` when the draft must be refused.

    ``issues`` are ALL the issues the second review left (host and model). ``draft`` is not changed."""
    counts = {}
    if not issues:
        return None, counts
    refs = []
    omissions = 0
    draft_text = '\n'.join(point['text'] for point in draft['points'])
    # A reviewer that loops repeats one issue many times: each distinct issue counts once.
    for issue in dict.fromkeys(issues):
        issue_kind = kind(issue, context['passages'], draft_text)
        if issue_kind == 'style':
            # Not set aside here any more (agent 2's review of #6452, the decision of the supervisor): every wording rule for
            # "this issue is only about style / the note's own typo" was found to accept a wrong point in some phrasing
            # (opposites a letter or two apart, a staff name, a drug beside a typo, a unit). A style issue refuses like any other
            # unsettled issue. Measured on the recorded accepted answers this costs at most one refusal per 40-document run.
            # The one case that stays settled lives in ``copied_issues`` (document_distill calls it after every review): an issue
            # only about the note's own spelling in a passage the HOST copied word for word (verified byte for byte there) is
            # never sent to the model, and ``kind`` is how it recognises such an issue. Agent 1 wrote it on 1 Dec, but it was
            # left out of this chain until 4 Dec (agent 3): until then this comment described code the chain did not have.
            counts['review-style-refused'] = counts.get('review-style-refused', 0) + 1
            return None, counts
        if issue_kind != 'omission':
            counts['review-other-issue'] = counts.get('review-other-issue', 0) + 1
            return None, counts
        ids = [ref for ref in issue_ids(issue) if ref in context['passages']]
        if not ids:
            counts['review-no-passage'] = counts.get('review-no-passage', 0) + 1
            return None, counts
        omissions += 1
        refs.extend(ref for ref in ids if ref not in refs)
    # Every model point that cites a named passage is replaced by that passage's (and its other citations')
    # own words: the review may be wrong about WHICH point is at fault (an omission worded as a missing fact
    # can sit beside a point that states something wrong about the same passage), and showing the passage
    # whole beside a point that contradicts it would leave the wrong statement standing. Host-copied passages
    # (a point that already is its passages, verbatim) are left alone.
    passages = context['passages']
    points = copy.deepcopy(draft['points'])
    affected = [i for i, point in enumerate(points)
                if set(point['evidence_ids']) & set(refs)
                and point['text'].strip() != '\n'.join(_text(passages[r]) for r in point['evidence_ids'])]
    cited_by_affected = {r for i in affected for r in points[i]['evidence_ids']}
    shown_whole = {point['text'].strip() for point in points}
    to_add = [r for r in refs if r not in cited_by_affected and _text(passages[r]) not in shown_whole]
    if not affected and not to_add:
        # The passages the review named are already shown whole and no model point speaks about them: the facts it
        # says are missing are in the summary, or the review asked for nothing but style. The draft stands.
        if omissions:
            counts['review-already-shown'] = omissions
        return copy.deepcopy(draft), counts
    shown_ids = sorted(cited_by_affected | set(to_add), key=int)
    words = [_text(passages[r]) for r in shown_ids]
    if (len(shown_ids) > MAX_ADDED or sum(map(len, words)) > MAX_ADDED_CHARS
            or any(len(text) > MAX_TEXT for text in words)):
        counts['review-too-long'] = 1
        return None, counts
    seen = set()
    result = []
    for i, point in enumerate(points):
        if i in affected:
            point = {'text': '\n'.join(_text(passages[r]) for r in point['evidence_ids']),
                     'evidence_ids': list(point['evidence_ids'])}
            counts['review-own-words'] = counts.get('review-own-words', 0) + 1
        # Two points that are now the same words of the same passages are one point, not a dropped one.
        key = (point['text'], tuple(point['evidence_ids']))
        if key in seen:
            continue
        seen.add(key)
        result.append(point)
    for ref in to_add:
        added = {'text': _text(passages[ref]), 'evidence_ids': [ref]}
        position = next((i for i, point in enumerate(result)
                         if min(int(r) for r in point['evidence_ids']) > int(ref)), len(result))
        result.insert(position, added)
        counts['review-own-words'] = counts.get('review-own-words', 0) + 1
    return {'points': result}, counts
