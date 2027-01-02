/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.web.AnnualAndLabReqFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2007FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcNewbornFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.ClinicalPartBFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.Function;
import javax.sql.DataSource;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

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

    private record RenderFixture(JspRenderServer server, Function<FormPageRequest, FormPageResolution> assembler)
            implements AutoCloseable {
        @Override
        public void close() throws Exception {
            server.close();
        }
    }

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
        var clinical = ClinicalForms.forFormClass(form);
        try (var database = new BcFormTables(table);
             var factory = clinical.map(type -> new HibernatePersistenceConfiguration("round-trip")
                     .managedClasses(type.entity()).property("hibernate.connection.datasource", database.source)
                     .createEntityManagerFactory()).orElse(null);
             var manager = factory == null ? null : factory.createEntityManager();
             var fixture = fixture(database, manager)) {
            var record = new FrmRecordFactory().factory(form);
            var typed = typed(open(fixture, page, 0), textColumns(database, table));
            assertThat(typed).as("the text boxes of %s", page).containsKeys(boxes.split(" "));

            int first = save(database, table, record, manager, 0, typed);
            assertThat(stored(database, table, first, typed)).as("the record after the first save").isEqualTo(typed);

            var shown = shown(open(fixture, page, first), typed);
            assertThat(shown).as("the boxes of the reopened page").isEqualTo(typed);

            int second = save(database, table, record, manager, first, shown);
            assertThat(stored(database, table, second, typed)).as("the record after the second save").isEqualTo(typed);
        }
    }

    private static RenderFixture fixture(BcFormTables database, EntityManager manager) throws Exception {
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
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        var originals = mock(OriginalFormTable.class);
        var clinics = mock(ClinicDAO.class);
        var allergies = mock(AllergyDao.class);
        var providerDataDao = mock(ProviderDataDao.class);
        var demographicDao = mock(DemographicDao.class);
        var programDao = mock(ProgramDao.class);
        var providerDao = mock(ProviderDao.class);
        var builder = JspRenderServer.builder(directory)
                .grantRole("doctor", "x", security)
                .bean(FormHistory.class, mock(FormHistory.class))
                .bean(OriginalFormTable.class, originals)
                .bean(DataSource.class, database.source)
                .bean(ClinicDAO.class, clinics)
                .bean(DemographicManager.class, demographics)
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class))
                .bean(AllergyDao.class, allergies)
                .bean(EncounterFormDao.class, mock(EncounterFormDao.class))
                .bean(FormGrowth0To36Dao.class, mock(FormGrowth0To36Dao.class))
                .bean(PropertyDao.class, settings);
        ClinicalFormService clinicalService = null;
        if (manager != null) {
            var dao = new ClinicalFormDao();
            ReflectionTestUtils.setField(dao, "entityManager", manager);
            ReflectionTestUtils.setField(dao, "originals", originals);
            clinicalService = new ClinicalFormService(dao, demographics, security, clinics,
                    providerDataDao, mock(ProfessionalSpecialistDao.class), demographicDao,
                    programDao, mock(AdmissionDao.class), allergies, mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
            builder.bean(ClinicalFormService.class, clinicalService);
        }
        ClinicalFormService resolvedClinicalService = clinicalService == null ? mock(ClinicalFormService.class) : clinicalService;
        var annualAndLabReq = new AnnualAndLabReqFormPageAssembler(
                resolvedClinicalService, demographics, mock(FrmLabReqPreSetDao.class), providerDao, clinics, programDao, mock(UserPropertyDAO.class));
        var rhAndGrowth = new RhAndGrowthFormPageAssembler(
                mock(WorkFlowDao.class), demographicDao, mock(MeasurementDao.class), providerDataDao,
                mock(PreventionDao.class), mock(PreventionExtDao.class), mock(PartialDateDao.class),
                mock(Growth0To36FormService.class), resolvedClinicalService, clinics);
        var clinicalPartA = new ClinicalPartAFormPageAssembler(resolvedClinicalService, demographicDao, providerDao);
        var clinicalPartB = new ClinicalPartBFormPageAssembler(resolvedClinicalService, settings, providerDao);
        var bcAr2007 = new BcAr2007FormPageAssembler(settings);
        var bcNewborn = new BcNewbornFormPageAssembler(settings);
        var bcPerinatalOther = new BcPerinatalOtherFormPageAssembler(resolvedClinicalService, settings);
        Function<FormPageRequest, FormPageResolution> assembler = request -> switch (request.view()) {
            case "formannualfemale", "formannualmaleV2" -> annualAndLabReq.resolve(request).orElseThrow();
            case "formDischargeSummary" -> rhAndGrowth.resolve(request).orElseThrow();
            case "formchf", "formadfv2" -> clinicalPartA.resolve(request).orElseThrow();
            case "formmmse", "formperimenopausal", "formpalliativecare" -> clinicalPartB.resolve(request).orElseThrow();
            case "formbcar2007pg1" -> bcAr2007.resolve(request).orElseThrow();
            case "formbcnewbornpg1" -> bcNewborn.resolve(request).orElseThrow();
            case "formbcbirthsummo2008" -> bcPerinatalOther.resolve(request).orElseThrow();
            default -> throw new IllegalStateException("No assembler registered for " + request.view());
        };
        return new RenderFixture(builder.start(), assembler);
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

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor());
    }

    private static LoggedInInfo actor() {
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        return login;
    }

    private static Document open(RenderFixture fixture, String page, int record) throws Exception {
        String viewName = page.substring(0, page.length() - ".jsp".length());
        return fixture.server().request(PAGES + page).parameter("demographic_no", Integer.toString(PATIENT)).parameter("formId", Integer.toString(record))
                .parameter("provider_no", "999998")
                .render(request -> {
                    signIn(request);
                    FormPageRequest formRequest = new FormPageRequest(
                            LoggedInInfo.getLoggedInInfoFromSession(request),
                            viewName,
                            PATIENT,
                            record,
                            false,
                            JspRenderServer.CONTEXT_PATH,
                            request.getLocale(),
                            FormPageAssemblerSupport.extractRequestParameters(request),
                            null,
                            "doctor");
                    request.setAttribute("page", fixture.assembler().apply(formRequest).pageModel());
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
    private static Properties answers(Map<String, String> boxes, int previous) {
        var answers = new Properties();
        answers.putAll(boxes);
        answers.setProperty("formId", Integer.toString(previous));
        answers.setProperty("demographic_no", Integer.toString(PATIENT));
        answers.setProperty("provider_no", "999998");
        return answers;
    }

    private static int save(BcFormTables database, String table, FrmRecord formRecord, EntityManager manager,
            int previous, Map<String, String> boxes) throws Exception {
        var values = answers(boxes, previous);
        if (manager != null) {
            var transaction = manager.getTransaction();
            transaction.begin();
            try {
                int id = formRecord.saveFormRecord(actor(), values);
                transaction.commit();
                manager.clear();
                return id;
            } finally {
                if (transaction.isActive()) transaction.rollback();
            }
        }
        // MariaDB numbers a row that is inserted with ID 0. H2 keeps the 0.
        formRecord.saveFormRecord(values);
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
