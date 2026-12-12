"""rules11 plus the owner's rule: a contact field ends as empty or one number in the stored form.
Whatever is not that number moves to the note; the original stays in the archive."""
import re
from rules11 import *
from rules11 import _clean_note
import rules11 as _r
def _bounded(s, i, j):
    """s[i:j] is not cut out of a longer run of digits."""
    left_ok = i == 0 or not (s[i-1].isdigit() or (s[i-1] in " -." and i >= 2 and s[i-2].isdigit()))
    right = s[j:]
    right_ok = not right or not (right[0].isdigit() or re.match(r"[ \-.]?[0-9]", right))
    return left_ok and right_ok
def first_number(raw, kind="phone", area=None):
    """(stored, note): the first stretch that reads as a full number, and everything else as the note."""
    s = fold(raw)
    for i in range(len(s)):
        if not (s[i].isdigit() or s[i] in "+("): continue
        if i and s[i-1].isdigit(): continue
        for j in range(len(s), i, -1):
            if not s[j-1].isdigit(): continue
            if not _bounded(s, i, j): continue
            st, out, _n = read(s[i:j], kind)
            if st == "NUMBER":
                note = _clean_note((s[:i] + " " + s[j:]).strip())
                return out, note
    return None, None
def convert(raw, kind="phone", area=None):
    """(state, stored, note): state is NUMBER, EMPTY, SPLIT (number and a note), or MOVED (no number; all of it is the note)."""
    st, out, why = read(raw, kind)
    if st in ("NUMBER", "EMPTY"): return (st, out, None)
    if area:
        c = complete(raw, area, kind)
        if c: return ("NUMBER", c, None)
    if area and kind == "phone":                                    # seven digits and a note, area code given
        f = fold(raw)
        for k in range(len(f), 0, -1):
            head, tail = f[:k].rstrip(), f[k:]
            if not tail.strip(SEP) or not head or not head[-1].isdigit() or tail[0].isdigit(): continue
            c = complete(head, area, kind); note = _clean_note(tail)
            if c and note and not re.search(r"[0-9]", note): return ("SPLIT", c, note)
    sp = split(raw, kind)
    if sp and sp[2] is None: return ("NUMBER", sp[1], None)          # cut-off label dropped
    out, note = first_number(raw, kind)
    if out:
        if CUT_LABEL.match(note or ""): return ("NUMBER", out, None)
        return ("SPLIT", out, note or None) if note else ("NUMBER", out, None)
    return ("MOVED", "", fold(raw))
