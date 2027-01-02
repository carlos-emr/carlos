# Chart note edit locks

How CARLOS decides who may edit a chart note, and what happens to a lock whose editor has gone
away (issues [#3423](https://github.com/carlos-emr/carlos/issues/3423) and
[#6992](https://github.com/carlos-emr/carlos/issues/6992)).

## What a clinician sees

The prompts are the ones OSCAR 19 shows.

| Situation | What happens |
|-----------|--------------|
| Another provider has the note open for editing | "This note is being edited by another user.  Try again later". The note does not open for editing. |
| The chart would open on a note another provider is editing | "Another user is currently editing this note.  Please try again later.", once, and the chart opens on a new note instead. Text restored from an unsaved draft is carried into that new note. Nothing else of the locked note is: its issues are not ticked, and saving the new note assigns none of them. |
| The same, and the provider already has that new note open in another browser | The message above, then the "continue?" question of the next row. Continuing moves the new note to this browser. |
| The same provider has the note open in another window or browser | "You have started to edit this note in another window. Do you wish to continue?" Continuing moves the note to this window. |
| Edit on another note while the open note has unsaved text | One question, whether to save the open note. Saving it closes it and opens the other note; the "another window" question is not asked, because the lock it would find is the one this click took (#6916). Keeping the open note, or a save that fails, gives that lock back; the open note keeps its own lock, so a CPP or issue change made next is still saved. |
| The same, when the other note's lock was handed to another provider while the open note was being saved | The open note is saved and closed, then "This note is being edited by another user.  Try again later". The other note does not open for editing. If the lock was only released meanwhile, the note opens without a question. |
| The other editor is gone (closed laptop, crashed browser, lost connection) | After the lease (five minutes by default) the note opens normally, with no prompt, for whoever asks next. |
| A window whose note was moved or taken over saves, or saves a draft | The save is refused and the page says the note is being edited in another window. The text stays on screen, and the last draft stored before the takeover is kept. |
| An unused issue is deleted while a saved note is open | The deletion saves the open note too, and its editor goes on with the version just saved. Text typed or issues ticked while the deletion was running stay in the editor, still unsaved. No draft is stored during the deletion. |
| The chart opens with an unsaved draft of a note that has a newer version | The chart opens on the newest version when the provider may edit it, and otherwise as if there were no draft. The draft's text is shown beside the editor for copying. It is not put into the editor, because no save is accepted on the older version. "Discard this text" deletes the draft; autosaving, saving or signing another note, and New Note, keep it. While the provider has a newer draft, the chart opens on that one, and the older text is shown again once the newer draft is saved or discarded. A draft that is blank, or repeats the newest version, holds no unsaved text: it is removed, and the chart opens as if it had not been there. |
| A chart that was opened on one note is loaded again (after "Print & Add to encounter note" the address of the chart names the note the prescription went into, also after that note was saved again) | The chart opens on the provider's draft of that note when there is one, also when another window stored a draft of another note later, and otherwise on the note's newest version. It neither opens nor removes the draft of another note. Only when the provider may not open the newest version does the chart open as it does without a note in its address, and then a draft of another note can open. A note chosen in the open chart is not affected: it opens in the version that was chosen. |
| A saved note is opened by a plain link (the "Edit" links of the classic note list) | The note opens without being locked, and colleagues can edit it. The first change locks it. When a colleague took it first, or saved a newer version, that change is refused as for a lost lock: autosave says the note is being edited in another window, and a save is refused with the typed text shown for copying. |
| A new note | Never blocked by anyone else's new note. |

CARLOS is stricter than OSCAR 19 in one place. OSCAR 19 let the displaced window save anyway, so
the last save won and could overwrite the other editor's text. CARLOS refuses that save.

## How a lock is kept

A lock is one row of `casemgmt_note_lock` (patient, note, provider, browser session). Its
`lock_acquired` column is the time of the last sign of life from its editor. The rules live in
`NoteLockLease`.

- **Lease.** A lock that has had no sign of life for `casemgmt.note_lock_timeout_minutes`
  (whole minutes, 2 to 1440, default 5) is idle. A row with no time at all is idle. So is a row
  dated more than a lease ahead of the server's clock: no renewal wrote that time. It is what a
  clock set back, or a row copied from a server in another time zone, leaves behind.
- **Signs of life.** The open editor reports about once a minute
  (`POST /CaseManagementEntryRenewNoteLock?autoRefresh=true`). Every save and draft
  save counts too. The stored time is rewritten at most once every 30 seconds.
- **The report is silent.** It first asks `/status/SessionHeartbeat`, which answers an ended
  sign-in without an error, and reports only to a live one. The report is answered 204 when the
  lease was renewed and 200 when this window no longer holds the lock (with
  `X-Carlos-Note-Lock-Lost: true` when that is certain). Neither is an error, and neither
  changes the page: a window that lost its note is told by its next save or draft save.
- **The report is a background request.** Both requests carry `autoRefresh=true`, so they do
  not count as the clinician's own activity and an untouched chart is still signed out on time.
  When the session ends, its locks are removed.
- **A link only looks.** `edit` answered to a `GET` takes and renews no lock on a saved note and
  stores no first history for one that has none (`NoteLockLease.look`). The first draft save, save or
  issue deletion of that editor does both (`takeLockOnFirstEdit`); the classic page sends a draft on
  the first change for that reason. The chart opens its editor by `POST` and locks the note at once.
- **An idle lock is handed over, never swept.** Nothing deletes idle rows on a timer or at
  startup. The next person to ask for that note takes the row in one conditional `UPDATE`
  (`CasemgmtNoteLockDao.claimIdle`), which changes nothing if the holder renewed in the
  meantime. A second application server on the same database therefore cannot lose live locks,
  and an editor whose computer slept and woke with nobody else wanting the note carries on.
- **The holder is not held to the lease.** A save is checked against the row's provider and
  session only. A holder who was never displaced saves normally however long the editor sat.
- **A save holds its lock until it commits.** A note save (the full form, the compact save and
  an issue deletion that saves the note) runs inside
  `CaseManagementManager.saveWithOwnedNoteLock`: the lock row is read for update first, then
  the note is stored, then the row is pointed at the new revision
  (`CasemgmtNoteLockDao.pointAtRevision`), all in one transaction. A takeover of an idle lock
  that arrives while the save is running waits for the commit, and then changes nothing:
  `claimIdle` also names the note the lock was read with, and the row now names the stored
  revision, so the other editor looks again for the note they asked for. One that got in first
  ends the save before it writes anything, and the editor is told as for any displaced window.
  Draft saves use the same check (`replaceTmpSaveWithOwnedLock`).
- **The request for a note's fields opens the note.** The page asks for the date, encounter type and
  issues of the note it opens with `POST /CaseManagementEntry`. That request also selects the note on the server
  and takes the lock of a new note, so the server refuses every draft of the note until it has
  handled it. For a new note that refusal can even say that the lock is lost, because the lock of
  the new note before was given back. While the fields are missing, the page therefore does not take
  a refused draft for a lost lock: it waits for the answer or, when the request failed, loads the
  fields again without another message (`reloadMissingNoteFields`), and the next turn sends the
  draft. The lock of a saved note is taken before its editor opens, so there a refusal that says the
  lock is lost still counts. `scripts/echart-note-fields-load.test.js` covers this.
- **A lock row is never written whole.** Renewing, moving a note to another window of the same
  provider (`moveToSession`) and advancing to a saved revision are single conditional
  `UPDATE`s that name the provider and session the row was read with, like `claimIdle`. A
  write of the whole row from a copy read earlier would take the note back from someone it was
  handed to in between.
- **The row decides, not the session's copy of it.** The session keeps a copy of the patient's
  lock to know which row to read. "Continue in this window" moves the lock in one request while
  the chart opens the note in another, so the copy stored last can still name the window the lock
  came from. A save checks the row: when the row names this session the save goes ahead and the
  copy is replaced by the row; when it names another session the save is refused.
- **An editor opens on a lock the server has confirmed.** Edit on another note takes that note's
  lock at once, but when the open note must be saved first the editor opens only after the save,
  and a lease can run out in between (the save question waits for an answer). The page then reads
  the note again and asks `renewNoteLock`, which answers 204 only for a lock this session holds,
  once that read is over and just before it opens the editor: asked before the read, the lock
  could still be moved to another window of the same login while the note is read. "Continue in
  this window" opens the editor only after the move (`/CaseManagementEntryMoveNoteLock`), the read and the same
  check. A lock that is not confirmed is asked about as a first click asks: a free lock is taken,
  another user's is refused, and another window's is the "continue?" question, which is not
  offered a second time after a move. A lock this window still holds is never asked about again.
  Three things stop that check from opening the editor on its first answer. A release of the note
  answered while the check was on its way (one an Edit stopped waiting for, below) may have reached
  the server after the check and removed the lock, so the lock is checked again. A chart drawn again
  meanwhile (a filter) may no longer show the note, so nothing opens and the lock is given back. A
  check that gets no answer (the request failed) does not count as a lost lock, which would ask the
  "another window" question about this window's own lock: "This note could not be opened for
  editing.  Try again." is shown, as when the first question about the lock gets no answer, and the
  lock is given back so the next Edit finds it free.
  A lock can still be lost after the editor opens (another window's "continue?", a lease that
  runs out, or a late release sent by another window of the same login, which this page does not
  see and the server cannot tell from this window's); the editor's next save or draft save then
  says so, as in OSCAR 19, and nothing is overwritten. One case goes unseen: when another window
  of the same login takes the note's lock again after this window lost it, the lock names this
  login once more, and the server, which cannot tell the two windows apart, accepts this
  window's next save or draft save. The two windows then save over each other's text, and the
  last save is kept.
- **An Edit waits for a release of its note's lock, for ten seconds at most.** Closing a note, or
  giving up an Edit, sends a release of its lock without waiting for it. An Edit of that same note
  from the same window waits for the answer before it asks for the lock: asked first, the server
  could still report the lock as this window's, and the release arriving afterwards would take it
  from the new editor, whose save would then be refused. The wait ends after ten seconds even
  without an answer. If the release has not reached the server by then, the server still has the
  lock as this login's, which it cannot tell from another window's, so the Edit asks the OSCAR 19
  "another window" question; continuing opens the editor. If the release has reached the server and
  only its answer is late, the lock is free and the Edit takes it without a question. A release
  answered later can still take the lock from that editor. When it
  is, and an editor in that window is open on the note, the page asks
  `renewNoteLock` and, when the lock is not this window's, takes it again if it is free
  (`/CaseManagementEntryTakeNoteLock`); if another user has it by then, the editor's next save says the lock was lost.
  Until that release is answered, the note's lock is settling (`noteLockSettling`): a save sent
  then could reach the server after the release removed the lock and before the page took it back,
  be refused as a lost lock, and stop the editor saving although the lock is its own again. So
  Save, Sign & Save and the save on a note switch wait, with their controls showing the save, and
  autosave skips its turns. They also wait while the lock is being checked again. A release still
  unanswered a minute after the Edit stopped waiting is not waited for any longer: the page checks
  the lock itself (`checkNoteLockAgain`), takes it back if it is free, and then the saves go.
  Such a release can still reach the server later and remove the lock. So Save and the note-switch
  save, which the page sends in the background, are not reported at once when refused as a lost
  lock while a release of their note is late, or after being sent while one was: the page checks
  the lock again, takes it back if it is free, and sends the save once more
  (`retryNoteSaveAfterLockCheck`). Nothing was saved by the refused request, and the editor's
  controls show the save until the second answer. A second refusal is the lock lost, as in OSCAR
  19, and so is a first one whose check is not answered within a minute; the text stays in the
  editor. A draft save refused the same way is sent again on the next turn, once, after the check;
  the draft remembers that it was sent again, so its own refusal is the lock lost even when the
  release was answered meanwhile. Sign & Save waits for the lock to settle like the others, but it
  submits the whole page and is not sent again: if a release still on its way after the minute
  removes the lock between the page's check and that submission, the server refuses it as it
  refuses any save of a lock lost while editing: nothing is saved or signed, and the page it returns
  shows the lock-lost message with the typed text to copy (`rejectedFullFormSave`,
  `closeWithError.jsp`). That needs a release unanswered for over seventy seconds that then reaches
  the server in that gap.
  The question whether this window holds the lock (`confirmNoteLockHeld`), asked before an editor
  opens and when the lock is checked again, is given up after twenty seconds without an answer: an
  Edit then says the note could not be opened for editing.
  A waiting Edit does not go on when something newer was started in the chart meanwhile (an Edit
  of another note, New Note), since going on would close that newer editor. The Node cases in
  `scripts/echart-note-switch-lock.test.js` cover:
  - a release answered in time;
  - one answered after the wait (the editor holds the lock again);
  - one after which another user took the lock;
  - the newer chart action;
  - saves held while the lock settles, and the page's own check after a minute;
  - a refused save checked and sent once more, or given up on after a minute;
  - a check asked for while another runs;
  - a release answered while the lock is confirmed before the editor opens, a chart drawn again
    then, and a confirmation that gets no answer or none within twenty seconds.

  `echart-note-save-signed-out` and `echart-autosave-status` cover the same for Save, the
  note-switch save and autosave (a draft sent again and refused once more is the lock lost, the
  release answered in between or not), and, for Sign & Save, that it waits for the lock to settle
  before it is submitted. `echart-note-switch-unsaved` runs this against the
  server. Step 6 presses Save during a late release and expects the save to go only once the lock
  has been taken back. Step 7 holds the release for over a minute, lets it reach the server just
  before the save, and expects the refused save to be sent once more and stored.
- **A release leaves the chart on the lock its editor still holds.** The server remembers one
  lock per patient for the browser session, and CPP saves and issue deletions are checked against
  it. An Edit given up while the open note has unsaved text releases the other note's lock, which
  is the one remembered at that point. The server then remembers the newest lock that session
  still holds on the patient for the same provider, usually the open note's, and forgets the
  patient's lock only when none is left (`CaseManagementEntryController.releaseNoteLock`), so a CPP
  save or issue deletion made next is not refused while the open note is still locked by its editor.
- **New notes.** A note that has not been saved has no id, so each provider writing one holds a
  lock on note id 0 of the patient. Those rows are looked up per provider
  (`findNewNoteLocks`): the session's own row, else one another session of the same provider
  still renews (the "continue?" prompt), else an idle one, which is reused.

## After a server stop

A clean shutdown ends every session, and `OscarSessionListener` removes their locks. After an
unclean stop the rows remain. They are not cleared at startup; they stop blocking when their
lease runs out, at most five minutes after the last report by default. Until then a clinician
who signs in again sees the OSCAR 19 prompts above.

## Upgrading from OSCAR 19

The import copies `casemgmt_note_lock` as it copies the draft table beside it. The copied rows
have no editor behind them: they are older than any lease, or, when the old server kept another
time zone, dated outside it. Either way they are idle from the first start and block nobody. No
clean-up is needed.

## Setting

```properties
# carlos.properties
casemgmt.note_lock_timeout_minutes=5
```

A value that is not a whole number falls back to 5 with a warning in the log. A value outside
2 to 1440 is brought to the nearest end. Two minutes is the floor because a browser slows a
hidden window's timers to about one a minute; a shorter lease could run out under an editor
that is still open.

## Where to look

| Piece | Location |
|-------|----------|
| Lease rules | `casemgmt/web/NoteLockLease.java` |
| Lock addresses (`/CaseManagementEntry` + `TakeNoteLock`, `MoveNoteLock`, `RenewNoteLock`, `ReleaseNoteLock`) and the lock check on save | `casemgmt/web/CaseManagementEntryController.java` |
| The lock held across a save | `saveWithOwnedNoteLock` in `casemgmt/service/CaseManagementManagerImpl.java`, `NoteLockLostException` |
| Queries | `commn/dao/CasemgmtNoteLockDao.java` |
| Editor report | `renewNoteLock()` in `src/main/webapp/js/newCaseManagementView.js.jsp` |
| Chart-open message | `WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp`, `ChartSessionKeys.noteLockedElsewhere` |

Tests: `NoteLockLeaseUnitTest`, `CasemgmtNoteLockDaoIntegrationTest`,
`CaseManagementOwnedNoteLockSaveIntegrationTest` (a takeover waits for a running save; a save
that lost its lock stores nothing), `CaseManagementCompactSaveTransactionIntegrationTest`
(lease renewal cases, and a takeover between the action's check and the save),
`CaseManagementAutosaveContextUnitTest`, and `scripts/echart-autosave-status.test.js`.

Browser checks, against a running application and a disposable database:

- `scripts/concurrency-chart-note-locked-on-open-playwright-checks.js`: the chart opens beside
  a note another provider is editing, and the new note saves.
- `scripts/concurrency-chart-note-locked-on-open-second-browser-playwright-checks.js`: that new
  note shows none of the locked note's issues ticked; the provider's second browser is asked
  whether to continue, takes the new note and saves it; the first has its draft save refused.
- `scripts/concurrency-chart-note-lock-lease-playwright-checks.js`: a live lock blocks, an
  expired one is handed over, the returning window's report takes nothing back and its draft
  save is refused.
- `scripts/concurrency-chart-note-abandoned-session-playwright-checks.js`: the steps of #3423,
  one provider reopening a chart after abandoning a session.
