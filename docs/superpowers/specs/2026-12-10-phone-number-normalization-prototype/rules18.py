"""rules17 plus the owner's decision that a fax number keeps its extension (option B). Throwaway.

A fax field is read by the phone rules, with three differences the design states: no area
code is ever added, letters are never read as digits (fix I), and fix G drops `F:` or `Fax:`
where a phone field drops `T:` or `Tel:`."""
import re
from rules17 import *
import rules13 as _t
_t.TYPE_LABEL["fax-keeps-extension"] = _t.TYPE_LABEL["fax"]
def convert_b(raw, kind="phone", area=None, region=None):
    """(state, stored, note, fix), as convert_x, with a fax number keeping its extension."""
    if kind != "fax": return convert_x(raw, kind, area, region)
    # Any kind other than "fax" lets the reader keep an extension; any kind other than "phone"
    # switches off area-code completion and fix I.
    res = convert_x(raw, "fax-keeps-extension", None, region)
    if res[0] == "SPLIT" and res[3] and res[3].endswith("(fax: extension moved out)"):
        # rules16 read fixes C and J in a fax field and moved the extension out; keep it instead
        return ("NUMBER", res[1] + ";ext=" + re.sub(r"[^0-9]", "", res[2]), None, res[3].split(" (fax")[0])
    return res
