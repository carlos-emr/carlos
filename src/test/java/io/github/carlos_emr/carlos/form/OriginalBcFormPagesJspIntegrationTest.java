/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.web.BcAr2007FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2012FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcAr2020FormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcArClassicFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcNewbornFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.FormPageResolution;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import javax.sql.DataSource;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** What a saved record shows when an original British Columbia page is opened again. */
@DisplayName("Saved answers on the original British Columbia pages")
@Tag("integration")
@Tag("form")
class OriginalBcFormPagesJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/form/";
    private static final String BCAR_2003 = PAGES + "formbcarpg1.jsp";
    private static final String BCAR_2007 = PAGES + "formbcar2007pg1.jsp";
    private static final String BCAR_2007_VISITS = PAGES + "formbcar2007pg2.jsp";
    private static final String BCAR_2007_MORE_VISITS = PAGES + "formbcar2007pg3.jsp";
    private static final String BCAR_2012 = PAGES + "formbcar2012pg1.jsp";
    private static final String BCAR_2012_VISITS = PAGES + "formbcar2012pg2.jsp";
    private static final String BCAR_2012_MORE_VISITS = PAGES + "formbcar2012pg3.jsp";
    private static final String BCAR_2020 = PAGES + "formBCAR2020pg2.jsp";
    private static final String NEWBORN_2008 = PAGES + "formBCNewBorn2008pg1.jsp";
    private static final String NEWBORN_2008_INFANT = PAGES + "formBCNewBorn2008pg3.jsp";
    private static final String NEWBORN_1 = PAGES + "formbcnewbornpg1.jsp";
    private static final String NEWBORN_2 = PAGES + "formbcnewbornpg2.jsp";
    private static final String NEWBORN_3 = PAGES + "formbcnewbornpg3.jsp";
    private static final String BIRTH_SUMMARY_2008 = PAGES + "formbcbirthsummo2008.jsp";
    private static final String HOSPITAL_SETTING = "BCAR_hospital";
    private static final int PATIENT = 1001;
    private static final int RECORD = 7;
    private static final FormBCAR2020DataDao ANSWERS_2020 = mock(FormBCAR2020DataDao.class);

    @TempDir
    static Path directory;
    private static BcFormTables database;
    private static JspRenderServer server;
    private static BcArClassicFormPageAssembler bcArClassicAssembler;
    private static BcAr2007FormPageAssembler bcAr2007Assembler;
    private static BcAr2012FormPageAssembler bcAr2012Assembler;
    private static BcAr2020FormPageAssembler bcAr2020Assembler;
    private static BcNewbornFormPageAssembler bcNewbornAssembler;
    private static BcPerinatalOtherFormPageAssembler bcPerinatalOtherAssembler;

    @BeforeAll
    static void startServer() throws Exception {
        database = new BcFormTables("formBCAR", "formBCAR2007", "formBCAR2012", "formBCNewBorn2008", "formBCNewBorn", "formBCBirthSumMo2008");
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient());
        var demographicExt = mock(DemographicExtDao.class);
        var settings = mock(PropertyDao.class);
        when(settings.findByName("resource")).thenReturn(List.of());
        var record2020 = new FormBCAR2020();
        record2020.setDemographicNo(PATIENT);
        var records2020 = mock(FormBCAR2020Dao.class);
        when(records2020.find(RECORD)).thenReturn(record2020);
        var texts2020 = mock(FormBCAR2020TextDao.class);
        bcArClassicAssembler = new BcArClassicFormPageAssembler(mock(ProviderDao.class), settings);
        bcAr2007Assembler = new BcAr2007FormPageAssembler(settings);
        bcAr2012Assembler = new BcAr2012FormPageAssembler(settings);
        bcAr2020Assembler = new BcAr2020FormPageAssembler(
                records2020, ANSWERS_2020, texts2020, demographics, demographicExt, mock(UserPropertyDAO.class));
        bcNewbornAssembler = new BcNewbornFormPageAssembler(settings);
        bcPerinatalOtherAssembler = new BcPerinatalOtherFormPageAssembler(mock(ClinicalFormService.class), settings);
        server = JspRenderServer.builder(directory)
                .jsp(BCAR_2003, BCAR_2007, BCAR_2007_VISITS, BCAR_2007_MORE_VISITS, BCAR_2012, BCAR_2012_VISITS, BCAR_2012_MORE_VISITS, BCAR_2020, NEWBORN_2008,
                        NEWBORN_2008_INFANT, NEWBORN_1, NEWBORN_2, NEWBORN_3, BIRTH_SUMMARY_2008)
                .grantRole("doctor", "x")
                .bean(DataSource.class, database.source)
                .bean(DemographicManager.class, demographics)
                .bean(DemographicExtDao.class, demographicExt)
                .bean(PropertyDao.class, settings)
                .bean(FormBCAR2020Dao.class, records2020)
                .bean(FormBCAR2020DataDao.class, ANSWERS_2020)
                .bean(FormBCAR2020TextDao.class, texts2020)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
        if (database != null) database.close();
    }

    @AfterEach
    void removeTheSetting() {
        CarlosProperties.getInstance().remove(HOSPITAL_SETTING);
    }

    private static Demographic patient() {
        var patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-ANTENATAL");
        patient.setFirstName("FAKE");
        patient.setSex("F");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        return patient;
    }

    private static Document open(String page, int record) throws Exception {
        return open(page, record, "0");
    }

    private static Document open(String page, int record, String view) throws Exception {
        String viewName = page.substring(PAGES.length(), page.length() - ".jsp".length());
        return server.request(page).parameter("demographic_no", Integer.toString(PATIENT)).parameter("formId", Integer.toString(record))
                .parameter("provider_no", "999998").parameter("view", view)
                .render(request -> {
                    signIn(request);
                    FormPageRequest formRequest = new FormPageRequest(
                            LoggedInInfo.getLoggedInInfoFromSession(request),
                            viewName,
                            PATIENT,
                            record,
                            "1".equals(view),
                            JspRenderServer.CONTEXT_PATH,
                            request.getLocale(),
                            FormPageAssemblerSupport.extractRequestParameters(request),
                            null,
                            "doctor");
                    request.setAttribute("page", assemble(formRequest).pageModel());
                }).assertOk().document();
    }

    private static FormPageResolution assemble(FormPageRequest request) {
        return switch (request.view()) {
            case "formbcarpg1" -> bcArClassicAssembler.resolve(request).orElseThrow();
            case "formbcar2007pg1", "formbcar2007pg2", "formbcar2007pg3" ->
                    bcAr2007Assembler.resolve(request).orElseThrow();
            case "formbcar2012pg1", "formbcar2012pg2", "formbcar2012pg3" ->
                    bcAr2012Assembler.resolve(request).orElseThrow();
            case "formBCAR2020pg2" -> bcAr2020Assembler.resolve(request).orElseThrow();
            case "formBCNewBorn2008pg1", "formBCNewBorn2008pg3",
                    "formbcnewbornpg1", "formbcnewbornpg2", "formbcnewbornpg3" ->
                    bcNewbornAssembler.resolve(request).orElseThrow();
            case "formbcbirthsummo2008" -> bcPerinatalOtherAssembler.resolve(request).orElseThrow();
            default -> throw new IllegalStateException("No assembler registered for " + request.view());
        };
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    /** @param answers null for a record without the answer */
    private static void store(String table, String column, String answer) {
        database.jdbc.update("DELETE FROM " + table);
        database.jdbc.update("INSERT INTO " + table + " (ID, demographic_no, " + column + ") VALUES (?, ?, ?)", RECORD, PATIENT, answer);
    }

    @ParameterizedTest
    @CsvSource({
            BCAR_2003 + ",             formBCAR,     pg1_disVBAC",
            BCAR_2007 + ",             formBCAR2007, pg1_eddByUsPerf",
            BCAR_2007 + ",             formBCAR2007, pg1_heroin",
            BCAR_2007_VISITS + ",      formBCAR2007, ar2_topVBAC",
            BCAR_2007_VISITS + ",      formBCAR2007, pg2_FM1",
            BCAR_2007_VISITS + ",      formBCAR2007, pg2_FM16",
            BCAR_2007_MORE_VISITS + ", formBCAR2007, ar2_topVBAC",
            BCAR_2012_VISITS + ",      formBCAR2012, ar2_topVBAC",
            BCAR_2012_MORE_VISITS + ", formBCAR2012, ar2_topVBAC"})
    void shouldShowAStoredTick_underTheNameOfItsColumn(String page, String table, String column) throws Exception {
        store(table, column, "1");
        var box = open(page, RECORD).select("input[type=checkbox][name=" + column + "]");
        assertThat(box).hasSize(1);
        assertThat(box.first().hasAttr("checked")).as("stored tick").isTrue();

        store(table, column, "0");
        assertThat(open(page, RECORD).select("input[name=" + column + "]").first().hasAttr("checked")).as("no tick").isFalse();
    }

    /** The record keeps the name of the day it was made; the link copies the present name of the patient into the boxes. */
    @ParameterizedTest
    @CsvSource({
            BCAR_2007_VISITS + ",    formBCAR2007",
            NEWBORN_2008_INFANT + ", formBCNewBorn2008",
            BIRTH_SUMMARY_2008 + ",  formBCBirthSumMo2008"})
    void shouldNameTheSynchronizeLink_whenThePatientHasAnotherNameNow(String page, String table) throws Exception {
        store(table, "c_surname", "FAKE-FORMER");
        assertThat(open(page, RECORD)
                .select("a[data-action=\"sync-demo\"], a[data-on-click=\"bcNewborn.syncDemo\"], a[data-on-click=\"bcPerinatal.syncDemo\"]")
                .eachText()).containsExactly("Synchronize");
    }

    /** The heading of a page that is open for reading only. */
    @ParameterizedTest
    @CsvSource({
            BCAR_2007_VISITS + ",   formBCAR2007",
            NEWBORN_1 + ",          formBCNewBorn",
            NEWBORN_2 + ",          formBCNewBorn",
            NEWBORN_3 + ",          formBCNewBorn",
            BIRTH_SUMMARY_2008 + ", formBCBirthSumMo2008"})
    void shouldSayThatThePageIsForViewing_whenItIsOpenedForReading(String page, String table) throws Exception {
        store(table, "c_surname", "FAKE-ANTENATAL");
        assertThat(open(page, RECORD, "1").select("font[color=yellow]").eachText()).containsExactly("VIEW PAGE:");
        assertThat(open(page, RECORD, "0").select("font[color=yellow]")).as("a page for writing").isEmpty();
    }

    private static List<String> deliveryTypes(Document page) {
        return page.select("select[name=Section4DeliveryType] option[selected]").eachAttr("value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SVD", "C-section", "Vacuum", "Forceps", "Vacuum and Forceps", "Forceps Trial and C-section"})
    void shouldSelectTheStoredDeliveryType_whenTheRecordIsOpened(String type) throws Exception {
        store("formBCNewBorn2008", "Section4DeliveryType", type);

        assertThat(deliveryTypes(open(NEWBORN_2008, RECORD))).containsExactly(type);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldSelectNoDeliveryType_whenNoneIsStored(String nothing) throws Exception {
        store("formBCNewBorn2008", "Section4DeliveryType", nothing);

        assertThat(deliveryTypes(open(NEWBORN_2008, RECORD))).containsExactly("");
        assertThat(deliveryTypes(open(NEWBORN_2008, 0))).as("a new record").containsExactly("");
    }

    private static String referralHospital(int record, String stored) throws Exception {
        when(ANSWERS_2020.findFieldsForPage(anyInt(), eq(2))).thenReturn(stored == null ? List.of()
                : List.of(new FormBCAR2020Data(RECORD, "999998", 2, "t_plannedBirthReferralHospital", stored)));
        return open(BCAR_2020, record).select("input[name=t_plannedBirthReferralHospital]").val();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE General Hospital", "FAKE \"St. Mary's\" <North> & South", "null hospital"})
    void shouldShowTheStoredHospital_whenTheRecordIsOpened(String hospital) throws Exception {
        assertThat(referralHospital(RECORD, hospital)).isEqualTo(hospital);
        CarlosProperties.getInstance().setProperty(HOSPITAL_SETTING, "FAKE Setting Hospital");
        assertThat(referralHospital(RECORD, hospital)).as("with the setting").isEqualTo(hospital);
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldOfferTheHospitalOfTheSetting_whenNoneIsStored(String nothing) throws Exception {
        assertThat(referralHospital(RECORD, nothing)).as("without the setting").isEmpty();
        assertThat(referralHospital(0, null)).as("a new record without the setting").isEmpty();
        CarlosProperties.getInstance().setProperty(HOSPITAL_SETTING, "FAKE Setting Hospital");
        assertThat(referralHospital(RECORD, nothing)).isEqualTo("FAKE Setting Hospital");
        assertThat(referralHospital(0, null)).isEqualTo("FAKE Setting Hospital");
    }

    /** An earlier version of the page wrote a missing setting as this word. */
    @Test
    void shouldShowAnEmptyBox_whenTheWordNullIsStored() throws Exception {
        assertThat(referralHospital(RECORD, "null")).isEmpty();
        CarlosProperties.getInstance().setProperty(HOSPITAL_SETTING, "FAKE Setting Hospital");
        assertThat(referralHospital(RECORD, "null")).as("with the setting").isEmpty();
    }

    /** The page offers the types in a list of its own, which a script puts into the box of the birth. */
    @Test
    void shouldTakeEveryTypeOfTheList_inTheBoxOfEachBirth() throws Exception {
        Document html = open(BCAR_2012, 0);

        var offered = html.select("#Delidiv a[data-on-click=\"bcar2012.insert-box\"]").eachAttr("data-value");
        assertThat(offered).contains("Vacuum and Forceps", "Forceps Trial and C-section");
        var boxes = html.select("input[name^=pg1_deliType]");
        assertThat(boxes).hasSize(5);
        assertThat(boxes.eachAttr("maxlength")).containsOnly("30");
        assertThat(offered).allSatisfy(type -> assertThat(type).hasSizeLessThanOrEqualTo(30));
    }
}
