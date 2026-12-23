# Schedule: One booked patient that a login may not open turns the whole day sheet into an error page

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: outside Rx. Text checked by a second reader.

## What happens
The day sheet reads the record of every booked patient to show the name. When the login may not read one of them, the whole day is replaced by "CARLOS has encountered an unexpected error" (HTTP 500). This happens in two cases:
- A login that has only the role "admin" may use the schedule, but not patient records. The day sheet is the first page after signing in, so on a day with a booked patient this person sees only the error page, without the menu.
- A doctor who is locked out of the record of one patient loses the whole day on which this patient is booked, with all other patients on it.

## Steps to reproduce
1. Give a test login only the role "admin". Book a FAKE patient for today in the schedule of this login.
2. Sign in with it.
3. For the second case, book two FAKE patients for a test login with the role "doctor". Lock this doctor out of one of them: an entry for the provider number, the object `_demographic$<number of the patient>` and the right "No rights." (Administration, "Assign Role/Rights to Object"). Open the day sheet.

## Expected
The day opens. A booking of a patient that the login may not read is shown as a booked slot without patient details.

## Actual
In both cases HTTP 500: "CARLOS has encountered an unexpected error ... CARLOS Error: 500". The log says `SecurityException: missing required sec object (_demographic)`. The week view (button "W") fails in the same way for the locked-out doctor. The month and flip views open.

A day without a booked patient opens. The same day opens for a login with the roles "doctor" and "admin" that is not locked out.

## Cause
- The page asks for the record of each booking and does not handle a refusal: [appointmentprovideradminday.jsp 1857-1861](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp#L1857-L1861). The request for the record fails when the right is missing: [DemographicManagerImpl.java 1372-1380](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/DemographicManagerImpl.java#L1372-L1380).
- For a booking without a record the page already has another way, the name in the booking: [appointmentprovideradminday.jsp 1876-1878](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp#L1876-L1878).
- The list of consultations shows how to do it. It asks first which patients the login may read: [EctViewConsultationRequestsUtil.java 271](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctViewConsultationRequestsUtil.java#L271), [DemographicManagerImpl.java 220-240](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/DemographicManagerImpl.java#L220-L240).
- The day schedule of the REST service refuses the whole day in the same case (read in the code, not run): [DemographicManagerImpl.java 200-209](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/DemographicManagerImpl.java#L200-L209).
- The role "admin" comes with the right on the schedule and without one on patient records: [V1.0.2__on_data.sql 35868-35869](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L35868-L35869). It is the only supplied role of this kind.

## Acceptance criteria
- [ ] A login with the right on `_appointment` and without the right on `_demographic` can open every day and week.
- [ ] A doctor who is locked out of one patient sees the day and the week. Only this slot has no patient details and no links to the chart, the master record, prescriptions and billing.
- [ ] It is decided whether the name in the booking itself may be shown in this case. Nothing from the patient's record is shown, also not in tooltips.
- [ ] For everyone else the day sheet is unchanged. A login without the right on the schedule is still refused with the page that explains it.
- [ ] It is decided whether the REST service follows. `docs/day-schedule-name-loading.md` describes its refusal as kept on purpose.
- [ ] `scripts/schedule-role-access-playwright-checks.js` signs in with the role "admin" only and a booked FAKE patient. `scripts/authz-read-patient-lock-playwright-checks.js` opens the day of the locked patient.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same lines (further down in the page).
- Related: #6871 plans one place for the rights on the schedule. It asks that a refused "next appointment" date does not break a list, but does not name this fault. #5775 (closed) repaired the same fault in the list of consultations. #5501 (closed) wrote the REST part.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a missing right for one patient or one entry never breaks a whole page; the entry is shown as "not available to you" and the rest stays usable.
