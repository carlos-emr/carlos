# Rx: An emptied quantity is saved and printed as "Qty:0", and a negative one as "Qty:-5"

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 5](README.md#repair-5). Text checked by a second reader.

## What happens
"Save" accepts any text as the quantity of a prescription. When the box is empty, the paper asks the pharmacy for "Qty:0". A typing mistake such as "-5" is stored and printed as it is. No message appears. The pharmacy has to call, or guesses. The number of repeats is checked, the quantity is not.

## Steps to reproduce
1. In Rx for a FAKE patient, add `RAMIPRIL 10MG` with "Take as directed" and empty the box "Qty/Mitte".
2. Add `METFORMIN 500MG` with "Take 1 tab PO daily x 30 days" and type `-5` in "Qty/Mitte".
3. Press "Save And Print" and read the paper.

## Expected
A quantity below zero is refused at the box. An empty quantity is asked about, or the paper shows no quantity at all.

## Actual
| Typed | Stored | On the paper |
| --- | --- | --- |
| empty | `0` | `Qty:0 Repeats:0` |
| `-5` | `-5` | `Qty:-5 Repeats:0` |

"x 9999999999 days" in the directions suggests the quantity 2147483647. For repeats, `-2` is refused with a clear message.

## Cause
- The quantity goes into the prescription without a check: [RxWriteScript2Action.java 2071-2074](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2071-L2074), [RxWriteScript2Action.java 1404-1415](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1404-L1415).
- An empty quantity is turned into "0", so the later test for "no quantity" never matches: [RxPrescriptionData.java 1867-1877](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L1867-L1877), [RxWriteScript2Action.java 2119-2120](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2119-L2120).

## Acceptance criteria
- [ ] A quantity below zero is refused at the box and by the server, with the name of the drug.
- [ ] It is decided what an empty quantity means: Save asks, or it is stored as "not given" and the paper has no "Qty:". It never prints "Qty:0" for a box that was left empty. (`shouldWritePlainDecimalQuantityLine_whenSaving` expects "Qty:0" for it today.)
- [ ] A suggested quantity that is not possible is not filled in.
- [ ] Unchanged: "30", "30 tablets", "1/2 bottle", "one bottle", "2.5 mL", and renewals of records without a quantity.
- [ ] `RxWriteScript2ActionCardCorrectionUnitTest` covers empty, `0` and `-5`. `scripts/rx-card-input-validation-playwright-checks.js` reads the message at the box.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rules; the server lines moved.
- Related: #7327 (open pull request for the directions reader) leaves the box empty, with a notice, when the dose or the times a day cannot be read. So an empty quantity will be met more often. It leaves the very large number and the check at Save as they are (read in its code, not run). #6915 (item `W2B-D05-02`) covers the refill duration and quantity: they also take numbers below zero, and an emptied value comes back. The ticket [rest-02](rest-02.md) ("Pressing 'Save All Preferences' once sets the default prescription quantity to 0") is another way to the same paper.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a quantity is a positive amount with a unit or is marked as "not given", and signing checks it on the server.
