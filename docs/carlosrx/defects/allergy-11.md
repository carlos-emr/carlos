# Allergies: hidden settings can switch off or shorten the allergy check, two of them without a word

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
Three separate settings change the allergy check, and none of them is on an administration page. One acts only in the older prescription editor and is silent: with it off, the editor shows no allergy lines at all, as if nothing matched. One acts only on the main prescribing page. The third shows only the most severe match and does not say that there are more. The first one is taken over when a clinic moves from OSCAR 19, so a value that was set years ago stays in force.

## Steps to reproduce
Read in the code, not run, because the settings apply to the whole clinic.
1. Set `RX_ALLERGY_CHECKING=no` in the properties file. Open a drug that matches a recorded allergy in the older editor and on the main prescribing page.
2. Set `rx.disable_allergy_warnings=no` (meant as "do not disable") and open the main page.
3. Store the system preference `rx_show_highest_allergy_warning` as true. Add a drug that matches two recorded allergies.

## Expected
One switch for the whole program. When the check is off or shortened, the screen says so.

## Actual
1. The older editor shows nothing. The main page still checks.
2. The main page switches the check off, because every value except exactly `false` counts as "disable". It does say "Allergy checking is disabled". The older editor still checks.
3. The main page shows one of the two allergies and nothing about the other.

A typing error in either property also switches the check off.

## Cause
- The older editor gets an empty, successful answer when the property is off:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSessionBean.java#L483-L486
  It prints a line only for warnings, unchecked entries or a failure:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp#L1834-L1849
- The main page asks another property, and drops the other matches when the preference is set:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxShowAllergy2Action.java#L246-L266
- Both properties stand in the shipped file, far apart and without a word about each other: https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L189-L190 and
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L1330-L1331
- The older property is carried over from an OSCAR 19 installation:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/o19-manifest/o19map_props.json#L737-L739
- The preference has a name, but no page shows or sets it:
  https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/model/SystemPreferences.java#L38-L43

## Acceptance criteria
- [ ] One documented setting decides for both editors. When the older property is set to off, the server says at its start what now applies.
- [ ] Only a clear value for "off" switches the check off. A typing error leaves it on.
- [ ] Whenever the check is off, both editors say so on every drug.
- [ ] When only the most severe match is shown, the line says how many more there are. Entries that could not be checked are still all listed.
- [ ] Unchanged: with the shipped values both editors check and show every match.
- [ ] `RxShowAllergy2ActionTest` (next to `shouldPreserveUnresolvedAllergies_whenHighestSeverityOnlyIsEnabled`) and `RxProductAllergyCheckUnitTest` cover "off", a typing error and "highest only". `scripts/allergy-alerts.test.js` covers the text.

## Context
- Checked on: read in the code of `release/2026.08` at `32c5f4f151`, not run.
- Also on `develop` at `01eeb01d95`: yes, the same code in all places (`WriteScript.jsp` 39 lines lower, the properties at other lines).
- Related: #6915 (umbrella for prescriptions and allergies; it does not mention these settings).
- The planned separate prescribing module (CARLOS Rx) must not copy this: one visible setting decides, and the page always says when a check is off or shortened.
