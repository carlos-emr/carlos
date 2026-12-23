<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Checking prescription quantities

For prescribers using the CARLOS prescription card or full-page editor in release 2026.08.
The examples show how CARLOS counts doses. They are fictional and give no treatment recommendations.
The [SIG parser guide](../sig-parser.md) has many more, explains every message on the card, and lists the abbreviations.

## On the prescription card

1. Put the administration instructions first. Include the amount per dose, route or eye, frequency and duration. Put monitoring and follow-up in a separate sentence.
2. Leave the instructions field to let CARLOS update the card. Check the frequency, duration and quantity against what you wrote.
3. Check the **dispensing unit** separately. For example, 16 drops describes the amount used over the course. To dispense a bottle, enter the intended number of bottles and the unit. CARLOS cannot infer the size of a bottle from a drop count.
4. If CARLOS cannot calculate a quantity, the card says why, for example “Quantity not calculated: no clear dose.” A quantity that CARLOS had filled in is removed, so enter the intended quantity. A quantity you typed stays; check it against the changed instructions. If only the length of treatment is missing, your default quantity is used and the card says so. You can save without a quantity, and the prescription is then printed without one.

For example, in “Take 1 tablet by mouth every Monday for 4 weeks. Monitor blood pressure twice weekly,” the monitoring schedule applies to blood pressure. CARLOS counts four Mondays, 4 tablets. In “Take 1 tablet by mouth daily for 7 days. Check blood pressure 2–3 times daily,” the medication count is 7.

## Writing eye-drop instructions

Spell out the eye and the frequency. **OD** can mean the right eye or once daily. CARLOS counts “1 drop OU” as one drop in each eye. For a shared amount, write the total explicitly, for example “2 drops split between both eyes.”

All four examples below use the same schedule of twice weekly for four weeks, or eight administrations.

| Directions per administration | Drops per administration | Drops in the course |
| --- | ---: | ---: |
| Instill 1 drop in the right eye | 1 | 8 |
| Instill 1 drop in each eye | 2 | 16 |
| Instill 1 drop in the right eye and 1 in the left | 2 | 16 |
| Instill 2 drops total (1 in each eye) | 2 | 16 |

If the two eyes need different doses, name each eye with its dose: “1 drop in the right eye and 2 drops in the left eye twice daily.” For a taper, write the dose, frequency and duration of each step, joined by “then.” Review the entire course before issuing it.

For a fixed number of treatment days each week, write the daily frequency, days per week and number of full weeks. “Instill 1 drop in each eye twice daily, 5 days per week for 4 weeks” uses 80 drops over 20 treatment days. The course lasts four weeks.

Weekdays (“twice a day on Mondays and Thursdays”), every other day, and cycles such as “21 days on, 7 days off for 12 weeks” are counted too. A week that is cut short counts in proportion: “5 days per week for 10 days” has 8 treatment days.

## Checking the calculation

| Written directions | What to check |
| --- | --- |
| Instill 1 drop in each eye twice daily for 1 week. Discard bottle 28 days after opening. | The course uses 28 drops. The discard date belongs to the bottle. |
| Instill 2 drops for both eyes in total twice daily for 7 days. | The two eyes share 2 drops per dose, for 28 drops total. |
| Instill 1 drop in each eye twice daily for 7 days then 1 drop in R eye daily for 7 days. | The first week uses 28 drops. The right eye alone uses 7 more, for 35 total. |
| Take 1 to 2 tablets twice daily for 5 days. | The suggested supply covers the upper dose of 2 tablets, for 20 total. |
| Take 30 to 60 minutes before breakfast 1 tablet daily for 7 days. | The dose is 1 tablet. The course uses 7 tablets. |
| Take 1 tablet three times daily and at bedtime for 7 days. | Four doses a day, 28 tablets. |
| Take 1 tablet twice daily for 7 days. May take an extra tablet if needed. | No quantity: how many extra tablets to supply is your decision. |
| Take 12 units at bedtime for 30 days. | No quantity: enter pens, vials or mL. |

Every word has to be understood. If one is not, CARLOS suggests no quantity and names it, for example “Quantity not calculated: “9” was not understood.” The same happens when doses may be repeated, when the schedule comes to more than a written maximum, and for “while awake” or part of a day. Enter the intended quantity yourself. Use a decimal point for fractional amounts.

## Reopening a prescription in the full-page editor

- **Quantity** is the amount to dispense. **Calculated** shows the suggestion. Opening the editor preserves the stored quantity and directions.
- **auto** lets changes to dosing fields update the quantity. The **`<<`** button copies the suggested maximum into Quantity. The editor disables the suggestion if the units differ, for example when the dose is in drops and the quantity is in bottles.
- **RD** redraws the directions from the selected fields. Read the resulting text, especially any site, taper or monitoring instructions that were entered by hand.
- A taper, a manual change to the directions or a change away from a per-eye route can leave **Calculated** blank and turn off **auto**. Review the existing quantity and enter the intended amount. A blank suggestion does not mean zero.
- Before **Update, Print and Save**, compare the final directions, quantity, dispensing unit and repeats on every prescription being submitted. If the editor cannot reconcile a change, correct the text to match the fields.

## When CARLOS asks for clarification

| What you see | What to check |
| --- | --- |
| An unclear eye site or frequency, such as “1 drop OD for 7 days” | OD can mean the right eye or once daily. Write out the eye and the frequency. An entered quantity alone cannot resolve conflicting instructions. |
| An interval limited to part of the day, such as “every 2 hours from 8 AM to 8 PM” | Confirm the intended times. CARLOS cannot represent this window with an around-the-clock frequency. Keep the time restriction when clarifying the order. |
| A total that disagrees with the amount per eye | Check whether the total describes one administration or the entire course. Correct the amounts before saving. |
| A warning when several prescriptions are open | Check the other prescriptions as well. A problem on another card can stop the whole submission. |

If the intended directions cannot be represented accurately, stop and clarify the order before issuing it. For implementation and test details, see [Prescription quantity calculation](prescribing-quantity-calculation.md).
