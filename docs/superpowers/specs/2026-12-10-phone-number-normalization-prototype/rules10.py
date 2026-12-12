# Prototype v9: adds Canada's 310 numbers, the patient '*' rule, the extension-field reader and seven-digit completion. Canonical: E.164 + RFC 3966 extension.  Two entry points:
#   stored(text)  - trusted: canonical by shape, else "unformatted" (never calls the library)
#   read(typed)   - strict rules for anything typed, imported or converted
# display(canonical): what a person sees; read(display(c)) must give c back for every canonical c.
import re, sys, random
import phonenumbers as pn
WORDS = {"n/a","na","none","nil","unknown","-","--","."}
CANON = re.compile(r"\+(?:1[2-9][0-9]{2}[2-9][0-9]{6}|1310[0-9]{4}|[2-9][0-9]{6,14})(?:;ext=[0-9]{1,10})?\Z")
C310 = re.compile(r"310[0-9]{4}\Z")
DASH = dict.fromkeys(map(ord, "‐‑‒–—―−－"), "-")
INVIS = dict.fromkeys(map(ord, "​‌‍‎‏‪‫‬‭‮⁠﻿"), None)
LABEL = r"(?:extension|extn|ext|xtn|xt|poste|x|#)"
EXT = re.compile(r"(?i)\s*(?:;ext=|[,;]?\s*(?<![A-Za-z])" + LABEL + r"\s*[.:]?\s*)([0-9]{1,10})?\s*\Z")
FULL = {c: c - 0xFEE0 for c in range(0xFF01, 0xFF5F)}
SPACES = dict.fromkeys(map(ord, "              　"), " ")
NANP = re.compile(r"[2-9][0-9]{2}[2-9][0-9]{6}\Z")
LOOKS_LIKE_NUMBER = re.compile(r"(?:[2-9][0-9]{6}|[2-9][0-9]{2}[2-9][0-9]{6})\Z")
def fold(raw):
    s = raw.translate(FULL).translate(DASH).translate(SPACES).translate(INVIS)
    return re.sub(r"\s+", " ", s).strip()
def stored(text): return ("NUMBER" if CANON.match(text or "") else ("EMPTY" if not text else "UNFORMATTED"), text or "")
def read_ext(raw):
    s = fold(raw)
    if s == "" or s.lower() in WORDS: return ("EMPTY", "", "")
    m = re.fullmatch(r"(?i)(?:(?:;ext=)|(?:" + LABEL + r")\s*[.:]?\s*)?([0-9]{1,10})", s)
    if m and LOOKS_LIKE_NUMBER.match(m.group(1)): return ("REFUSED", "", "a telephone number, not an extension")
    return ("NUMBER", m.group(1), "") if m else ("REFUSED", "", "not an extension")
def read_patient(raw):
    """A patient's home, work or cell number: one '*' at the start or end marks it preferred."""
    s = fold(raw); star = False
    if s.count("*") == 1 and (s.startswith("*") or s.endswith("*")):
        star = True; s = s.strip("*").strip()
        if s == "": return ("REFUSED", "", "a preference mark with no number", False)
    st, out, note = read(s, "phone")
    return (st, out, note, star and st == "NUMBER")
def complete(raw, area, kind="phone"):
    """Decision 4: seven digits in a phone field, with an area code the operator gave."""
    if kind != "phone" or not re.fullmatch(r"[2-9][0-9]{2}", area or "") or area.endswith("11"): return None
    s = fold(raw); ext = None
    m = EXT.search(s)
    if m and m.start() > 0: ext = m.group(1); s = s[:m.start()].rstrip()
    if not re.fullmatch(r"[2-9][0-9]{2}[ \-.]?[0-9]{4}", s): return None
    d7 = re.sub(r"[^0-9]", "", s)
    if C310.match(d7) or d7[1:3] == "11": return None      # 310 numbers are complete; N11 is a service code, never an exchange
    st, out, note = read(area + "-" + s + ((" ext. " + ext) if ext else ""), kind)
    return out if st == "NUMBER" else None
