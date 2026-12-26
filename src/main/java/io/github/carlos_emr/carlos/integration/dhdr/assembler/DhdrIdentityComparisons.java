/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrGenders;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrEventPatient;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison.Item;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison.State;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Compares the patient CARLOS records with the patient DHDR returned (DHDR03.02), by the rules of
 * plan section 5.3: names ignore letter case and surrounding spaces, and the CARLOS first name
 * must equal DHDR's given names joined by a space or the first of them; the health card number is
 * compared as its ten digits, without the version code; the gender matches only when both are
 * male or both female; the date of birth must be the same day. A value missing on either side is
 * marked missing.
 *
 * @since 2026-12-08
 */
public final class DhdrIdentityComparisons {

    private DhdrIdentityComparisons() {
    }

    /**
     * @param emr    DhdrPatientIdentity the CARLOS patient, or {@code null} when the record cannot be read
     * @param dhdr   DhdrPatientIdentity the DHDR patient, or {@code null} when DHDR returned none
     * @param bundle ResourceBundle the page's language bundle, for the gender's wording
     * @param today  LocalDate today's date at the clinic, for the ages
     * @return DhdrIdentityComparison the two side by side
     */
    public static DhdrIdentityComparison compare(
            DhdrPatientIdentity emr, DhdrPatientIdentity dhdr, ResourceBundle bundle, LocalDate today) {
        return compare(emr, dhdr, false, bundle, today);
    }

    /**
     * @param emr          DhdrPatientIdentity the CARLOS patient, or {@code null} when the record cannot be read
     * @param dhdr         DhdrPatientIdentity the DHDR patient, or {@code null} when DHDR returned none
     * @param eventsListed boolean whether the search listed dispense events: then a DHDR patient that
     *                     is absent is marked missing, so the list never stands beside an identity
     *                     that reads as not yet searched
     * @param bundle       ResourceBundle the page's language bundle, for the gender's wording
     * @param today        LocalDate today's date at the clinic, for the ages
     * @return DhdrIdentityComparison the two side by side
     */
    public static DhdrIdentityComparison compare(DhdrPatientIdentity emr, DhdrPatientIdentity dhdr,
            boolean eventsListed, ResourceBundle bundle, LocalDate today) {
        boolean searched = dhdr != null || eventsListed;
        List<Item> items = new ArrayList<>();

        String emrFirst = emr == null || emr.givenNames().isEmpty() ? null : emr.givenNames().get(0);
        String dhdrGiven = dhdr != null ? dhdr.givenNamesJoined() : null;
        String dhdrFirstGiven = dhdr != null && !dhdr.givenNames().isEmpty() ? dhdr.givenNames().get(0) : null;
        items.add(item("FIRST_NAME", emrFirst, dhdrGiven, searched,
                sameName(emrFirst, dhdrGiven) || sameName(emrFirst, dhdrFirstGiven)));

        String emrLast = emr == null ? null : emr.familyName();
        String dhdrLast = dhdr != null ? dhdr.familyName() : null;
        items.add(item("LAST_NAME", emrLast, dhdrLast, searched, sameName(emrLast, dhdrLast)));

        String emrCard = emr == null ? null : emr.healthCardNumber();
        String dhdrCard = dhdr != null ? dhdr.healthCardNumber() : null;
        String emrDigits = DhdrPatientIdentity.ontarioHealthCardDigits(emrCard);
        String dhdrDigits = DhdrPatientIdentity.ontarioHealthCardDigits(dhdrCard);
        items.add(item("HEALTH_CARD_NUMBER", emrCard, dhdrCard, searched,
                emrDigits != null && emrDigits.equals(dhdrDigits)));

        String emrGender = emr == null ? null : emr.gender();
        String dhdrGender = dhdr != null ? dhdr.gender() : null;
        items.add(new Item("GENDER", genderText(emrGender, bundle), genderText(dhdrGender, bundle),
                state(emrGender, dhdrGender, searched, DhdrGenders.matches(emrGender, dhdrGender))));

        LocalDate emrBirth = emr == null ? null : emr.birthDate();
        LocalDate dhdrBirth = dhdr != null ? dhdr.birthDate() : null;
        items.add(new Item("BIRTH_DATE", DhdrDisplayDates.date(emrBirth), DhdrDisplayDates.date(dhdrBirth),
                state(emrBirth, dhdrBirth, searched, emrBirth != null && emrBirth.equals(dhdrBirth))));

        return new DhdrIdentityComparison(items, age(emrBirth, today), age(dhdrBirth, today));
    }

