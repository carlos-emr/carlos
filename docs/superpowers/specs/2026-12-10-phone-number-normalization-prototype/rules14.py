"""rules13 plus fix H: OSCAR's home-phone prefill left in front of a whole number. Throwaway."""
import re
from rules13 import *
import rules13 as _t
def convert_o(raw, kind="phone", area=None, prefix=None, field=None):
    res = convert_t(raw, kind, area)
    if res[0] in ("NUMBER", "EMPTY") or field != "demographic.phone" or not prefix: return res
    s = fold(raw); p = fold(prefix)
    pd = re.sub(r"[^0-9]", "", p)
    if not re.fullmatch(r"[2-9][0-9]{2}", pd): return res
    m = re.match(r"\(?" + pd + r"\)?\s*[-. ]?\s*", s)
    if not m: return res
    rest = s[m.end():]
    if not re.fullmatch(r"(\+?1[ \-.]?)?\(?[2-9][0-9]{2}\)?[ \-.]?[2-9][0-9]{2}[ \-.]?[0-9]{4}(\s*(?i:ext|x)\.?\s*[0-9]{1,10})?", rest): return res
    s2, o2, n2, f2 = convert_t(rest, kind, area)
    if s2 == "NUMBER" and f2 is None: return ("NUMBER", o2, None, "H prefill left before the number")
    return res
