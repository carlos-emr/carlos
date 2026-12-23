# Rx: In the evening every prescription is refused as "in the future" when the server runs on UTC

> **Draft, not filed.** Priority: high. For: `carlos-emr/carlos`. Group: [repair 8](README.md#repair-8). Text checked by a second reader.

## What happens
On a server that runs on UTC, a prescription card already has tomorrow's date in the evening. "Save" then refuses it with "Written Date cannot be in the future." Nothing is saved, for a new drug and for a renewal alike. The two date boxes are behind "more", which stays closed, so the date in the message is nowhere on the screen. In December this starts at 19:00 in Toronto and at 17:00 in Vancouver, and lasts until midnight. A new installation takes the time zone of its host, and cloud machines are usually on UTC.

## Steps to reproduce
1. Run CARLOS with `CARLOS_TZ=Etc/UTC` in `/etc/carlos-emr/carlos-emr.env` (what a fresh installation writes on a host set to UTC).
2. Use a browser in Toronto time after 19:00. At any other hour, set the clock of a test browser back by one day: the result is the same.
3. Open Rx for a FAKE patient, add `RAMIPRIL 10MG`, type "Take 1 cap PO daily x 30 days" and press "Save".

## Expected
The prescription is saved with today's date of the clinic.

## Actual
No request is sent. The message is "Written Date cannot be in the future. (2026-12-23)". After opening "more" and correcting the Written Date, the same refusal comes for the Start Date. Only after both dates are typed by hand does "Save" work. The same steps in a browser whose date is the server's date save at once.

## Cause
- The card gets the server's day: [RxWriteScript2Action.java 1253-1263](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1253-L1263). Renewals and favourites do the same: [RxPrescriptionData.java 362-364](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L362-L364), [RxPrescriptionData.java 298-300](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L298-L300).
- The page compares both dates with the clock of the browser: [SearchDrug3.jsp 3485-3493](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3485-L3493), [SearchDrug3.jsp 3547-3555](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3547-L3555).
- A fresh installation copies the time zone of the host and says nothing about it: [carlos-emr.postinst 1236-1240](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/carlos-emr.postinst#L1236-L1240), [carlos-emr.postinst 1336-1342](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/carlos-emr.postinst#L1336-L1342). The delivered settings file says that the zone "should match the clinic, not UTC": [carlos-emr.env 41-43](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/skel/carlos-emr.env#L41-L43). `carlos-ctl check` (version 1.5.3, kept in the repository `carlos-emr/carlos-ctl`) reports "All checks passed." with `Etc/UTC`.

## Acceptance criteria
- [ ] A new drug, a renewal and a favourite with untouched dates can be saved at any hour, also when server and browser are in different time zones. The check for "in the future" uses the same clock and zone that filled in the dates.
- [ ] With `CARLOS_TZ` set to the clinic's zone, the stored dates are the clinic's day.
- [ ] A date that is really in the future, and a day that does not exist, are still refused. The refusal opens "more", so the box can be seen.
- [ ] A fresh installation on a UTC host does not silently run the clinic on UTC: the installer asks for the zone (the chosen province can be the suggestion), and the configuration check warns about UTC. An upgrade keeps the operator's value, as today.
- [ ] `scripts/rx-written-date-validation-playwright-checks.js` gets a case with the browser clock set back by one day. It saves a card with untouched dates and asserts one stored prescription.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The browser was set to Toronto time in the evening while the server already had the next day.
- Also on `develop` at `01eeb01d95`: yes, the same code; in `carlos-emr.postinst` it stands a few lines higher.
- Related: #5003 (closed; added the check for days that do not exist to the same function), #7177 (closed; asked for one recorded time zone per server).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the server fills in and checks prescription dates in the clinic's configured time zone. The page sends its own day; when it differs, nothing is saved and the page says why.
