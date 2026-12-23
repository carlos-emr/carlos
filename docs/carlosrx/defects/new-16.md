# Style: Switches that are on show a check mark at the edge, and disabled blue buttons look brighter than enabled ones

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: outside Rx. Text not yet checked by a second reader.

## What happens
Some pages use sliding switches, for example the settings of OLIS, of HRM and of the Ontario drug history. A switch that is off looks right, with a round knob on the left. A switch that is on has no knob. A small check mark stands at its right edge instead, so it looks broken.

On the same pages a blue button that cannot be pressed is brighter than one that can. A person who looks for the button to press is drawn to the wrong one.

## Steps to reproduce
1. In Administration open the settings page of OLIS, of HRM or of the Ontario drug history (DHDR).
2. Turn a switch on. Do not save.
3. Compare a disabled blue button with an enabled one, for example "Submit" on the page for a new lab before a test is added.

## Expected
A switch that is on has its knob on the right. A disabled button is a paler version of the enabled one.

## Actual
- The switch is blue with a check mark at the right edge.
- An enabled button is rgb(51,122,183). A disabled one is rgb(13,110,253) at 65 % strength.

## Cause
One rule sets the picture of a check mark for every checked box. A switch is also a checked box, so its knob is replaced:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/css/global.css#L99-L110

The rule for blue buttons sets the colours of the enabled, hovered and pressed button, but not of the disabled one. That one keeps the library's own blue:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/css/global.css#L45-L52

Pages with such switches that load this file:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/admin/olis/settings.jsp#L148
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp#L214
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/admin/dhdr/settings.jsp#L117
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/dhdr/history.jsp#L428

## Acceptance criteria
- [ ] On these four pages a switch that is on shows its round knob on the right, in the blue of CARLOS.
- [ ] Ordinary check boxes and radio buttons look as before.
- [ ] A disabled blue button has the blue of CARLOS in a paler form, on all pages that load this file.
- [ ] A browser check reads the computed picture of a switch that is on and the computed colour of a disabled button.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. Seen on the settings page of the Ontario drug history. "On" and "disabled" were set in the open page only, nothing was saved. The other pages were read in the code.
- Also on `develop` at `01eeb01d95`: yes, the same rules.
- Related: #2255 (list of work on the look of the pages; it does not name these two).
- The planned separate prescribing module (CARLOS Rx) must not copy this: it uses the project's Bootstrap style, so both rules have to be right before its pages are built.
