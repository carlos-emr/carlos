/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.log;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The patient's audit page shows every row of the patient's trail, in words where the row has only a method name. */
@Tag("integration")
@Tag("demographic")
@DisplayName("Patient audit page")
class DemographicAuditJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/demographic/demographicAudit.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final List<OscarLog> LOG = new ArrayList<>();

    private static io.github.carlos_emr.carlos.demographic.pageUtil.DemographicAuditViewModelAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.getDemographic("101")).thenReturn(patient);
        OscarLogDao log = mock(OscarLogDao.class);
        when(log.findByDemographicId(101)).thenAnswer(_ -> new ArrayList<>(LOG));
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProviderName(any())).thenReturn("FAKE-Doctor, Ann");
        assembler = new io.github.carlos_emr.carlos.demographic.pageUtil.DemographicAuditViewModelAssembler(
                patients, log, providers);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Elements cells(String language, String action, String content, String data) throws Exception {
        OscarLog entry = new OscarLog();
        entry.setAction(action);
        entry.setContent(content);
        entry.setData(data);
        entry.setProviderNo("999998");
        entry.setDemographicId(101);
        LOG.clear();
        LOG.add(entry);
        var audit = assembler.assemble("101");
        Elements rows = server.request(PAGE).header("Accept-Language", language).parameter("demographic_no", "101")
                .render(request -> {
                    request.getSession().setAttribute("user", "999998");
                    request.getSession().setAttribute("userrole", "doctor");
                    request.setAttribute("audit", audit);
                }).assertOk().document().select("#auditLog tbody tr");
        assertThat(rows).as("rows of the audit trail").hasSize(1);
        return rows.first().select("td");
    }

    @ParameterizedTest
    @CsvSource({
            "DemographicManager.mergeDemographics, Chart merged into another patient's chart",
            "DemographicManager.unmergeDemographics, Chart separated from the chart it was merged into",
            "DemographicManager.getMergedDemographics, Looked up which charts are merged into this one",
            "DemographicManager.findSDMByDemographicNo, Viewed the substitute decision makers",
            "PatientConsentManager.getAllConsentsByDemographic, Viewed the patient's consents",
            "PatientConsentManager.changeConsent, Changed a consent of the patient"
    })
    @DisplayName("an action that stored only the patient is shown in words")
    void shouldShowTheActionInWords_whenTheRowHasNoContent(String action, String words) throws Exception {
        assertThat(cells("en", action, null, "id=5")).extracting(Element::text)
                .endsWith("FAKE-Doctor, Ann", words, "", "", "id=5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"es", "fr", "pl", "pt-BR"})
    @DisplayName("the words are translated")
    void shouldTranslateTheWords_inEveryLanguage(String language) throws Exception {
        for (String action : List.of("DemographicManager.mergeDemographics",
                "DemographicManager.unmergeDemographics", "DemographicManager.getMergedDemographics",
                "DemographicManager.findSDMByDemographicNo", "PatientConsentManager.getAllConsentsByDemographic",
                "PatientConsentManager.changeConsent")) {
            assertThat(cells(language, action, null, null).get(2).text())
                    .doesNotContain("Manager").doesNotContain("???").doesNotContain("''")
                    .doesNotContain("patient's").doesNotContain("Looked").doesNotContain("Viewed").doesNotContain("Changed")
                    .isNotBlank();
        }
    }

    @Test
    @DisplayName("any other action is shown as stored, encoded")
    void shouldShowTheStoredAction_whenItHasNoWords() throws Exception {
        Element action = cells("en", "FAKE <b>new</b> action", null, null).get(2);

        assertThat(action.text()).isEqualTo("FAKE <b>new</b> action");
        assertThat(action.children()).isEmpty();
        assertThat(cells("en", "read", "demographic", null).eachText()).contains("read", "demographic");
    }
}
