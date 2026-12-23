# Rx: saving the view choice behind the red star removes every view link for all patients

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 15](README.md#repair-15). Text checked by a second reader.

## What happens
Above the medication list, a red star opens the small window "Set Rx Profile View". There a prescriber can choose which view links to see (Current, All, Active, Expired and so on). Whatever is ticked, an empty choice is stored, and the window says "Rx Profile View saved". The next time Rx is opened, all view links are gone, for every patient. The medication list can then no longer show stopped or older drugs. Choosing again does not help, because an empty choice is stored again.

## Steps to reproduce
1. In Rx, click the red star above the medication list.
2. Tick all six views and press "Save".
3. Open Rx for two different FAKE patients.

## Expected
The chosen links are shown. The window shows the present choice when it opens.

## Actual
Only the star is left, for both patients and also after a new sign-in. The list stays on "Current". The window never shows the present choice. The only way back was to delete the stored setting in the database and to sign in again. A value written into the database by hand works, so only the saving is broken.

## Cause
- The window sends its boxes under the name `valueArray` and ticks none of them in advance: [`setGenRxProfileViewProperty.jsp:93-100`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/setGenRxProfileViewProperty.jsp#L93-L100).
- The action reads another object, which nobody fills. It then stores an empty text and reports success: [`ProviderProperty2Action.java:684-704`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderProperty2Action.java#L684-L704).
- Rx reads the empty text as "show none", and keeps it for the session: [`RxChoosePatient2Action.java:138-156`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxChoosePatient2Action.java#L138-L156), [`SearchDrug3.jsp:150-187`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L150-L187).

## Acceptance criteria
- [ ] The ticked views, and only these, are shown the next time Rx is opened, without a new sign-in.
- [ ] The window opens with the present choice ticked. Without a stored choice all views are ticked.
- [ ] A save without any tick is refused, or keeps at least "Current" and "All". An empty value that is already stored counts as "no choice", so all links come back.
- [ ] `ProviderProperty2ActionSaveTest` gets a case for this setting. A browser check saves two views and reads the links of two patients.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a stored choice sets which views are shown and which one opens first, and an empty or broken setting means all of them.
