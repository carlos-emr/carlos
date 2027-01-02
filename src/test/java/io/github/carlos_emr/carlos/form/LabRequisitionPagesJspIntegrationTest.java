/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.form.web.AnnualAndLabReqFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The original pages of the Ontario laboratory requisitions. The two current ones are opened with an order that the antenatal
 * record hands over in the session or from saved history, the oldest one with the chart of a small database.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("form")
class LabRequisitionPagesJspIntegrationTest {
    private static final String PATIENT = "1001";
    private static final String CLINIC_CODE = "clinic_code";
    private static final String BIRTH_DATE = "birthDate";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static SingleConnectionDataSource chart;
    private static AnnualAndLabReqFormPageAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        chart = new SingleConnectionDataSource("jdbc:h2:mem:lab_pages_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "", true);
        var db = new JdbcTemplate(chart);
        db.execute("""
                CREATE TABLE demographic (demographic_no INT, last_name VARCHAR(30), first_name VARCHAR(30), sex CHAR(1), address VARCHAR(60),
                  city VARCHAR(50), province VARCHAR(20), postal VARCHAR(9), hin VARCHAR(20), ver CHAR(3), phone VARCHAR(20),
                  year_of_birth CHAR(4), month_of_birth CHAR(2), date_of_birth CHAR(2), provider_no VARCHAR(6))""");
        db.execute("""
                CREATE TABLE provider (provider_no VARCHAR(6), last_name VARCHAR(30), first_name VARCHAR(30),
                  ohip_no VARCHAR(20), comments VARCHAR(255), billing_no VARCHAR(20))""");
        db.execute("""
                CREATE TABLE formLabReq07 (ID INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6),
                  birthDate VARCHAR(20), patientName VARCHAR(60), aci TEXT, copyAddress TEXT,
                  psa_insured VARCHAR(20), psa_uninsured VARCHAR(20), patientChartNo VARCHAR(30), formEdited TIMESTAMP)""");
        db.execute("""
                CREATE TABLE formLabReq10 (ID INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6),
                  birthDate VARCHAR(20), patientName VARCHAR(60), aci TEXT, copyAddress TEXT,
                  psa_insured VARCHAR(20), psa_uninsured VARCHAR(20), vitd_insured VARCHAR(20), vitd_uninsured VARCHAR(20),
                  patientChartNo VARCHAR(30), formEdited TIMESTAMP)""");
        var providerDao = mock(ProviderDao.class);
        var doctor = new Provider("999998");
        doctor.setLastName("FAKE-DOC");
        doctor.setFirstName("Doctor");
        doctor.setOhipNo("123456");
        doctor.setComments("");
        org.mockito.Mockito.when(providerDao.getProvider("999998")).thenReturn(doctor);
        var clinicDao = mock(ClinicDAO.class);
        var clinic = new io.github.carlos_emr.carlos.commn.model.Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("123 FAKE St");
        clinic.setClinicCity("Toronto");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("M5V 2T6");
        clinic.setClinicPhone("416-555-0100");
        org.mockito.Mockito.when(clinicDao.getClinic()).thenReturn(clinic);
        var preSetDao = mock(FrmLabReqPreSetDao.class);
        var userPropertyDao = mock(UserPropertyDAO.class);
        var programDao = mock(ProgramDao.class);
        var demographicManager = mock(DemographicManager.class);
        assembler = new AnnualAndLabReqFormPageAssembler(
                mock(ClinicalFormService.class), demographicManager, preSetDao,
                providerDao, clinicDao, programDao, userPropertyDao);
        server = JspRenderServer.builder(directory).jsp(page("07"), page("10"), page("")).grantRole("doctor", "x").bean(DataSource.class, chart)
                .bean(FrmLabReqPreSetDao.class, preSetDao).bean(ClinicDAO.class, clinicDao)
                .bean(ProviderDao.class, providerDao).bean(UserPropertyDAO.class, userPropertyDao)
                .bean(ProgramDao.class, programDao)
                .bean(DemographicManager.class, demographicManager).bean(DemographicExtDao.class, mock(DemographicExtDao.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
        if (chart != null) chart.destroy();
    }

    @AfterEach
    void removeTheSetting() {
        CarlosProperties.getInstance().remove(CLINIC_CODE);
    }

    private static String page(String edition) {
        return "/WEB-INF/jsp/form/formlabreq" + edition + ".jsp";
    }

    private static Document open(String edition, String preset, String... answers) throws Exception {
        var order = new Properties();
        order.setProperty(BIRTH_DATE, "1992/03/14");
        for (int i = 0; i < answers.length; i += 2) order.setProperty(answers[i], answers[i + 1]);
        var request = server.request(page(edition)).parameter("demographic_no", PATIENT).parameter("formId", "0").parameter("fromSession", "true");
        if (preset != null) request.parameter("labType", preset);
        return request.render(req -> {
            var login = signIn(req);
            req.getSession().setAttribute("labReq" + edition + PATIENT, order);
            attachPageModel(req, login, edition, 0, order);
        }).assertOk().document();
    }

    private static LoggedInInfo signIn(HttpServletRequest page) {
        page.getSession().setAttribute("userrole", "doctor");
        page.getSession().setAttribute("user", "999998");
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(page.getSession(), login);
        return login;
    }

    private static void attachPageModel(HttpServletRequest req, LoggedInInfo login, String edition, int formId, Properties draft) {
        var formRequest = new FormPageRequest(
                login,
                "formlabreq" + edition,
                Integer.parseInt(PATIENT),
                formId,
                false,
                req.getContextPath(),
                req.getLocale(),
                FormPageAssemblerSupport.extractRequestParameters(req),
                null,
                "doctor");
        req.setAttribute("page", assembler.resolve(formRequest, draft).orElseThrow().pageModel());
    }

    private static List<String> birthDate(Document page) {
        return Stream.of(BIRTH_DATE, "patientBirthYear", "patientBirthMth", "patientBirthDay")
                .map(name -> page.selectFirst("input[name=" + name + "]").val()).toList();
    }

    /** What the box holds in a browser, which leaves out the first line break. jsoup keeps it, so the page must have written one of its own. */
    private static String text(Document page, String name) {
        String written = page.selectFirst("textarea[name=" + name + "]").wholeText();
        assertThat(written).as(name + " begins with a line break of the page").matches("(?s)\\r?\\n.*");
        return written.replaceFirst("\\r?\\n", "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldNameWhatMustBeReviewed_beforeTheOrderIsSigned(String edition) throws Exception {
        assertThat(open(edition, null, "aci", "FAKE note").select("[role=alert]")).isEmpty();

        var notice = open(edition, "FAKEpreset", "aci", "FAKE note").select("[role=alert]");
        assertThat(notice).hasSize(1);
        assertThat(notice.select("strong").text()).isEqualTo("Review the requested tests before signing.");
        assertThat(notice.select("li").eachText()).isEqualTo(List.of("A preset cannot replace tests from a prenatal order."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldExplainBlockingPolicyBeforeSubmission_whenReopeningConflictingCoverage(String edition) throws Exception {
        var db = new JdbcTemplate(chart);
        db.update("DELETE FROM formLabReq" + edition);
        if ("07".equals(edition)) {
            db.update("""
                    INSERT INTO formLabReq07 (ID, demographic_no, provider_no, birthDate, patientName, aci, psa_insured, psa_uninsured)
                    VALUES (55, 1001, '999998', '1992/03/14', 'FAKE, Patient', 'FAKE note', 'checked=''checked''', 'checked=''checked''')""");
        } else {
            db.update("""
                    INSERT INTO formLabReq10 (ID, demographic_no, provider_no, birthDate, patientName, aci, psa_insured, psa_uninsured, vitd_insured, vitd_uninsured)
                    VALUES (55, 1001, '999998', '1992/03/14', 'FAKE, Patient', 'FAKE note', 'checked=''checked''', 'checked=''checked''', 'checked=''checked''', 'checked=''checked''')""");
        }

        var page = server.request(page(edition)).parameter("demographic_no", PATIENT).parameter("formId", "55")
                .render(req -> attachPageModel(req, signIn(req), edition, 55, null)).assertOk().document();

        var conflictBanner = page.select("[data-lab-coverage-conflict=true]");
        assertThat(conflictBanner).hasSize(1);
        assertThat(conflictBanner.select("strong").text()).contains("Saving and printing are blocked");
        assertThat(conflictBanner.text()).contains("Uncheck one payment option per test");
        assertThat(page.select("script[src*=carlosLabReqForm.js]")).hasSize(1);
        String script = Files.readString(Path.of("src/main/webapp/js/form/carlosLabReqForm.js"));
        assertThat(script).contains("function checkLabCoverage()");
        assertThat(script.split("checkAllDates\\(form\\) && checkLabCoverage\\(\\)", -1)).hasSize(4);
    }

    /** These pages answered with an error page for a chart without a complete birth date. */
    @ParameterizedTest
    @CsvSource({"07, ''", "10, ''", "07, 1992/03", "10, 1992/03"})
    void shouldOpenWithAWarning_whenTheBirthDateIsNotComplete(String edition, String birth) throws Exception {
        var page = open(edition, null, BIRTH_DATE, birth);

        assertThat(birthDate(page)).containsExactly(birth, "", "", "");
        assertThat(page.select("[role=alert]").eachText()).singleElement().asString().startsWith("The birth date is missing or incomplete");

        var complete = open(edition, null);
        assertThat(birthDate(complete)).containsExactly("1992/03/14", "1992", "03", "14");
        assertThat(complete.select("[role=alert]")).isEmpty();
    }

    /** The oldest edition always reads the chart. */
    @ParameterizedTest
    @CsvSource(value = {"1992,03,14,1992/03/14", "1992,03,'',''", "'','','',''", "NULL,NULL,NULL,''", "1992,00,14,''", "1992,03,00,''", "1992,--,14,''"}, nullValues = "NULL")
    void shouldOpenTheOldestEdition_forEveryBirthDateOfAChart(String year, String month, String day, String shown) throws Exception {
        var database = new JdbcTemplate(chart);
        database.update("DELETE FROM demographic");
        database.update("INSERT INTO demographic (demographic_no, last_name, first_name, year_of_birth, month_of_birth, date_of_birth) VALUES (?, 'FAKE-LAB', 'FAKE', ?, ?, ?)",
                Integer.valueOf(PATIENT), year, month, day);

        var page = server.request(page("")).parameter("demographic_no", PATIENT).parameter("formId", "0")
                .render(req -> attachPageModel(req, signIn(req), "", 0, null)).assertOk().document();

        assertThat(birthDate(page)).containsExactly(shown, shown.isEmpty() ? "" : "1992", shown.isEmpty() ? "" : "03", shown.isEmpty() ? "" : "14");
        assertThat(page.selectFirst("input[name=patientLastName]").val()).isEqualTo("FAKE-LAB");
        assertThat(page.select("[role=alert]")).hasSize(shown.isEmpty() ? 1 : 0);
    }

    /** A browser leaves out the first line break of a box, and every save would then take one more line away. */
    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldKeepEveryLine_whenAnAnswerBeginsWithAnEmptyLine(String edition) throws Exception {
        String note = "\n  FAKE <b>first</b> & second\nthird ";

        Document page = open(edition, null, "aci", note, "copyAddress", note);

        assertThat(text(page, "aci")).isEqualTo(note);
        assertThat(text(page, "copyAddress")).isEqualTo(note);
    }

    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldOfferTheClinicCode_onlyWhenTheOrderHasNoNote(String edition) throws Exception {
        assertThat(text(open(edition, null), "aci")).isEmpty();

        CarlosProperties.getInstance().setProperty(CLINIC_CODE, "FAKE-CODE 7");
        assertThat(text(open(edition, null), "aci")).isEqualTo(" \nFAKE-CODE 7");
        assertThat(text(open(edition, null, "aci", "FAKE note"), "aci")).isEqualTo("FAKE note");
        assertThat(text(open(edition, null, "aci", ""), "aci")).as("a note that somebody has emptied").isEmpty();
    }
}
