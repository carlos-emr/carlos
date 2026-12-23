# Rx: The settings for the chart number and a watermark on prescriptions do nothing

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The settings file of the server offers switches for prescriptions that have no effect any more: the patient's chart number on the paper, a watermark, custom methadone and suboxone entries, hiding the "drug of choice" button, and a line of text at the foot. A clinic that sets one sees no change and gets no message. When a clinic moves from OSCAR 19, its values for the chart number and the watermark are copied into the new settings, so it can expect both on its prescriptions, and both are missing.

## Steps to reproduce
1. In the settings file of a test server set `showRxChartNo=true` and restart the server.
2. Print a prescription for a FAKE patient who has a chart number.

## Expected
The chart number is on the paper, or the setting is not offered.

## Actual
By the code, the paper looks the same with and without the setting (read, not run).

## Cause
No code reads these names:
- `showRxChartNo`: [carlos.properties 1037-1038](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1037-L1038). The code that used it was removed in #1971 because the shipped value is "false" and no screen sets it. The line came back with #1972. The PDF code still has a place for the number, but no page of Rx sends one.
- `enable_rx_watermark` and `rx_watermark_file_name`: [carlos.properties 1319-1324](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1319-L1324), and the second one again: [carlos.properties 1333-1335](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1333-L1335).
- `enable_rx_custom_methodone_suboxone`: [carlos.properties 1316-1317](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1316-L1317).
- `prescript.drugofchoice.hide`: [carlos.properties 1284-1285](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1284-L1285).

Two more names are read, but without an effect:
- `FORMS_PROMOTEXT` ("text at the foot of the Rx") always answers with an empty text: [carlos.properties 203-204](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L203-L204), [CarlosProperties.java 176-178](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/CarlosProperties.java#L176-L178).
- `RX_INTERACTION_LOCAL_DRUGREF_REGIONAL_IDENTIFIER` ("turns on interaction checking") is read only by a class that nothing uses: [carlos.properties 192-193](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L192-L193), [DrugrefUtil.java 201-202](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescription/util/DrugrefUtil.java#L201-L202).

In the database, seven of the eight clinic preferences for Rx have no reader either (all except `rx_show_highest_allergy_warning`): [SystemPreferences.java 38-43](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/SystemPreferences.java#L38-L43).

The import from OSCAR 19 copies four of these names (`"d": "carry"`), among them the first two: [overrides_props.py 104-105](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/scripts/migration/o19/overrides_props.py#L104-L105). For the methadone switch it already does the right thing: it leaves it out and lists it in the report: [overrides_props.py 356](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/scripts/migration/o19/overrides_props.py#L356).

## Acceptance criteria
- [ ] For each name it is decided whether it works again or is removed from the settings file. The chart number is the first one to decide, because a clinic that prints it today loses it with the move. If it returns, it is read from the patient record, on paper and in the PDF.
- [ ] The import names a setting that has no effect in its report and does not copy it (`dropped-flag`). `scripts/migration/o19/tests/test_manifest_integrity.py` covers this.
- [ ] A server that starts with one of the removed names in its settings says so once in its log.
- [ ] Unchanged: settings that work, for example `rx_strict_med_term`.
- [ ] A test fails when a name in `carlos.properties` that belongs to Rx has no reader in the code.

## Context
- Checked on: read in the code of `release/2026.08` at `32c5f4f151`, not run, because the check changes a setting of the whole server.
- Also on `develop` at `01eeb01d95`: yes, the same names (further down in `carlos.properties`).
- Related: #1971 (removed the chart number from the page), #1972 (brought the settings line back).
- The planned separate prescribing module (CARLOS Rx) must not copy this: it reads a short list of settings, each with a test that shows its effect, and it names an unknown or retired Rx setting at the start.
