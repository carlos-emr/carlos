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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAvailability;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrRxLinksViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@code GET dhdr/rxLinks}: the patient check comes first, only GET is answered, the route
 * exists on Ontario installs only, and the fragment's model follows DHDR's state. It reads no
 * patient data, so it writes no audit entry. Every patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrRxLinksActionUnitTest {

    private static final int DEMO = 123;
    private static final String FORMULARY = "https://formulary.fake.example/";
    private static final String EAP = "https://eap.fake.example/SADIE";

    private final LoggedInInfo loggedIn = new LoggedInInfo();
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DhdrAvailabilityResolver availabilityResolver = mock(DhdrAvailabilityResolver.class);
    private final DhdrSettings settings = new DhdrSettings(false, "DHDR", DhdrQueryProfile.DOCUMENT_BUNDLE_2025,
            "dhdr/Bundle", "FHIR_iss", "PCOI_url", "hub.url", List.of(), DhdrSearchDefault.STANDARD,
            LocalDate.of(1900, 1, 1), 50, 1000, 120, 300, "https://fake.example/dhdr", FORMULARY, EAP, 1L);

    private IntegrationPages pages;
    private MockedStatic<LogAction> log;

    @BeforeEach
    void setUp() {
        loggedIn.setLoggedInProvider(new Provider("999998"));
        log = mockStatic(LogAction.class);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(true);
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.available(settings));
        pages = IntegrationPages.of(DhdrPageController.class, security, availabilityResolver).as(loggedIn);
    }

    @AfterEach
    void tearDown() {
        log.close();
    }

    private DhdrRxLinksViewModel model() {
        return (DhdrRxLinksViewModel) pages.attribute("model");
    }

    @Test
    @DisplayName("should render the three links for the patient when DHDR can be used")
    void shouldRenderLinks_whenDhdrAvailable() throws Exception {
        pages.get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.page()).isEqualTo("dhdr/rxLinks");
        assertThat(model().showHistory()).isTrue();
        assertThat(model().historyPath()).isEqualTo("/dhdr/history?demographicNo=123");
        assertThat(model().coverageLinks()).extracting(DhdrRxLinksViewModel.Link::url).containsExactly(FORMULARY, EAP);
        assertThat(pages.response().getHeader("Cache-Control")).contains("no-store");
        log.verifyNoInteractions();
    }

    @Test
    @DisplayName("should render the coverage links alone when DHDR is switched off")
    void shouldRenderCoverageLinks_whenDhdrDisabled() throws Exception {
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.disabled(settings));

        pages.get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.page()).isEqualTo("dhdr/rxLinks");
        assertThat(model().showHistory()).isFalse();
        assertThat(model().coverageLinks()).hasSize(2);
    }

    @Test
    @DisplayName("should render an empty fragment when the DHDR tables cannot be read")
    void shouldRenderEmptyFragment_whenSchemaNotReady() throws Exception {
        when(availabilityResolver.resolve()).thenReturn(DhdrAvailability.schemaNotReady());

        pages.get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.page()).isEqualTo("dhdr/rxLinks");
        assertThat(model()).isEqualTo(DhdrRxLinksViewModel.EMPTY);
    }

    @Test
    @DisplayName("should answer 404 outside Ontario")
    void shouldAnswerNotFound_whenNotOntario() throws Exception {
        pages.in("BC").get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.response().getStatus()).isEqualTo(404);
        assertThat(pages.attribute("model")).isNull();
        verifyNoInteractions(availabilityResolver);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    @DisplayName("should refuse any method but GET before reading DHDR's state")
    void shouldAnswerMethodNotAllowed_whenNotGet(String method) throws Exception {
        pages.send(method, "/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.response().getStatus()).isEqualTo(405);
        assertThat(pages.response().getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(availabilityResolver);
    }

    @Test
    @DisplayName("should refuse a user without prescription read for this patient")
    void shouldRefuse_whenNoRxReadForPatient() throws Exception {
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMO))).thenReturn(false);

        pages.get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
        verifyNoInteractions(availabilityResolver);
    }

    @Test
    @DisplayName("should refuse a user who may not open this patient's record")
    void shouldRefuse_whenPatientRecordClosedToUser() throws Exception {
        when(security.isAllowedAccessToPatientRecord(any(), eq(DEMO))).thenReturn(false);

        pages.get("/dhdr/rxLinks", "demographicNo", "123");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
        verifyNoInteractions(availabilityResolver);
    }

    @Test
    @DisplayName("should refuse a request that names no patient")
    void shouldRefuse_whenNoPatientNamed() throws Exception {
        pages.get("/dhdr/rxLinks");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_rx)");
        verifyNoInteractions(availabilityResolver);
    }
}
