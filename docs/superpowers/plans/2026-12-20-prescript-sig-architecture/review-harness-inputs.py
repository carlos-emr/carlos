import re, glob, random, itertools, sys
random.seed(7327)
out = []
seen = set()
def add(sig, form="", dosage="", unit="", unitName="", qty="", route="", custom=""):
    sig = sig.replace("\t", " ")
    key = (sig, form, dosage, unit, unitName, qty, route, custom)
    if key in seen or not sig.strip():
        return
    seen.add(key)
    out.append("\t".join([sig.replace("\n", "\\n").replace("\r", ""), form, dosage, unit, unitName, qty, route, custom]))

# 1. corpus
for line in open("tests/head/corpus.csv", encoding="utf-8"):
    line = line.rstrip("\n")
    if not line or line.startswith("#"):
        continue
    f = line.split("|")
    if len(f) < 6:
        continue
    add(f[1], f[2], f[3], f[4], f[5])

# 2. test literals
lit = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
def unesc(s):
    try:
        return bytes(s, "utf-8").decode("unicode_escape").encode("latin-1", "ignore").decode("utf-8", "ignore") if "\\" in s else s
    except Exception:
        return s
sigs = set()
for path in glob.glob("tests/head/*.java") + glob.glob("tests/base/*.java"):
    for m in lit.finditer(open(path, encoding="utf-8").read()):
        s = m.group(1)
        if "\\u" in s or "\\n" in s or "\\t" in s or '\\"' in s:
            s = s.replace('\\"', '"').replace("\\n", "\n").replace("\\t", " ")
            s = re.sub(r"\\u([0-9a-fA-F]{4})", lambda mm: chr(int(mm.group(1), 16)), s)
        if 3 <= len(s) <= 400 and re.search(r"[A-Za-z]", s) and (re.search(r"\d", s) or re.search(r"(?i)\b(daily|bid|tid|qid|qhs|od|weekly|take|apply|instill|hold|eye|tab|drop)\b", s)):
            if s.startswith("should") or "{" in s or s.startswith("io.") or "%s" in s:
                continue
            sigs.add(s)
ctxs = [("", "", ""), ("TABLET", "500.0mg", ""), ("OPHTHALMIC SOLUTION", "", ""), ("CAPSULE", "250.0mg", ""), ("SUSPENSION", "250.0mg/5.0ml", ""), ("CREAM", "", "g"), ("TABLET", "1000.0iu", ""), ("TABLET (EXTENDED-RELEASE)", "100.0mg", "")]
for s in sorted(sigs):
    for form, dosage, unit in ctxs:
        add(s, form, dosage, unit)
    add(s, "TABLET", "500.0mg", "", "bottle", "1")
    add(s, "", "", "", "", "30")
    add(s, "", "", "", "", "", "", "1")
print(len(sigs), "literal sigs", file=sys.stderr)

