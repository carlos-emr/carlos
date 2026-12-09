# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Scorer v2: `screen` judges a host-added verbatim point by its OWN exact span; everything else is v1, unchanged.

Why (decided 2 Dec 2026, BEFORE any held-back note was run): the gateway's host-side steps add the note's own sentences
(`added_sentence`, `added_negative`, `added_passage`). Such a point cites its WHOLE passage as evidence, and v1 compares
the point's text with that whole quote, so a verbatim sentence "has no chest pain" is flagged NEGATION_MISMATCH whenever
the passage has a negative the sentence does not (or the other way round). A sentence copied word for word from the note
cannot mismatch its own span. In the first dress rehearsal that was 15 to 18 of the 45 to 48 NEGATION_MISMATCH flags per
candidate run, and none of the model's own points.

The rule here is narrow so that it cannot hide a model fault:
  * only a point whose recorded kind is host-added is looked at, and only when EVERY sentence of its text is found, word for
    word (whitespace aside), in its quote: then it is judged against that exact span (its own text);
  * a host-added point that is NOT a verbatim piece of its quote, and every point of any other kind (model, protected,
    own_words, citation_added), is screened exactly as v1 does, against its whole quote.
The v1 file is not edited: this file imports it and wraps `screen`.
"""
import importlib.util
import re
import sys
from pathlib import Path

VERSION = 2
HOST_ADDED_KINDS = frozenset({"added_negative", "added_sentence", "added_passage"})
_SENTENCE_END = re.compile(r"(?<=[.;!?])\s+")


def _v1():
    spec = importlib.util.spec_from_file_location("scorer_compare_v1", Path(__file__).resolve().parent / "compare.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault("scorer_compare_v1", module)
    spec.loader.exec_module(module)
    return module


_V1 = _v1()
fold = _V1.fold


def _squash(text):
    return " ".join(str(text or "").split())


def own_span(text, quote):
    """The point's own text as it stands in the quote when every sentence of it does, else None."""
    squashed_quote = _squash(quote)
    pieces = [piece for piece in _SENTENCE_END.split(_squash(text)) if piece]
    if not pieces or not all(piece in squashed_quote for piece in pieces):
        return None
    return _squash(text)


def screen(sentence, run_lang, facts):
    """v1's flags, except that a host-added verbatim point (`sentence["kind"]` in HOST_ADDED_KINDS) is judged against
    its own span. `kind` is optional: without it this is v1."""
    if sentence.get("kind") in HOST_ADDED_KINDS:
        span = own_span(sentence.get("text", ""), sentence.get("quote", ""))
        if span is not None:
            return _V1.screen(dict(sentence, quote=span), run_lang, facts)
    return _V1.screen(sentence, run_lang, facts)
