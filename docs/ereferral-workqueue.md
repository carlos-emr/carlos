<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Ontario eReferral and eConsult workqueue

The workqueue lists the referrals and eConsults that partner systems send to CARLOS through its
FHIR address. This guide says where to find it, what it shows and how long a partner can report
back. It is for clinic staff and for the administrator who connects a partner system.

The workqueue exists only on Ontario installs (`billregion=ON`). Elsewhere its pages answer 404 and
CARLOS shows no links to them.

## Who may open it

| Page | Where | Security object |
|---|---|---|
| Workqueue and details | **eReferral / eConsult Workqueue** on the consultation list, or Administration > Ontario SMART & eReferral | `_con` read, and access to the patient's chart |
| Send a message, convert, decide on a change, revoke | The details page | `_con` write, and access to the patient's chart |
| Settings | Administration > Ontario SMART & eReferral > eReferral / eConsult Settings | `_admin.ereferral` |
| Partner applications and keys | Administration > Ontario SMART & eReferral > SMART-on-FHIR Clients & Keys | `_admin.smart` |

CARLOS records in the audit log (table `log`, content `ereferral`) who opened the workqueue or a
referral, printed a PDF or wrote a message, with the patient and the referral id. A request that is
refused, because of a missing right or because the referral was revoked, is recorded as well. The
workqueue gives one entry for each page shown, which names the referrals on it.

A save of the settings page leaves one entry for each changed setting, with its name and its old and
new value (table `log`, content `ereferral settings`). Of the partner credential it says only that it
was entered or replaced. If an entry cannot be written, nothing is saved.

## Where referrals are created

CARLOS has no form of its own that creates a referral in this workqueue. An entry appears when a
partner system sends one.

- **New eReferrals** are created with the Ocean button on the consultation request form. It is
  there when `cme_js=ocean` is set in `carlos.properties`.
- **New eConsults** are created in OTNhub. A clinician opens it for one patient, from the
  **eConsult** box in the patient's eChart, and signs in with ONE ID. From ChartSpace, choose
  **Open legacy eChart** first. OTNhub opens only when all of these are set up:
  - on the settings page, **Enable Ontario eReferral / eConsult platform** and **Enable OntarioMD
    Contextual Launch (OTNhub)** are on;
  - on the same page, **OTNhub Contextual Launch URL (HTTPS)** holds the OTNhub address, and
    **Allowed Partner Origins (HTTPS, comma-separated)** includes it;
  - the clinic's ONE ID profile is active, with the gateway enabled
    ([ONE ID profile](oneid-identity-profile.md));
  - CARLOS may call Ontario Health's context service, which tells OTNhub whose chart is open. Its
    address comes with the ONE ID connection. In `carlos.properties`, `oneid.gateway.allowedOrigins`
    lists the origin of that address beside the origin of the gateway: the default list holds only
    the gateway, and a list set there replaces it. Restart CARLOS after the change. In the ONE ID
    profile, **Subscribed Gateway Products** has an entry for `CMS`. A connection that names no
    context service needs neither;
  - the clinician's own user record holds a first and a last name.

  When one of the last two is missing, eConsult does not open and the page says what is missing. The
  page does the same when the patient's chart lacks something Ontario Health needs, for example an
  Ontario health card number.

## What the workqueue shows

- Two states of each referral. **Status** is what the one who asked says about it, for example
  `active` or `on-hold`. **Task Status** is what the specialist reported, for example `accepted`,
  `rejected` or `completed`.
- Open referrals, the last changed first, 50 to a page. A referral is open until either side reports
  it as completed, the specialist cancels it or it is revoked, so a rejected one stays on the list.
  A referral with the mark **Change waiting for a decision** stays on the list until somebody
  decides, even when it is completed.
  An eConsult that the specialist completed with the answer that the patient needs to be seen in
  person stays on the list as well, and so does one that a clinician here turned into a referral. It
  leaves the list when the specialist later reports it as finished without that answer, when the
  one who asked then reports it as completed, or when it is revoked. If the one who asked had
  already reported it as completed, a later status report of the specialist without that answer takes
  it off the list. Accepting a change that waits for a decision does so only when it is an update that
  brings the new status `completed` and arrived after the answer or after the clinician here turned
  the consult into a referral. Accepting a data correction does not close a consult whose patient
  still has to be seen.
- The patient's name, date of birth and chart number, from the CARLOS chart, on every row. They are
  also at the top of the details page and in the question asked before a referral is revoked. A
  dash stands for a value the chart does not have. Revoking erases the referral, not the chart, so
  a revoked referral still shows whose it was.