    /**
     * Compares the patient DHDR sent with one event with the patient CARLOS records, by the same
     * rules. A value CARLOS itself lacks is not held against the event: the identity table marks it.
     *
     * @param emr    DhdrPatientIdentity the CARLOS patient, or {@code null} when the record cannot be read
     * @param dhdr   DhdrPatientIdentity the event's patient, or {@code null} when DHDR sent none
     * @param bundle ResourceBundle the page's language bundle
     * @param today  LocalDate today's date at the clinic
     * @return DhdrEventPatient what is wrong with the event's patient, or {@code null} when nothing is
     */
    public static DhdrEventPatient eventPatient(
            DhdrPatientIdentity emr, DhdrPatientIdentity dhdr, ResourceBundle bundle, LocalDate today) {
        if (dhdr == null) {
            return new DhdrEventPatient(DhdrNotice.WARNING, label(bundle, "eventPatient.none"), List.of());
        }
        boolean differs = false;
        boolean serious = false;
        List<DhdrEventPatient.Item> items = new ArrayList<>();
        for (Item item : compare(emr, dhdr, bundle, today).items()) {
            boolean mismatch = item.state() == State.MISMATCH;
            boolean missing = item.state() == State.MISSING && !item.emr().isEmpty();
            differs |= mismatch || missing;
            // Two people can share a name, and one name can be spelled in two ways; these two items
            // tell people apart.
            serious |= mismatch && (item.name().equals("HEALTH_CARD_NUMBER") || item.name().equals("BIRTH_DATE"));
            items.add(new DhdrEventPatient.Item(label(bundle, "item." + item.name()), item.dhdr(),
                    mismatch ? label(bundle, "identity.mismatch")
                            : missing ? label(bundle, "identity.missing") : ""));
        }
        if (!differs) {
            return null;
        }
        String level = serious ? DhdrNotice.DANGER : DhdrNotice.WARNING;
        return new DhdrEventPatient(level, label(bundle, "eventPatient." + level), items);
    }

    private static String label(ResourceBundle bundle, String key) {
        return DhdrText.get(bundle, "dhdr.history.label." + key);
    }

    /**
     * @param fhirCode String a FHIR gender code, or {@code null}
     * @param bundle   ResourceBundle the page's language bundle
     * @return String the gender as the page shows it; a code CARLOS does not know is shown as it came
     */
    public static String genderText(String fhirCode, ResourceBundle bundle) {
        if (fhirCode == null || fhirCode.isBlank()) {
            return "";
        }
        String code = fhirCode.trim().toLowerCase(Locale.ROOT);
        String key = "dhdr.history.label.gender." + code;
        return DhdrText.has(bundle, key) ? DhdrText.get(bundle, key) : fhirCode.trim();
    }

    private static Item item(String name, String emr, String dhdr, boolean searched, boolean same) {
        return new Item(name, Objects.toString(emr, "").trim(), Objects.toString(dhdr, "").trim(),
                state(blankToNull(emr), blankToNull(dhdr), searched, same));
    }

    private static State state(Object emr, Object dhdr, boolean searched, boolean same) {
        if (!searched) {
            return State.NOT_SEARCHED;
        }
        if (emr == null || dhdr == null) {
            return State.MISSING;
        }
        return same ? State.MATCH : State.MISMATCH;
    }

    // FindSecBugs IMPROPER_UNICODE: Case-insensitive comparison of two names for the on-screen identity comparison; it only marks a difference for the clinician, not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of two names for the on-screen identity comparison; it only marks a difference for the clinician, not a security or authorization decision")
    private static boolean sameName(String a, String b) {
        return a != null && b != null && !a.isBlank()
                && a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String age(LocalDate birthDate, LocalDate today) {
        Integer years = DhdrDisplayDates.ageInYears(birthDate, today);
        return years == null ? "" : years.toString();
    }
}
