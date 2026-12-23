# Rx: the schedule search shows the "Rx" button to users who may not open Rx

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The search box on the schedule shows a button "Rx" beside every patient. Users without the right for prescriptions, for example nurses, see it too. A click opens a window that only says "Security Exception". The user thinks that something is broken.

## Steps to reproduce
1. Sign in with a login that has only the supplied role "nurse".
2. Type the name of a FAKE patient in the search box on the schedule and click "Rx" beside the patient.

## Expected
The button is not there for this user.

## Actual
A window opens with "Security Exception. You tried to access a resource with insufficient privileges." (HTTP 403). Two more links do the same:
- "Prescriptions" in the master record, for the same login.
- "Rx" on an appointment, for a login with the roles "nurse" and "admin". With "nurse" alone the link is not there.

## Cause
- The search adds the button for every user: [`appointmentprovideradminday.jsp:2761-2767`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp#L2761-L2767).
- The master record shows its link without asking for the right: [`edit.jsp:409-417`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/edit.jsp#L409-L417). This part is fixed on `develop`.
- The link on an appointment asks for another right, `_appointment.doctorLink`: [`appointmentprovideradminday.jsp:2294-2299`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp#L2294-L2299). The supplied role "admin" has that right but not the one for prescriptions: [`V1.0.2__on_data.sql:35869`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L35869).
- Read in the code, not run: a message that is linked to a patient shows "Rx" to everyone: [`ViewMessage.jsp:678`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/messenger/ViewMessage.jsp#L678).

The results of the patient search ask for `_rx` and are right: [`demographicsearchresults.jsp:443-448`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/demographic/demographicsearchresults.jsp#L443-L448).

## Acceptance criteria
- [ ] Every link to Rx (schedule search, appointment, message, master record) is shown only to users who may read prescriptions (`_rx`).
- [ ] Doctors, locums, psychiatrists and any other role with that right see all links as before. The link on an appointment still needs `_appointment.doctorLink` as well.
- [ ] A user without the right who types the address still gets the refusal.
- [ ] A browser check signs in without this right and finds no link to Rx in the schedule search and on an appointment, for example in `scripts/schedule-role-access-playwright-checks.js`, which already makes a login of its own.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: partly. The master record asks for `_rx` there; the schedule search, the appointment and the message do not (compared in the code).
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a link to it is drawn only when the server says that this user may open it for this patient.