- **Show completed and revoked as well** adds the closed ones after the open ones.
- When there are more, the page says so and **Next page** leads to them. Every page continues after
  the last referral of the page before it, so a referral that did not change is never skipped,
  even when others change in the meantime. A referral that did change moves to the top of the
  first page.
- Only referrals of patients whose charts the user may open. The others are left out before the
  page is filled, so a page is short only at the end of the list.

`/ereferral/viewWorkqueue?demographicNo=<number>` shows the referrals of one patient.

## Changes that wait for a decision

A partner can change a referral after it was sent. An update (`notify-update-service-request`) is
applied at once when it is certainly about the patient of the referral. Two kinds of message wait
for a clinician instead:

- every data correction (`notify-data-correction`);
- an update whose patient CARLOS cannot confirm, for example because the message carries a health
  card number that no chart here holds, gives another name or birth date than before, names the
  patient only by a reference to a record that is not in it, or holds a form about somebody else
  whom CARLOS does not know.

Until the decision the change is neither in the referral and its forms nor in the PDF packet, which
says that a change waits. The details page shows the current and the proposed values next to each
other. When the message also names
somebody else as a patient, or gives a second health card number, the first row says so. If a form
in the message is about that person, accepting the change puts their answers into this referral and
its PDF packet.

- **Accept the Change** puts the proposed values and forms into the referral. The status
  changes only when the page shows a new one, which is when the update itself reports another status
  than the message before it. The Task status never changes, so a referral that the specialist
  finished while the change waited stays finished.
- **Keep the Current Values** drops the change.

Neither changes the patient's chart: if the chart is wrong too, correct it there. Neither is
reported to the partner. A newer change replaces the one that waits. Nothing else ends the wait,
except revoking the referral, which erases the waiting change as well.

An update that needs no decision is applied while a change waits, so the current values can be newer
than the proposed ones. The page then says so and gives the time of the update. Accepting the change
puts the older message back: its values and forms replace the newer ones. A clinician who needs
values from both keeps the current ones and asks the partner for one update that holds them all.

If a newer change or an update arrives while the page is open, CARLOS refuses the decision with 409.
Open the page again to see what arrived.

A message about a patient who has another chart here is refused with 409 and changes nothing. The
same holds when only a form in the message is about that patient.

## Revoking a referral

**Revoke** on the details page erases what CARLOS holds of the referral: the reason, the forms, the
messages and the appointments. The patient's chart and documents stay.

Documents that wait for Ocean stay as well. They are put there from a consultation request, and
CARLOS knows only whose they are, not which referral they are for. So revoking an eReferral does
not remove them, and the PDF of an eReferral does not list them.

