# Alberta registration and reciprocal billing

> **Clean-room functional specification** · OSCAR Pro · O
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-registration.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Scope

A patient may live outside the province that issued their health card. These
cases cover registration, residential reporting and two out-of-province billing
workflows. They do not define domestic Alberta billing.

## 2. Inputs and outputs

Inputs include province preferences, address, health card type, health insurance
number (HIN) and, for reciprocal billing, an Ontario claim or BC correction.
Outputs are registration defaults, validation feedback, exported province and
a reciprocal claim preview. Exercise previews without changing billing state.

## 3. Requirements

- **FR-REG-1** On new registration use the operator's card province preference
  when present, otherwise the configured card province and then billing region
  if empty. A carried-forward residential province shall affect address defaults
  independently. The carried value is used once. Offer AB for card, mailing and residential province in the
  standard lists. Site-specific lists may differ.
- **FR-REG-2** The new registration form's out-of-province check shall count
  the supplied AB HIN without trimming. Require exactly nine characters,
  warn and stop submission on other lengths. Passing this check conveys
  no checksum, numeric format or eligibility guarantee. The same check was
  not established on edit.
- **FR-REG-3** Resolve Alberta regardless of letter case to `AB` for province
  abbreviation and expand `AB` to Alberta for display. In the enhanced
  Ontario antenatal export, an AB residence maps to `CA-AB`. For birth
  registry reporting, use residential province independently of the card.
- **FR-REG-4** The BC correction profile shall accept AB as the
  out-of-province insurer code. Do not infer a live Alberta claim from
  this selection.
- **FR-REG-5** For an Ontario reciprocal claim with card province `AB`, mark
  the primary `HEH` record `RMB`, leave its 12-character card slot blank
  and follow it with one `HER` record. Count one patient claim and one
  supplemental reciprocal record. Count service details separately.
- **FR-REG-6** Format the supplemental record in the following fixed positions,
  excluding line delimiters. Uppercase the card and name fields, truncate on
  the right and right-pad with spaces. Report unsupported province or sex
  codes. The registration length rule is separate from this export.

| Positions (one-based) | Contents |
| --- | --- |
| 1–3 | HER |
| 4–15 | Card number |
| 16–24 | Family name |
| 25–29 | Given name |
| 30 | Sex code 1 or 2 |
| 31–32 | AB |
| 33–79 | Spaces |

## 4. Verification

| Case | Input | Expected result |
| --- | --- | --- |
| V-REG-1 | AB preference, default ON, region BC, carried address SK. Remove preference, then default, supplying SK again on each new form. | Card starts AB, then ON, then BC. Address stays SK. |
| V-REG-2 | Supply zero, eight, nine and ten characters. Also append one space to nine. | Only length nine passes this check. Trailing space counts. |
| V-REG-3 | Export an AB resident with ON coverage and an ON resident with AB coverage. | Only the former gets CA-AB as residence. Mixed-case Alberta abbreviates to AB. |
| V-REG-4 | Select AB while correcting a BC reciprocal bill. | AB is an accepted two-character insurer. |
| V-REG-5 | Preview one AB claim with two valid service details. | One patient header, one reciprocal supplement and two details. No second patient claim. |
| V-REG-6 | Use synthetic card `00abc1234`, long names and sex 2. Repeat with sex 9. | HER spans 79 positions. Uppercase card has three trailing spaces. Names occupy nine and five positions. Second preview flags sex. |

## 5. Limits

These field widths and counts describe the reviewed Ontario profile. Confirm
current exchange specifications before producing transmission files. No
automatic eligibility check follows from successful registration.
