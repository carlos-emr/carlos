"""rules16 plus fix K (country from the record's own address) and fix L (an area code in front of a whole number of the same province). Throwaway."""
import re
import phonenumbers as pn
from phonenumbers import geocoder
from rules16 import *
COUNTRY_NAMES = {"south africa": "ZA", "hong kong": "HK", "australia": "AU", "israel": "IL", "united kingdom": "GB",
                 "uk": "GB", "england": "GB", "za": "ZA", "hk": "HK", "au": "AU", "il": "IL", "gb": "GB"}
def fix_k(raw, kind, region):
    """A number written nationally, or with its country code and no '+', on a record whose address is in that country."""
    if not region or region in ("CA", "US"): return None
    s = fold(raw).lstrip("-").strip()
    if re.search(r"[^0-9 ()\-./]", s): return None
    d = re.sub(r"[^0-9]", "", s)
    cc = str(pn.country_code_for_region(region))
    cands = []
    if d.startswith(cc): cands.append("+" + d)              # country code written without +
    cands.append(d)                                          # national form (trunk prefix allowed)
    for c in cands:
        try: n = pn.parse(c, region)
        except Exception: continue
        if pn.region_code_for_number(n) != region or not pn.is_valid_number(n): continue
        nsn = pn.national_significant_number(n)
        rest = d[len(cc):] if c.startswith("+") else d
        md = pn.PhoneMetadata.metadata_for_region(region)
        tp = md.national_prefix or ""
        if rest == nsn or (tp and rest == tp + nsn): return pn.format_number(n, pn.PhoneNumberFormat.E164)
    return None
def fix_l(raw, kind):
    """An area code group, then a whole 3-3-4 North American number with its own area code in the same province or state."""
    s = fold(raw)
    m = re.fullmatch(r"\(?([2-9][0-9]{2})\)?[ \-.]+(\(?[2-9][0-9]{2}\)?[ \-.]?[2-9][0-9]{2}[ \-.][0-9]{4})", s)
    if not m: return None
    st, out, note, fix = convert_t(m.group(2), kind, None)
    if st != "NUMBER" or fix: return None
    a = pn.parse("+1" + m.group(1) + "2345678", None) if False else None
    g1 = geocoder.description_for_number(pn.parse("+1" + m.group(1) + "5550100", None), "en")
    g2 = geocoder.description_for_number(pn.parse(out, None), "en")
    prov = lambda g: g.split(",")[-1].strip() if g else ""
    if prov(g1) and prov(g1) == prov(g2): return out
    return None
def convert_x(raw, kind="phone", area=None, region=None):
    res = convert_w(raw, kind, area)
    if res[0] in ("NUMBER", "EMPTY", "SPLIT"): return res
    k = fix_k(raw, kind, region)
    if k: return ("NUMBER", k, None, "K country from the record's address")
    l = fix_l(raw, kind)
    if l: return ("NUMBER", l, None, "L area code in front of a whole number")
    return res
