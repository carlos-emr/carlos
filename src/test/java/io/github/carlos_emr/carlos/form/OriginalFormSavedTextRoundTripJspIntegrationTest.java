/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.hibernate.cfg.Configuration;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Answers are typed into every text box of a page, saved, shown again and saved again as the page shows them. The pages are the
 * real ones, and the record classes write into the shipped tables.
 */
@DisplayName("Saving a reopened form again")
@Tag("integration")
@Tag("form")
class OriginalFormSavedTextRoundTripJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/form/";
    private static final int PATIENT = 1001;
    /** The longest one that a box and its column have the room for is typed. */
    private static final List<String> ANSWERS = List.of("R ear \"popping\" </textarea> since 5' &lt; 6'", "5'4\" &lt;<", "5'4\"");

    @TempDir
    static Path directory;

    @ParameterizedTest
    @CsvSource({
            "formannualfemale.jsp,     Annual,           head currentConcerns",
            "formannualmaleV2.jsp,     AnnualV2,         head other",
            "formDischargeSummary.jsp, DischargeSummary, admissionNotes notes",
            "formchf.jsp,              chf,              weight1 crackles1",
            "formadfv2.jsp,            AdfV2,            allergy medications",
            "formmmse.jsp,             MMSE,             diagnosis meds",
            "formperimenopausal.jsp,   PeriMenopausal,   rh_other bmd1",
            "formpalliativecare.jsp,   PalliativeCare,   signature1",
            "formbcar2007pg1.jsp,      BCAR2007,         pg1_langPref pg1_summary",
            "formbcnewbornpg1.jsp,     BCNewBorn,        c_partnerName pg1_phy1Comm",
            "formbcbirthsummo2008.jsp, BCBirthSumMo2008, c_surname labOther1"})
    void shouldKeepTheWholeText_whenAReopenedPageIsSavedAgain(String page, String form, String boxes) throws Exception {
        String table = "form" + form;
        try (var database = new BcFormTables(table);
             var factory = clinicalFactory(database, form);
             var server = server(database, mock(Rourke2017Dao.class), factory)) {
            var record = new FrmRecordFactory().factory(form);
            var typed = typed(open(server, page, 0), textColumns(database, table));
            assertThat(typed).as("the text boxes of %s", page).containsKeys(boxes.split(" "));

            int first = save(database, table, record, typed, 0);
            assertThat(stored(database, table, first, typed)).as("the record after the first save").isEqualTo(typed);

            var shown = shown(open(server, page, first), typed);
            assertThat(shown).as("the boxes of the reopened page").isEqualTo(typed);

            int second = save(database, table, record, shown, first);
            assertThat(stored(database, table, second, typed)).as("the record after the second save").isEqualTo(typed);
        }
    }

    /** The one original form that every new installation offers. */
    @ParameterizedTest
    @CsvSource({"formrourke2017p1.jsp, p1_signature1w", "formrourke2017p2.jsp, p2_signature2m", "formrourke2017p3.jsp, p3_signature9m",
            "formrourke2017p4.jsp, p4_signature48m"})
    void shouldKeepTheWholeText_whenAReopenedRourkePageIsSavedAgain(String page, String box) throws Exception {
        var saved = new AtomicReference<FormRourke2017>();
        var records = mock(Rourke2017Dao.class);
        when(records.appendRevision(any(), any())).thenAnswer(call -> {
            saved.set(call.getArgument(0));
            saved.get().setId(1);
            return saved.get().getId();
        });
        when(records.find(anyInt())).thenAnswer(call -> saved.get());
        try (var database = new BcFormTables("formRourke2017"); var server = server(database, records, null)) {
            var record = new FrmRourke2017Record();
            var typed = typed(openPart(server, page, record, 0), textColumns(database, "formRourke2017"));
            assertThat(typed).as("the text boxes of %s", page).containsKey(box);

            record.saveFormRecord(answers(typed));
            var shown = shown(openPart(server, page, record, 1), typed);
            assertThat(shown).as("the boxes of the reopened page").isEqualTo(typed);

            record.saveFormRecord(answers(shown));
            assertThat(shown(openPart(server, page, record, 1), typed)).as("the boxes after the second save").isEqualTo(typed);
        }
    }

    /** Map just the clinical form under test against its existing migration table. BC forms still use JDBC. */
    private static EntityManagerFactory clinicalFactory(BcFormTables database, String form) {
        return ClinicalForms.forFormClass(form).map(type -> {
            var configuration = new Configuration().addAnnotatedClass(type.entity());
            configuration.getProperties().putAll(new HibernateJpaVendorAdapter().getJpaPropertyMap());
            configuration.getProperties().put("hibernate.connection.datasource", database.source);
            return configuration.buildSessionFactory();
        }).orElse(null);
    }

    /** Each save commits its own version. The JSP reads it in a fresh persistence context on the server thread. */
    private static ClinicalFormService clinicalService(EntityManagerFactory factory, DemographicManager demographics,
            SecurityInfoManager security, OriginalFormTable originals) {
        var dao = new ClinicalFormDao();
        ReflectionTestUtils.setField(dao, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        ReflectionTestUtils.setField(dao, "originals", originals);
        var service = new ClinicalFormService(dao, demographics, security, mock(ClinicDAO.class),
                mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class), mock(DemographicDao.class),
                mock(ProgramDao.class), mock(AdmissionDao.class), mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
        var transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(new HibernateJpaVendorAdapter().getJpaDialect());
        var proxy = new ProxyFactory(service);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ClinicalFormService) proxy.getProxy();
    }

    private static JspRenderServer server(BcFormTables database, Rourke2017Dao rourke, EntityManagerFactory factory) throws Exception {
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), anyInt())).thenReturn(patient());
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient());
        var settings = mock(PropertyDao.class);
        when(settings.findByName(any())).thenReturn(List.of());
        database.jdbc.execute("""
                CREATE TABLE IF NOT EXISTS demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(30), first_name VARCHAR(30),
                  sex VARCHAR(10), address VARCHAR(60), city VARCHAR(50), province VARCHAR(20), postal VARCHAR(9), phone VARCHAR(20),
                  phone2 VARCHAR(20), email VARCHAR(100), hin VARCHAR(20), ver CHAR(3), year_of_birth CHAR(4), month_of_birth CHAR(2),
                  date_of_birth CHAR(2), provider_no VARCHAR(6), roster_status VARCHAR(20), family_doctor VARCHAR(80), chart_no VARCHAR(10))""");
        database.jdbc.update("""
                INSERT INTO demographic (demographic_no, last_name, first_name, sex, year_of_birth, month_of_birth, date_of_birth)
                VALUES (?, 'FAKE-ANSWERS', 'FAKE', 'F', '1990', '05', '12')""", PATIENT);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        var originals = mock(OriginalFormTable.class);
        var builder = JspRenderServer.builder(directory)
                .grantRole("doctor", "x", security)
                .bean(OriginalFormTable.class, originals)
                .bean(FormHistory.class, mock(FormHistory.class))
                .bean(DataSource.class, database.source)
                .bean(ClinicDAO.class, mock(ClinicDAO.class))
                .bean(DemographicManager.class, demographics)
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class))
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(FormGrowth0To36Dao.class, mock(FormGrowth0To36Dao.class))
                .bean(PropertyDao.class, settings)
                .bean(Rourke2017Dao.class, rourke);
        if (factory != null) {
            builder.bean(ClinicalFormService.class, clinicalService(factory, demographics, security, originals));
        }
        return builder.start();
    }

    private static Demographic patient() {
        var patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-ANSWERS");
        patient.setFirstName("FAKE");
        patient.setSex("F");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        return patient;
    }

    private static LoggedInInfo actor() {
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        return login;
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor());
    }

    private static Document open(JspRenderServer server, String page, int record) throws Exception {
        return server.request(PAGES + page).parameter("demographic_no", Integer.toString(PATIENT)).parameter("formId", Integer.toString(record))
                .parameter("provider_no", "999998").render(OriginalFormSavedTextRoundTripJspIntegrationTest::signIn).assertOk().document();
    }

    /** The complete form opens the record and includes its four pages in one HTML form. */
    private static Document openPart(JspRenderServer server, String page, FrmRourke2017Record record, int number) throws Exception {
        var answers = record.getFormRecord(null, PATIENT, number);
        return server.request(PAGES + page).parameter("demographic_no", Integer.toString(PATIENT)).parameter("formId", Integer.toString(number))
                .render(request -> {
                    signIn(request);
                    request.setAttribute("frmProperties", answers);
                    request.setAttribute("frmRecord", record);
                }).assertOk().document();
    }

    /** @return the length of every text column by its name */
    private static Map<String, Integer> textColumns(BcFormTables database, String table) {
        var columns = new TreeMap<String, Integer>();
        database.jdbc.query("SELECT COLUMN_NAME, CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS WHERE LOWER(TABLE_NAME) = LOWER(?)"
                        + " AND CHARACTER_MAXIMUM_LENGTH IS NOT NULL",
                (ResultSet row) -> { columns.put(row.getString(1), (int) Math.min(Integer.MAX_VALUE, row.getLong(2))); }, table);
        return columns;
    }

    /** @return an answer for every text box that the user can write in and that a text column belongs to */
    private static Map<String, String> typed(Document page, Map<String, Integer> columns) {
        var typed = new TreeMap<String, String>();
        for (Element box : page.select("input[type=text]:not([readonly]), textarea:not([readonly])")) {
            int length = box.hasAttr("maxlength") ? Integer.parseInt(box.attr("maxlength").strip()) : Integer.MAX_VALUE;
            int room = Math.min(length, columns.getOrDefault(box.attr("name"), 0));
            ANSWERS.stream().filter(answer -> answer.length() <= room).findFirst().ifPresent(answer -> typed.put(box.attr("name"), answer));
        }
        return typed;
    }

    private static Map<String, String> shown(Document page, Map<String, String> typed) {
        var shown = new TreeMap<String, String>();
        for (Element box : page.select("input, textarea")) if (typed.containsKey(box.attr("name"))) shown.put(box.attr("name"), box.val());
        return shown;
    }

    /** The text boxes only: H2 refuses the empty text that a page sends for a date or a number without an answer. */
    private static Properties answers(Map<String, String> boxes) {
        var answers = new Properties();
        answers.putAll(boxes);
        answers.setProperty("demographic_no", Integer.toString(PATIENT));
        answers.setProperty("provider_no", "999998");
        return answers;
    }

    private static int save(BcFormTables database, String table, FrmRecord record, Map<String, String> boxes, int sourceId) throws Exception {
        var posted = answers(boxes);
        if (record instanceof ClinicalForm) {
            posted.setProperty("formId", Integer.toString(sourceId));
            return record.saveFormRecord(actor(), posted);
        }
        // The JDBC writer inserts ID 0. MariaDB numbers it automatically, H2 keeps the 0.
        record.saveFormRecord(posted);
        int number = database.jdbc.queryForObject("SELECT MAX(ID) FROM " + table, Integer.class) + 1;
        assertThat(database.jdbc.update("UPDATE " + table + " SET ID = ? WHERE ID = 0", number)).isEqualTo(1);
        return number;
    }

    private static Map<String, String> stored(BcFormTables database, String table, int number, Map<String, String> typed) {
        var stored = new TreeMap<String, String>();
        database.jdbc.queryForMap("SELECT * FROM " + table + " WHERE ID = ?", number).forEach((column, value) -> {
            if (typed.containsKey(column)) stored.put(column, String.valueOf(value));
        });
        return stored;
    }
}
