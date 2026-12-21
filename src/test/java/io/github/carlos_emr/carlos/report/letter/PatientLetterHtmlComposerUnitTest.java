/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DOM text-node substitution and conditional block unit tests for {@link PatientLetterHtmlComposer}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterHtmlComposer")
@Tag("unit")
@Tag("report")
class PatientLetterHtmlComposerUnitTest {

    private static final Set<String> KNOWN_TOKENS = Set.of(
            "clinic_name",
            "clinic_addressLineFull",
            "clinic_phone",
            "today",
            "first_last_name",
            "addressline",
            "patient_nameF",
            "next_appt_date",
            "doctor"
    );

    private final PatientLetterHtmlComposer composer = new PatientLetterHtmlComposer();

    private static PatientLetterTemplateDto starterDto() throws IOException {
        try (var stream = PatientLetterHtmlComposerUnitTest.class
                .getResourceAsStream("/patient-letter-templates/starter-letter.html")) {
            assertThat(stream).isNotNull();
            try {
                return new PatientLetterTemplateParser(KNOWN_TOKENS).parse(stream.readAllBytes());
            } catch (PatientLetterTemplateException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    @Test
    void shouldSubstituteValues_forStarterLetter() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        Map<String, String> values = Map.of(
                "clinic_name", "FAKE Clinic",
                "clinic_addressLineFull", "100 FAKE Ave",
                "clinic_phone", "555-0100",
                "today", "2026-12-04",
                "first_last_name", "FAKE-Patient",
                "addressline", "1 FAKE St",
                "patient_nameF", "FAKE-Jane",
                "next_appt_date", "2027-01-15",
                "doctor", "Dr. FAKE-Doctor"
        );
        String composed = composer.compose(dto, values);
        Document doc = Jsoup.parse(composed);
        assertThat(doc.body().text())
                .contains("FAKE Clinic")
                .contains("Dear FAKE-Jane,")
                .contains("Your next appointment is on 2027-01-15.")
                .doesNotContain("You have no appointment booked.")
                .contains("Dr. FAKE-Doctor");
    }

    @Test
    void shouldPrintValueLiterally_whenValueLooksLikeMarkup() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        String hostile = "<img src=x onerror=1></td></tr>${today} &amp; data-carlos-if";
        String composed = composer.compose(dto, Map.of("patient_nameF", hostile, "today", "2026-12-04"));
        Document doc = Jsoup.parse(composed);
        assertThat(doc.select("img")).isEmpty();
        Element greeting = doc.select("p").stream()
                .filter(p -> p.text().startsWith("Dear "))
                .findFirst()
                .orElseThrow();
        assertThat(greeting.text()).isEqualTo("Dear " + hostile + ",");
    }

    @Test
    void shouldKeepOnlyTheMatchingBlock_whenAConditionIsUsed() throws Exception {
        PatientLetterTemplateDto dto = starterDto();

        String withoutAppt = composer.compose(dto, Map.of("next_appt_date", ""));
        Document withoutDoc = Jsoup.parse(withoutAppt);
        assertThat(withoutDoc.body().text())
                .contains("You have no appointment booked.")
                .doesNotContain("Your next appointment is on");

        String withAppt = composer.compose(dto, Map.of("next_appt_date", "2027-02-01"));
        Document withDoc = Jsoup.parse(withAppt);
        assertThat(withDoc.body().text())
                .contains("Your next appointment is on 2027-02-01.")
                .doesNotContain("You have no appointment booked.");
    }

    @Test
    void shouldTreatWhitespaceValueAsBlank_forConditions() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        String composed = composer.compose(dto, Map.of("next_appt_date", "   \t\n "));
        Document doc = Jsoup.parse(composed);
        assertThat(doc.body().text())
                .contains("You have no appointment booked.")
                .doesNotContain("Your next appointment is on");
    }

    @Test
    void shouldTurnLineBreaksIntoBrElements_forMultiLineValues() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        String composed = composer.compose(dto, Map.of(
                "first_last_name", "FAKE-Patient",
                "addressline", "1 FAKE St\r\nSuite 2\nFAKE City\rON"
        ));
        Document doc = Jsoup.parse(composed);
        Element address = doc.selectFirst("div.address");
        assertThat(address).isNotNull();
        assertThat(address.select("br")).hasSize(4);
        assertThat(address.text()).isEqualTo("FAKE-Patient 1 FAKE St Suite 2 FAKE City ON");
    }

    @Test
    void shouldLeaveNoConditionAttributes_inComposedHtml() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        String composed = composer.compose(dto, Map.of("next_appt_date", "2027-01-15"));
        Document doc = Jsoup.parse(composed);
        assertThat(doc.select("[data-carlos-if], [data-carlos-unless]")).isEmpty();
        assertThat(composed).doesNotContain("data-carlos-if").doesNotContain("data-carlos-unless");
    }

    @Test
    void shouldShowTokenNames_forPreview() throws Exception {
        PatientLetterTemplateDto dto = starterDto();
        String preview = composer.composePreview(dto);
        Document doc = Jsoup.parse(preview);
        assertThat(doc.select("[data-carlos-if], [data-carlos-unless]")).isEmpty();
        assertThat(doc.body().text())
                .contains("Dear [patient_nameF],")
                .contains("Your next appointment is on [next_appt_date].")
                .contains("You have no appointment booked.");
    }
}
