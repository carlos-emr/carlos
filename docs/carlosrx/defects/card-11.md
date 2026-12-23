# Rx: Lengths such as "x 2 wks", "x 3 mos" or "for two weeks" are not read, and the old quantity stays

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 5](README.md#repair-5). Text checked by a second reader.

## What happens
CARLOS works out the quantity from the directions, but it does not know some very common ways to write a length: "x 2 wks", "x 3 mos", "for two weeks", "x 1 year". When a prescriber corrects "x 30 days" to "x 2 wks", the card keeps quantity 60 and 30 days, and no message appears. The paper then says "BID x 2 wks" with "Qty:60" instead of 28. The same happens with the frequency "every 3 hours" or "q3h", although "every 6 hours" is read.

## Steps to reproduce
1. In Rx for a FAKE patient, add `METFORMIN 500MG` with "Take 1 tab PO BID x 30 days". The quantity is 60.
2. Change the directions to "Take 1 tab PO BID x 2 wks" and leave the box.
3. Press "Save" and look at the stored quantity and end date.
4. Repeat with "x 3 mos", "for two weeks", and with "Take 1 tab PO q3h x 5 days".

## Expected
The length is read: 28 tablets for 2 weeks. If something cannot be read, the card says so and does not keep a number that belongs to other directions.

## Actual
| Directions, typed after "x 30 days" | Quantity | Length on the card |
| --- | --- | --- |
| `x 2 weeks` | 28 | 2 W |
| `x 2 wks`, `x 3 mos`, `for two weeks` | 60 | 30 D |

"x 2 wks" is stored with quantity 60, 30 days and the end date 30 days later. On a new card it gives the default 30 tablets, so 15 days. Also not read: "x 1 wk", "x 2 wk", "x 1 year", "until finished". Read: "x 2w", "x 2/52", "x 3/12", "x 3m", "x 1 mo", "x 90d", "x 7/7", "for 10 days", "for 1 week". With "q3h" or "every 3 hours" the frequency stays empty and the old quantity stays.

## Cause
- The pattern for a length knows days, weeks, months, "mo" and the letters d, w, m, after a number in digits: [RxUtil.java 369-370](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L369-L370).
- When nothing can be counted, the earlier quantity is put back, and a length is worked out from it: [RxWriteScript2Action.java 1363-1368](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L1363-L1368).

## Acceptance criteria
- [ ] wk, wks, mos, yr, yrs, year, years and the number words one to twelve are read as a length, in the forms "x 2 wks", "for two weeks" and "x 1 year".
- [ ] "q3h" and "every 3 hours" are read as a frequency.
- [ ] When a length or frequency is written but not understood, the card names the words it did not understand. The old quantity and length are not kept without a sign.
- [ ] Unchanged: every spelling that is read today, intervals such as "every 2 weeks", "follow up in 2 weeks", and a quantity typed by the prescriber.
- [ ] `RxUtilInstrucParserUnitTest` lists each spelling with its quantity and end date, together with sentences in which the same words are not a course.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same pattern; the server lines moved.
- Related: #7327 (open pull request with a new reader; best done after it). It no longer keeps the old quantity, but still does not read `for 2 wks`, `x 3 mos`, "q3h" or "every 3 hours". For such a length it fills in the default quantity with the notice "no length of treatment", which is wrong when a length is written (its reader was tried alone, not in the page). #7198 (section 5: may the earlier quantity stay for dates such as "until 11/12"; still to be decided) and #7335 (doses in units) are other parts of the same reader.
- The planned separate prescribing module (CARLOS Rx) must not copy this: the card always shows in words what was read, names what was not read, and never keeps a quantity that was worked out from other directions.
