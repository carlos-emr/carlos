# Phone number rules: throwaway prototype

Kept as a reference at the owner's request (2026-12-10). These are the scripts that
produced the counts in
[the design document](../2026-12-10-phone-number-normalization-design.md). They are
**not product code and not a start on it**: no tests, no error handling, written to answer
questions quickly. The builder writes the Java reader and the browser script from the
design. Where a script and the design disagree, the design decides.

They are useful for two things: checking what the rules do to a value while the shared
case file is being written, and reproducing the BC directory counts that one acceptance
criterion asks the Java conversion to match.

## Running

Python 3 with the Python port of libphonenumber, the version the design names:

```bash
python -m venv /tmp/phone-proto && /tmp/phone-proto/bin/pip install -r requirements.txt
/tmp/phone-proto/bin/python bc_counts.py        # the counts under "How this was checked"
/tmp/phone-proto/bin/python review_props.py     # the order of operations; no value read by two fixes
/tmp/phone-proto/bin/python browser/crosscheck.py   # needs node on the PATH
```

Each reads CARLOS's own BC reference directory from the two migrations that hold it
(`database/mysql/migration/bc/V1.0.2__bc_data.sql` and `V1.0.6__…`). `bc_counts.py` prints
counts only. The other two print a few directory values as examples when they find a
difference.

Expected output of `bc_counts.py`, with area code 604 and with none:

| Outcome | 604 | none |
|---|---|---|
| converted | 40,897 | 40,894 |
| typo fixed | 36 | 36 |
| corrected from a public source | 11 | 11 |
| number kept, text moved | 19 | 19 |
| emptied, text moved | 28 | 31 |
| placeholder cleared | 45 | 45 |

By fix: A 4, B 10, C 4, D 2, E 1, G 1, I 1, J 2, K 10, L 1.

## Files

| File | What it holds |
|---|---|
| `seedscan_lib.py` | reads the directory rows out of the migration SQL |
| `rules10.py` | the reader (rules 1 to 13), the stored form, the readable form, the extension-field reader, seven-digit completion |
| `rules11.py`, `rules12.py` | taking out what is not the number |
| `rules13.py` | typo fixes A, B, C, D, E, G |
| `rules14.py` to `rules17.py` | fixes H, I, J, K, L and the placeholder phrases, one layer each |
| `rules18.py` | a fax number keeps its extension (`convert_b`, the entry point `bc_counts.py` uses) |
| `bc_counts.py` | the directory totals, with the eleven public-source corrections applied first |
| `review_props.py` | the design's order of operations against the prototype; whether two fixes can read one value |
| `browser/phone-entry.js` | the browser rules with no phone library: `normalize(raw, kind, hasExtBox)` |
| `browser/crosscheck.py` | the browser rules against the server prototype over 79,735 values |

Each `rulesNN.py` imports the one before it. The layers are in the order the rules were
decided, which is why there are eight files and not one.

## Where the prototype differs from the design

The design was settled after most of this was written. Known differences:

1. **A value made only of zeros or `x`** is called "fix F" here. The design has no fix F:
   it is a placeholder (rule 3). The result is the same, an empty field.
2. **A fix followed by an area code.** `convert_t` will complete `555=1234` and
   `T: 555-1234` when an area code is given. The design never follows a fix with an area
   code. No directory value is affected.
3. **`555-1234 loc` with an area code given.** Here `loc` moves out as a note. In the
   design the leftover is dropped by rule 4 and the number is completed.
4. **The extension-field reader** (`read_ext`) does not read `ex 22`, `loc 22` or
   `(x22)`. The design reads them with fix B.
5. **Fixes H and L** are here (`rules14.py`, `rules17.py`). The design withdrew both
   (owner, 2026-12-10: a value with two area codes is never fixed). So the counts above
   include `250-778-716-8990` as typo fixed by L; under the design it is emptied, which
   gives typo fixed 35, emptied 29 (32 with no area code), and no L.
6. **The public-source corrections** are a table inside `bc_counts.py`, not a data file.
7. **`browser/phone-entry.js` and `browser/crosscheck.py` predate three decisions.** They
   flag a fax number with an extension (the design keeps it), flag a cut-off label or a
   stray comma at the end (the design drops it; these are the 14 differences
   `crosscheck.py` reports), and do not cover the Ext box or the zeros placeholder.
8. **Nothing here covers** the fix log for a form post, the preference rules for a typed
   `*` on the server, machine interfaces, the CDS import, or archiving.

The design lists the same points under "Left to the builder".
