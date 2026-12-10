"""rules12 plus clear-typo fixes. A fix is used only when the fixed text passes every rule."""
import re
from rules12 import *
from rules12 import _clean_note
import rules12 as _r
import phonenumbers as pn
STRAY = "=_`"
TYPE_LABEL = {"phone": r"(?:t|tel|telephone|ph|phone|p)", "fax": r"(?:f|fax)"}
def typo_candidates(raw, kind):
    s = fold(raw)
    out = []
    # F: only zeros or x's (with separators) is a placeholder
    if re.fullmatch(r"[0xX \-.()]+", s) and re.search(r"[0xX]", s) and not re.search(r"[1-9]", s):
        out.append(("F all zeros or x", None))
    # G: a label that repeats the field's kind
    m = re.match(r"(?i)" + TYPE_LABEL.get(kind, "(?!)") + r"\s*[:.]\s*(?=[+(0-9])", s)
    if m: out.append(("G type label dropped", s[m.end():]))
    # A: =, _ or ` between digits: as a separator, or removed
    if re.search(r"[0-9 ][" + re.escape(STRAY) + r"][0-9 ]", s):
        out.append(("A stray character read as a separator", re.sub(r"(?<=[0-9 ])[" + re.escape(STRAY) + r"](?=[0-9 ])", "-", s)))
        out.append(("A stray character removed", re.sub(r"(?<=[0-9])[" + re.escape(STRAY) + r"](?=[0-9])", "", s)))
    # B: extension spellings the library does not read
    b = re.sub(r"(?i)\(\s*((?:ext|x)\s*\.?\s*#?\s*[0-9]{1,10})\s*\)\s*\Z", r" \1", s)                    # (ext. 63978)
    b = re.sub(r"(?i)\s*,?\s*(?<![a-z])(?:ex|loc|local)\s*[.:]?\s*#?\s*([0-9]{1,10})\s*\Z", r" ext \1", b)  # ex 2, loc. 121, local 7396
    b = re.sub(r"(?i)(?<![a-z])(ext|x)\s*\.?\s*#\s*([0-9]{1,10})\s*\Z", r"\1 \2", b)                        # Ext #1
    if b != s: out.append(("B extension spelling", b))
    # C: one more group of 1-6 digits after a whole, 3-3-4 grouped North American number
    m = re.fullmatch(r"(\+?1[ \-.]?)?(\(?[2-9][0-9]{2}\)?[ \-.]?[2-9][0-9]{2}[ \-.][0-9]{4})\s*[-,; ]\s*([0-9]{2,6})", s)
    if m and kind == "phone": out.append(("C trailing group read as an extension", (m.group(1) or "") + m.group(2) + " ext " + m.group(3)))
    # D: international prefix 00 (and 001) read as +
    if re.match(r"00[1-9]", s): out.append(("D international prefix 00", "+" + s[2:].lstrip()))
    # E: a trunk 0 after the country code, without brackets
    m = re.match(r"\+\s*([1-9][0-9]{0,2})\s+0(?=[0-9])", s)
    if m:
        cc = int(m.group(1)); reg = pn.region_code_for_country_code(cc)
        md = pn.PhoneMetadata.metadata_for_region(reg) if reg and reg != "ZZ" else None
        if md is not None and md.national_prefix == "0":
            out.append(("E trunk 0 after the country code", "+" + m.group(1) + " " + s[m.end():]))
    return out
def convert_t(raw, kind="phone", area=None):
    """(state, stored, note, fix): convert() first; when it cannot keep a whole number, try each clear-typo fix."""
    st, out, note = convert(raw, kind, area)
    if st in ("NUMBER", "EMPTY"): return (st, out, note, None)
    for name, fixed in typo_candidates(raw, kind):
        if fixed is None: return ("EMPTY", "", None, name)
        s2, o2, n2 = convert(fixed, kind, area)
        if s2 in ("NUMBER",): 
            d0 = re.sub(r"[^0-9]", "", fold(raw)); d1 = re.sub(r"[^0-9]", "", fixed)
            if name.startswith(("A", "B", "C", "G")) and d0 != d1: continue
            return ("NUMBER", o2, None, name)
    return (st, out, note, None)
