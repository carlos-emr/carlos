<!-- SPDX-License-Identifier: CC-BY-4.0 -->
# Design: chart repairs and a built-in scribe

**Date:** 2026-12-24
**Status:** Waiting for the owner's approval. Nothing is built.
**Target:** `release/2026.08` (owner's decision), read at `b2a365c5d6`.
**Test material:** the made-up visits, fact lists and instructions behind the note figures are in
[`2026-12-24-chart-repairs-and-scribe-tests`](2026-12-24-chart-repairs-and-scribe-tests/README.md).
**Covers:** step 1 (repairs) and step 2 (scribe) of the plan for which the owner asked for this
design. Step 3, the "Heard today" to-do list, gets its own design later.

How to read the decisions:

- **Decided** means the owner said so.
- **Proposed** answers a question that one of the issues put to the owner. Approving this
  document accepts the answer, unless the owner changes it.
- **Call** is a choice made while writing this. The owner may change any of them.

## 1. What this is for

A family doctor should be able to talk with a patient, click around the chart, prescribe, open
documents and give a vaccine, and at the end find a draft note waiting under their own words.
Nothing is installed on the clinic's computers. The FreeScribe project showed that doctors want
this. It is a desktop program in Python, so CARLOS takes over its intent and not its code.

A scribe is only as safe as the chart it sits in. While testing one, we found that the chart
today reloads itself, loses the last words typed, refuses to save notes and shows boxes that are
out of date. Those faults hurt doctors now, with or without a scribe. That is why the repairs
come first.

### Goals

1. No typed word is lost, and no box shows old information after something was saved.
2. A doctor can start everyday work (a prescription, a vaccine, a referral, a form) from
   ChartSpace.
3. A doctor who chooses to can have the visit written down live, inside ChartSpace.
4. From those words, the doctor gets a draft note that shows its own doubts, and accepts it or not.
5. All of it can run on the CARLOS server. The heavy parts can move to a second machine.

### Not in this work

- "Heard today", and any button that acts on what was said (step 3).
- AI summaries of letters and documents (decided: out; tracked in #7488).
- A recorder in the classic chart. The classic chart gets the repairs only.
- Telling voices apart, recording the other side of a phone or video call, and French speech.
- The reader of prescription directions. It arrives by its own pull request, #7327, and this work
  neither copies nor changes it.
- The forward merge to `develop`.

### What would make this a failure even if it works

- A recording or a draft lands under the wrong patient.
- The scribe writes, orders, signs, sends or prescribes anything by itself.
- A wrong drug, dose or allergy looks as sure as a right one.
- Sound, words or names turn up in a log, a web address, a temporary file or the wrong country.
- Clinics that never turn the scribe on notice any difference from it.

## 2. Constraints

- Work happens on one branch, as small pull requests to `release/2026.08`, one after another
  (decided). New features normally go to `develop`, so each pull request states this exception.
- Migrations that were published stay as they are. New ones take the next free number when they
  merge (`V1.0.59.93` today; draft #7414 already uses 100 to 112).
- Every new table needs its row in `carlos_report_grants.sql` and the regenerated files in
  `database/mysql/schema-contract/`, and the OSCAR 19 import manifests must still pass.
- The usual project rules apply: rights checks in every action, actions that change something
  refuse GET, the CARLOS encoder, no patient information in logs, five languages, the layer-name
  policy, a coverage record for each changed Java file, and signed-off commits.
- Only made-up patients, whose names start with `FAKE-`, are used in tests.
- **#7318 has to be settled before pull requests 3 to 6.** It changes the same ChartSpace files.
  *Proposed:* its author brings it up to date and it is merged, because it holds fixes this work
  needs. A trial merge showed conflicts in three program files (`newEncounterLayout.jsp`,
  `chartSpace.jsp`, `chartspace-editor.js`), one test and a number of record files. The other pull
  requests don't wait for it.
- **This work doesn't hold up the stable release** (call). Each pull request is complete in itself,
  and the scribe stays off and hidden, so a release can be cut between any two of them.
- Draft #7414 repairs the lab sets too, but changes 1,778 files. This work makes its own small
  repair. Whoever continues #7414 takes the release's version.
- Two things live in other repositories and need their own pull requests, with permission: the
  header file in `carlos-podman`, and anything `carlos-ctl` should check.

## 3. Approaches considered

### Where the scribe sits

| Way | For | Against |
|---|---|---|
| **A. A fixed strip and panel in ChartSpace** (picked) | One window. In a test copy, recording kept going while prescribing, vaccines, referrals and documents were opened from the chart. | A page reload stops it, so step 1 must remove the reloads. |
| B. A small window of its own | Survives a chart reload. | One more window to manage. It also kept recording into the next patient's visit. |
| C. A desktop program, as FreeScribe is | Exists already. | An installation on every computer, which the owner wants to avoid. |

The owner asked whether another window was really wanted. Several comparable products (Elation,
Jane, Canvas) keep the scribe in or beside the chart, so A was picked.

The strip and panel are a fixed part of the page, like the notes, and not a widget. A widget can
be removed, hidden by the chart search, or tucked under "More boxes", and none of that may happen
to a recording light.

### Where the speech is turned into text

| Way | For | Against |
|---|---|---|
| **A. A small program beside CARLOS on the server, or on a second clinic machine** (picked) | The sound stays in the clinic. Tested: 4 visits at once kept a 4-core machine 33% busy. | One more package to install. |
| B. Inside the CARLOS web application | Nothing extra to run. | A crash or memory leak in the speech library would take the whole EMR down. |
| C. In the doctor's browser | No load on the server. | A large download on each computer, and older ones may not keep up (not tested). |
| D. A hosted speech service | Probably the best hearing (not tested). | The sound of the visit leaves the clinic. |

### What writes the draft note

A small model on the CARLOS server was tested and made dangerous mistakes: 70 to 74 of 112 facts
were right, with an error that could harm in five or six of seven notes. Larger hosted models got
106 to 112 right. So the draft comes from a larger model behind an address that the clinic sets
(decided), either hosted or on a strong machine of its own. Without one, the live text still works.

### How to repair the chart

Rebuilding the chart so that all pages live inside one page would remove the reloads for good, but
it would touch every page doctors use. The small way was tried and worked for six kinds of save:
each page tells the open chart which box changed, and the chart refreshes that box. That is the
way picked (call).

## 4. Step 1: the repairs

Each issue already holds the steps to see the fault, its cause and the repair. This section adds
the order, the open decisions and what proves the repair. Every repair starts with a test that
fails today.

### Order

| Pull request | Issues |
|---|---|
| 1. Lab sets that Dynacare will refuse | #7516, merged before 1 January |
| 2. The rest of the Ontario lab form | #7490, #7491, #7492, #7493 |
| 3. Notes that save and keep every word | #7495, #7496, and `P1-127`, `P1-129`, `P1-131` of #7483 |
| 4. Chart links and closing pages | #7497, #7498 |
| 5. Boxes that stay current | #7499, #7500 |
| 6. ChartSpace starts everyday work | #7511, #7512, #7510, and three ideas from a FreeScribe fork |
| 7. eForm readings reach Measurements | #7489 |
| 8. Prescribing | #7501 to #7505, #7515, items `MED1-D05-01` and `MED1-D05-02` of #6915, item `W3B-D15-03` of #6933 |
| 9. Booking, ticklers, phone | #7506 to #7509 |
| 10. The rest | #7494, #7513, #7514 (with `P1-07` of #7483) |
| 11. Chart faults that block real patients | `P1-126`, `P1-128`, `P1-130` of #7483 |

Pull requests 3 to 6 come before the scribe because it depends on them. #7513 opens the camera on
packaged servers. The scribe needs the same change for the microphone, so both use one mechanism.

### Decisions, by pull request

**1. Lab sets (#7516).** A migration switches off the HIV and syphilis rows of the five sets, but
only where a row still holds what CARLOS shipped. A clinic's own changes stay. Opening any of the
five sets shows which tests need a Public Health Ontario form, with a link to it. The six quick
buttons in `release/ontarioLab.sql` get the same change; clinics that loaded that file earlier have
to load it again, and the release notes say so.
- The menu entries of the HIV set stay as each clinic has them (hidden on new installations). The
  issue suggested hiding them, but a doctor who clicks one is helped more by the message (call).
- Clinics get this only with a release. If none comes before 1 January, they need a notice to hide
  the five sets themselves.
- *Proposed:* the antenatal set loses its hepatitis B, rubella and varicella lines too, because
  Public Health Ontario requires its own prenatal form for them.
- *Proposed:* CARLOS links to those forms and doesn't ship copies, because the agency asks people
  to download the newest one each time.

**2. Lab form (#7490 to #7493).** The stored tick is passed on in the form the page expects. This
was tried in a copy: 55 of 55 links then opened with the right tests. Wrong rows are corrected by
a migration under the same "only what we shipped" rule.
- *Proposed:* the women's health exam set (AHEf) ticks chlamydia, since the source is filled in
  and gonorrhea beside it is ticked. The second Ibs line becomes "stool c+p", as in Gastro.
- *Proposed:* DM gets a menu entry, switched off like the others. AR is switched off, because
  nothing opens it and it orders HIV and syphilis tests.
- *Proposed:* the ticks for TSH, ferritin, B12 and chloride stay. They exist on the form versions
  CARLOS prints, and no laboratory was found that refuses those versions.
- *Proposed:* no heart failure set. The link opens the plain requisition, and is hidden outside
  Ontario. Which tests belong in such a set is a clinical decision nobody has made yet.

**3. Notes.** When a draft belongs to an older version of a note, the newest version opens. The
unsaved words are shown beside it with **Insert**, **Move to a new note** and **Discard**.
- *Proposed (#7495):* the doctor inserts the words. CARLOS never merges two texts by itself.
- *Proposed (#7496):* when a page closes, the last words are kept quietly as a draft. No question.
  One last request carries the draft and gives up the note's lock.
- `P1-131`: a click changes "<" and ">" only where a template was inserted, never in typed text.
- `P1-129`: deleting an issue no longer replaces the note being edited.

**4. Chart links.** One shared function replaces the separate copies in each page. It looks for an
open chart of this patient, brings it forward, and opens one only if there is none. Each patient's
chart gets its own window name, so a link for patient A can never close patient B's chart.
- *Proposed (#7497):* if the link is for another visit, the open chart still comes forward and
  isn't reloaded. It shows "This link is for the visit of 10:30" with **Open that visit**, which
  first keeps the words typed.

**5. Boxes.** Every page that saves sends the name of the changed box on the patient's existing
refresh channel. Both charts listen.
- *Proposed (#7500):* a note added elsewhere waits behind **1 new note, show**. It never moves the
  text a doctor is typing in.

**6. ChartSpace.**
- *Proposed (#7511):* a "+" comes first on eight boxes: Medications, Allergies, Preventions,
  Tickler, Consultations, Forms, eForms and Documents. The headings of Medications and Allergies
  open the full page. A row that opens nothing no longer looks like a link.
- Pages open through the notes frame, as in the classic chart, because prescribing uses that link
  to find the open note.
- Clicking a drug opens the prescribing page with that drug in view. Nothing is staged or renewed by
  the click.
- In Measurements and the "Latest result" widget, a value shows the one before it, with both dates,
  and can be added to the open note with one click. Lab reports are left out, because their rows hold
  whole reports and no single values (call).

**7. eForm readings (#7489).** On save, CARLOS reads the measurement boxes of the form, checks the
right to write measurements and the rule of each type, and stores the readings together with the
form.
- *Proposed:* a reading is stored only if someone typed in or changed its box, even when the
  number equals the last one. A box that the form filled in and nobody touched is not stored.
- *Proposed:* if a reading is out of range, the form is saved, the reading is not, and a message
  names it.
- *Proposed:* past readings are not recovered. They stay readable in the saved forms.

**8. Prescribing.** The stop box opens empty every time, reasons appear as words, and a drug
stopped earlier gives the same question from every route, with its name. Rows archived by the Long
Term switch no longer count as stopped or print twice. The headings of the drug list line up with
their columns. Referral letters use the chart's own rule for current drugs (`UniqueMedicationList`),
as `P1-98` of #7483 explains, and not every long-term row as #6933 suggests, because that would bring
back old doses. Nothing else from #6915 and #6933 is in this work.
- *Proposed (#7503):* after "adverse reaction" or "allergy", another maker or strength of the same
  ingredient asks too. After any other reason, only the same product asks, as today.

**9. Booking, ticklers, phone.** Alerts and warnings depend on whether a patient was given, and a
copied patient is pasted only when none was. Ticklers use the existing `FormSubmissionGuard`.
- *Proposed (#7507):* an old enrolment without a physician gives a notice and doesn't stop the
  save.
- *Proposed (#7509):* the server refuses to book a deceased patient, as the button already does.

**10. The rest.** *Proposed (#7494):* after an import from OSCAR 19, the clinic's own choice of
switched-on forms wins. Hospital reports that can't be read stay listed, marked as unreadable.

**11. Before any real patient is recorded.**
- *Proposed (`P1-126`):* while programs are off, a group note may be read by whoever may read the
  other notes of that chart. One faulty note never stops the list. The names of other participants
  are not shown.
- *Proposed (`P1-128`):* the role filter is removed while programs are off, because it hides notes
  without saying so.
- *Proposed (`P1-130`):* imported eConsult reports appear in the Documents box, marked "eConsult",
  because that is where doctors look for them.

### Step 1 is ready when

1. Every repair passes its own test, in both provinces where both are affected.
2. A scripted full day passes in the packaged program, in ChartSpace and in the classic chart:
   several made-up patients, every page a doctor uses, links from the inbox and the schedule, and
   closing windows while typing. No typed word is lost, and every box is right within seconds.

## 5. Step 2: the scribe

### 5.1 What the doctor sees

```
+----------------------------------------------------------------+
| FAKE-Rose Tester, 61 F     (*) Listening 10:46  [Stop]         |  strip, in the patient bar
+-------------+-------------------------------------+------------+
| Preventions | (encounter notes, as today)         | Allergies  |
| Labs        | [ the doctor's own typed note    ]  | Medications|
|             +-------------------------------------+            |
|             | Words heard            [show/hide]  |            |
|             +-------------------------------------+            |
|             | DRAFT NOTE, NOT REVIEWED            |            |
|             | From the chart: allergy penicillin  |            |
|             | S: Dry cough for three weeks ...    |            |
|             | P: Stop ramipril.     [Right] [Edit]|            |
|             |  ! "sartin 8 mg": drug not known    |            |
|             |                      [Edit] [Remove]|            |
|             | 2 lines to check before adding      |            |
|             | [Add to note]            [Discard]  |            |
+-------------+-------------------------------------+------------+
```

1. **Start** carries the patient's name. It asks once, "Has everyone in the room agreed to be
   recorded?", and keeps who confirmed it and when. Without a yes, nothing starts.
2. While people talk, only the strip changes. The words heard are closed at first and can be opened
   at any time. The panel remembers the doctor's choice.
3. **Stop** ends the recording. Then **Write draft note** appears. The words leave the server only
   when that button is pressed, never by themselves (call).
4. The draft stands below the note editor and is not part of the note. Two kinds of line need a
   click before **Add to note** works: every line in doubt, and **every line that starts, stops or
   changes a medicine or names an allergy, even if nothing looks wrong**. The program can hear one
   drug as another, or "fifteen" as "fifty", and then the words and the draft agree and are both
   wrong. Only the doctor can see that (call).
5. **Add to note** puts the text at the end of the open note, below the doctor's own words. From
   then on it is ordinary text that the doctor edits and signs. If no note is open for writing, the
   draft stays and says so.
6. **Discard** removes the draft. **Delete what was heard**, in the panel's menu, removes the words
   and the draft of this visit. It leaves only the fact that a recording was made and deleted.

The strip always says its state in words: *Listening*, *Hard to hear*, *Paused*, *Not hearing since
10:12*, *Stopped*. Nothing makes a sound, opens a window or takes the cursor.

### 5.2 When it listens and when it doesn't

The visit is kept on the server and belongs to one doctor, one patient and one appointment. Without
an appointment it is that day. A doctor has at most one visit that is listening.

| Event | What happens |
|---|---|
| A page of the same patient opens | Keeps listening |
| Another patient's chart opens in the same sign-in | Pauses, and says so. **Go on** resumes it. |
| **Start** is pressed for another patient | The first visit stops |
| The chart page is reloaded or closed | Recording ends with the page. After reopening the chart, **Resume** goes on in the same visit. |
| **Stop**, or five minutes without speech | Stops, and says so. **Go on** continues the same visit. |
| The doctor signs out | Stops. **Go on** works after signing in again on the same day. |
| The doctor signs a note of this patient | Stops for good. A draft can still be written from the words while they are kept. |
| The microphone or the connection fails | The strip says so at once. Pieces of sound wait in the page and are sent when the connection is back. |

The browser announces an opened chart, and the server checks for itself. When it serves another
patient's chart to the same sign-in, it pauses the visit and refuses new sound for it. A piece of
sound carries the key of its visit and the time it was recorded, so it can't be stored under another
patient. After a stop or pause, the server still accepts what was recorded before it, for up to ten
minutes from when it learned of the stop, and nothing recorded later.

One visit has one draft, from all its words so far. **Write draft note** again replaces a draft that
was not yet added. Text already added to the note is never touched.

Sending sound does not count as the doctor being active, so the normal sign-out still works.

### 5.3 From sound to words

- The browser records in one channel at 16 kHz. It asks for no noise suppression, because
  cleaning the sound tends to make speech recognition worse.
- It cuts the sound at pauses into pieces of about 3 to 12 seconds and numbers them. It keeps each
  piece until the server confirms the stored text, and holds up to ten minutes when it can't send.
- A piece sent twice is stored once. A missing number shows as a gap, with its time, in the words
  and in the draft.
- **Sound never touches a disk or the database**, on any machine. The web server, its firewall and
  Tomcat may all write large uploads to temporary files, so the route takes a small raw body that
  is kept in memory, and a test watches the disk during a visit.
- The firewall allows this content type only on this one route, with a limit of about 1 MB, as it
  already does for one CDS route.

### 5.4 The speech program

- A small Java program in its own optional package, `carlos-emr-speech`, built in this repository
  the way the packaged browser is: its own user, reachable only from the server itself, a secret
  key, limits on memory, no crash dumps with sound in them, and downloads pinned by checksum.
- It answers the widely used address `/v1/audio/transcriptions`. So the clinic can also point
  CARLOS at another compatible server.
- **Second machine:** the same package installs there without CARLOS. It prints one pairing text
  with its address, key and certificate fingerprint, and the administrator pastes that into CARLOS.
  The connection is always encrypted, and CARLOS talks to that one address only.
- Engine: sherpa-onnx with the Parakeet v3 speech model, for English.

| Engine test, one made-up visit of 4 minutes with computer voices | Quiet | Noisy |
|---|---|---|
| Words wrong per 100, this engine | 2.9 | 17.3 |
| Same model, engine tested earlier | 2.8 | 16.1 |
| Whisper small, as in FreeScribe | 3.7 | 27.0 |

It used 1.14 GB of memory, two processor cores, and at most 1.5 seconds for a piece. Drug names
were often misheard by every engine, which is why nothing below trusts them.

**First task, before anything is built on it:** repeat this in Java. It passes with at most 4 words
in 100 wrong on the quiet recording and 18 on the noisy one, under 1.5 GB of memory, and an answer
within 5 seconds for every piece while four visits run at once on four cores. If it fails, the
address stays the same and the engine is replaced. More voices and rooms follow in the same task, to
learn the range and not as a pass mark.

The number of visits that may listen at once is a setting (call: one for each processor core). One
more is refused at **Start** with a clear message and never slows the others down.

### 5.5 The draft note

- The server sends the words with the instructions that passed our test: use only what was said,
  list every allergy, give each medicine with its strength and whether it is continued, started,
  stopped, changed or refused, and mark unclear words `[check]`. The instructions are kept in the
  repository. A change to them means running the test again.
- Writing runs as a job on the server and the page asks for the result, because the web server gives
  up on slow requests after five minutes. If it fails, the words are still there and **Try again**
  appears.
- Two kinds of address are supported:
  1. The common chat address (`/v1/chat/completions`), as offered by Azure and by programs that run
     on a clinic's own machine.
  2. Amazon Bedrock's Converse address with an API key. For Canada, CARLOS accepts only a Canadian
     region and a model name with the `ca.` prefix, which Amazon documents as staying in Canada.
- The key is stored encrypted, as for the fax account. The settings page has **Test connection**,
  which sends made-up text only.
- **A model must pass the note test before it may see real visits.** The documentation lists the ones
  that passed. With any other, only `FAKE-` patients work (call). To pass, it gets at least 108 of
  the 112 facts right, and no wrong, missing or invented medicine, dose or allergy stays unnoticed:
  each one is marked by the checks below or shown by the chart's own lines.
- Going by their scores, two of the hosted models tested would pass. Neither was on Amazon's
  Canadian list on 24 December. An earlier version of one is, and has to take the test first. **No model that runs on a clinic's own
  machine has passed yet**, so for now that choice works with `FAKE-` patients only. Finding one is
  not part of this work.
- For pull request 14 the owner needs to supply a test account at Amazon or Microsoft. It only ever
  sees made-up visits until everything in 5.7 and 5.8 is in place.

**From the chart, never from the model:** code writes two lines at the top of the draft with the
patient's allergies and current medicines, by the same rule the chart uses. The doctor can remove
them. If no allergy is recorded, the line says exactly that and not "none".

### 5.6 Plain checks on every draft

Ordinary code, no AI, compares the draft with the words heard and with the chart. It marks:

1. a drug in the draft that was not heard, or that no drug list knows
2. a drug that was heard and is missing from the draft
3. a number or strength in the draft that was not heard, and a strength that was heard ("40
   milligrams") and is missing from the draft
4. words about an allergy that the draft leaves out, or that differ from the chart
5. a drug "continued" in the draft where stop, start or change was heard near it, and the reverse
6. everything the model marked `[check]`
7. a gap in hearing, with its time
8. a medicine whose strength in the draft differs from the chart

Drug names come from the patient's own list and the drug database on the server. If the database
can't be reached, the draft says that drug names were not checked. A drug name is never corrected
or suggested, because an early version of such a step turned a misheard word into a wrong drug.
A draft without marks says "Nothing marked. Please still read all of it", never "checked".

These checks read text, so they can't find what the speech program never wrote down. In one noisy
test visit a cholesterol medicine vanished from the words completely. The chart's own medicine line
is what shows it. A *new* medicine lost in this way is seen by nobody but the doctor.

### 5.7 What may leave the clinic

An address counts as the clinic's own only if it is this server or lies in the clinic's private
network. CARLOS checks that itself at every connection and doesn't take anyone's word for it. Every
other address counts as a company's, also a server that the clinic rents. Both are always encrypted,
except on the server itself; the certificate of an own machine is pinned as for the speech machine.

For a company there is exactly one path out. It works in this order and sends nothing if any step
fails:

1. Is hosted use allowed, and is the administrator's checklist complete? (`FAKE-` patients skip this
   step only.)
2. Rules take out names known from the chart (patient, contacts, doctors), dates of birth, health
   numbers, phone numbers, addresses and e-mail addresses.
3. A small name-finding model, in the speech package, looks for names the chart doesn't know.
4. A list of words that must never be taken out is respected: drugs, allergies, "do not", and short
   forms such as DNR and OSA. If a removal would touch one, the word stays.
5. The text goes out over an encrypted connection. The sound never does.
6. Names are put back on the server.

**This lowers the risk but does not make the text anonymous.** In our test on typed visits, the
rules alone took out 47 of 120 private details, and 95 with the name finder. Some got through in
every visit. The settings page and the patient information say so. The rules are carried over from
myCarlos, together with the repair of its issue 774 (a drug or "Do NOT" removed after a name).

The name finder tried was `gliner_multi_pii-v1`. It needs about 2 GB of memory and also took out
"DNR" and "OSA", which is why step 4 exists. Pull request 16 writes a new set of at least 40 made-up
visits with every private detail marked, because the visits used so far look too much like real
records to publish. It passes when at least 79 in 100 details are gone (95 of 120 today) and no drug,
dose, allergy or "not" is lost. If that fails, hosted drafting for real patients waits. A clinic's
own machine doesn't need this path, because nothing leaves.

### 5.8 Settings and rights

**Clinic** (administrators only):

- Scribe on or off. Off at first, and everything about it stays hidden.
- Speech: this server or a second machine, with a test.
- Note address, kind, model and key, with a test. Empty means no drafts.
- How long the words heard are kept: until the day after the visit's note is signed (at most 30 days
  if it never is), 30 days, one year, or with the chart. There is no starting value, because rules
  differ by province. British Columbia, for example, requires a year for information that a decision
  was based on.
- The checklist for real patients: consent wording agreed, privacy assessment done and, for a
  hosted address, a signed agreement, processing in Canada, nothing kept and nothing used for
  training. Each point is confirmed with a name and date.

**Until the checklist is complete, the server refuses to record anyone whose name doesn't start with
`FAKE-`.** The switch for real patients is the last thing built, after pull request 11 of step 1.

**Doctor:** scribe on or off for themselves. Off at first.

**Rights:** the same as for writing a note (`_eChart` and `_casemgmt.notes`, write). No new right
(call). Only the doctor who recorded sees the words and the draft. An administrator can export one
visit's words when a patient asks for them. Start, consent, stop, draft, add, delete and export are
recorded in the audit log, without any content.

### 5.9 What is stored

| Table | Holds |
|---|---|
| `scribe_visit` | doctor, patient, appointment, consent (who, when), state and times, and the first note of this patient that the doctor signed afterwards |
| `scribe_heard` | the text of each numbered piece, its time, and gaps |
| `scribe_draft` | the draft, its marks, and what became of it |
| `scribe_setting` | the clinic's settings, with keys encrypted |

All four are closed to the reporting account. A nightly job deletes words and drafts whose time is
over. The settings page says that backups keep them until the backups themselves expire. The signed
note is the record, and nothing here changes it afterwards.

### 5.10 Order

| Pull request | Holds |
|---|---|
| 12 | The speech program, its package and its measurement; the microphone allowed on the ChartSpace page, in CARLOS and in the packaged web server |
| 13 | Start with consent, strip, pause and stop rules, live words, storage, settings, deletion. `FAKE-` patients only |
| 14 | Note address, job, draft panel, chart lines, **Add to note**, still for `FAKE-` patients only. Their text goes out without name removal until 16 |
| 15 | The plain checks, and the clicks on medicines and allergies |
| 16 | Name removal and the single path to a hosted model |
| 17 | The second machine |
| 18 | The 100-visit test, documentation, and the switch for real patients |

The owner can try the scribe with made-up patients from pull request 13 on, and drafts from 14 on.

### 5.11 Step 2 is ready when

1. In 100 made-up visits, at least 40 of them noisy, every wrong or missing drug, dose or allergy in
   the draft is marked, waits for the doctor's click, or is shown by the chart's own lines. The draft
   is compared with what was **said**, not with what was heard, and quiet and noisy visits are counted
   apart. Even with none in 100, up to about 3 in 100 later visits could hold an unnoticed one, so
   "please still read all of it" stays.
2. In the same runs, with charts of several patients opened in every order, no word, draft or
   recording light appears under another patient.
3. No sound is found on any disk, and no words or names in any log.
4. Turning the network, the speech program or the note address off in mid-visit loses no typed word,
   and the strip says what happened.
5. With the scribe off, the chart behaves as before.

**The first point may well not be met in noisy rooms**, for the reason given in 5.6. If it isn't, the
switch for real patients is not built, and the owner gets the figures and decides what follows.

Computer voices are easier than people. *Proposed:* the owner or volunteers read at least ten of the
100 visits aloud, with different accents. After that, the owner tries it first, then a few volunteer
doctors.

## 6. What is known to be weak

- All measurements so far used made-up visits, mostly with computer voices. The notes were scored by a
  language model and not by a doctor.
- The plain checks find words, not meaning. A sentence that is wrong but uses only words that were
  heard can pass them.
- The doctors who gain most from a scribe are the ones who may stop reading the draft. The marks and
  the required clicks help against that but don't remove it. Clicks also wear out: a doctor who
  presses **Right** without reading is not protected.
- ChartSpace is something each doctor turns on. Those who stay with the classic chart get no scribe.

## 7. Left to the builder

- Class, route and column names, within the layer-name policy.
- How a pause in speech is found and how pieces overlap, as long as the measured accuracy holds.
- How the Java speech program is built and tested, and which small server it uses.
- Colours, spacing and exact wording, within ChartSpace's style, and the translations.
- Whether a pull request above is split further. Not whether two are joined.

## 8. Evidence

- The 28 issues, #7489 to #7516, each with steps, cause and suggested repair.
- #7483 for the items that start with `P1-`.
- ChartSpace's own rules: `docs/chartspace/design.md` and `docs/chartspace/widgets.md`.
- Sign-out and note locks: `docs/session-management-and-logout-broadcast.md`,
  `docs/chart-note-locks.md`.
- Amazon's documentation of the Converse address, its API keys and its Canadian model names, read on
  2026-12-24.