def read(raw, kind="phone"):
    s = fold(raw)
    if s == "": return ("EMPTY", "", "")
    s = re.sub(r"(?i)^tel:", "", s)
    if s.lower() in WORDS or (re.fullmatch(r"\(([2-9][0-9]{2})\)\s*-?|([2-9][0-9]{2})\s*-", s) and not re.search(r"[0-9]11", s)):
        return ("EMPTY", "", "placeholder")
    ext = None
    m = EXT.search(s)
    if m and m.start() > 0:
        ext = m.group(1); s = s[:m.start()].rstrip()
        if ext and kind == "fax": return ("REFUSED", "", "fax number with an extension")
        if ext and LOOKS_LIKE_NUMBER.match(ext): return ("REFUSED", "", "two numbers")
    if re.search(r"[^0-9 +\-.()/]", s): return ("REFUSED", "", "text beside the number")
    if not re.search(r"[0-9]", s): return ("REFUSED", "", "not a number")
    if "+" in s[1:]: return ("REFUSED", "", "plus sign inside")
    body = s
    intl = body.startswith("+") or re.match(r"011[ \-.]?[0-9]", body) is not None
    try: n = pn.parse(body, "CA")
    except pn.NumberParseException: return ("REFUSED", "", "not a number")
    r = pn.is_possible_number_with_reason(n)
    if n.country_code == 1 and C310.match(pn.national_significant_number(n)):
        # Canada's 310 numbers are seven digits and complete as written: no area code exists for them
        if not re.fullmatch(r"(?:\+?1[ \-.]?)?310[ \-.]?[0-9]{4}", body): return ("REFUSED", "", "digits grouped unlike a 310 number")
        out = "+1" + pn.national_significant_number(n) + ((";ext=" + ext) if ext else "")
        return ("NUMBER", out, "")
    if r == pn.ValidationResult.IS_POSSIBLE_LOCAL_ONLY: return ("REFUSED", "", "no area code")
    if r != pn.ValidationResult.IS_POSSIBLE: return ("REFUSED", "", "not full length")
    nsn = pn.national_significant_number(n); cc = str(n.country_code)
    if cc == "1" and not NANP.match(nsn): return ("REFUSED", "", "not a North American number")
    full = cc + nsn
    cands = [body]
    if cc != "1": cands.append(re.sub(r"^(\+\s*%s|011[ \-.]?%s)\s*\(0\)" % (cc, cc), r"\1", body))
    work = None
    for c in cands:
        digits = re.sub(r"[^0-9]", "", c)
        if cc == "1": ok = digits in (nsn, "1" + nsn) and not c.startswith("011")
        else: ok = intl and digits in (full, "011" + full)
        if ok: work = c; break
    if work is None: return ("REFUSED", "", "digits differ")
    groups = re.findall(r"[0-9]+", work)
    if cc == "1":
        pos, bounds = 0, set(); d = "".join(groups); lead = 1 if d == "1" + nsn else 0
        for g in groups[:-1]:
            pos += len(g); bounds.add(pos - lead)
        if not bounds <= {0, 3, 6}: return ("REFUSED", "", "digits grouped unlike a North American number")
    elif NANP.match(full):
        # ten digits after + that would also read as a North American number: accepted only when the
        # country code is written as its own group ("+60 4-555 1234"), which is how display() writes it
        g = [x for x in groups]
        if g and g[0] == "011": g = g[1:]
        bare = re.fullmatch(r"\+[0-9]+", body) is not None      # plain E.164, the machine form
        if not bare and (not g or g[0] != cc): return ("REFUSED", "", "ambiguous: could be a North American number typed with + or 011")
        if bare:
            out = "+" + full + ((";ext=" + ext) if ext else "")
            return ("NUMBER", out, "worth a look: ten digits after + that also read as a North American number")
    out = "+" + full + ((";ext=" + ext) if ext else "")
    if not CANON.match(out): return ("REFUSED", "", "not expressible")
    return ("NUMBER", out, "" if pn.is_valid_number(n) else "range not recognised")
def display(canon):
    m = re.fullmatch(r"(\+[0-9]+)(?:;ext=([0-9]+))?", canon)
    n = pn.parse(m.group(1))
    if n.country_code == 1:
        nsn = pn.national_significant_number(n)
        s = "%s-%s" % (nsn[:3], nsn[3:]) if len(nsn) == 7 else "%s-%s-%s" % (nsn[:3], nsn[3:6], nsn[6:])
    else:
        s = pn.format_number(n, pn.PhoneNumberFormat.INTERNATIONAL)
    return s + ((" ext. %s" % m.group(2)) if m.group(2) else "")
