# Native storage contract verification

These tests use only empty clones of tables in a disposable MariaDB. No patient database, production hostname, database password or export is accepted. Tests never invoke a native save or the CARLOS importer. A passing comparison establishes SQL behavior for the synthetic examples only. It does not certify the Java controller, authorization, export, PDF, browser, import coverage or clinical safety.

## Reproduce

Use Python 3.11+, Git and a local Linux Docker daemon. Use a clean, disposable staging directory. Set STAGE to the directory assembled by the parent verification guide. The CARLOS tree must contain the commit in `mariadb_fixture.py` and its unmodified SQL migrations. Provide extracted OSCAR 19 package roots with the original SQL and patch files. The test verifies file hashes before use.

```sh
PRIVATE_STORAGE=$(mktemp -d)
NATIVE_ROUTES="$PRIVATE_STORAGE/routes.json"
python3 - "$STAGE" "$PRIVATE_STORAGE" <<'PYTHON'
from pathlib import Path
import json, shutil, sys
source, target = map(Path, sys.argv[1:])
routes = {}
for pkg in sorted(source.iterdir()):
    info = json.loads((pkg / 'assets/routes.json').read_bytes())
    assert info['id'] == pkg.name and pkg.name not in routes
    routes[pkg.name] = {'id': pkg.name, 'table': info['table']}
    shutil.copyfile(pkg / 'assets/storage.json', target / (pkg.name + '.json'))
assert len(routes) == 61
(target / 'routes.json').write_text(json.dumps(routes))
PYTHON
python3 -B contracts.py --carlos "$CARLOS" --routes "$NATIVE_ROUTES" \
  --storage "$PRIVATE_STORAGE" --oscar5036 "$PKG5036/usr/share/oscar-emr" \
  --oscar5040 "$PKG5040/usr/share/oscar-emr"
```

The route file is a JSON object keyed by native ID. Each value includes matching `id` and the exact `table`. To verify existing package files, stage each form's storage inventory as `<id>.json`. By default the test compares bytes with all staged files and `results.json`, failing on drift. Use `--write` only to regenerate reviewed staging artifacts. Keep restricted form inventories in their own licensed repository. No eForms are selected.

The fixture pins MariaDB 11.8.10. It uses a private Unix socket, no network, tmpfs, 32 KiB InnoDB pages and compatibility settings for the original SQL. It applies the ON and BC CARLOS SQL migrations in version order and the OSCAR ON 5036, ON 5040 and BC 5040 seeds with their shipped patches. It omits Flyway bookkeeping, Java migrations and application startup. Synthetic inserts switch to strict SQL mode and UTC and check diagnostic counts.

## Interpret the contracts

The profile points to a variant per physical table. A null reference means that the table did not exist in that clean installation. Each variant records engine and physical column order, using `columnKeys` for the tuple schema. The column key is MariaDB's `COLUMN_KEY`, not a complete index definition. SQL defaults are metadata strings, never executable configuration. The comparison lists source-only and target-only names, metadata changes, candidate text narrowing by single-byte character capacity and the pinned importer manifest's copy, hold, drop or archive disposition. A local site can have additional tables and changes. Compare live metadata and preflight actual value lengths, byte encodings, collations, data types, nulls, uniqueness and ownership before enabling any writer.

`adapter` identifies a minimum storage family. It does not replace the form's own trusted domain operations. Only load registered identifiers. Never derive SQL from these inventories or a submitted field name. A missing table, uncertain owner, unknown extension, duplicate answer, invalid value, mismatched revision or unrecognized definition must result in a visible error and no lossy fallback. Every read and print requires chart authorization and exact patient plus row ID. Never redirect an invalid historical lookup to the latest record. Preserve original IDs, history, source-only values, unknown values and empty states.

- Rehabilitation forms use the lowest study ID on successful new-record lookup and the stored study ID on history. Distinguish a successful empty lookup from an error.
- The flag table requires the exact edition discriminator, owner and field. Absent, null, false and true remain distinct.
- The 2020 BC antenatal service alone owns the header and two page tables. Check for duplicate source coordinates before converting to the composite target key. Page zero is distinct from page one.
- Medication history requires opaque blob preservation. WCB billing, measurements, growth, prevention, archives and other side effects require the respective native domain services and independent verification.

## Results and limits

The schema probes use one populated row and one sparse row with non-null patient ownership, plus related rows. They compare every inserted value after readback, including leading zeroes in textual identifiers, UTF-8, quotes, empty text, SQL nulls and tri-state flags. They perform wrong-patient and missing-record queries against a second history ID and test authorized joins. These queries test the predicates, not application enforcement. The shared-column probes insert only the case-exact intersection into fresh target clones, with short strings sized to fit both sides. They verify strict inserts and exact values. Skipped tables and excluded fields are explicit in `results.json`. Never use the intersection algorithm for clinical migration.

The original probes found 60 available parent tables for the 61 native IDs across the two CARLOS installations. All stock installations lacked Invoice. Patched Ontario OSCAR installations had BC antenatal 2020 tables missing from Ontario CARLOS. Flyway now creates these missing destinations. The BC 2009 child health form has 288 source-only columns and 702 target-only columns. Its CARLOS engines are MyISAM in BC and Aria in ON, so transactional guarantees require a separate design. Five BC forms have 557 candidate text narrowings. The map tested here omitted the 2017 parent and flags and the 2020 BC antenatal header and children. The [format 8 trial](../import-validation.md#format-8-transfer-check) verified those five tables and Personal Invoice against both clinical targets. It also measured all 557 limits and detected every one-character overflow. A direct shared-column round trip does not resolve these gaps. Require source-aware import reconciliation and a verified preservation path before replacing any affected native writer.
