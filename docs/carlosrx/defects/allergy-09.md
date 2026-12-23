# Charts: Chartspace shows a severe allergy exactly like a mild one until a row is clicked

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 12](README.md#repair-12). Text checked by a second reader.

## What happens
The Allergies box of Chartspace lists name and reaction, but not how severe an allergy is: all names have the same blue colour and the same weight, without any mark. The word "Severe" appears only after a click on one of the rows, or in a small tip while the mouse rests on that one row, and nothing in the box says so. The older chart shows severe allergies in red and moderate ones in orange. A person who changes to Chartspace loses that signal and may read "no colour" as "nothing serious".

## Steps to reproduce
1. For a FAKE patient record CHLORPROPAMIDE (Severe) and CHLORPROMAZINE (Mild).
2. Open the patient in Chartspace. Both names look the same.
3. Rest the mouse on the heading of the box and click it. Nothing changes.
4. Click a row. Now "Mild" and "Severe" appear. Click elsewhere: they are gone again.
5. Control: open the older chart. CHLORPROPAMIDE is red.

## Expected
A severe allergy can be seen at once in the closed box, by more than colour.

## Actual
The word for the severity is in the page, but it is drawn one pixel wide and high until a row has the focus.

## Cause
A closed box hides all status words. The comment there says that a state is then shown in another way, for example "!" before an abnormal result. Nothing of the kind exists for allergies:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/css/chartspace.css#L284-L300

Each row carries the severity as a word, but the row itself gets no class for it:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/chartspace/chartspace-allergies.js#L130-L144

From its heading a box opens only when it has more rows than it shows, so a short list stays closed:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/js/chartspace/chartspace.js#L650-L659

The older chart sets the colours here:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayAllergy2Action.java#L101-L107

## Acceptance criteria
- [ ] In the closed box a severe allergy carries a visible mark or word, and a moderate one can be told from a mild one, without relying on colour alone.
- [ ] This also holds for a list of one or two entries, and for an entry without a reaction.
- [ ] Unchanged: the words stay readable for screen readers, long names and markup in names stay plain text, and the box still says "You do not have access to this section" without the right to see allergies.
- [ ] `scripts/chartspace-allergies.test.js` asserts the mark for each severity, and `scripts/chartspace-playwright-checks.js` checks that it is visible while the box is closed.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the style rules, `chartspace-allergies.js` and the rule for opening are the same there.
- Related: #4349 (closed; introduced Chartspace), #7318 (open follow-ups for it; they do not change how allergies are marked), #6917 (umbrella for the boxes of the older chart).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the severity of an allergy is visible wherever the allergy is listed, without a click or a mouse.