if __name__ == "__main__":
    T = pn.PhoneNumberType
    types = [T.FIXED_LINE, T.MOBILE, T.TOLL_FREE, T.PREMIUM_RATE, T.SHARED_COST, T.VOIP, T.PERSONAL_NUMBER, T.PAGER, T.UAN, T.VOICEMAIL]
    canon = set()
    for region in sorted(pn.SUPPORTED_REGIONS):
        for t in types:
            ex = pn.example_number_for_type(region, t)
            if ex: canon.add(pn.format_number(ex, pn.PhoneNumberFormat.E164))
    for cc in pn.COUNTRY_CODES_FOR_NON_GEO_REGIONS:
        ex = pn.example_number_for_non_geo_entity(cc)
        if ex: canon.add(pn.format_number(ex, pn.PhoneNumberFormat.E164))
    random.seed(11)
    for _ in range(20000):
        canon.add("+1%d%02d%d%06d" % (random.randint(2,9), random.randint(0,99), random.randint(2,9), random.randint(0,999999)))
    print("library version", pn.__version__, "| regions", len(pn.SUPPORTED_REGIONS), "| distinct numbers under test", len(canon))
    notcanon = [c for c in canon if not CANON.match(c)]
    print("example numbers the canonical grammar cannot hold:", len(notcanon), notcanon[:8])
    fails = {"display->read": [], "display+ext->read": [], "read(canonical)": [], "read(canonical;ext)": []}
    ambiguous = []
    for c in sorted(canon):
        if not CANON.match(c): continue
        d = display(c)
        if read(d)[1] != c: fails["display->read"].append((c, d, read(d)))
        ce = c + ";ext=0042"
        if read(display(ce))[1] != ce: fails["display+ext->read"].append((ce, display(ce), read(display(ce))))
        if read(c)[1] != c:
            (ambiguous if "ambiguous" in read(c)[2] else fails["read(canonical)"]).append((c, read(c)))
        elif read(ce)[1] != ce: fails["read(canonical;ext)"].append((ce, read(ce)))
    for k, v in fails.items(): print("%-22s failures: %d %s" % (k, len(v), v[:4]))
    print("bare canonical refused as ambiguous (kept only when read from storage):", len(ambiguous), [a[0] for a in ambiguous[:10]])
    print("countries among them:", sorted({pn.region_code_for_number(pn.parse(a[0])) for a in ambiguous}))
    print("--- display forms outside North America contain only:", sorted({ch for c in canon if CANON.match(c) and not c.startswith("+1") for ch in display(c) if not ch.isdigit()}))
    print("--- longest display:", max((display(c + ";ext=1234567890") for c in canon if CANON.match(c)), key=len))
    for c in ["+6045551234", "+4532123456", "+442079460958", "+33142685300"]:
        print("%-16s stored->%s  display=%-22r read(display)=%s  read(bare)=%s" % (c, stored(c)[0], display(c), read(display(c))[:2], read(c)[::2]))
    for t in ["+604-555-1234", "+60 4-555 1234", "011 60 4 555 1234", "0116045551234", "+1 (604) 555-1234 ext. 22", "604-555-1234;ext=22", "+16045551234;ext=22"]:
        print("%-28r -> %s" % (t, read(t)))

def shown(canon):
    """What the getter returns for a stored value: the readable form when it reads back as the
    same stored value, and the stored text itself otherwise. Never raises."""
    if not CANON.match(canon or ""): return canon or ""
    try: text = display(canon)
    except Exception: return canon
    st, out, _ = read(text, "phone")
    return text if (st == "NUMBER" and out == canon) else canon
def set_typed(typed, kind="phone"):
    """What the setter leaves in the field for a value that was not what the getter showed."""
    st, out, _ = read(typed, kind)
    return out if st == "NUMBER" else ("" if st == "EMPTY" else typed)
def reader_refuses(canon):
    """A stored value that has the shape of a number and that the reader would not accept."""
    st, out, _ = read(canon, "phone")
    return not (st == "NUMBER" and out == canon)
def complete_patient(raw, area):
    """Seven digits with a preference mark: the mark comes off first, then the completion rule applies."""
    s = fold(raw); star = False
    if s.count("*") == 1 and (s.startswith("*") or s.endswith("*")):
        star = True; s = s.strip("*").strip()
    out = complete(s, area, "phone")
    return (out, star and out is not None)
