"""rules14 plus fix I: letters for digits in a toll-free number, last seven positions only. Throwaway."""
import re
import phonenumbers as pn
from rules14 import *
import rules14 as _o
TOLL_FREE = ("800", "833", "844", "855", "866", "877", "888")
LABELS = re.compile(r"(?i)cell|home|work|fax|office|mobile|pager|page|main|desk|phone|tel|ext|loc|local|poste|res|bus|mom|dad")
SEP = r"[ \-.]?"
VANITY = re.compile(r"(\+?1" + SEP + r")?\(?(" + "|".join(TOLL_FREE) + r")\)?" + SEP +
                    r"((?:[0-9A-Za-z][ \-.]?){6}[0-9A-Za-z])" + r"(\s*(?i:ext|x)\.?\s*[0-9]{1,10})?\Z")
def vanity(raw, kind):
    if kind != "phone": return None
    s = fold(raw); m = VANITY.match(s)
    if not m: return None
    local = m.group(3)
    letters = re.findall(r"[A-Za-z]+", local)
    if not letters or LABELS.search("".join(re.findall(r"[A-Za-z]", local))) or any(LABELS.fullmatch(w) for w in letters): return None
    digits = pn.convert_alpha_characters_in_number(local)
    return (m.group(1) or "") + m.group(2) + "-" + re.sub(r"[^0-9]", "", digits) + (m.group(4) or "")
def convert_v(raw, kind="phone", area=None, prefix=None, field=None):
    res = convert_o(raw, kind, area, prefix, field)
    if res[0] in ("NUMBER", "EMPTY"): return res
    v = vanity(raw, kind)
    if v:
        s2, o2, n2, f2 = convert_t(v, kind, area)
        if s2 == "NUMBER" and f2 is None: return ("NUMBER", o2, None, "I letters in a toll-free number")
    return res
