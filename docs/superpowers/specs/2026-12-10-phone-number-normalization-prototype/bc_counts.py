"""Run the prototype over CARLOS's own BC reference directory and print the totals the design
document gives under "How this was checked". Throwaway reference, not product code.

Usage, from the repository root:
    python docs/superpowers/specs/2026-12-10-phone-number-normalization-prototype/bc_counts.py
It reads the two BC migrations that hold the directory and prints counts only, never a value."""
import sys, os, collections
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import seedscan_lib as L, rules18 as r

ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "..", ".."))
FILES = sys.argv[1:] or [os.path.join(ROOT, "database", "mysql", "migration", "bc", f) for f in
                         ("V1.0.2__bc_data.sql", "V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql")]
FIELDS = {"billingreferral": {"phone": "phone", "fax": "fax"},
          "pharmacyInfo": {"phone1": "phone", "phone2": "phone", "fax": "fax"},
          "professionalSpecialists": {"phone": "phone", "fax": "fax", "privatePhoneNumber": "phone",
                                      "cellPhoneNumber": "phone", "pagerNumber": "phone"}}
KEY = {"billingreferral": "referral_no", "professionalSpecialists": "specId"}
# The design's "Corrections from public sources": (table, key, field, stored value exactly) -> corrected
CORRECTIONS = {
    ("professionalSpecialists", "3692", "phone", "250474331"): "+12504743311",
    ("professionalSpecialists", "5388", "phone", "250474331"): "+12504743311",
    ("professionalSpecialists", "8611", "phone", "(250) 768 - 692"): "+12507686920",
    ("professionalSpecialists", "12027", "phone", "250-2996-2700"): "+12509962700",
    ("professionalSpecialists", "9573", "phone", "+1 (604) 885-64"): "+16048856400",
    ("professionalSpecialists", "1822", "phone", "2500-370-8000"): "+12503708000",
    ("billingreferral", "05788", "phone", "250-3700-8000"): "+12503708000",
    ("professionalSpecialists", "9038", "phone", "604-682344"): "+16046822344",
    ("professionalSpecialists", "13479", "phone", "250 862 400"): "+12508624000",
    ("professionalSpecialists", "11240", "phone", "875-4111 (63711)"): "+16048754111;ext=63711",
    ("professionalSpecialists", "8117", "phone", "604875411168227"): "+16048754111;ext=68227",
}
def region(table, row):
    c = (row.get("country") if table == "billingreferral" else (row.get("address") or "").rsplit(",", 1)[-1]) or ""
    return r.COUNTRY_NAMES.get(c.strip().lower())

parts = []
for filename in FILES:
    with open(filename, encoding="utf-8", errors="replace") as source:
        parts.append(source.read())
sql = "".join(parts)
del parts
values = []
for table, cols in FIELDS.items():
    for row in L.statements(sql, table):
        if "__bad__" in row: continue
        for col, kind in cols.items():
            v = row.get(col)
            if v and v.strip(): values.append((table, row.get(KEY.get(table, "")), col, kind, v, region(table, row)))

for area in ("604", None):
    out = collections.Counter(); fixes = collections.Counter(); fax_emptied = 0; with_ext = 0; longest = 0
    for table, key, col, kind, v, reg in values:
        if (table, key, col, v) in CORRECTIONS:
            out["corrected from a public source"] += 1; continue
        state, stored, note, fix = r.convert_b(v, kind, area, reg)
        longest = max(longest, len(stored or ""))
        if state == "EMPTY": out["placeholder cleared"] += 1
        elif state == "NUMBER" and fix:
            out["typo fixed"] += 1; fixes[fix[0]] += 1
        elif state == "NUMBER": out["converted"] += 1
        elif state == "SPLIT": out["number kept, text moved"] += 1
        else:
            out["emptied, text moved"] += 1
            fax_emptied += kind == "fax"
        if state == "NUMBER" and ";ext=" in stored and kind == "fax": with_ext += 1
    print("area code given: %s   values: %d" % (area or "none", len(values)))
    for k in ("converted", "typo fixed", "corrected from a public source", "number kept, text moved",
              "emptied, text moved", "placeholder cleared"):
        print("  %-32s %6d" % (k, out[k]))
    print("  by fix: " + ", ".join("%s %d" % kv for kv in sorted(fixes.items())))
    print("  fax fields emptied: %d   fax numbers with an extension: %d   longest stored value: %d" % (fax_emptied, with_ext, longest))