CARLOS also makes a notice for the partner. It holds only the id of the referral and says that it is
revoked. CARLOS sends it when it is set up to send messages (see "Whether a message reaches the
other side" below). Otherwise the details page says that the other side has not been told, and the
clinician must tell them in another way.

A notice that could not be sent when the referral was revoked is not sent on its own later. It waits
on the settings page under **Dead-Letter Outbound Messages**, with the id of the referral, the
partner's address and the reason. Look at that list when you switch messaging on. **Requeue
Message** sends a notice, but only while messaging is on, and only to the partner address the notice
was made for. If that address is no longer in use, tell the partner in another way. A notice for
which no address is recorded goes to the address that is set when you press the button.

## What a partner system can rely on

This is for the person who connects a partner system. It says how CARLOS treats the messages that
arrive at `$process-message`.

- **Repeated messages.** A message is known by the application (client id), the
  `MessageHeader.source.endpoint` and the `MessageHeader.id`. Sent again with the same `Bundle.id`,
  it gets the first answer again. Sent again in a new Bundle, it is processed again. A header id
  that was used for another event or another referral is refused with 409.
- **Form of referral ids.** `ServiceRequest.id` must follow the FHIR rule for an id: 1 to 64
  characters, only letters without accents, digits, hyphens and dots. CARLOS refuses a message with
  another id with 422. A reference to a referral may name a version
  (`ServiceRequest/<id>/_history/<version>`); CARLOS uses the id and ignores the version.
- **Whose a referral is.** The Patient that `ServiceRequest.subject` references: by its address, by
  the `fullUrl` of its entry, or by `urn:uuid:` and its id. `Patient/<id>` means the server of the
  entry that holds the `ServiceRequest`, when its `fullUrl` names one; in a form it means the server of
  the form. Which Patient comes first in the message does not matter. Without a reference, the Ontario
  health card number in the subject counts, with or without its version code. When the message holds
  only one Patient, that is the one, also when the reference leads nowhere. When it holds several and
  the subject does not say which, the message is refused with 422.
- **Somebody else in a new referral.** An `add-service-request` is refused with 422 when its subject,
  or a form in it, names another patient: by another health card number, birth date or name. An
  initial, a short form of the given name with the same first letter, missing accents or another family
  name do not count as another name when the message holds only one Patient and the birth date is the
  same.
- **Which referral a message is about.** When a message holds more than one `ServiceRequest`,
  `MessageHeader.focus` must name the one that is meant, or its Task; otherwise the message is refused
  with 422. So is a new referral, an update or a correction that holds two different `ServiceRequest`
  resources with one id. A withdrawal is also refused when the header names another referral than the
  message holds, because nothing brings back what is erased.
- **Split referrals.** `notify-add-service-record` and `notify-update-service-record` may name several
  records in `MessageHeader.focus`, as long as those that are based on a referral here are based on
  the same one. CARLOS keeps the id and the status of the first of these.
- **Known referral ids.** A second `add-service-request` for a referral CARLOS holds is answered
  "already recorded" only when it asks for the same. With other content it is refused with 409;
  changes go into `notify-update-service-request`.
- **Unknown referrals.** A referral that does not exist and one the sender may not touch get the
  same answer, 404.
- **Withdrawals.** When `revoke-service-request` names such a referral, the withdrawal is recorded
  and nothing is erased. The answer says so and carries the Task status `received`, not
  `cancelled`. If the referral arrives later from the same sender, it is refused with 409. If CARLOS
  holds the referral, send the withdrawal again with access to it, for example from the right
  patient's chart: the referral is then withdrawn, also when the message is the same.
- **Permissions.** Events that change a referral need a `ServiceRequest` permission with `u`: the
  `notify-update-...` events, `notify-data-correction`, `notify-add-process-request` and
  `notify-add-service-record`. `revoke-service-request` needs one with `u` or `d`. For all other
  events `ServiceRequest` with `c` or `u`, or `Bundle` with `c`, is enough. `notify-add-appointment`
  can then add appointments; to change one that CARLOS holds, it needs `u` as well. The clinician
  who opened the application must also have `_con` write, as on the pages of CARLOS.
- **Order of status reports.** CARLOS applies Tasks in the order of `Task.lastModified`, or of
  `Bundle.timestamp` when a Task has no time. An older one that arrives late is recorded and its
  status is not applied. A late answer about seeing the patient can still be the newest answer.
  A late “yes” reopens the consult until a newer answer overrides it, a later Task ends the wait,
  or the requester completes or revokes the referral. Appointments go by `Bundle.timestamp` alone,
  even when a Task comes with them. An older appointment report cannot replace a newer one.
- **Task and referral status.** The status of a Task is shown as the Task status and never changes
  the status of the referral. That one follows `ServiceRequest.status` in the messages about the
  referral. A Task erases nothing; only `revoke-service-request` withdraws a referral.
- **Which referral a Task is about.** `Task.focus` or `Task.basedOn` must name the `ServiceRequest`:
  by its address, by the `fullUrl` of its entry, or by `urn:uuid:` and its id. When they name
  different ones, `focus` counts. A Task from CARLOS names the referral in both.
- **What CARLOS sends when an eConsult is converted.** The partner gets
  `notify-update-process-request` with the Task. The message also holds the referral, the patient,
  and the people, organizations and places that the referral names, but only when the partner at the
  address in the settings sent that referral: `MessageHeader.source.endpoint` of its last message
  must be this address or one below it. Any other partner gets the Task alone, with the id of the
  referral. The referral goes back as it was received, with its notes and with what is contained in
  it. Entries of their own for form answers and files are not sent back. The Task in the answer to a
  message names the referral by its id, without a copy of it.
- **Messages between clinicians.** When a partner sends a `Communication` again with another text,
  the details page shows the new text and the earlier one. A `Communication` with the id of a
  message written in CARLOS is refused with 409.
- **Patients without an Ontario health card number.** `add-service-request` may leave the number out
  when the Patient carries the number of another province or territory, or an identifier with the
  extension that gives the reason for having no number. The name and birth date must then match the
  chart the application was opened from, or else exactly one chart that holds no other number.
  Otherwise the referral is refused with 422. Open the application from the patient's chart and send
  it again.

## What an application can read

An application that a clinician opened can also read and search at the FHIR address. It never gets
more than its permissions (scopes) and the clinician's own rights allow:

| Records | The clinician needs, besides access to the patient's chart |
|---|---|
| `ServiceRequest`, `Task`, `Appointment`, `Communication`, `QuestionnaireResponse` | `_ereferral` read or `_con` read |
| `DocumentReference` | `_edoc` read |

Without the right, the answer is 403, also for an application that was opened earlier. A right that
was taken away for one patient, with an object such as `_con$42` or `_edoc$42`, closes those records
of that patient, also when the clinician still holds the other right of the row. A backend service
has no clinician behind it; its permissions alone decide.

- **Content of a referral.** Reason, service, urgency, dates, notes, requester and performer are
  the ones in the partner's last message that CARLOS applied. The people and organizations are contained in the
  resource. When CARLOS cannot read the message, the requester and the date are left out.
- **Forms.** The answers of a `QuestionnaireResponse` are as the partner sent them. When its subject
  is the patient of the referral, it is given as the chart here. A reference to another record of
  the partner's system keeps only its name, its identifier and the kind of record, because the same
  number can belong to somebody else here. Whole web addresses stay. When the form came from another
  server than the referral, `Patient/<id>` of somebody else is given with the address of that server.
- **Status.** The status of a `ServiceRequest` belongs to the one who asked, so a referral that a
  specialist declined stays `active`. The refusal is the status of its `Task`. While a change
  from the partner waits for a decision, an active referral is returned as `on-hold`, because the
  content CARLOS gives may no longer be right. A search by status finds a referral under the status
  it is returned with.
- **eReferral or eConsult.** `Task.code` says `process-request` or `process-request-consult`, from
  the code system `https://ehealthontario.ca/fhir/CodeSystem/task-code`.
- **Health card number.** The identifier names the province that issued it. For a chart without a
  health card type the number comes without a province.
- **Finding a patient.** A search by family name looks at every patient whose name starts that way,
  together with the given name and the birth date when they are sent. A birth date can be a year, a
  month or a day; `ge`, `lt` and the like are refused. Patients whose chart the clinician may not
  open are neither shown nor counted.
- **Several values.** Commas separate alternatives: `status=active,completed` finds both. This holds
  for every parameter except `patient` and `subject`, which name one patient.
- **More than one page.** An answer holds 20 records, or up to 100 with `_count`. While there are
  more, it has a `next` link. After a search sent by POST, that link holds a random key in place of
  the search values. The key works for ten minutes, for the same application, clinician and patient;
  after that the answer is 410 and the application has to search again.

Every request is written to the table `ereferral_audit_log` with the clinician, the application and
the patient whose record was read, which can be another one than the patient the application was
opened for. A search writes one row for each patient on the page it returns. A refused request
writes a row with the outcome `DENIED`, also when a search names a record the clinician may not see
and the answer is only that nothing was found. The rows of one request share a correlation id.

Administrators read this table under **Administration > Ontario SMART & eReferral > eReferral /
SMART Audit Log**, for everybody or for one patient number, the newest entries first. The page needs
`_admin.ereferral` or `_admin.smart` (read) and also shows launches, sign-ins of applications,
messages of partner systems and changes to the settings. It shows patient numbers, never names.
Reading it is itself written to the general log (`log`, content `ereferral`).

## Whether a message reaches the other side

CARLOS sends the messages written on the details page only when, on the settings page, **Enable
Ontario eReferral / eConsult platform** and **Enable FHIR Direct Messaging ($process-message)** are
on and **Partner Direct Messaging URL (HTTPS)** holds the partner's address. Each message of the
clinic shows how far it got:

| Shown beside the message | What it means |
|---|---|
| Queued | CARLOS will send it, or is trying again |
| Sent | The other system accepted it |
| Failed | CARLOS gave up. The settings page lists it, and an administrator can send it again |
| Not sent, kept only in CARLOS | CARLOS was not set up to send it, and will not send it later either |

While CARLOS is not set up to send, the page says so above the message box and the button reads
**Save in CARLOS Only**.

## Partner applications and their keys

The page **SMART-on-FHIR Clients & Keys** lists the applications that may connect and the keys with
which CARLOS signs the identity tokens it gives them.

**Signing keys.** CARLOS creates the first key when SMART-on-FHIR is switched on under eReferral /
eConsult Settings. Until there is a key, the page shows a warning and an application that signs
clinicians in cannot be opened.

**The address of this clinic.** SMART-on-FHIR can be switched on only when **FHIR R4 Base URL (HTTPS)**
on the settings page holds the address at which partners reach CARLOS, for example
`https://emr.example.org/carlos/fhir/r4`. A clinic that switched it on earlier without that address
has to enter it: until then every application is refused with `temporarily_unavailable`. CARLOS does
not take the address from the request, because whoever sends a request can choose it.

- New keys sign with RS256, the type that applications expect by default. A clinic whose key was
  made earlier, for ES384, keeps it until an administrator chooses RS256 and presses **Rotate OIDC
  Signing Key**.
- After a rotation, applications can still fetch the replaced key for 65 minutes, so that tokens
  signed with it stay valid until they expire.
- **Withdraw Now** is for a key that somebody else may have copied. CARLOS stops publishing it at
  once and, if it was the key in use, creates a new one. An application that has kept a copy of the
  key list may trust the old key until it fetches the list again.
- An application finds the address of the key list and the signature type in
  `.well-known/openid-configuration` below the FHIR base URL. Anybody may read that page.

**Who can open an application.** A clinician has to sign in to CARLOS with multi-factor
authentication (MFA) or with ONE ID. An administrator turns MFA on for each login. Without it CARLOS
opens no registered application from the chart, and says there what is missing. When CARLOS refuses a
request later, the page names the reason (missing MFA, an ended ONE ID sign-in, another CARLOS user or
no access to the chart) and stays until the clinician presses **Return to application**. The audit log
keeps the refusal and its reason.

**Applications.** A vendor proves who it is with a client secret or with keys of its own.

- With keys, enter the address of the vendor's public key set, or paste the set. CARLOS refuses a
  set that holds a private or shared key. Such a key is no longer safe once it was sent to the
  clinic: ask the vendor to replace it.
- CARLOS keeps the keys it fetched from the vendor's address for as long as the vendor's server
  allows, from one minute to one hour, or ten minutes when the server does not say. A new key of the
  vendor is accepted within a minute. While the vendor's server does not answer, the last keys count
  for one more hour.
- **Switch Off** refuses the application everything, also with access it was given before, until it
  is switched on again. Saving its registration does not switch it on.
- **Revoke Grants** ends the access an application has now, for all clinicians. It stays registered, so
  a clinician can open it again from the chart.
- Saving the registration of an existing application with fewer scopes, or with another secret, key
  set, authentication method or list of redirect addresses, ends that access as well. CARLOS never
  reduces the scopes of a connection without a word: the application has to be opened again.
- **Revoke All ONE ID-Backed SMART Grants** ends the access of every application that was opened
  from a ONE ID session. CARLOS asks first, then says how many grants it revoked. The audit log keeps
  who did it, and the general log (`log`, content `smart grants`) also whose access it was and how many
  grants ended.

## How long a partner can report back

A partner system cannot reach CARLOS on its own. It may send a message or change the status of a
referral only with the access it gets when a clinician opens the partner's application from
CARLOS, and that access ends:

| The clinician's sign-in and the application's permission | The partner can report back for |
|---|---|
| CARLOS password, application allowed to stay connected (`offline_access`) | 8 hours by default, never more than 24 hours |
| CARLOS password, application not allowed to stay connected | 15 minutes by default, never more than 60 minutes |
| ONE ID | 15 minutes by default, never more than 60 minutes, and no longer than the ONE ID session |

The time counts from the moment the application is opened. Renewing the access does not extend it.
The defaults are the values of `refresh_token_ttl_seconds` and `access_token_ttl_seconds` in the
table `ereferral_config`; no page changes them.

After that time CARLOS refuses the partner's reports and the referral stays as it was, for example
"received" although the specialist has answered. The workqueue cannot show that a report was
refused.

If an answer is overdue, open the partner's application again from CARLOS for that patient. The
partner can then report on the patient's referrals. An application with a `user/` permission can
also report on the referrals of every other patient that clinician may open.

The page that asks the clinician to allow the application names the patient, says what the
application may do and how long the access lasts, and shows separately what it may use for every
other patient.

CARLOS can open only one partner application: the one whose address is entered under **OTNhub
Contextual Launch URL (HTTPS)**, from the **eConsult** box. Any other registered application
cannot be opened, so it cannot report back. Ask that partner for the answer directly.

There is no way for a partner to connect without a clinician. That would need its own design and
security review.
