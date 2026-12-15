# myCarlos send: asking a patient to send something (clinic setup)

This is the operator's note for the CARLOS side of "ask the patient to send something"
(contract `mycarlos-send/1`). Staff write what they need and why on the patient's master
record; every myCarlos app the patient has connected shows the request. Receiving what the
patient sends is a separate piece and is not covered here.

## Switches

The feature is off by default. It is on only when all of these hold:

- `patient_portal.mycarlos.send.enabled=true`
- `patient_portal.mycarlos_delivery.enabled=true` (it uses the same portal link, signing key
  and accepted devices as myCarlos delivery)
- the portal is configured, and the `key-publish` job key is configured
- the database has the `mycarlos_upload_request` table and the `_portal.upload_request`
  security object (they arrive with their own migration)

Any other value than `true` or `false` in a switch is a configuration error, not "off".

## Who may ask

`_portal.upload_request` for the patient: read shows the box and what was asked before;
write shows the form. The request always names the signed-in provider. The limits are three
open requests for a patient and one per provider; a request asks for 1 to 10 files and stays
open for 1 to 30 days.

## The inbox keyring

Patients' apps seal what they send to the clinic's **inbox key**, an X25519 key that only the
clinic holds. Set `patient_portal.mycarlos.send.inbox_keyring_file` to an
operator-provisioned file owned by the service account, with no access for group or others.
Every directory above it must belong to the service account or root and must not be writable
by group or others. CARLOS never creates or repairs this file: a key nobody chose would strand
everything sealed to the old one.

The file is ASCII, one `name=value` per line; `#` starts a comment.

```
format=1
active=2
key.1=<32 random bytes as 43 unpadded base64url characters>
status.1=retired
key.2=<...>
status.2=active
serial.2=3
```

Each key has a status:

- `active`: the key apps seal to. Exactly one, and `active=` names it.
- `retired`: rotated out. Keep it in the file, because anything sealed to it before the
  rotation still has to be opened. It has no serial.
- `revoked`: recorded as never to be sealed to again. Keep it in the file for the same reason.
  **The revocation is not delivered to apps yet** (see "What is published").

`serial.N` is the number of that key's signed statement. The active key and every revoked key
need one. Serials start at 1, are never reused, and the active key's is the highest. An app
remembers the highest serial it has seen and refuses anything lower, so:

- **To rotate:** add the new key as `active` with a serial above every serial used so far,
  mark the old key `retired` and remove its serial line.
- **To revoke a key:** mark it `revoked` and give it the next unused serial, then raise the
  active key's serial above that.

A file that breaks these rules is refused as a whole, with one message that does not say
which rule: nothing about the file, its path or its keys is logged. Generate keys through the
clinic's secret-management process, and never copy one into a ticket, a report or the source
tree.

## What is published

Every six hours CARLOS signs a statement for the active inbox key with the clinic signing key
and hands it to the portal, which serves it to patients' apps. A statement is valid for 30
days; an app refuses an expired one, so a clinic whose server is down for longer than that
cannot be sent anything until CARLOS is back.

Only the active key's statement is published: the portal holds one statement per clinic.
A key therefore stops being used by rotation, not by a revocation notice. Apps take the new
statement the next time they fetch it; an app that does not fetch keeps sealing to the old key
until that key's last statement runs out, at most 30 days later. **If a key may have been
exposed, rotate at once and treat anything sealed to it within the next 30 days as readable by
whoever holds it.** Marking it `revoked` records the fact for when revocations are published;
today it changes nothing an app sees beyond what the rotation does.

The portal refuses a serial lower than the one
it holds: if the log shows `myCarlos inbox key statement was not published` after a keyring
change, check that the active key's serial went up.

## What the portal can see

The opaque request reference, the limits (how many files, how large, until when) and one
sealed copy per device. It cannot read the provider's name or the words; those are inside the
sealed copies. CARLOS keeps its own record of what was asked, and its audit line carries the
request reference and the patient number, never the words.

## Known limits

- A request cannot be withdrawn yet.
- If the portal does not answer when a request is sent, the request stays open in the
  clinic's record until it expires, because the patient may have received it. The screen says
  so, and it counts against the limits meanwhile: that provider cannot ask this patient again
  until it expires (up to the days chosen, 30 at most), and three such requests stop anyone
  asking. Staff have no way to clear it. Sending it again and withdrawing it both wait for the
  portal's withdraw route. Until then, choose a short time for a request, and contact the
  patient directly if one is stuck.
- A revoked inbox key is not announced to apps (see "What is published").
- With the feature off, the box is not shown at all, including what was asked while it was on.
