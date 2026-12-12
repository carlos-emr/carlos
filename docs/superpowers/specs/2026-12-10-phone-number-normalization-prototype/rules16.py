"""rules15 plus fix J, three placeholder phrases, and fixes C/J in fax fields. Throwaway."""
import re
from rules15 import *
import rules15 as _v
PLACEHOLDER_PHRASES = {"no phone", "not applicable", "not available"}
J = re.compile(r"(\+?1[ \-.]?)?([2-9][0-9]{2}[2-9][0-9]{6})\s*[-,; ]\s*([0-9]{2,6})\Z")
C = re.compile(r"(\+?1[ \-.]?)?(\(?[2-9][0-9]{2}\)?[ \-.]?[2-9][0-9]{2}[ \-.][0-9]{4})\s*[-,; ]\s*([0-9]{2,6})\Z")
def convert_w(raw, kind="phone", area=None, prefix=None, field=None):
    s = fold(raw)
    if re.sub(r"\s+", " ", s).strip().lower() in PLACEHOLDER_PHRASES: return ("EMPTY", "", None, "placeholder phrase")
    res = convert_v(raw, kind, area, prefix, field)
    if res[0] in ("NUMBER", "EMPTY"): return res
    for name, rx in (("C trailing group read as an extension", C), ("J trailing group after ungrouped number", J)):
        if kind == "phone" and name.startswith("C"): continue   # C already tried for phone by rules13
        m = rx.fullmatch(s)
        if not m: continue
        num = (m.group(1) or "") + m.group(2)
        s2, o2, n2, f2 = convert_t(num, "phone" if kind == "phone" else "fax", area)
        if s2 != "NUMBER" or f2 is not None: continue
        if kind == "phone": return ("NUMBER", o2 + ";ext=" + m.group(3), None, name)
        return ("SPLIT", o2, "ext. " + m.group(3), name + " (fax: extension moved out)")
    return res