# 3. grammar fuzz
methods = ["", "Take ", "take ", "Apply ", "Instill ", "Inhale ", "Inject ", "Use ", "Insert ", "Give ", "Rub well in ", "Place ", "Chew "]
doses = ["1", "2", "1/2", "0.5", ".5", "1-2", "1 to 2", "1 or 2", "one", "two", "1 1/2", "1 and 1/2", "one and a half", "\u00bd", "1\u00bd", "2.5", "10", "1 ou 2", "half", "a half", "1,000", "5-10", "0.25", "3/4", "1/2 to 1", "1 - 2", "2 x"]
units = ["", " tab", " tabs", " tablet", " tablets", " cap", " capsule", " puff", " puffs", " drop", " drops", " gtt", " gtts", " mL", "mL", " mg", "mg", " mcg", " g", "g", " units", " IU", " unit", " spray", " patch", " supp", " tab.", " vial", " mEq", " international units", " sachet", " application"]
routes = ["", " PO", " po", " p.o.", " SL", " IM", " SC", " OU", " OS", " OD", " O.U.", " O.S.", " O.D.", " by mouth", " orally", " TOP.", " topically", " INH", " PR", " in each eye", " in both eyes", " in the left eye", " in right eye", " to affected area", " per os", " subcut", " IV", " in the affected eye", " into each nostril"]
freqs = ["", " BID", " bid", " b.i.d.", " TID", " QID", " OD", " od", " daily", " once daily", " twice daily", " twice a day", " three times a day", " 3 times daily", " 2 x daily", " QHS", " qhs", " QAM", " q4h", " Q4H", " Q4-6H", " q6h", " q8h", " q12h", " every 4 hours", " every 6 hours", " every 4 to 6 hours", " every other day", " weekly", " once weekly", " once a week", " twice weekly", " monthly", " Q1Week", " q2week", " every morning", " at bedtime", " every 2 weeks", " every 12 hours", " 4 times a day", " q.i.d.", " every day", " once a day", " hourly", " every hour", " Q1H", " q3h", " five times daily", " 3x/day", " qd", " every 8 hrs", " every week", " every month", " 3 times a week", " once monthly"]
prns = ["", " PRN", " prn", " as needed", " as needed for pain", " if needed", " when needed", " p.r.n."]
durs = ["", " x 7 days", " x7d", " x 7d", " for 7 days", " for 2 weeks", " x 2 wks", " x 1 month", " for 3 months", " x 10 days", " 5/7", " x 5/7", " for 2/52", " x 3/12", " for 1 week", " x 30 days", " x 14 days", " x 6 weeks", " for 10 days then stop", " for seven days", " x 1 wk", " x 90 d", " x 3 mo", " until finished", " for 5 days only", " x 0 days", " x 1.5 weeks", " x 7 day", " x 2 w", " x 1 m", " for 28 days", " x 3 days", " for 1 day"]
tails = ["", ".", " with food", ", take with food", ". Take with food.", " Dispense 30 tablets", ". Dispense 14 tablets.", " (max 8 tablets per day)", ". Maximum 4 tablets per day.", ". Do not exceed 8 per 24 hours", ". Hold if SBP < 100", ", hold if HR < 60", ". Check BP weekly", ", check INR in 3 days", " then 1 tab daily x 7 days", " then stop", ", then 2 tabs OD x 5 days", " then 1 drop BID x 7 days", " followed by 1 tab daily for 7 days", ". Skip the missed dose", ". Do not double the dose", " Qty: 30", " mitte 30", " #30", " (total 28 drops)", " (28 drops)", ". Use 1 strip to test blood glucose daily", " if INR > 3", " unless SBP > 180", ". Increase to 2 tabs if needed", " or as directed", " on Mondays", " on Monday, Wednesday and Friday", " 5 days/week", " 5 days on 2 days off", " for pain", " between 8 AM and 8 PM", " while awake", " before meals", " 30 minutes before breakfast", " until 2026-12-31", " starting 2026-12-01", ". Refill x 2", ", no repeats", " (1000 mg)", " (= 2 tabs)", " up to 4 times daily", " not to exceed 3 g/day", "\nDispense 30 tabs", "; then reassess", " alternate days", " every other week x 8 weeks"]
N = int(sys.argv[1]) if len(sys.argv) > 1 else 40000
gctx = [("", "", ""), ("TABLET", "500.0mg", ""), ("OPHTHALMIC SOLUTION", "", ""), ("CAPSULE", "250.0mg", ""), ("SUSPENSION", "250.0mg/5.0ml", ""), ("CREAM", "", ""), ("TABLET", "1000.0iu", ""), ("SOLUTION", "100.0unit/ml", ""), ("TABLET", "", "")]
for _ in range(N):
    order = random.random()
    m = random.choice(methods); d = random.choice(doses); u = random.choice(units); r = random.choice(routes)
    f = random.choice(freqs); p = random.choice(prns) if random.random() < 0.25 else ""; du = random.choice(durs) if random.random() < 0.75 else ""
    t = random.choice(tails) if random.random() < 0.45 else ""
    if order < 0.75:
        s = m + d + u + r + f + p + du + t
    elif order < 0.85:
        s = m + d + u + f + r + p + du + t
    elif order < 0.93:
        s = m + d + u + r + du + f + p + t
    else:
        s = d + u + r + f + du + " " + random.choice(tails).strip() + t
    form, dosage, unit = random.choice(gctx)
    extra = random.random()
    if extra < 0.06:
        add(s, form, dosage, unit, random.choice(["bottle", "mL", "tabs", "days", "box", "g"]), random.choice(["1", "30", "2.5"]))
    elif extra < 0.12:
        add(s, form, dosage, unit, "", random.choice(["30", "60", "1", "100", "0", "2.5", "1e5", "abc", "30 tabs"]))
    elif extra < 0.15:
        add(s, form, dosage, unit, "", "", "", "1")
    elif extra < 0.2:
        add(s, form, dosage, unit, "", "", random.choice(["PO", "OU", "TOP.", "SC"]))
    else:
        add(s, form, dosage, unit)
open(sys.argv[2] if len(sys.argv) > 2 else "in_all.tsv", "w", encoding="utf-8").write("\n".join(out) + "\n")
print(len(out), "cases", file=sys.stderr)
