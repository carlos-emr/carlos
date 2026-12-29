# Alberta provider, clinic and site identifiers

> **Clean-room functional specification** · Juno · J and B
>
> Draft for independent implementation. See [scope and conventions](README.md)
> and the [Alberta public documentation comparison](alberta-providers.md).

<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 -->

## 1. Purpose

Populate a form with the correct party's identifier, even when the signed-in
clinician, appointment provider and patient's assigned physician differ.
The same practice may operate multiple sites. This profile covers administration
and [result routing](routing.md) inputs. It does not assign credentials.

## 2. Settings

- **FR-ID-1** Display separate fields for CPSID, Connect Care provider ID,
  eDelivery IDs and TAK number in the AB region of the provider editor.
  Preserve their identities separately from [billing defaults](billing.md).
- **FR-ID-2** In classic administration on an AB installation, allow up to
  20 characters in the TAK control. Trim TAK and Connect Care provider ID
  on save and treat blank as absent. For eDelivery retain digits, commas and
  periods. Do not apply this character filter to BC mnemonics.
- **FR-ID-3** On an Alberta installation expose the clinic Connect Care lab
  and department IDs. Editing site details shall expose a separate pair for
  an Alberta site. A site edit shall leave the clinic pair unchanged.
  Check site province and installation province independently.

## 3. External form contract

**FR-ID-4** A form requesting one of these population keys shall obtain the
value for its own context. The keys are external template inputs.

| Context | Connect Care provider ID | TAK |
| --- | --- | --- |
| Appointment | `appt_provider_cc_provider_id` | `appt_provider_takno` |
| Patient's assigned physician | `doctor_cc_provider_id` | No binding established |
| Signed-in provider | `current_user_cc_provider_id` | `current_user_takno` or `current_logged_in_user_takno` |

**FR-ID-5** Expose clinic values through `clinic_cc_department_id` and
`clinic_cc_lab_id`. The corresponding `multisite_cc_department_id` and
`multisite_cc_lab_id` values are separate lists for active sites. Strip
embedded semicolons from individual values and use semicolons between
values. The two lists can have different lengths when data is missing.

## 4. Verification

| Case | Action | Expected result |
| --- | --- | --- |
| V-ID-1 | Save four distinct provider values and reopen AB settings. | Each value appears under its own identifier. Changing the billing number leaves them unchanged. |
| V-ID-2 | In the AB classic form submit ` 01x, 2.3 ` for delivery and a whitespace-only TAK. | Delivery becomes `01,2.3` and TAK is absent. A BC mnemonic retains its letters. |
| V-ID-3 | Configure clinic pair C and Alberta site pair A. Edit only the site lab ID. | The site department and both C values remain unchanged. Switching the site province away from AB removes the AB-specific controls. |
| V-ID-4 | Use three distinct providers and render the same form for two appointments with different providers. | Only appointment fields change. Signed-in TAK aliases agree. |
| V-ID-5 | Active sites have lab IDs `A;1` and `B2`. A third site is inactive. One active department is absent. | Lab list contains A1 and B2 only. No clinic substitution. Verify the department list independently. |

## 5. Risks to resolve

The newer editor can retain a previous delivery value on an empty edit and
can replace a BC mnemonic with an Alberta value. Confirm clear and province
change behavior before allowing bulk changes. A proposed safeguard is to
reject destructive conversions and prompt for explicit corrections. Do not
reconstruct a site's lab and department pair by matching list positions.
