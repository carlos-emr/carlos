# Accessibility and interaction rules for the prescribing (Rx) page
Working paper of the paused CARLOS Rx work, 23 December 2026. It is not legal or clinical advice. The suggestions below are not decisions. Where they differ from [decisions.md](../decisions.md), the [plan](../plan.md) or the design reports, those pages win. One example: drafts are not kept in the database ([data.md](../design/data.md), section 4).

Research notes. Written 22 December 2026.

How to read these notes:

- "Read" means I opened the page or document. "Search only" means I saw a search summary and did not open the page.
- "My reading" and "my suggestion" mark my own judgement. They are not in the source.
- Web pages were fetched on 22 December 2026. The date after a source is its own date, when it shows one.
- Section 11 comes from reading the CARLOS source at commit `5445fef761` of `main`. On `release/2026.08` at `32c5f4f151` the same code stands 3 or 4 lines lower in `SearchDrug3.jsp`, 14 lines higher at the end of `ListDrugs.jsp`, and at line 54 of `encounter-rx-allergies.jspf`. I did not run the page.
- Nothing here is legal advice.

Contents: 1 Main points. 2 WCAG 2.2 AA on this page. 3 ARIA patterns. 4 Canadian law. 5 Keyboard. 6 Confirm or undo.
7 Drafts and timeouts. 8 Panel, dialog or popup. 9 Density. 10 Screens. 11 The page today. 12 Evidence about people.
13 What tools can check. 14 Ideas. 15 Gaps. 16 Checklist.

---

## 1. Main points

1. **Aim for WCAG 2.2 level AA.** It is the current W3C standard and it is also ISO/IEC 40500:2025. It covers
   everything Ontario (2.0) and Manitoba (2.1) ask for, except old rule 4.1.1, which W3C removed.
2. **Most Canadian web accessibility law does not reach a private clinic's staff screens. Manitoba may.** Its rule
   covers any "web application" of any organization with one or more employees. See section 4.
3. **Human rights law applies too.** A clinic must accommodate staff with disabilities up to undue hardship. I read the
   Ontario and BC sources. Other provinces have similar laws (my knowledge). A 2025 Ontario decision went against an
   employer that turned away a blind applicant because its client's software did not work with a screen reader.
4. **Undo first, one review step before Save and Print, and few confirmations.** WCAG 3.3.4 needs one of: reversible,
   checked, or confirmed. It does not ask for a confirmation on every save.
5. **Colour is never the only signal.** Use a word and an icon as well.
6. **Focus and status messages are the hard part.** Tools cannot check most of it. Script it and test it with people.
7. **Keep shortcuts few.** The published Chrome, Edge and Windows lists leave only Ctrl+Q free among Ctrl+letter keys.
8. **Design for a small window.** A 1366x768 screen at 125 percent scaling is about 1093x614 CSS pixels.
9. **The axe tool leaves its only WCAG 2.2 rule (target size) off by default.** The project's own scan does not run it.
10. **The page today gets several safety points right.** Its main accessibility gaps are: card buttons that Tab skips,
    details that show only on mouse hover, warnings that a screen reader is not told about, and pale or red text on
    small letters. See section 11.

---

## 2. WCAG 2.2 AA on a prescribing page

