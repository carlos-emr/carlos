"""Throwaway reference, not product code. Compares the browser spike (phone-entry.js, run with node)
with the server prototype over the BC directory and generated entries. Both predate the decision
that a fax number keeps its extension; see the README."""
import sys, os, json, random, subprocess, collections, re
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", "..", ".."))
BC = [os.path.join(ROOT, "database", "mysql", "migration", "bc", f) for f in
      ("V1.0.2__bc_data.sql", "V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql")]

def bc_sql():
    parts = []
    for filename in sys.argv[1:] or BC:
        with open(filename, encoding="utf-8", errors="replace") as source:
            parts.append(source.read())
    return "".join(parts)

sys.path.insert(0, os.path.dirname(HERE))
import seedscan_lib as L, rules16 as r
sql = bc_sql()
FIELDS = {'billingreferral': {'phone':'phone','fax':'fax'}, 'pharmacyInfo': {'phone1':'phone','phone2':'phone','fax':'fax'},
          'professionalSpecialists': {'phone':'phone','fax':'fax','privatePhoneNumber':'phone','cellPhoneNumber':'phone','pagerNumber':'phone'}}
corpus = set()
for t, cols in FIELDS.items():
    for row in L.statements(sql, t):
        if '__bad__' in row: continue
        for c, k in cols.items():
            v = row.get(c)
            if v and v.strip(): corpus.add((k, v))
random.seed(7)
STY = ["{a}{b}{c}", "{a}-{b}-{c}", "({a}) {b}-{c}", "({a}){b}-{c}", "{a}.{b}.{c}", "{a} {b} {c}", "1-{a}-{b}-{c}", "+1 {a} {b} {c}", "1{a}{b}{c}", "+1{a}{b}{c}",
       "{a}/{b}-{c}", "({a}) {b} - {c}", "{a}-{b}{c}", "{a}{b}-{c}", "1 ({a}) {b}-{c}", " {a}-{b}-{c} ", "{a}–{b}–{c}", "{a}={b}-{c}", "{a}-{b}_{c}", "T: {a}-{b}-{c}", "Fax: {a}-{b}-{c}",
       "{b}-{c}", "{a}-{b}-{c}*", "*{a}-{b}-{c}", "{a}-{b}-{c} (mom)", "{a}-{b}-{c} cell", "{a}-{b}-{c}{d}", "{a}-{b}-{c}-{e}", "{a}{b}{c}-{e}", "{a}{b}{c} {e}"]
EXTS = ["", "", " x{e}", " ext {e}", " ext. {e}", ", ext {e}", " X{e}", " #{e}", " extension {e}", " poste {e}", ";ext={e}", " ex {e}", " loc {e}", " (ext. {e})", " Ext #{e}", " x", " ext."]
for _ in range(60000):
    a = "%d%02d" % (random.randint(2, 9), random.randint(0, 99)); b = "%d%02d" % (random.randint(2, 9), random.randint(0, 99)); c = "%04d" % random.randint(0, 9999)
    e = str(random.randint(1, 10 ** random.randint(1, 6) - 1)); d = str(random.randint(0, 9))
    v = random.choice(STY).format(a=a, b=b, c=c, d=d, e=e) + random.choice(EXTS).format(e=e)
    corpus.add((random.choice(["phone", "fax", "patient"]), v))
corpus = sorted(corpus)
p = subprocess.run(["node", os.path.join(HERE, "phone-entry.js")], input="\n".join(json.dumps(x) for x in corpus), capture_output=True, text=True)
if p.returncode: sys.exit(p.stderr[:2000])
js = [json.loads(l) for l in p.stdout.splitlines()]
assert len(js) == len(corpus)
stats = collections.Counter(); bad = collections.defaultdict(list)
def server(kind, raw):
    """What the server would do for a form: reader, then the text-only fixes (no H, K, L). Returns (state, stored, preferred)."""
    pref = False; s = raw
    if kind == "patient":
        f = r.fold(raw)
        if f.count("*") == 1 and (f.startswith("*") or f.endswith("*")):
            pref = True; s = f.strip("*").strip()
            if s == "": return ("REFUSED", "", False)
        elif "*" in f: return ("REFUSED", "", False)
    st, out, note, fix = r.convert_w(s, "fax" if kind == "fax" else "phone", None)
    return (st, out, pref and st == "NUMBER")
for (kind, raw), j in zip(corpus, js):
    st, out, pref = server(kind, raw)
    stats[(j["state"], st)] += 1
    if j["state"] == "ok":
        back = r.read(j["value"], "fax" if kind == "fax" else "phone")
        if st != "NUMBER": bad["browser rewrote, server would not accept"].append((kind, raw, j, st))
        elif back[0] != "NUMBER" or back[1] != out: bad["browser rewrote to a different number"].append((kind, raw, j, out, back))
        elif bool(j.get("preferred")) != pref: bad["preferred mark differs"].append((kind, raw, j, pref))
    elif j["state"] == "empty" and st != "EMPTY": bad["browser cleared, server would not"].append((kind, raw, st, out))
    elif j["state"] == "flag" and st in ("NUMBER", "EMPTY"): bad["browser flagged, server accepts"].append((kind, raw, j, st, out))
    elif j["state"] == "server" and st in ("NUMBER", "EMPTY") and not re.match(r"\s*(\+|011|00)", raw): stats["left to server though plainly a number"] += 1
print("values checked:", len(corpus))
for k, v in sorted(stats.items(), key=lambda x: -x[1]): print("  %-52s %d" % (k, v))
for k, v in bad.items():
    print("PROBLEM:", k, len(v)); [print("     ", x) for x in v[:12]]
if not bad: print("no disagreement")
