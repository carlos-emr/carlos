/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7GatewayHarness;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Optional;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The clinician's search over HL7 from the page to the message for OLIS and back. */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS HL7 search of a clinician")
class OlisHl7SearchUnitTest {

    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();
    private final DemographicDao charts = mock(DemographicDao.class);
    private final OlisConfigDao settings = mock(OlisConfigDao.class);
    private final OlisNomenclatureLoaderService codeLists = mock(OlisNomenclatureLoaderService.class);
    private final Demographic chart = new Demographic();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/olis/query");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        chart.setDemographicNo(7);
        chart.setLastName("FAKE-LAST");
        chart.setFirstName("FAKE-FIRST");
        chart.setHin("0000000001");
        chart.setSex("F");
        chart.setYearOfBirth("1985");
        chart.setMonthOfBirth("05");
        chart.setDateOfBirth("10");
        when(charts.getDemographicById(7)).thenReturn(chart);
        OlisConfig config = new OlisConfig();
        config.setEnabled(true);
        config.setHl7SoapEnabled(true);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        when(codeLists.findRequestCategoryByCode(any())).thenReturn(Optional.empty());
        request.setParameter("demographicNo", "7");
        request.setParameter("transport", "HL7_SOAP");
        request.setParameter("startDate", "2026-12-01");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), OlisHl7GatewayHarness.login());
        ActionContext.of(new java.util.HashMap<>()).bind();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @Test
    void shouldRecordTheOverride_whenTheChartLacksWhatOlisNeeds() throws Exception {
        chart.setHin(null);
        override("EMERGENCY", "FAKE reason");

        assertThat(search().get("ok").asBoolean()).isFalse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(olis.sent).isEmpty();
        assertThat(olis.overrides).singleElement().satisfies(row -> {
            assertThat(row.getProviderNo()).isEqualTo("101");
            assertThat(row.getDemographicNo()).isEqualTo(7);
            assertThat(row.getConsentBasis()).isEqualTo("EMERGENCY");
            assertThat(row.getReasonText()).isEqualTo("FAKE reason");
            assertThat(row.getPcoiOutcomeCode()).isEqualTo("HL7_NOT_SENT");
        });
    }

    /** Without a reason nobody has decided anything yet; the page asks for it. */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldAskForAReason_beforeAnOverrideIsRecorded(String reason) throws Exception {
        override("PATIENT_EXPRESS", reason);

        assertThat(search().get("message").asText()).contains("reason is required");

        assertThat(olis.events).isEmpty();
    }

    private void override(String basis, String reason) {
        request.setParameter("consentOverride", "true");
        request.setParameter("consentBasis", basis);
        request.setParameter("consentReason", reason);
    }

    private JsonNode search() throws Exception {
        new ExecuteOlisQuery2Action(olis.rights, olis.availability, settings, charts, olis.gateway,
                new OlisFhirBundleParser(), new OlisHl7v251ResponseParser(), olis.coordinator, codeLists).execute();
        return new ObjectMapper().readTree(response.getContentAsString());
    }
}
