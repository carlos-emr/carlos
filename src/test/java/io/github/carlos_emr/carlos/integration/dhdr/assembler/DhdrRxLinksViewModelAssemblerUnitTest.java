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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrRxLinksViewModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The DHDR links on the prescribing screen: which links show in each state, and that a stored
 * address becomes a link only when it is an {@code https} address the settings page accepts.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrRxLinksViewModelAssemblerUnitTest {

    private static final int DEMO = 123;
    private static final String FORMULARY = "https://formulary.fake.example/check-medication-coverage/";
    private static final String EAP = "https://eap.fake.example/SADIE?lang=en#top";
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    private final DhdrRxLinksViewModelAssembler assembler = new DhdrRxLinksViewModelAssembler();

    private static DhdrSettings settings(String serviceLabel, String formularyUrl, String eapUrl) {
        return new DhdrSettings(true, serviceLabel, DhdrQueryProfile.DOCUMENT_BUNDLE_2025, "dhdr/Bundle",
                "FHIR_iss", "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD, LocalDate.of(1900, 1, 1),
                50, 1000, 120, 300, "https://fake.example/disclaimer", formularyUrl, eapUrl, 1L);
    }

    @Test
    @DisplayName("should show the DHDR link and both coverage links when DHDR can be used")
    void shouldShowAllLinks_whenDhdrAvailable() {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.available(settings("FAKE DHDR", FORMULARY, EAP)), DEMO, ENGLISH);

        assertThat(model.showHistory()).isTrue();
        assertThat(model.historyLabel()).isEqualTo("FAKE DHDR");
        assertThat(model.historyTitle()).isEqualTo("Open FAKE DHDR for this patient in a new window");
        assertThat(model.historyPath()).isEqualTo("/dhdr/history?demographicNo=123");
        assertThat(model.coverageLinks()).extracting(DhdrRxLinksViewModel.Link::kind,
                DhdrRxLinksViewModel.Link::label, DhdrRxLinksViewModel.Link::url).containsExactly(
                org.assertj.core.groups.Tuple.tuple("formulary", "ODB Formulary", FORMULARY),
                org.assertj.core.groups.Tuple.tuple("eap", "EAP (SADIE)", EAP));
        assertThat(model.coverageLinks()).allSatisfy(link -> assertThat(link.title()).isNotBlank()
                .doesNotStartWith("dhdr.rxLinks."));
    }

    @Test
    @DisplayName("should still show the DHDR link when DHDR is switched on but not set up")
    void shouldShowHistoryLink_whenNotSetUp() {
        DhdrRxLinksViewModel model = assembler.assemble(DhdrAvailability.notSetUp(
                List.of(DhdrAvailability.Missing.ENDPOINT_VALUE), settings("DHDR", FORMULARY, EAP)), DEMO, ENGLISH);

        assertThat(model.showHistory()).isTrue();
        assertThat(model.coverageLinks()).hasSize(2);
    }

    @Test
    @DisplayName("should show only the coverage links when DHDR is switched off")
    void shouldShowOnlyCoverageLinks_whenDisabled() {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.disabled(settings("DHDR", FORMULARY, EAP)), DEMO, ENGLISH);

        assertThat(model.showHistory()).isFalse();
        assertThat(model.historyLabel()).isEmpty();
        assertThat(model.historyPath()).isEmpty();
        assertThat(model.coverageLinks()).extracting(DhdrRxLinksViewModel.Link::kind)
                .containsExactly("formulary", "eap");
    }

    @Test
    @DisplayName("should show no links when the DHDR settings cannot be read")
    void shouldShowNothing_whenSchemaNotReady() {
        assertThat(assembler.assemble(DhdrAvailability.schemaNotReady(), DEMO, ENGLISH))
                .isEqualTo(DhdrRxLinksViewModel.EMPTY);
        assertThat(assembler.assemble(DhdrAvailability.notOntario(), DEMO, ENGLISH))
                .isEqualTo(DhdrRxLinksViewModel.EMPTY);
    }

    @Test
    @DisplayName("should use the standard label when the service label is blank")
    void shouldUseStandardLabel_whenServiceLabelBlank() {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.available(settings("  ", FORMULARY, EAP)), DEMO, ENGLISH);

        assertThat(model.historyLabel()).isEqualTo("DHDR");
        assertThat(model.historyTitle()).isEqualTo("Open DHDR for this patient in a new window");
    }

    @Test
    @DisplayName("should hide the DHDR link when the request names no patient")
    void shouldHideHistoryLink_whenNoPatient() {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.available(settings("DHDR", FORMULARY, EAP)), 0, ENGLISH);

        assertThat(model.showHistory()).isFalse();
        assertThat(model.coverageLinks()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "http://formulary.fake.example/", "javascript:alert(1)",
            "data:text/html,FAKE", "https://", "https://user:pw@formulary.fake.example/",
            "https://formulary.fake.example/a b", "https://formulary.fake.example/\"x", "//formulary.fake.example/",
            "HTTPS://formulary.fake.example/", " https://formulary.fake.example/"})
    @DisplayName("should leave out a stored coverage address the settings page would refuse")
    void shouldOmitCoverageLink_whenAddressNotHttpsLink(String stored) {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.disabled(settings("DHDR", stored, EAP)), DEMO, ENGLISH);

        assertThat(model.coverageLinks()).extracting(DhdrRxLinksViewModel.Link::kind).containsExactly("eap");
    }

    @Test
    @DisplayName("should leave out a missing or overlong coverage address")
    void shouldOmitCoverageLink_whenAddressMissingOrTooLong() {
        String overlong = "https://formulary.fake.example/" + "a".repeat(600);
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.disabled(settings("DHDR", null, overlong)), DEMO, ENGLISH);

        assertThat(model.coverageLinks()).isEmpty();
    }

    @Test
    @DisplayName("should word the links in the page's language")
    void shouldWordLinks_inPageLanguage() {
        DhdrRxLinksViewModel model = assembler.assemble(
                DhdrAvailability.available(settings("DHDR", FORMULARY, EAP)), DEMO,
                ResourceBundle.getBundle("oscarResources", Locale.FRENCH));

        assertThat(model.historyTitle()).isEqualTo("Ouvrir DHDR pour ce patient dans une nouvelle fenêtre");
        assertThat(model.coverageLinks()).extracting(DhdrRxLinksViewModel.Link::label)
                .containsExactly("Formulaire du PMO", "PAE (SADIE)");
    }

    @Test
    @DisplayName("should refuse a missing availability or bundle")
    void shouldRefuse_whenArgumentMissing() {
        assertThatThrownBy(() -> assembler.assemble(null, DEMO, ENGLISH)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> assembler.assemble(DhdrAvailability.notOntario(), DEMO, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("should keep the view model's text non-null and its list unmodifiable")
    void shouldNormaliseFields_forViewModelContract() {
        DhdrRxLinksViewModel model = new DhdrRxLinksViewModel(false, null, null, null, null);

        assertThat(model.historyLabel()).isEmpty();
        assertThat(model.historyTitle()).isEmpty();
        assertThat(model.historyPath()).isEmpty();
        assertThat(model.coverageLinks()).isEmpty();
        assertThatThrownBy(() -> model.coverageLinks().add(null)).isInstanceOf(UnsupportedOperationException.class);
    }
}
