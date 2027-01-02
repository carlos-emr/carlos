/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/**
 * The links of a patient's consultation list. A browser percent-decodes the text of a
 * {@code javascript:} address before it runs it, so an address inside one loses its encoding: an
 * apostrophe ends the script text and an ampersand starts another parameter.
 */
@Tag("integration")
@Tag("consultation")
class DisplayDemographicConsultationRequestsJspIntegrationTest {
    private static final String PAGE =
            "/WEB-INF/jsp/encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp";
    private static final String OPENS_ITS_OWN_ADDRESS = "encounter.demographicConsultations.open";
    private static final ProviderData SIGNED_IN = new ProviderData();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static CarlosDemographicConsultationsViewModelAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Consult");
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), anyString())).thenReturn(patient);
        when(patients.getDemographic(any(), anyInt())).thenReturn(patient);
        when(patients.getDemographicFormattedNames(any(), any())).thenReturn(Map.of(42, "FAKE-Consult, FAKE-Pat"));
        ProviderDataDao providers = mock(ProviderDataDao.class);
        when(providers.findByProviderNo("900001")).thenReturn(SIGNED_IN);
        ProviderDao providerDao = mock(ProviderDao.class);
        ConsultationRequestDao requests = mock(ConsultationRequestDao.class);
        when(requests.getConsultationListRows(42)).thenReturn(List.of(new ConsultationListRow(9, "1", 42, null, null,
                53, 53, "FAKE Service", null, null, null, null, null, null, "2", null, null, null, null, null, null, false)));
        ConsultationRequestExtDao requestExts = mock(ConsultationRequestExtDao.class);
        assembler = new CarlosDemographicConsultationsViewModelAssembler(
                patients, providers, providerDao, requests, requestExts);
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x")
                .bean(DemographicManager.class, patients)
                .bean(ProviderDataDao.class, providers)
                .bean(ProviderDao.class, providerDao)
                .bean(ConsultationRequestDao.class, requests)
                .bean(ConsultationRequestExtDao.class, requestExts)
                .bean(ConsultationServiceDao.class, mock(ConsultationServiceDao.class))
                .bean(ContactDao.class, mock(ContactDao.class))
                .bean(FaxClientLogDao.class, mock(FaxClientLogDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page() throws Exception {
        return server.request(PAGE).parameter("de", "42").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "900001");
            request.setAttribute("page", assembler.assemble(request, null, 42));
        }).assertOk().document();
    }

    private static Map<String, String> parameters(Element link) {
        return Arrays.stream(URI.create(link.attr("href")).getRawQuery().split("&"))
                .map(parameter -> parameter.split("=", 2))
                .collect(Collectors.toMap(parameter -> parameter[0],
                        parameter -> URLDecoder.decode(parameter[1], StandardCharsets.UTF_8)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE Women's Team", "FAKE A & B <100%>", "FAKE Équipe + \"1\""})
    void shouldOpenANewConsultation_forAnyTeamName(String team) throws Exception {
        SIGNED_IN.setTeam(team);

        Element link = page().selectFirst("a.btn-primary");

        assertThat(link.attr("href")).startsWith(JspRenderServer.CONTEXT_PATH
                + "/encounter/oscarConsultationRequest/ViewConsultationFormRequest?");
        assertThat(parameters(link)).containsOnly(Map.entry("de", "42"), Map.entry("teamVar", team));
        assertThat(link.attr("data-on-click")).isEqualTo(OPENS_ITS_OWN_ADDRESS);
        assertThat(link.hasAttr("onclick")).isFalse();
    }

    @Test
    void shouldOpenAListedConsultation_fromItsPatientAndService() throws Exception {
        List<Element> links = page().select("#consultTable a");

        assertThat(links).extracting(Element::text).containsExactly("FAKE-Consult, FAKE-Pat", "FAKE Service");
        assertThat(links).allSatisfy(link -> {
            assertThat(link.attr("href")).startsWith(JspRenderServer.CONTEXT_PATH + "/encounter/ViewRequest?");
            assertThat(parameters(link)).containsOnly(Map.entry("de", "42"), Map.entry("requestId", "9"));
            assertThat(link.attr("data-on-click")).isEqualTo(OPENS_ITS_OWN_ADDRESS);
            assertThat(link.hasAttr("onclick")).isFalse();
        });
    }
}