Main source: [WCAG 2.2](https://www.w3.org/TR/WCAG22/), W3C Recommendation, 12 December 2024. Read.
"Understanding" pages are W3C explanations. They are not part of the standard, but they show how W3C reads it.

Also useful:

- WCAG 2.2 was approved as ISO/IEC 40500:2025.
  [W3C press release](https://www.w3.org/press-releases/2025/wcag22-iso-pas/), 21 October 2025. Read.
- [WCAG 3.0](https://www.w3.org/TR/wcag-3.0/) is a Working Draft of 10 September 2026. W3C says it "still has several
  years of work". Do not design to it yet. Read.
- Conformance is for whole pages, at every screen size, and for every page of a process (WCAG section 5). A review step,
  a print preview and a pharmacy picker are all part of the prescribing process (my reading).

### 2.1 Seeing

| Rule | What it says | What to do here |
| --- | --- | --- |
| 1.4.3 Contrast (AA) | Text needs 4.5:1. Large text (18 pt, or 14 pt bold) needs 3:1. Values are not rounded. | Check hint text, placeholder text, "expired" and "expiring" colours, and coloured chips. |
| 1.4.11 Non-text contrast (AA) | 3:1 for the parts and states you need to see to use a control. | Field borders, checkbox edges, the focus ring, the selected row, severity icons. |
| 1.4.1 Use of colour (A) | Colour is not the only way to show information. | Severity, expired, long-term, stopped, inactive and "required" each need a word or an icon. |
| 1.4.4 Resize text (AA) | Text can grow to 200 percent with nothing lost. | Test every step from 100 to 200 percent, not only 200. |
| 1.4.10 Reflow (AA) | At 320 CSS pixels wide, no scrolling in two directions, except for parts that need a two-dimensional layout. | Cards and search become one column. Only the medication table may scroll sideways, in its own box. |
| 1.4.12 Text spacing (AA) | Nothing is lost when the user sets line height 1.5, paragraph spacing 2, letter spacing 0.12 and word spacing 0.16 (times the font size). | No fixed heights on chips, buttons and table rows. |
| 1.4.13 Hover or focus content (AA) | It can be dismissed, hovered over, and it stays. | A drug-info preview must also open on focus, close on Escape, and not vanish when the pointer moves onto it. |
| 1.3.4 Orientation (AA) | Do not lock to portrait or landscape. | Support portrait monitors and tablets. |

Details from the W3C explanations (all read):

- **Reflow exception is narrow.** It covers only the part that needs two dimensions. Headings, search fields and paging
  around a table are not covered. Text inside each cell must still wrap. W3C advises a separate scroll box for the table.
  320 CSS pixels is a 1280 pixel window at 400 percent. A half-screen window of 960 pixels gets there at 300 percent.
  [Reflow](https://www.w3.org/WAI/WCAG22/Understanding/reflow.html), 4 October 2026.
- **Colour.** Where a user must recognise a certain colour (red for wrong, green for right), another sign is needed even
  if the contrast between the colours is high.
  [Use of Color](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html), 16 November 2026.
- **Cut-off text in a cell** is acceptable if the full text is available on focus or activation, and the page shows that
  it is. [Resize Text](https://www.w3.org/WAI/WCAG22/Understanding/resize-text.html), 6 September 2026.
- **Placeholder text** needs the full 4.5:1.
  [Contrast (Minimum)](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html), 16 November 2026.
- **`title` tooltips** are outside rule 1.4.13, but they are not a safe place for clinical facts: a keyboard or touch
  user may never see them (my reading).
  [Content on Hover or Focus](https://www.w3.org/WAI/WCAG22/Understanding/content-on-hover-or-focus.html), 12 July 2026.

### 2.2 Operating

| Rule | What it says | What to do here |
| --- | --- | --- |
| 2.1.1 Keyboard (A) | Everything works from a keyboard. Freehand drawing is the exception. | Every card button is reachable with Tab. A drawn signature needs a stored or typed option too (my suggestion). |
| 2.1.2 No keyboard trap (A) | Focus can always move away. | Escape closes the list, the panel and the dialog. |
| 2.1.4 Character key shortcuts (A) | A one-character shortcut can be turned off, can be changed to use Ctrl or Alt, or works only when its control has focus. | No single-letter shortcuts by default. |
| 2.2.1 Timing adjustable (A) | A time limit can be turned off, set to ten times the default, or extended: a warning, at least 20 seconds to act, at least ten times. | Session timeout, disappearing messages, windows that close themselves. |
| 2.4.3 Focus order (A) | Focus order keeps meaning. | See the focus table in section 3.7. |
| 2.4.7 Focus visible (AA) | The keyboard focus can be seen. | A clear ring. Never remove the outline. |
| 2.4.11 Focus not obscured (AA, new in 2.2) | The focused control is not fully hidden by other content. | Sticky patient banner, sticky action bar, open suggestion list, open side panel. |
| 2.5.2 Pointer cancellation (A) | Actions do not fire on press down, or can be cancelled. | Act on click. |
| 2.5.3 Label in name (A) | The spoken name includes the visible words. | "Remove" stays inside "Remove metformin 500 mg". |
| 2.5.7 Dragging (AA, new in 2.2) | Anything done by dragging can be done with single clicks. | "Move up" and "Move down" buttons beside any drag handle. |
| 2.5.8 Target size (AA, new in 2.2) | Targets are at least 24 by 24 CSS pixels, or spaced so that 24 pixel circles do not touch. Exceptions: an equal control on the page, links in a sentence, browser controls, essential. | Card icons, row actions, suggestion rows, chips with a close button. |

Details (all read):

- **Zoom does not help target size.** The size is in CSS pixels, so 200 percent zoom does not change a 16 pixel icon.
  Stacked 18 pixel menu items fail. 20 by 20 pixel targets with a 4 pixel gap pass.
  [Target Size (Minimum)](https://www.w3.org/WAI/WCAG22/Understanding/target-size-minimum.html), 16 November 2026.
- **Sticky bars are the usual cause of hidden focus.** W3C suggests scroll padding, or panels that push the page instead
  of covering it. [Focus Not Obscured](https://www.w3.org/WAI/WCAG22/Understanding/focus-not-obscured-minimum.html),
  15 June 2026. How to do it: [technique C43](https://www.w3.org/WAI/WCAG22/Techniques/css/C43), 25 September 2025.
- **Un-stick bars when the window is short.** On zoom, a sticky bar can fill the screen.
  [Technique C34](https://www.w3.org/WAI/WCAG22/Techniques/css/C34), 12 January 2026.
- **Dragging:** a keyboard option alone does not meet 2.5.7. It must also work with simple clicks.
  [Dragging Movements](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html), 10 August 2026.
- **Shift plus a letter or "?" is still a character shortcut.** So is a sequence such as G then A.
  [Character Key Shortcuts](https://www.w3.org/WAI/WCAG22/Understanding/character-key-shortcuts.html), 4 October 2026.

### 2.3 Understanding and recovering from mistakes

| Rule | What it says | What to do here |
| --- | --- | --- |
| 3.2.1, 3.2.2 On focus, on input (A) | Moving focus or changing a value does not cause a surprise change. | Choosing a route or pharmacy does not submit, open a window or move focus. |
| 3.2.4 Consistent identification (AA) | The same function has the same name everywhere. | One word for "stop", one for "delete", one for "remove from this list". |
| 3.2.6 Consistent help (A, new in 2.2) | Help that repeats on several pages stays in the same order. | Help link in the same place on all Rx pages. |
| 3.3.1 Error identification (A) | The field in error is named and the error is described in text. | A red border alone is not enough. |
| 3.3.2 Labels (A) | Fields have labels or instructions. | Every field on every card, not placeholder text only. |
| 3.3.3 Error suggestion (AA) | Suggest a fix if you know one. | "Enter a whole number, for example 30". |
| 3.3.4 Error prevention (AA) | For legal commitments, money, or changing and deleting stored data: reversible, checked, or confirmed. One is enough. | See section 6. |
| 3.3.7 Redundant entry (A, new in 2.2) | Do not ask twice for the same thing in one process. | Carry pharmacy, reason and duration forward, or let the user pick them. |
| 3.3.8 Accessible authentication (AA, new in 2.2) | No memory test at login unless there is help, such as paste or a password manager. | A re-login or signing PIN box accepts paste (my reading). |

Details (all read):

- **Not every save needs a confirmation.** W3C: "It is not the intent to require a confirmation for each save command or
  the simple creation or editing of documents, records or other data."
  [Error Prevention](https://www.w3.org/WAI/WCAG22/Understanding/error-prevention-legal-financial-data.html),
  16 September 2025.
- **Tell the user when the software changes a value.** If the code changes an out-of-range value by itself, the user must
  be told. This fits quantity and duration calculations.
  [Error Identification](https://www.w3.org/WAI/WCAG22/Understanding/error-identification.html), 2 November 2026.
- **Does 3.3.4 apply to a prescription?** My reading is yes. Saving changes stored patient data, and a signed
  prescription has legal effect. W3C does not name prescriptions.

### 2.4 Working with assistive technology

| Rule | What it says | What to do here |
| --- | --- | --- |
| 4.1.2 Name, role, value (A) | Software can read each control's name, type and state. | Search list, toggles, severity chips, "More" button state. |
| 4.1.3 Status messages (AA) | Status text reaches assistive technology without moving focus. | "8 results", "Metformin added", "Quantity changed to 60". |
| 1.3.1 Info and relationships (A) | Structure shown visually is also in the code. | Each card is a named group. The table has real header cells. |

- W3C examples of status messages include "18 results returned", "Searching..." and "5 errors on page". The list of
  results is not itself a status message. W3C also warns against an app that is too "chatty".
  [Status Messages](https://www.w3.org/WAI/WCAG22/Understanding/status-messages.html), 4 October 2026. Read.

---

## 3. ARIA patterns

Source: W3C [ARIA Authoring Practices Guide](https://www.w3.org/WAI/ARIA/apg/patterns/) (APG). Read. It is advice, not a
standard. Its own first rule: ["No ARIA is better than Bad ARIA"](https://www.w3.org/WAI/ARIA/apg/practices/read-me-first/).
Use plain HTML controls first.

### 3.1 Drug search: combobox with a listbox popup

Sources: [combobox pattern](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/),
[list example](https://www.w3.org/WAI/ARIA/apg/patterns/combobox/examples/combobox-autocomplete-list/) (12 August 2025),
[WAI-ARIA 1.2](https://www.w3.org/TR/wai-aria-1.2/) (6 June 2023). Read.

- `role="combobox"` goes on the input itself. It must have `aria-expanded` and `aria-controls`. The older ARIA 1.1
  shape, with the role on a wrapper, no longer conforms.
- Keyboard focus stays in the input. `aria-activedescendant` points to the highlighted option.
- Down and Up move in the list. Escape closes it. Alt+Down opens it without moving into it.
- Do not capture normal typing keys (Home, End, arrows left and right, delete, copy, paste).
- The list is not a Tab stop. The script must scroll the highlighted option into view.
- **Use "list autocomplete with manual selection".** Nothing is chosen until the user moves to it. The "automatic" type
  makes the first suggestion the value when the user leaves the box. That is not safe for drugs (my reading).
- Enter on a highlighted option may add it to a list and clear the box. APG gives that as an allowed default action. It
  matches adding a drug card.
- **Enter with nothing highlighted must add nothing** (my rule).
- A grid popup allows real columns (name, strength, form), but it adds a second direction of movement. Start with one
  line of text per option (my suggestion).

Example, in my own words and code:

```html
<label for="drug-search">Drug search</label>
<input id="drug-search" role="combobox" type="text" autocomplete="off"
       aria-autocomplete="list" aria-expanded="false" aria-controls="drug-options">
<ul id="drug-options" role="listbox" aria-label="Matching drugs" hidden></ul>
<!-- each result: <li role="option" id="opt-3" aria-selected="false">...</li> -->
<p id="rx-status" role="status" aria-atomic="true"></p>
<div id="rx-alert" role="alert"></div>
```

### 3.2 Dialogs

- [Modal dialog](https://www.w3.org/WAI/ARIA/apg/patterns/dialog-modal/): focus moves in, Tab stays inside, Escape
  closes, focus returns to the button that opened it or to the next sensible place. Show a close or cancel button.
- For a last step that is hard to reverse, put the first focus on the least destructive button.
- [Alert dialog](https://www.w3.org/WAI/ARIA/apg/patterns/alertdialog/): a modal with a short message that needs an answer.
- Use the HTML [`dialog` element](https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Elements/dialog) with
  `showModal()`. The browser then handles Escape, focus and the inert background. MDN, 10 November 2026. Read.

### 3.3 "More" on a card: disclosure

- [Disclosure](https://www.w3.org/WAI/ARIA/apg/patterns/disclosure/): a real button with `aria-expanded` set to true or
  false. Enter and Space toggle it.

### 3.4 Tabs

- [Tabs](https://www.w3.org/WAI/ARIA/apg/patterns/tabs/): arrow keys move between tabs. Tab moves into the panel. Open a
  tab on focus only if its content appears with no noticeable delay.
- Do not hide allergies or alerts behind a tab (my rule).

### 3.5 Toolbar

- [Toolbar](https://www.w3.org/WAI/ARIA/apg/patterns/toolbar/): use it only for 3 or more controls. It is one Tab stop,
  with arrow keys inside. Fine for card actions, but plain buttons are simpler and more familiar (my view).

### 3.6 Medication list: table, not grid

- [Table](https://www.w3.org/WAI/ARIA/apg/patterns/table/): static. Each button or link in it is its own Tab stop. APG
  strongly prefers the HTML `table` element.
- [Grid](https://www.w3.org/WAI/ARIA/apg/patterns/grid/): one Tab stop, arrow keys inside. The author must manage focus.
  Screen readers switch to application mode, so users "may unknowingly overlook" text that cannot take focus.
- **Choose the table.** Cut the number of Tab stops by using one "Actions" button per row (my suggestion).
- Use `caption`, `th scope="col"`, and the drug name as `th scope="row"`.

### 3.7 Status, alert and focus

- [`status`](https://www.w3.org/TR/wai-aria-1.2/) waits its turn. [`alert`](https://www.w3.org/WAI/ARIA/apg/patterns/alert/)
  interrupts. Neither takes focus. Alerts should not vanish by themselves. Frequent interruption harms users.
- Alerts already on the page when it loads are not read out by most screen readers. For patient allergies, use a heading
  and normal text near the top, not an alert (my reading).
- Put one status region and one alert region on the page from the start. Then change their text. Add `aria-atomic="true"`
  to the status region, because some software does not assume it.
  [Technique ARIA22](https://www.w3.org/WAI/WCAG22/Techniques/aria/ARIA22), 12 January 2026. Read.

What to announce (my suggestion):

| Event | Region | Example |
| --- | --- | --- |
| Results arrive | status | "8 drugs match metf" |
| No results | status | "No drug matches metfx" |
| Drug added | none; focus moves to the new card | the card name is read: "Metformin 500 mg tablet, drug 2 of 2" |
| Quantity recalculated | status | "Quantity changed to 60" |
| Drug removed | status, with an Undo button that stays | "Metformin removed. Undo" |
| Severe interaction found | alert | "Severe interaction: warfarin and ibuprofen. Review before saving." |
| Draft saved | visible text only | "Draft saved 10:42" (too chatty to read each time) |
| Draft not saved | alert | "Draft not saved. Check the connection." |
| Save refused | focus moves to the error summary | "3 problems. Metformin: enter a quantity." |

Where focus goes (my suggestion, from the APG rules):

| Action | Focus goes to |
| --- | --- |
| Choose a drug | First field of the new card (the page already does this) |
| Remove a card | Undo button, or the next card, or the search box |
| Close a panel or dialog | The button that opened it |
| Save refused | Error summary, then each link goes to its field |
| Saved | Heading of the result page |

### 3.8 Error summary

- UK government design system: show a summary at the top, move focus to it, link each error to its field, and use the
  same words beside the field.
  [GOV.UK error summary](https://design-system.service.gov.uk/components/error-summary/). Read. No date shown.
  [NHS version](https://service-manual.nhs.uk/design-system/components/error-summary), November 2025. Read.

### 3.9 Does it work in real screen readers?

W3C's ARIA-AT project publishes test results. These reports are marked "Unapproved": the tests are still candidates.
Read through the embed pages on 22 December 2026. Each number is the share of must-have behaviours that passed. The
version is in brackets.

| Pattern | JAWS + Chrome | NVDA + Chrome | VoiceOver + Safari |
| --- | --- | --- | --- |
| [Alert](https://aria-at.w3.org/embed/reports/apg/alert) | 100% (2025) | 100% (2023.3) | 100% (macOS 14) |
| [Modal dialog](https://aria-at.w3.org/embed/reports/apg/modal-dialog) | 100% (2025) | 94% (2024.1) | 81% (macOS 15) |
| [Tabs, manual](https://aria-at.w3.org/embed/reports/apg/tabs-manual-activation) | 100% (2025) | 95% (2025.3) | 66% (macOS 15) |
| [Disclosure menu](https://aria-at.w3.org/embed/reports/apg/disclosure-navigation) | 98% (2024) | 98% (2023.3) | 89% (macOS 14) |
| Combobox | no data under the names I tried | | |

So test the drug search by hand with NVDA and JAWS. APG says the same about its example: testing with assistive
technology "is essential before considering use in production systems".

### 3.10 The toolkit the project already uses (Bootstrap 5.3)

- Some of its default colours "may lead to insufficient color contrast". Check buttons, alerts and error colours.
  [Accessibility page](https://getbootstrap.com/docs/5.3/getting-started/accessibility/). Read. No date shown.
- Its toasts hide by themselves unless `autohide: false` is set. Its own advice is not to put buttons in toasts that hide
  themselves. So do not use the default toast for Undo or for a warning.
  [Toasts](https://getbootstrap.com/docs/5.3/components/toasts/). Read.
- Its drop-downs do not add menu roles. That suits a simple "Actions" list of buttons.
  [Dropdowns](https://getbootstrap.com/docs/5.3/components/dropdowns/). Read.
- Its tooltips should go only on controls that take focus.
  [Tooltips](https://getbootstrap.com/docs/5.3/components/tooltips/). Read.

---

## 4. Canadian law

Question: what does the law ask of a private clinic and the software its staff use?

**Short answer.** I found no rule in Ontario, British Columbia, Nova Scotia or federal law that sets a WCAG level for
staff-only screens in a private clinic. Manitoba's rule may. Human rights law still applies.

| Place | Rule | Does it reach staff EMR screens in a private clinic? |
| --- | --- | --- |
| Ontario | Public **internet** sites of organizations with 50 or more employees: WCAG 2.0 AA. **Intranet** only for the Government of Ontario and the Legislative Assembly. | No WCAG duty found. |
| Ontario | Accessible formats on request, for all organizations. Employers must also provide accessible workplace information to an employee who asks. | Yes, on request. |
| Manitoba | New or significantly updated web applications: WCAG 2.1 AA, for any organization with one or more employees, since 1 May 2025. | **Possibly. Get legal advice.** |
| British Columbia | The Act's duties fall on government and listed public bodies. No technical web standard in force. | No. Health authorities are listed. |
| Nova Scotia | Information and communication standard expected 2028-29. | Not yet. |
| Quebec | Web standard aimed at public bodies. | Search only. Not checked. |
| Federal | Government and federally regulated employers with 100 or more employees. | No, if the clinic is provincially regulated (my reading). |
| All | Duty to accommodate disability, to the point of undue hardship. Read for Ontario and BC. | Yes. |

### 4.1 Ontario

- [O. Reg. 191/11](https://www.ontario.ca/laws/regulation/110191), consolidation from 30 March 2026. Read.
  - s. 2: "large organization" means 50 or more employees in Ontario.
  - s. 14(2) and (4): public internet websites and web content of large organizations and listed public bodies must meet
    WCAG 2.0 AA (since 1 January 2021), except live captions and audio description.
  - s. 14(3): intranet sites are covered only for the Government of Ontario and the Legislative Assembly.
  - s. 14(5): it covers web applications the organization controls directly, or by a contract that allows changes.
  - s. 14(7): an "internet website" is one the public can reach. Intranet and extranet are "internal".
  - s. 12: accessible formats on request, at no more than the regular cost. Small organizations are included.
  - s. 26: every employer consults an employee with a disability who asks, and provides accessible formats for the
    information needed for the job.
  - s. 5: purchasing duties bind government and listed public bodies. Every public hospital is listed.
- The province's own guide says internal sites do not have to meet WCAG 2.0, but the organization must work with a person
  who asks for an accessible format.
  [How to make websites accessible](https://www.ontario.ca/page/how-make-websites-accessible), 21 September 2026. Read.
- The 2026 change, [O. Reg. 69/26](https://www.ontario.ca/laws/regulation/r26069) (filed 27 March 2026), does not touch
  the web rule. Read.
- Review committees sent recommendations between 2018 and 2025. The Ontario Human Rights Commission says they "have not
  yet resulted in proposed amendments".
  [Annual report 2025-2026](https://www.ohrc.on.ca/en/annual-report-2025-2026/health_and_well-being_ar_2025_2026). Read.
- Patient-facing virtual care is different. Ontario Health says public websites, including virtual care solutions, must
  meet WCAG 2.0 AA, and it asks vendors for a conformance report.
  [Virtual visits accessibility](https://www.ontariohealth.ca/digital/standards/virtual-visits/accessibility),
  4 June 2026. Read. This matters if a patient portal shows prescriptions.
- **Ontario EMR certification has no accessibility requirement.** I searched the full text of the current
  [Primary Care Baseline requirements](https://www.ontariomd.ca/emr-certification/library/specifications) (package 5.5,
  document version 1.7, 20 March 2026). There is no match for "accessib", "WCAG", "AODA", "keyboard" or "disabilit". One
  guideline, for a lab graph, says that mouse hovering or tool tips do "not meet the requirement". Read.

### 4.2 Manitoba

- [Manitoba Regulation 47/2022](https://web2.gov.mb.ca/laws/regs/current/047-2022.php?lang=en), registered 22 April 2022,
  amended by M.R. 123/2023. The page says it is current to 22 December 2026. Read.
  - s. 2(c): from three years after it came into force (1 May 2025), it applies to any other organization under the Act
    "that has one or more employees in Manitoba".
  - s. 8(1): "An organization's web application must meet or exceed the standards set out in WCAG 2.1 Level AA if it is
    published or receives a significant update on or after the day this regulation applies to the organization."
  - s. 8(3): a "web application" is "a software application that is run on a web server and accessed by a user through a
    web browser". A significant update changes "functionality, user base or purpose".
  - s. 8(2) exceptions: not technically feasible, technology not readily available, undue hardship, or the organization
    "does not have direct control over the web application".
  - s. 5: tell the public **and employees** that accessible formats are available.
  - s. 4(1)(d): train the people who buy information technology.
- The Act: an "organization" is any public or private sector organization, including partnerships and sole
  proprietorships. The largest fine is $250,000.
  [Accessibility for Manitobans Act](https://web2.gov.mb.ca/laws/statutes/ccsm/a001-7.php). Read.
- The province's [handbook](https://accessibilitymb.ca/resources/ic-standard/general/ic-standard-handbook.pdf)
  (October 2025) says web applications are used to "communicate with customers, sell products and improve work processes".
  It tells organizations to keep a record if they use an exception. Read.
- The [fact sheet](https://accessibilitymb.ca/resources/ic-standard/general/fact-sheet-accessible-ic-standard.pdf) and a
  [law firm summary](https://www.mltaikins.com/insights/new-manitoba-accessibility-requirements-for-private-businesses-non-profits-how-to-comply-by-may-2025/)
  (1 April 2025) repeat the web application rule. Neither says whether staff-only software is in or out. Read.
- **My reading.** The words of s. 8 are not limited to public sites. A new Rx page looks like a "significant update". A
  clinic that hosts open-source software itself may find it hard to say it has no direct control. This needs a lawyer.

### 4.3 British Columbia

- [Accessible British Columbia Act](https://www.bclaws.gov.bc.ca/civix/document/id/complete/statreg/21019), current to
  15 December 2026. Duties apply to government and prescribed organizations. Sections 21 to 27 are not in force. Read.
- [B.C. Reg. 105/2022](https://www.bclaws.gov.bc.ca/civix/document/id/complete/statreg/105_2022), amended 30 June 2026.
  It lists health authorities. It does not list private practices. Read.
- The [standards page](https://www2.gov.bc.ca/gov/content/governments/about-the-bc-government/initiatives/accessibility/standards)
  (18 September 2026) shows no technical web standard in force. Read.
- Employers must show they could not accommodate without undue hardship.
  [BC Human Rights Tribunal, leading cases](https://www.bchrt.bc.ca/law-library/leading-cases/employment/). Read.

### 4.4 Federal

- The [Accessible Canada Act](https://www.parl.ca/DocumentViewer/en/42-1/bill/C-81/royal-assent) covers matters within
  Parliament's authority. Read.
- New digital rules ([SOR/2025-255](https://gazette.gc.ca/rp-pr/p2/2025/2025-12-17/html/sor-dors255-eng.html), published
  17 December 2025) cover federal public bodies and federally regulated private employers with 100 or more employees.
  New web pages for the public **or for employees** must follow the national standard from 5 December 2027 (public sector)
  or 5 December 2028 (private). Some buyers must also check what they purchase from 5 December 2028.
  [Government summary](https://www.canada.ca/en/employment-social-development/programs/accessible-canada/regulations-summary-act/amendment.html),
  6 January 2026. Read. This could matter if a federal body runs a clinic with this software (my reading).
- The national standard is CAN/ASC-EN 301 549:2024. It is identical to the European EN 301 549:2021. ASC calls it
  voluntary. [ASC news](https://accessible.canada.ca/news/accessibility-standards-canada-adopts-globally-recognized-accessibility-standard-ict-products),
  31 May 2024. Read.

### 4.5 Nova Scotia

- "Expected in 2028-29."
  [Information and Communication Accessibility Standard](https://novascotia.ca/accessibility/information-communication/). Read.

### 4.6 Human rights

- Ontario: the duty to accommodate goes to the point of undue hardship.
  [OHRC policy, section 8](https://www.ohrc.on.ca/en/policy-ableism-and-discrimination-based-disability/8-duty-accommodate). Read.
- The Ontario [Human Rights Code](https://www.ontario.ca/laws/statute/90h19), s. 47(2), comes first over other Ontario
  Acts and regulations unless they say otherwise. Read. The OHRC says that following a building code is not a defence to
  a complaint. So meeting a web standard would probably not be a full defence either (my reading).
- **Human Rights Tribunal of Ontario, 2025 HRTO 2599** (17 October 2025). A blind applicant was turned away because
  the client's software did not work with screen readers. The employer failed both parts of the duty. The tribunal awarded
  $20,000 plus lost wages. It accepted that proper testing needs automated tests **and** tests by users.
  Read. It is not a health care case.

### 4.7 Europe

- EN 301 549 V4.1.1 was published on 2 September 2026. It moves the web baseline from WCAG 2.1 to 2.2. It gains EU legal
  effect only when it is cited in the Official Journal.
  [National Disability Authority, Ireland](https://nda.ie/news/en301549-published). Read. It does not bind Canadian
  clinics. It is relevant only because Canada's national standard adopts this European one. I could not confirm the
  citation. Search summaries give three different dates: 30 November 2026, 16 December 2026 and 22 January 2027
  (search only).

**What this means for the plan.** Choose WCAG 2.2 AA because it is right for staff and patients, and because it covers
Manitoba. Publish a short, honest conformance report, so clinics can answer a request or keep a Manitoba record.

---

## 5. Keyboard first

### 5.1 Rules

- Shortcuts add to normal keyboard use. They never replace it.
  [APG keyboard practice](https://www.w3.org/WAI/ARIA/apg/practices/keyboard-interface/). Read.
- APG says to avoid: any modifier with Tab, Enter, Space or Escape; the Windows or Command key; Alt with a function key;
  Caps Lock, Insert or Scroll Lock with anything; Control+Option on a Mac; and the browser's address, refresh, bookmark,
  history and find keys.
- APG accepts a deliberate clash when the page's function is similar and used often, and the browser's is rare. Its
  example is Save. So Ctrl+S for "save" is defensible.
- Ctrl+Alt is the same as AltGr on many keyboards, and types characters. A Microsoft developer blog advises against using it
  for shortcuts. [Post](https://devblogs.microsoft.com/oldnewthing/20040329-00/?p=40003), 29 March 2004. Read. Canadian
  French keyboards use AltGr for some everyday characters (my knowledge). Microsoft's layout pages for
  [Canadian French](https://learn.microsoft.com/en-us/globalization/keyboards/kbdca) and
  [Canadian Multilingual Standard](https://learn.microsoft.com/en-us/globalization/keyboards/kbdcan) are interactive
  pictures, so I could not read the key maps. Check them with a real keyboard.
- `accesskey` is generally advised against. The keys differ by browser and clash with other software.
  [MDN](https://developer.mozilla.org/en-US/docs/Web/HTML/Reference/Global_attributes/accesskey), 17 April 2026;
  [WebAIM](https://webaim.org/techniques/keyboard/accesskey), 10 November 2020. Read.
- `aria-keyshortcuts` only tells assistive technology about a shortcut. It does not create one.
  [MDN](https://developer.mozilla.org/en-US/docs/Web/Accessibility/ARIA/Reference/Attributes/aria-keyshortcuts),
  16 November 2026. Read.
- Screen readers use single letters to jump around a page (H for heading, T for table, and others). They swallow those
  keys before the page sees them. [NVDA guide](https://download.nvaccess.org/documentation/userGuide.html);
  [WebAIM on JAWS](https://webaim.org/resources/shortcuts/jaws), 23 December 2020. Read.

### 5.2 Which keys are free?

I matched three published lists: [Chrome](https://support.google.com/chrome/answer/157179),
[Edge](https://support.microsoft.com/en-us/edge/keyboard-shortcuts-in-microsoft-edge) and
[Windows](https://support.microsoft.com/en-us/accessibility/windows/keyboard-shortcuts-in-windows). Read. No dates shown.

| Keys | Letters on none of the three lists | Notes |
| --- | --- | --- |
| Ctrl + letter | Q only | No safe choices, apart from a deliberate match such as Ctrl+S. |
| Ctrl + Shift + letter | A C F H Q S X Z | The lists are not complete. Browsers use some of these for developer tools and other features (my knowledge). |
| Alt + letter | all but A D E F P | Firefox menus use Alt + letter (my knowledge). I could not open the Firefox list. |

This is a filter, not a guarantee. Test each key on clinic computers, with NVDA and JAWS, and with a French keyboard.

### 5.3 A small set (my suggestion)

- Normal keys first: Tab, Shift+Tab, Enter, Space, Escape, and arrows inside the search list.
- After a drug is added, focus lands on its directions box. The page already does this.
- Ctrl+S for save, as a deliberate match.
- At most five others: go to search, go to the next card, open review, open help, undo. Use Alt + letter as a start.
- Every shortcut has a visible button that shows the keys. One switch turns them all off. Users can change them.
- Enter in the directions box opens Special Instructions today. Keep it, or change it for everyone with notice. Expert
  hands know it.
- Skip links at the top: "Go to drug search", "Go to medication list".

---

## 6. Confirm or undo

### 6.1 What the sources say

- WCAG 3.3.4 gives three choices: reversible, checked, or confirmed. One is enough. W3C techniques:
  [review and correct before the final step (G98)](https://www.w3.org/WAI/WCAG22/Techniques/general/G98);
  [recover deleted items (G99)](https://www.w3.org/WAI/WCAG22/Techniques/general/G99);
  [a confirm checkbox that starts empty (G155)](https://www.w3.org/WAI/WCAG22/Techniques/general/G155). Read.
- Confirm only serious or irreversible actions. Do not confirm routine ones, or people stop reading. Say what will
  happen. Label the buttons with the outcome, not Yes and No.
  [Nielsen Norman Group](https://www.nngroup.com/articles/confirmation-dialog/), 18 February 2018, reviewed 7 August 2026.
  Read.
- Microsoft: users dismiss frequent confirmations without reading. Better: prevent the mistake, separate dangerous
  commands, offer undo, and give feedback. Undo alone is not enough if users do not notice the mistake. Do not confirm
  when a user abandons a task.
  [Confirmations](https://learn.microsoft.com/en-us/windows/win32/uxguide/mess-confirm), 26 August 2021. Read.

### 6.2 Evidence from ordering systems

- Trial of 901,776 order sessions by 4,028 providers (December 2010 to June 2011, hospitals). A one-click "is this the
  right patient" box cut retract-and-reorder events by 16 percent (OR 0.84, 95% CI 0.72 to 0.98) and added 0.5 seconds.
  Retyping initials, gender and age cut them by 41 percent (OR 0.60, 0.50 to 0.71) and added 6.6 seconds.
  [Adelman 2013](https://pmc.ncbi.nlm.nih.gov/articles/PMC3638184/). Read. So a quick click helps a little. Real
  re-entry helps more and costs time, every time.
- Trial of 3,356 clinicians: limiting users to one open record, instead of up to four, made no significant difference to
  wrong-patient orders. [AHRQ PSNet summary](https://psnet.ahrq.gov/issue/effect-restriction-number-concurrently-open-records-electronic-health-record-wrong-patient),
  29 May 2019. I read the summary only, not the paper.
- Usability test, 32 clinicians, 8 primary care cases: a prototype that starts from the reason for the drug needed about
  18 to 20 clicks against 38 to 47 in two commercial systems. 7 of 128 orders had an error, against 38 of 128.
  [JAMA Network Open 2019](https://pmc.ncbi.nlm.nih.gov/articles/PMC6450312/). Read. Small, simulated, 2017.

### 6.3 Which protection for which action (my suggestion)

| Action | Protection | Why |
| --- | --- | --- |
| Remove a staged card | Undo, no question | Easy to reverse |
| Clear all staged cards | Undo that brings them all back | Same |
| Change to a drug typed by hand | A mark that stays on the card and is repeated in the review step. The card already shows "Interactions not checked". Keep that. | A one-time question is forgotten. The risk lasts. |
| Save, or Save and Print | One review step: patient, each drug in full, open alerts, pharmacy | WCAG 3.3.4 "checked" |
| Stop a saved drug | Small form that asks for the reason. That is the check. Allow reversal. | It already needs an answer |
| Delete a saved prescription | Confirm, with named buttons. Keep a record and allow restore. | It may already be printed |
| Fax or send | Show the recipient and number in the review step. No undo is possible. | It cannot be recalled |
| Leave with staged drugs | No question. The draft is kept. | Microsoft: do not confirm abandoning a task |

Review step rules: show the patient's name, birth date and sex at the top. Put first focus on "Go back and edit" or on the
heading, not on "Print". Name the button "Save and print 3 prescriptions".

---

## 7. Drafts and timeouts

### 7.1 What the sources say

- Keep user data for at least 20 hours of inactivity. W3C calls that the best way to meet its AAA timeout rule.
  [Timeouts](https://www.w3.org/WAI/WCAG22/Understanding/timeouts.html), 6 September 2026. Read.
- After logging in again, the user should be able to go on without losing data (AAA).
  [Re-authenticating](https://www.w3.org/WAI/WCAG22/Understanding/re-authenticating.html), 17 November 2025. Read.
- A security timeout still counts as a time limit under rule 2.2.1. Short-lived login codes may be exempt.
  [Timing Adjustable](https://www.w3.org/WAI/WCAG22/Understanding/timing-adjustable.html), 10 August 2026. Read.
- A message that disappears after 5 seconds is acceptable only if the same information is available elsewhere. Same page.
- Do not put sensitive data in browser local storage. A person at the computer can read it, and one script flaw can steal
  all of it.
  [OWASP HTML5 cheat sheet](https://cheatsheetseries.owasp.org/cheatsheets/HTML5_Security_Cheat_Sheet.html). Read.
- The "leave this page?" event is not reliable and shows only the browser's own text. Save when the page becomes hidden.
  [MDN beforeunload](https://developer.mozilla.org/en-US/docs/Web/API/Window/beforeunload_event), 26 October 2026. Read.

### 7.2 What happens today (from source)

- Staged drugs are kept on the server, in the login session, one list per patient. Closing and reopening the Rx window
  keeps them. Two patients can be open at once without mixing (`docs/rx-per-patient-session-state.md`).
- They do not outlive the session (my reading: they are a session attribute).
- The inactivity limit is 60 minutes unless the clinic changes it (`docs/session-management-and-logout-broadcast.md`).
- I found no warning before it. When the session ends, a message covers the page, the browser goes to the login page
  after half a second, and the script tries to close the window (`share/javascript/logoutBroadcast.js`).

### 7.3 Draft rules (my suggestion)

1. Keep the staged list in the database, not only in the login session. Tie it to the patient and the provider.
2. Save when a field changes, a moment after typing stops, and when the page becomes hidden. The page already sends each
   changed field to the server.
3. Show "Draft saved 10:42" as plain text. Raise an alert only when saving fails.
4. Show clearly that a draft is not a prescription. Use a "Not saved yet" mark on each card.
5. On return, say what was found: "2 drugs staged by you at 10:42 today. Continue or discard".
6. Check allergies and interactions again when a draft is reopened. The chart may have changed.
7. Never reopen a draft on another patient's page.
8. Keep drafts at least 20 hours. Then let them expire with a visible note.
9. Warn before the session ends. Give at least 20 seconds, one simple action to stay, and at least ten extensions.
10. Keep no patient or drug text in local storage.

---

## 8. Side panel, dialog or browser popup

- W3C: "In general, it is better not to open new windows and tabs since they can be disorienting for people". If one is
  needed, warn first. [G200](https://www.w3.org/WAI/WCAG22/Techniques/general/G200), 26 July 2026;
  [G201](https://www.w3.org/WAI/WCAG22/Techniques/general/G201), 18 May 2026. Read. Both are advice, not required.
- MDN: avoid `window.open()`. Browsers block popups. Each one needs its own click. A blocked call returns `null`. Links
  such as `href="javascript:..."` or `href="#"` give wrong information to screen readers.
  [MDN window.open](https://developer.mozilla.org/en-US/docs/Web/API/Window/open), 21 August 2026. Read.
- In W3C's focus advice, a panel that pushes content is safer than one that covers it (section 2.2).

| Need | Use | Reason |
| --- | --- | --- |
| Look something up while writing: drug information, past prescriptions, pharmacy | Side panel that pushes the page. Not modal. | The card stays visible and usable. |
| Add detail to one card | "More" section inside the card | No change of place. |
| Decide something before going on: sign, send, delete | Modal dialog or a review page | Work must stop here. |
| Read a long document or an outside site | New tab, with "opens in a new tab" in the link text | The user expects it. |
| Anything else | Not a browser popup, `alert()`, `confirm()` or `prompt()` | They cannot hold structure or named buttons, and can be blocked. |

Side panel rules (my suggestion): open from a real button; give it a heading; Escape closes it; focus returns to the
button; only one panel at a time; below about 1100 CSS pixels wide it becomes a full-width layer with a clear Back
button; it never hides the patient banner or an active alert.

---

## 9. Density

- One large public design system offers two levels. Comfortable is the default. Compact is a user choice. The choice is
  remembered across pages. Compact is not fully applied to help text, alerts, validation messages or drop-down options.
  It warns that compact "can hinder readability".
  [Content density](https://cloudscape.design/foundation/visual-foundation/content-density/), 1 June 2022;
  [Density settings](https://cloudscape.design/patterns/general/density-settings/), 3 June 2022. Read.

Suggestion:

| Part | Comfortable | Compact | Limit |
| --- | --- | --- | --- |
| Buttons and icons | 32 px (my number) | 24 px | 24 px, WCAG 2.5.8 |
| Table row padding | normal | reduced | cell text can still wrap |
| Suggestion rows | same | same | never shrink |
| Alerts, allergies, errors | same | same | never shrink |
| Text size | the browser's setting | same | density changes space, not text |

Store the choice for each user on the server. Run every check in both levels.

---

## 10. Screens

### 10.1 What people have

- Canada, desktop, November 2026: 1920x1080 24.36 percent; 1536x864 9.46; 1366x768 6.82; 1280x720 4.06; 1440x900 3.78;
  2560x1440 3.67.
  [StatCounter](https://gs.statcounter.com/screen-resolution-stats/desktop/canada). Read. These are page views on more
  than a million public sites ([FAQ](https://gs.statcounter.com/faq)). They are not clinics.
- 1536x864 is what a 1920x1080 screen reports at 125 percent scaling. So the second group is probably mostly laptops with
  scaling (my reading).
- New Brunswick Medical Society office specifications: at least 1280x1024, 1680x1050 or better recommended, 20 inch
  monitor. [PDF](https://www.nbms.nb.ca/wp-content/uploads/2025/01/7.Technical-Specifications-for-offices_EN-2.pdf). Read.
- Microsoft's guide for computer makers (18 January 2021, written for Windows 8.1): 1920x1080 laptops of 15.4 and 17
  inches ship at 125 percent. 1366x768 panels ship at 100 percent. Displays under 900 lines support only 100 percent.
  [Page](https://learn.microsoft.com/en-us/windows-hardware/manufacture/desktop/dpi-related-apis-and-registry-settings?view=windows-11).
  Read. Old, so treat it as a hint.
- I found no source on how many clinics use portrait monitors.

### 10.2 What the page gets, in CSS pixels (arithmetic)

| Screen | 100% | 125% | 150% |
| --- | --- | --- | --- |
| 1366x768 | 1366x768 | 1093x614 | 911x512 |
| 1920x1080 | 1920x1080 | 1536x864 | 1280x720 |
| 1080x1920 portrait | 1080x1920 | 864x1536 | 720x1280 |
| 1280x1024 | 1280x1024 | 1024x819 | 853x683 |

The browser's own bars and the taskbar take more height. Browser zoom shrinks these numbers again: 1280 wide at
200 percent is 640, and at 400 percent is 320.

### 10.3 Sizes to design and test (my suggestion)

- Design first at **1280x720** (a full HD laptop at 150 percent). Then 1093x614 and 1920x1080.
- Test also at 1200x800 and 1027x700. The Rx window opens at these sizes today (section 11).
- Test portrait at 1080, 864 and 720 wide. Test 640 and 320 wide for zoom.
- Below about 1100 wide, allergies and favourites fold into a strip above the cards. Allergies stay visible.
- On a short window, keep only one thin sticky bar with the patient's name, birth date and Save.

---

## 11. The page today

Read from source at commit `5445fef761`. Not run in a browser. Contrast numbers are calculated from the colour codes, on
a white background unless I say otherwise. File paths start at `src/main/webapp/`. Short JSP names are in
`WEB-INF/jsp/rx/`. `docs/` and `scripts/` are at the top of the repository.

### 11.1 Keep these

| What I saw | Where |
| --- | --- |
| Enter in the search box does nothing unless a row is highlighted. A late reply to an old search is dropped. | `SearchDrug3.jsp:2437, 2482-2530` |
| After a drug is added, focus goes to its directions box. | `prescribe.jsp:858-863` |
| Interaction chips use words as well as colour ("Major interaction: ...", "Interactions not checked"). Their contrast is 6.57:1 or better. | `share/javascript/rx-interaction-warnings.js`; `prescribe.jsp:367-371` |
| A failed allergy or interaction check says so. It does not look like "no problem". | `share/javascript/allergy-alerts.js`; `rx-interaction-warnings.js` |
| Two patients can be open at once. Each keeps its own staged list. | `docs/rx-per-patient-session-state.md` |
| A repeated save is refused with "already saved", not saved twice. | `docs/rx/release-2026.08-recovery.md` |

### 11.2 Fix these

| What I saw | Where | Rule or risk |
| --- | --- | --- |
| On each card, remove (X), add to favourites (F), More, instruction examples (*), instruction help and PRN are links with `tabindex="-1"`. Tab never reaches them. I saw no other keyboard way in the page code. Special instructions are different: Enter in the directions box opens them. | `prescribe.jsp:280-282, 351, 360-365, 472` | 2.1.1 |
| In the medication list, the up and down arrows are images with a click action. They cannot take focus and have no text. | `ListDrugs.jsp:432, 435` | 2.1.1, 1.1.1 |
| The details of an interaction (summary, evidence, comment) are only in a hover tooltip, on text that cannot take focus. A drug's comment in the list is also a tooltip. | `rx-interaction-warnings.js:119`; `ListDrugs.jsp:330-337` | 2.1.1. Touch users miss it too. |
| Allergy and interaction results appear on the card with no live region. The "check unavailable" line for interactions has one. | `allergy-alerts.js`; `prescribe.jsp:308-323, 367-371`; `SearchDrug3.jsp:935` | 4.1.3 |
| The "drug search failed" message is plain red text with no live region. | `SearchDrug3.jsp:2452-2478` | 4.1.3 |
| An allergy match is written in `red`: 4.0:1. | `allergy-alerts.js:28` | 1.4.3 (needs 4.5:1) |
| In the list, "expiring" is `orange` (1.97:1, or 1.84:1 on the light blue rows) and "expired" is `gray` (3.95:1, or 3.68:1). Text is 12 px, so 4.5:1 applies. Expiring text is also bold and there is a "Days to Exp" column, so colour is not the only sign. | `css/searchDrug3.css:185-208, 382`; `ListDrugs.jsp:488-535` | 1.4.3 |
| The remove link holds an image with no text. | `prescribe.jsp:280` | 1.1.1, 4.1.2 |
| The directions, quantity and repeats boxes show a label, but it is not tied to the box in code. | `prescribe.jsp:286, 358, 387, 395` | 1.3.1, 4.1.2 |
| In the list, every re-prescribe box has the same name, "ReRx". The long-term switch has an empty label. | `ListDrugs.jsp:318-325, 345-350` | 2.4.6, 4.1.2 |
| List header cells have no `scope`, and the sorted column is not marked in code. | `ListDrugs.jsp:209-232`; `SearchDrug3.jsp:537-559` | 1.3.1 |
| The search box uses jQuery UI 1.14.2 autocomplete. It announces results through its own assertive live region. Its code sets no combobox role, `aria-expanded` or `aria-activedescendant` on the input. | `library/jquery/jquery-ui-1.14.2.min.js`; `SearchDrug3.jsp:2491-2567` | 4.1.2 |
| Rx opens as a browser popup, 1200 wide by 800 high from the schedule and search, 1027 by 700 from the encounter. | `WEB-INF/jsp/provider/appointmentprovideradminday.jsp:2296, 2763`; `WEB-INF/jsp/demographic/demographicsearchresults.jsp:447`; `WEB-INF/jsp/encounter/includes/encounter-rx-allergies.jspf:20` | An 800 pixel high window does not fit a 768 pixel screen. |
| Seven `confirm(` and 49 `alert(` in the page code, and a `prompt` for a favourite's name. | `SearchDrug3.jsp` | Section 6 |
| Links use `href="javascript:..."`: 21 in the main page, 8 in the card. | `SearchDrug3.jsp`, `prescribe.jsp` | Use buttons |
| After a fax is accepted, the window closes itself after 3 seconds. | `ViewScript2.jsp:552, 565, 1263` | 2.2.1 |
| No warning found before the session ends. | `share/javascript/logoutBroadcast.js`; `docs/session-management-and-logout-broadcast.md` | 2.2.1 |
| The wording in the two warning scripts is in English only. | `rx-interaction-warnings.js:24-34`; `allergy-alerts.js:17-36` | French clinics |
| One sticky heading row. | `css/searchDrug3.css:13-20` | Check 2.4.11 |
| The project already scans the Rx page with axe-core 4.14.0. It only reports. It uses default settings, so the target size rule does not run. It scans one state, before any drug is added, so the card is never scanned. | `scripts/accessibility-smoke-playwright-checks.js`; `scripts/lib/ui-quality-surfaces.js` | Section 13 |

Colours that would pass (calculated, white / light blue): amber `#9a5b00` 5.43 / 5.06; grey `#595959` 7.00 / 6.53; red
`#b71c1c` 6.57 / 6.12. The last one is already used for the major interaction chip.

---

## 12. Evidence about people

- About 5 percent of practising physicians in Canada report a disability always or often. Another 12 percent say
  sometimes. Of the types reported, visual is 37 percent and mobility 13 percent.
  [uOttawa release](https://www.uottawa.ca/research-innovation/news-all/physicians-have-disabilities-too-new-research-calls-more-accessible-medical-workforce),
  13 October 2026, on a CMAJ paper that uses the 2021 census. I read the release. The paper refused access.
- About 1 in 12 men have a colour vision deficiency. The most common kind makes red and green hard to tell apart.
  [National Eye Institute](https://www.nei.nih.gov/eye-health-information/eye-conditions-and-diseases/color-blindness),
  5 November 2025. Read.
- A 2023 study tested three open-source record systems with JAWS, NVDA and VoiceOver. Each was only partly accessible. In
  one, "the medication list was not read out", missing required fields were not reported, and some required choices could
  not be reached with Tab. [Moncy and others](https://arxiv.org/abs/2311.02531), 5 November 2023. Read. The authors ran the
  tests. They did not recruit blind clinicians.
- JAWS (40.5 percent) and NVDA (37.7 percent) are the two most common main desktop screen readers. Test those first.
  [WebAIM survey 10](https://webaim.org/projects/screenreadersurvey10/), 22 February 2024. Read. 1,539 answers, not a
  controlled sample.

---

## 13. What tools can and cannot check

- W3C: "Tools cannot check all accessibility aspects automatically. Human judgement is required."
  [Selecting tools](https://www.w3.org/WAI/test-evaluate/tools/selecting/), 13 May 2024. Read.
- UK government test, 2017: 143 planted barriers, 10 tools. The best single tool found 37 percent. All tools together
  missed 29 percent.
  [GDS blog](https://accessibility.blog.gov.uk/2017/02/24/what-we-found-when-we-tested-tools-on-the-worlds-least-accessible-webpage/),
  24 February 2017. Read.
- axe's maker says it finds "on average 57% of WCAG issues automatically".
  [README](https://github.com/dequelabs/axe-core). Read. It counts issues found, not rules covered, and it is the maker's
  own figure.
- **axe-core 4.14.0 is the version this project pins.** I opened the package and matched its hash to the lock file. The
  `target-size` rule is off by default. Turn it on with the tag `wcag22aa`.
- **axe does not test hidden parts**, such as a closed dialog or list. Open each state, then scan again.
  [API notes](https://github.com/dequelabs/axe-core/blob/develop/doc/API.md). Read.
- By my count from the rule tags in the
  [rule list](https://github.com/dequelabs/axe-core/blob/develop/doc/rule-descriptions.md) (4.14.1), no standard rule
  touches these A and AA criteria: 1.4.10, 1.4.11, 1.4.13, 2.1.2, 2.1.4, 2.4.3, 2.4.6, 2.4.7, 2.4.11, 2.5.2, 2.5.7,
  3.2.1, 3.2.2, 3.2.4, 3.2.6, 3.3.1, 3.3.3, 3.3.4, 3.3.7, 3.3.8 and 4.1.3. Rule 1.3.4 has only an experimental check.
  Those are most of the rules that matter for a busy prescribing page.

---

## 14. Ideas

Vendor-neutral. "Fit" is my view for this project.

| # | Idea | Problem it solves | Fit |
| --- | --- | --- | --- |
| 1 | Search box as a proper combobox. Nothing is chosen until the user highlights it. | Wrong drug added by Enter; screen reader users cannot follow the list | good |
| 2 | One full line per suggestion: name, strength, form, and "inactive" in words | Look-alike picks | good |
| 3 | Each staged drug is a named group. Buttons say "Remove metformin 500 mg" | Unclear which card a button acts on | good |
| 4 | All card actions are real buttons in the Tab order | Mouse-only actions today | good |
| 5 | Undo for remove and clear, plus a "recently removed" list | Lost work; needless questions | good |
| 6 | One review step before Save and Print, with patient identity and each drug in full | Wrong patient, wrong dose | good |
| 7 | Keep the lasting "not checked" mark on hand-typed drugs, cover allergies too, and repeat it in the review step | A one-time warning is forgotten | good |
| 8 | Severity as word, icon and colour | Colour vision; printing in grey | good |
| 9 | Side panel that pushes the page, for lookups | Popups hide the card and get blocked | good |
| 10 | Keep the staged list after the login session ends, show "Draft saved", and bring it back after login | Lost work after a timeout | good |
| 11 | One status region, one alert region, both on the page from the start | Silent or noisy updates | good |
| 12 | Error summary that links to each field, plus the same words at the field | Errors below the fold | good |
| 13 | Medication list stays a plain table, in its own scroll box, with one Actions button per row | Reflow at zoom; too many Tab stops | good |
| 14 | A thin sticky bar for patient and Save. It un-sticks on short windows. | Hidden focus; little room at 1366x768 | good |
| 15 | Comfortable and compact density. Alerts and suggestions never shrink. | Experts want more on screen | good |
| 16 | A few shortcuts, shown on buttons, changeable, with one off switch | Speed without clashes | good |
| 17 | Messages about warnings, faxes and undo stay until dismissed | Missed messages | good |
| 18 | Extend the project's scan: turn on 2.2 rules, scan each state, fail on new serious problems | Defects come back | good |
| 19 | Publish a short conformance report for clinics | Clinics must answer requests; Manitoba records | good |
| 20 | Carry pharmacy, reason and duration to the next card, editable | Typing the same thing twice | good |
| 21 | Retype patient initials and age for a few high-risk cases | Wrong patient | maybe: 6.6 seconds each time |
| 22 | Suggestions as a grid with columns | Easier scanning of strengths | maybe: harder keyboard and screen reader support |
| 23 | Drag to reorder cards, with Move up and Move down buttons | Print order | maybe: buttons alone may do |
| 24 | Medication list as an ARIA grid | Fewer Tab stops | poor: text can be missed by screen readers |
| 25 | Single-letter shortcuts on by default | Speed | poor: breaks rule 2.1.4 and screen reader keys |
| 26 | A confirmation on every save | Errors | poor: people stop reading |
| 27 | Undo in a message that disappears | Tidy screen | poor: people miss it |
| 28 | Drafts in browser storage | Works offline | poor: patient data on a shared computer |
| 29 | Interaction and allergy details open from a button on the warning, not only on hover | Keyboard and touch users cannot read the reason today | good |
| 30 | New allergy and interaction warnings are announced once, in one short message | A screen reader user is not told | good |
| 31 | Every row action names its drug: "Re-prescribe metformin" | Ten identical "ReRx" names | good |

---

## 15. Gaps

- **Manitoba:** no official text says whether staff-only software counts as a "web application". Needs legal advice.
- **Combobox support:** no published ARIA-AT result found. Test by hand.
- **Shortcuts against mouse:** I found no study that compares them for ordering drugs in a medical record.
- **Clinic screens:** no Canadian data on screen size, scaling or portrait use in family practice. The numbers are for all
  web users.
- **Undo in prescribing software:** I found no trial of undo.
- **Firefox shortcut list:** the page showed a browser challenge, so I did not read it.
- **Sites that refused access.** I did not work around them: laws-lois.justice.gc.ca, support.freedomscientific.com,
  cmaj.ca, eurekalert.org, journalofethics.ama-assn.org, PubMed, and two PMC articles.
- **Quebec** web standard (SGQRI 008): search only.
- **Alberta, Saskatchewan, New Brunswick, Newfoundland and Labrador, Prince Edward Island, the territories:** not checked.
- **The current page:** source reading only. A live scan and a screen reader pass are still needed. I may have missed a
  keyboard route or a timeout warning that is set up somewhere else.
- **EN 301 549 V4.1.1:** citation in the EU Official Journal not confirmed.

---

## 16. Checklist for the prescribing page

How to use it:

- **A** = a tool such as axe can check it. **B** = a scripted browser test can check it. **C** = a person must check it.
- Run A and B in these states: empty page; suggestions open; no result; one card; three cards; a card with an error; a
  severe alert showing; "More" open; side panel open; review step open; full medication list; both densities; French.
- A clean tool report is not proof. It is the start.
- Suggested rule for release: every item with a WCAG A or AA number must pass, and so must every safety and privacy rule.
  The rest are targets.

### A. A tool such as axe can check

| ID | Pass when | WCAG | axe rule |
| --- | --- | --- | --- |
| A1 | Text contrast is 4.5:1 or more (3:1 for large text). "Needs review" items go to a person. | 1.4.3 | `color-contrast` |
| A2 | Every field has a label tied to it in code | 4.1.2 | `label`, `select-name`, `aria-input-field-name` |
| A3 | Every button, link and image button has a name | 1.1.1, 4.1.2 | `button-name`, `link-name`, `input-button-name`, `image-alt` |
| A4 | ARIA roles and attributes are valid and complete | 4.1.2 | `aria-roles`, `aria-required-attr`, `aria-allowed-attr`, `aria-valid-attr`, `aria-valid-attr-value`, `aria-required-children`, `aria-required-parent` |
| A5 | No repeated id that a label or ARIA uses, with several cards open | 4.1.2 | `duplicate-id-aria` |
| A6 | No button inside a button or link | 4.1.2 | `nested-interactive` |
| A7 | Hidden parts cannot take focus | 4.1.2 | `aria-hidden-focus` |
| A8 | Table header links are valid | 1.3.1 | `td-headers-attr`, `th-has-data-cells` |
| A9 | Print preview frames have a title; the page has a title and language | 2.4.2, 3.1.1, 4.1.2 | `frame-title`, `document-title`, `html-has-lang`, `html-lang-valid` |
| A10 | The visible words are in the accessible name | 2.5.3 | `label-content-name-mismatch` |
| A11 | Targets are 24 by 24 CSS pixels, or spaced. **Turn the rule on.** | 2.5.8 | `target-size` with tag `wcag22aa` |
| A12 | The table's scroll box can be scrolled from the keyboard | 2.1.1 | `scrollable-region-focusable` |
| A13 | Zoom is not blocked; inline styles do not lock text spacing | 1.4.4, 1.4.12 | `meta-viewport`, `avoid-inline-spacing` |
| A14 | No automatic page refresh | 2.2.1 | `meta-refresh` |
| A15 | Dialogs have names; no positive tabindex; no repeated access keys; headings in order (best practice) | - | `aria-dialog-name`, `tabindex`, `accesskeys`, `heading-order` |

What axe will miss: it reports an image or link with no text, but not that a control cannot be reached with the keyboard.
Use B5 for that.

### B. A scripted browser test can check

| ID | Pass when | WCAG |
| --- | --- | --- |
| B1 | At 320 CSS pixels wide the page does not scroll sideways. Only the table's own box may. | 1.4.10 |
| B2 | At 640, 683, 768 and 960 wide (200 percent zoom of common screens) nothing is cut off or overlaps, and every action is there | 1.4.4 |
| B3 | With the four text spacing values applied, nothing is cut off | 1.4.12 |
| B4 | At 1280x720, 1093x614, 1200x800, 1027x700, 1920x1080 and portrait 1080, 864 and 720 wide, search, first card and Save are usable | 1.3.4 |
| B5 | Search, choose, fill in, read a warning's details, add a favourite, remove, undo, reorder the list, review, save and print all work with the keyboard only | 2.1.1 |
| B6 | Tab goes through the page and out again. Escape closes the list, panel and dialog. | 2.1.2 |
| B7 | Tab order matches the order on screen | 2.4.3 |
| B8 | At every Tab stop, forwards and backwards, the focused control is not fully covered by a sticky bar, list or panel | 2.4.11 |
| B9 | Every focused control looks different from its unfocused state, and the ring is 3:1 or more | 2.4.7, 1.4.11 |
| B10 | Focus moves as in the table in section 3.7 | 2.4.3 |
| B11 | The search input has the combobox role. `aria-expanded` and `aria-activedescendant` change with the list. Down, Up, Enter, Escape and Alt+Down work. Home, End and typing are not captured. | 4.1.2, 2.1.1 |
| B12 | Enter with nothing highlighted adds nothing. A late reply never replaces newer results. | safety rule |
| B13 | The status and alert regions exist on load. They receive the texts in section 3.7, including new allergy and interaction warnings. Focus does not move. | 4.1.3 |
| B14 | Warnings, undo and fax results are still there after 60 seconds | 2.2.1 |
| B15 | No `window.open`, `alert`, `confirm` or `prompt` runs on the main path. Any new-tab link says so. | G200, G201 |
| B16 | Every drag action also has buttons that work with single clicks | 2.5.7 |
| B17 | Pressing down and moving off a button does nothing | 2.5.2 |
| B18 | Moving through and changing every field does not submit, open anything or move focus | 3.2.1, 3.2.2 |
| B19 | A bad quantity gives text at the field and in the summary. The field has `aria-invalid` and points to the message. Other entries are kept. | 3.3.1, 3.3.7 |
| B20 | When the software changes a typed value, text says so | 3.3.1, 4.1.3 |
| B21 | Borders, toggle states and icons are 3:1 or more against their background | 1.4.11 |
| B22 | In forced colours mode, borders, focus, the highlighted suggestion and severity can still be seen | supports 1.4.11 |
| B23 | A warning shows before the session ends. One simple action extends it, at least ten times, with at least 20 seconds to act. | 2.2.1 |
| B24 | After the session ends, logging in again brings the draft back, for the same patient only | 2.2.5 (AAA), safety rule |
| B25 | After staging drugs, browser storage holds no patient or drug text | privacy rule |
| B26 | Each shortcut has a visible button. The off switch works. No one-character shortcut runs by default. None fires while typing. AltGr characters type normally. | 2.1.4 |
| B27 | Two quick clicks on Save make one prescription | safety rule |
| B28 | In compact density, A1 to A15 still pass, and alerts and suggestion rows keep their size | 2.5.8 |

### C. A person must check

| ID | Pass when | WCAG |
| --- | --- | --- |
| C1 | In a grey screenshot, severity, expired, long-term, stopped and inactive can still be told apart | 1.4.1 |
| C2 | Names make sense alone: "Remove metformin 500 mg", not "Remove", "X" or "ReRx" | 2.4.6, 4.1.2 |
| C3 | With NVDA and with JAWS, someone can complete a three-drug prescription. Suggestions, errors, alerts and table headers are read once, in a useful order. | 4.1.2, 4.1.3, 1.3.1 |
| C4 | The page is not too chatty with a screen reader | 4.1.3 |
| C5 | Reading order makes sense: patient, allergies, search, cards, list | 1.3.2 |
| C6 | Error messages say what is wrong and how to fix it | 3.3.3 |
| C7 | The review step shows all that is needed, lets the user go back without loss, and names its buttons by outcome | 3.3.4 |
| C8 | Each risky action has the right protection: undo, review or confirm. Clinicians agree. | 3.3.4 |
| C9 | By voice, "click remove metformin" works | 2.5.3 |
| C10 | With a screen magnifier or 200 to 400 percent zoom, a new alert appears near the work, not off screen | usability |
| C11 | Help is in the same place on every Rx page. The same action has the same name on every page. | 3.2.6, 3.2.4 |
| C12 | Nothing already entered is asked for again | 3.3.7 |
| C13 | Nothing important is only in a hover tooltip | 1.4.13, 2.1.1 |
| C14 | Shortcuts do not clash on real clinic computers, with NVDA, JAWS and a French keyboard | usability |
| C15 | On a real 1366x768 screen and a real 1920x1080 laptop at 125 and 150 percent, the clinician can see the patient, allergies, one full card and Save | usability |
| C16 | For the five most common tasks, regular users need no more time or keystrokes than on the old page | usability |
| C17 | At least one clinician or staff member who uses assistive technology has tried the page and their problems are fixed | see section 4.6 |
| C18 | In French, longer labels still fit | usability |
