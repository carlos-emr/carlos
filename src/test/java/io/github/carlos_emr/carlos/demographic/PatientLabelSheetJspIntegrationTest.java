/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders the label page that the master record opens, and the sheet of labels that its form prints. */
@DisplayName("Patient label sheet")
@Tag("integration")
@Tag("demographic")
class PatientLabelSheetJspIntegrationTest {
    private static final String SETTINGS = "/WEB-INF/jsp/demographic/demographiclabelprintsetting.jsp";
    private static final String SHEET = "/WEB-INF/jsp/demographic/demographicprintdemographic.jsp";
    private static final String DEMOGRAPHIC_NO = "101";

    @TempDir
    static Path directory;
    private static final Demographic patient = new Demographic();
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Label");
        patient.setFirstName("Anne");
        patient.setAddress("1 FAKE Street");
        patient.setCity("Victoria");
        patient.setPostal("V8V 1A1");
        DemographicDao demographicDao = mock(DemographicDao.class);
        when(demographicDao.getDemographic(DEMOGRAPHIC_NO)).thenReturn(patient);
        ProviderDataDao providerDataDao = mock(ProviderDataDao.class);
        server = JspRenderServer.builder(directory).jsp(SETTINGS, SHEET).grantRole("doctor", "w")
                .bean(DemographicDao.class, demographicDao)
                .bean(ProviderDataDao.class, providerDataDao).start();
        labelSettings = new DemographicLabelPrintSettingViewModelAssembler(demographicDao, providerDataDao);
        labelSheet = new DemographicPrintLabelSheetViewModelAssembler();
    }

    private static DemographicLabelPrintSettingViewModelAssembler labelSettings;
    private static DemographicPrintLabelSheetViewModelAssembler labelSheet;

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** The first of the five labels has no address. */
    @ParameterizedTest(name = "{0} is printed as {1}")
    @CsvSource({"CA-BC, BC", "CA-ON, ON", "BC, BC", "US-WA, US-WA"})
    void shouldPrintTheProvinceSymbol_onEveryLabelWithAnAddress(String stored, String printed) throws Exception {
        patient.setProvince(stored);

        Document settings = openSettings();
        assertThat(settings.select("span.copytext").eachText()).hasSize(5);
        assertThat(addresses(settings.select("span.copytext").eachText())).hasSize(4)
                .allSatisfy(label -> assertThat(label).contains("Victoria, " + printed + ", V8V 1A1"));

        List<String> labels = printAll(settings).select("div.label-block").eachText();
        assertThat(labels).hasSize(5);
        assertThat(addresses(labels)).hasSize(4)
                .allSatisfy(label -> assertThat(label.replace(" ,", ",")).contains("Victoria, " + printed + ", V8V 1A1"));
    }

    @Test
    void shouldPrintNoProvince_whenNoneIsStored() throws Exception {
        patient.setProvince(null);

        List<String> labels = printAll(openSettings()).select("div.label-block").eachText();

        assertThat(addresses(labels)).hasSize(4).allSatisfy(label -> assertThat(label).doesNotContain("null"));
    }

    private static List<String> addresses(List<String> labels) {
        return labels.stream().map(label -> label.replace('\u00a0', ' ')).filter(label -> label.contains("1 FAKE Street"))
                .toList();
    }

    private static Document openSettings() throws Exception {
        return server.render(SETTINGS, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("authorizedPatientReadNo", DEMOGRAPHIC_NO);
            request.setAttribute("page", labelSettings.assemble(DEMOGRAPHIC_NO));
        }).assertOk().document();
    }

    /** Sends the form of the settings page as the browser does, with one of each label ticked. */
    private static Document printAll(Document settings) throws Exception {
        JspRenderServer.Request form = server.request(SHEET);
        for (Element field : settings.select("form[name=labelprint] input[type=hidden]")) {
            form.parameter(field.attr("name"), field.val());
        }
        for (String name : List.of("left", "top", "height", "gap")) {
            form.parameter(name, settings.select("input[name=" + name + "]").val());
        }
        for (int label = 1; label <= 5; label++) {
            form.parameter("label" + label + "checkbox", "checked").parameter("label" + label + "no", "1");
        }
        return form.post().render(request -> {
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("page", labelSheet.assemble(request));
        }).assertOk().document();
    }
}
