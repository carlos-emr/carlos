# Phone and fax numbers in CARLOS

A North American contact entered as `(604) 555-0123 x22` is displayed as
`604-555-0123 ext. 22` and stored as `+16045550123;ext=22`. Other countries use
the international display format. The Canadian 310 service numbers retain their
seven-digit display. Historical letters, clinical forms, billing records and
already queued fax jobs retain their own snapshots.

## Before an upgrade or OSCAR import

1. Verify a complete, restorable backup. Record the current package versions.
   There is no automatic reversal of the data conversion. Protect both the
   database and its backups as clinical records.
2. Confirm that the installed package includes the Java migration, its matching
   schema manifest and carlos-ctl 1.5.0 or later. Use the
   [adoption guide](oscar19-legacy-adoption.md) for in-place upgrades or the
   [import guide](o19-import-deb.md) for a staged copy. The database migration
   converts existing records. An import runs the converter again after copying
   records. Developer builds, demo loading and image setup must convert after
   their last seed operation too.
3. Review the dry-run count of local numbers with the clinic. Supply
   `--local-area-code NNN` to the applicable migration or import command only
   when the clinic confirms that one area code is appropriate. Omission is the
   safe choice for mixed areas. No default is inferred from clinic settings.
   Local fax numbers and service-code exchanges cannot be completed. A
   seven-digit number on a normal entry form still needs an area code.
4. Stop application writers for the upgrade. Check the migration result, confirm
   the application starts, and review the converted data before cutover.

On a fully migrated installation that received additional legacy data, use the
following operator sequence. Keep the application stopped for the write.
Use the same area-code choice on both commands if the clinic approved one.

```sh
carlos-ctl phone-convert --dry-run
carlos-ctl backup full
carlos-ctl stop
carlos-ctl phone-convert
carlos-ctl start
```

The dry run forecasts the same changes without writing. Compare counts by table,
field, outcome and typo rule. `changed` counts physical changed values including
appended notes. `addedRows` separately counts new preference and comment rows.
`emptied` is a subset of the two moved-text categories. `notStored` counts
contact values left outside the storage grammar. Investigate any nonzero value,
any skipped production field and any unexpected change to a directory before
resuming clinical work. A repeated conversion on clean data writes a run marker
and changes zero values. The check at startup enables automatic display mapping
only when a run exists and no outstanding values were found.

## Reviewing results

Open **Administration → Phone numbers to review**. Start with emptied or
unreadable fields, especially pharmacy faxes. Inspect numbers completed with a
local area code, corrected directory entries, conflicting extensions and
preferences, and notes moved or retained only in the archive. Verify a correction
against the source record before relying on it. Follow the record link to edit
a value. Marking notes seen advances the list marker and preserves the originals.
Patient details require chart access. Report templates, saved queries and eForms
that may read the old format are listed for manual review.

The original of a physical field is available to authorized database operators.
Bind the table name, field name and primary key as parameters. Use the extension
row's physical `id` for a key such as `demo_cell`, the provider number and
`comments` for provider tags, and the clinic's ID and physical column name for
a delimited list. Compound entries share one whole-column original.

```sql
SELECT id, run_id, created_at, route, kind, value_before, value_after, fix, detail
FROM phone_number_original
WHERE table_name = ? AND field_name = ? AND row_key = ?
  AND BINARY row_key = BINARY ?
ORDER BY id DESC;
```

Bind the same physical key to the last two placeholders. Read the first row for
the most recent event. Restrict this query to an authorized clinical context.
Keep values, findings and chart identifiers out of logs and support tickets.

Reports reading a contact column see the stored representation. For exact base
number matching, bind a normalized base including its plus sign to both parameters.
Existing free-text and snapshot columns have different contracts.

```sql
SELECT demographic_no
FROM demographic
WHERE phone = ? OR phone LIKE CONCAT(?, ';ext=%');
```

## Writing application code

- Read display text through the existing entity getter. Use the typed accessor
  (for example `phoneAsNumber()`) for comparisons, structured export and dialling.
  A stored value can be blank or unreadable. Check `isNumber()` before using it.
  Use the fax provider's destination policy for sending. An extension is displayed
  separately and never appended to the fax digits.
- Use `PhoneFormValidator` and the existing form adapters for posted fields.
  Preserve untouched values, distinguish clear from omission according to the
  endpoint contract and show the validation errors with the original inputs.
  JavaScript supports editing. The server independently validates the save.
- For machine input, use `MachinePhoneInput` and the appropriate transactional
  companion writes. Use the dedicated CDS, ContactPoint and XTN adapters for
  structured components. Preserve the original text with the physical key in
  the same transaction as the contact. Keep the preference in
  `demographicExt.phone_preference` as `home`, `work` or `cell`.
- Register each new field and its notes destination in `PhoneFields`. Classify
  snapshots separately. Add the mapping, column width and engine migration,
  reader and writer tests, form metadata, reporting treatment and relevant
  import/export adapters. Regenerate the OSCAR manifest from the compiled field
  registry. Verify the raw-reader inventory, the live-schema checks on ON and
  BC, and the archive lookup. Add a forward migration for new deployed data.
- For a library upgrade, update `libphonenumber.version` in `pom.xml` and the
  dependency lock together. Review the changes against
  `scripts/fixtures/phone/phone-number-cases.json`, the international round-trip
  tests and the provincial directory counts. Run the phone Java and Node suites
  and `node scripts/phone-input-browser-check.js`. Review changed examples before
  updating an expected result. Keep library calls behind the phone package.
