/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.CdmReportContexts;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pages show the errors of their controller as text, each error once and in the box that the page has for them. An error can
 * hold what a user typed or the name of a file, and most of these pages once wrote it as it was.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("mvc")
@DisplayName("Errors of a controller in the box of its page")
class ErrorListPagesJspIntegrationTest {

    private static final String HOSTILE = "<img src=x onerror=alert(1)> is invalid";
    private static final String HOSTILE_ENCODED = "&lt;img src=x onerror=alert(1)&gt; is invalid";
    private static final String ORDINARY = "FAKE ordinary message";
    private static final String BOX = "div.action-errors, div.alert-danger";
    private static final String CDM_REPORT = "oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    static List<String> pages() {
        return List.of(
                "billing/CA/BC/dxcode_svccode_assoc",
                "billing/CA/BC/manageSVCDXAssoc",
                "billing/CA/ON/endYearStatement",
                "eform/partials/import",
                "encounter/echarthistoryprint",
                "encounter/encounterPrint",
                "encounter/immunization/config/CreateImmunizationSetConfig",
                "encounter/immunization/config/CreateImmunizationSetInit",
                "encounter/oscarConsultationRequest/config/AddDepartment",
                "encounter/oscarMeasurements/AddMeasurementGroup",
                "encounter/oscarMeasurements/AddMeasurementStyleSheet",
                "encounter/oscarMeasurements/AddMeasurementType",
                "encounter/oscarMeasurements/Customization",
                "encounter/oscarMeasurements/DefineNewMeasurementGroup",
                "encounter/oscarMeasurements/DisplayHistory",
                "encounter/oscarMeasurements/DisplayMeasurementStyleSheet",
                "encounter/oscarMeasurements/DisplayMeasurementTypes",
                "encounter/oscarMeasurements/EditMeasurementGroup",
                "encounter/oscarMeasurements/EditMeasurementGroupStyle",
                "encounter/oscarMeasurements/ProcessAddMeasurementGroupAction",
                "encounter/oscarMeasurements/ProcessEditMeasurementGroupAction",
                "encounter/oscarMeasurements/SelectMeasurementGroup",
                "error/failure",
                "form/formXmlUpload",
                "oscarReport/oscarMeasurements/CDMReport",
                CDM_REPORT,
                "oscarReport/obec",
                "oscarResearch/oscarDxResearch/dxResearchCustomization",
                "report/ManageLetters");
    }

    @BeforeAll
    static void start() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp(pages().stream().map(ErrorListPagesJspIntegrationTest::file).toArray(String[]::new))
                .grantRole("doctor", "x", security)
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(EChartDao.class, mock(EChartDao.class))
                .bean(LogLettersDao.class, mock(LogLettersDao.class))
                .bean(ReportLettersDao.class, mock(ReportLettersDao.class))
                .bean(PatientLetterTokenLoader.class, mock(PatientLetterTokenLoader.class))
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @MethodSource("pages")
    @DisplayName("should show each error once, as text and in the box")
    void shouldShowErrorsAsText_inTheBox(String page) throws Exception {
        RenderedPage drawn = draw(page, Map.of("actionErrors", List.of(HOSTILE, ORDINARY)));

        Element box = drawn.document().select(BOX).first();
        assertThat(box).isNotNull();
        assertThat(box.select("> ul > li > span").eachText()).containsExactly(HOSTILE, ORDINARY);
        assertThat(drawn.body()).containsOnlyOnce(HOSTILE_ENCODED).containsOnlyOnce(ORDINARY).doesNotContain(HOSTILE);
    }

    @ParameterizedTest
    @MethodSource("pages")
    @DisplayName("should have no box without errors")
    void shouldHaveNoBox_withoutErrors(String page) throws Exception {
        assertThat(draw(page, Map.of()).document().select(BOX)).isEmpty();
    }

    /** The page ends when it has sent the user away. */
    @ParameterizedTest
    @ValueSource(strings = {"encounter/oscarMeasurements/AddMeasurementStyleSheet", "form/formXmlUpload", "oscarReport/obec"})
    @DisplayName("should end the page when it has sent somebody to the login page")
    void shouldEndPage_whenNobodyIsSignedIn(String page) throws Exception {
        AtomicBoolean drawn = new AtomicBoolean();
        List<String> errors = new AbstractList<>() {
            @Override
            public String get(int position) {
                return ORDINARY;
            }

            @Override
            public int size() {
                drawn.set(true);
                return 1;
            }
        };

        RenderedPage answer = send(page, request -> {
            request.getSession().removeAttribute("user");
            request.setAttribute("actionErrors", errors);
        });

        assertThat(answer.status()).isEqualTo(302);
        assertThat(answer.header("Location").orElseThrow()).endsWith("/logoutPage");
        assertThat(drawn).as("the page looked at its errors").isFalse();
    }

    @Test
    @DisplayName("should show the errors of the fields of a report in the same box")
    void shouldShowErrorsOfFields_inTheSameBox() throws Exception {
        Document report = draw(CDM_REPORT, Map.of("actionErrors", List.of(ORDINARY), "fieldErrors",
                Map.of("startDateA", List.of(HOSTILE)))).document();

        assertThat(report.select("div.action-errors[role=alert] > ul > li > span").eachText())
                .containsExactly(ORDINARY, HOSTILE);
        assertThat(report.select("img[src=x]")).isEmpty();
    }

    private static RenderedPage draw(String page, Map<String, Object> messages) throws Exception {
        return send(page, request -> messages.forEach(request::setAttribute)).assertOk();
    }

    private static RenderedPage send(String page, JspRenderServer.RequestSetup change) throws Exception {
        return server.request(file(page)).parameter("demographicNo", "1").parameter("demographic_no", "1")
                .render(request -> {
                    var session = request.getSession();
                    session.setAttribute("userrole", "doctor");
                    session.setAttribute("user", "999998");
                    LoggedInInfo clinician = new LoggedInInfo();
                    clinician.setLoggedInProvider(new Provider("999998"));
                    LoggedInInfo.setLoggedInInfoIntoSession(session, clinician);
                    request.setAttribute("demographicNo", 1);
                    request.setAttribute("assocs", new ArrayList<>());
                    request.setAttribute(CdmReportContexts.PARAMETER, "FAKE");
                    change.prepare(request);
                });
    }

    private static String file(String page) {
        return "/WEB-INF/jsp/" + page + ".jsp";
    }
}
