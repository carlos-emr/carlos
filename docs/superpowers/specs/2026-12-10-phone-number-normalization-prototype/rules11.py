"""rules10 plus decision 3 as settled: a number with a note beside it splits into the number and the note."""
import re
from rules10 import *
import rules10 as _r
NUMCH = set("0123456789 +-.()/")
CUT_LABEL = re.compile(r"(?i)\(?\s*(?:e|ex|ext|extn|exte|exten|extens|extensi|extensio|extension|x|xt|xtn|loc|local|poste|#)\s*[.:]?\s*\)?\Z")
SEP = " ,;:-–/"
def _clean_note(t):
    t = t.strip(SEP + " ")
    if len(t) >= 2 and t[0] in "([" and t[-1] in ")]" and t.count("(") + t.count("[") == 1: t = t[1:-1].strip()
    return t
def split(raw, kind="phone"):
    """('NUMBER', stored, note) when the value is exactly one number with a note before or after it."""
    s = fold(raw)
    if read(s, kind)[0] != "REFUSED": return None
    found = []
    for k in range(len(s), 0, -1):                       # number first, note after
        head, tail = s[:k].rstrip(), s[k:]
        if not tail.strip(SEP) or not head or not head[-1].isdigit(): continue
        if tail[0].isdigit(): continue
        st, out, _n = read(head, kind)
        if st == "NUMBER": found.append((out, _clean_note(tail))); break
    for k in range(0, len(s)):                           # note first, number after
        head, tail = s[:k], s[k:].lstrip()
        if not head.strip(SEP) or not tail or not (tail[0].isdigit() or tail[0] in "+("): continue
        if head[-1].isdigit(): continue
        st, out, _n = read(tail, kind)
        if st == "NUMBER": found.append((out, _clean_note(head))); break
    found = [f for f in found if f[1]]
    if len({f[0] for f in found}) != 1: return None      # none, or two readings that disagree
    out, note = found[0]
    if len(re.sub(r"[^0-9]", "", note)) >= 7: return None # a second number, not a note
    if not re.search(r"[^0-9" + re.escape(SEP) + r"]", note): return None  # digits alone are not a note
    if CUT_LABEL.match(note): return ("NUMBER", out, None) # a cut-off extension label: dropped, listed
    return ("NUMBER", out, note)
