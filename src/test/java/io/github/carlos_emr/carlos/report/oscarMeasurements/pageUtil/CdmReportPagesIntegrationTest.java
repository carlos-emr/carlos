/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The three chronic disease reports from the choice of a group to a refused form, sent through the page servlet
 * and drawn by the real pages.
 *
 * <p>Two things are lost without a word if the servlet does not pass them on: the {@code value(...)} names of
 * these pages, which leave a report without rows, and the messages of a refusal, which make the page forget
 * what was typed.</p>
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("report")
@Tag("measurement")
@DisplayName("Chronic disease report pages")
class CdmReportPagesIntegrationTest {

    private static final String GROUP = "FAKE group";
    private static final String TYPE = "AACP";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final FormsDao REPORTS = mock(FormsDao.class);

    @BeforeAll
    static void start() throws Exception {
        MeasurementGroup member = new MeasurementGroup();
        member.setName(GROUP);
        member.setTypeDisplayName("Asthma Action Plan");
        MeasurementGroupDao groups = mock(MeasurementGroupDao.class);
        when(groups.findByName(GROUP)).thenReturn(new ArrayList<>(List.of(member)));

        MeasurementType plan = mock(MeasurementType.class);
        when(plan.getId()).thenReturn(6);
        when(plan.getType()).thenReturn(TYPE);
        when(plan.getTypeDisplayName()).thenReturn("Asthma Action Plan");
        when(plan.getTypeDescription()).thenReturn("Asthma Action Plan");
        when(plan.getMeasuringInstruction()).thenReturn("Provided/Revised/Reviewed");
        when(plan.getValidation()).thenReturn("18");
        MeasurementTypeDao types = mock(MeasurementTypeDao.class);
        when(types.findByTypeDisplayName("Asthma Action Plan")).thenReturn(List.of(plan));
        MeasurementDao measurements = mock(MeasurementDao.class);
        when(measurements.findDistinctMeasuringInstructionsByTypes(anyCollection()))
                .thenReturn(Map.of(TYPE, List.of("Yes/No")));

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_report"), eq("r"), isNull())).thenReturn(true);

        server = JspRenderServer.builder(directory).grantRole("doctor", "x", security)
                .bean(MeasurementGroupDao.class, groups).bean(MeasurementTypeDao.class, types)
                .bean(MeasurementDao.class, measurements).bean(ValidationsDao.class, mock(ValidationsDao.class))
                .bean(FormsDao.class, REPORTS)
                .controller(RptSelectCDMReportController.class, () -> newController(RptSelectCDMReportController.class))
                .controller(RptInitializePatientsMetGuidelineCDMReportController.class,
                        () -> newController(RptInitializePatientsMetGuidelineCDMReportController.class))
                .controller(RptInitializePatientsInAbnormalRangeCDMReportController.class,
                        () -> newController(RptInitializePatientsInAbnormalRangeCDMReportController.class))
                .controller(RptInitializeFrequencyOfRelevantTestsCDMReportController.class,
                        () -> newController(RptInitializeFrequencyOfRelevantTestsCDMReportController.class))
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "patientWhoMetGuideline, value(measurementType0), guidelineCheckbox, startDateB",
            "patientInAbnormalRange, value(measurementTypeC0), abnormalCheckbox, startDateC",
            "freqencyOfReleventTests, value(measurementTypeD0), frequencyCheckbox, startDateD"})
    @DisplayName("should show the reason and what was typed when a report is refused")
    void shouldShowTheReasonAndWhatWasTyped_whenRefused(String report, String type, String row, String date)
            throws Exception {
        Browser browser = new Browser();
        browser.choose(report);
        assertThat(browser.form.select("[name=" + quoted(type) + "]").eachAttr("value")).containsExactly(TYPE);
        assertThat(browser.page.select("[role=alert]")).isEmpty();
        assertThat(browser.form.selectFirst("[name=" + row + "]").hasAttr("checked")).isFalse();

        browser.form.selectFirst("[name=" + row + "]").attr("checked", "");
        browser.form.selectFirst("[name=" + date + "]").val("FAKE <b>day");
        browser.submit();

        assertThat(browser.page.select("[role=alert] li").eachText()).contains("The date of " + TYPE + " is invalid");
        assertThat(browser.form.selectFirst("[name=" + date + "]").val()).isEqualTo("FAKE <b>day");
        assertThat(browser.form.selectFirst("[name=" + row + "]").hasAttr("checked")).isTrue();
        verifyNoInteractions(REPORTS);
    }

    /** The servlet refuses such a form before the controller runs. */
    @Test
    @DisplayName("should show the reason and what was typed when a number cannot be read")
    void shouldShowTheReasonAndWhatWasTyped_whenNumberIsUnreadable() throws Exception {
        Browser browser = new Browser();
        browser.choose("freqencyOfReleventTests");

        browser.form.selectFirst("[name=frequencyCheckbox]").attr("checked", "");
        browser.form.selectFirst("[name=exactly]").val("two");
        browser.form.selectFirst("[name=moreThan]").val("3");
        browser.form.selectFirst("[name=lessThan]").val("1");
        browser.submit();

        assertThat(browser.page.select("[role=alert] li").eachText())
                .containsExactly("The value in the field \"exactly\" could not be read.");
        assertThat(browser.form.selectFirst("[name=exactly]").val()).isEqualTo("two");
        assertThat(browser.form.selectFirst("[name=moreThan]").val()).isEqualTo("3");
        assertThat(browser.form.selectFirst("[name=frequencyCheckbox]").hasAttr("checked")).isTrue();
        verifyNoInteractions(REPORTS);
    }

    private static String quoted(String name) {
        return "\"" + name + "\"";
    }

    /** One user who chooses a report and sends its form as the page shows it. */
    private static final class Browser {

        private String session;
        private Document page;
        private FormElement form;

        private void choose(String report) throws Exception {
            show(server.open("/oscarReport/oscarMeasurements/SelectCDMReport").post()
                    .parameter("value(CDMgroup)", GROUP).parameter("forward", report));
        }

        private void submit() throws Exception {
            JspRenderServer.Request request = server
                    .open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length())).post();
            form.formData().forEach(field -> request.parameter(field.key(), field.value()));
            show(request);
        }

        private void show(JspRenderServer.Request request) throws Exception {
            if (session != null) {
                request.header("Cookie", session);
            }
            JspRenderServer.RenderedPage answer = request.render(CdmReportPagesIntegrationTest::signIn).assertOk();
            answer.header("Set-Cookie").ifPresent(cookie -> session = cookie.substring(0, cookie.indexOf(';')));
            page = answer.document();
            form = (FormElement) page.selectFirst("form[action*=oscarMeasurements]");
        }
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
    }
}
