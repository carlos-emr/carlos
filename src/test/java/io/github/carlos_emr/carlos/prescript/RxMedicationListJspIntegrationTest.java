/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The patient's medication list on the prescription page: its arrows, and the texts stored with a drug. */
@Tag("integration")
@Tag("prescript")
class RxMedicationListJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/rx/ListDrugs.jsp";
    private static final String CARLOS_PAGE = "/WEB-INF/jsp/carlosrx/ListDrugs.jsp";
    private static final int PATIENT = 41;
    private static final String PROVIDER = "990001";
    private static final String SCRIPT = "<img src=x onerror=alert(1)>";
    private static final LocalDate EARLIER = LocalDate.of(2032, 2, 1);
    private static final LocalDate LATER = LocalDate.of(2032, 2, 9);

    private static final CaseManagementManager NOTES = mock(CaseManagementManager.class);
    private static final DrugDao DRUGS = mock(DrugDao.class);
    private static final PartialDateDao DATES = mock(PartialDateDao.class);
    private static final DrugReasonDao REASONS = mock(DrugReasonDao.class);
    private static final CodingSystemManager CODES = mock(CodingSystemManager.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    /** In the order of the database: by position, the highest first. */
    private final List<Drug> stored = new ArrayList<>();

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        when(demographics.getDemographic(any(), anyString())).thenReturn(patient);
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.findHead(42)).thenReturn(PATIENT);
        when(merges.findHead(43)).thenReturn(PATIENT);
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("42", "43")));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE, CARLOS_PAGE)
                .grantRole("doctor", "x", security)
                .bean(CaseManagementManager.class, NOTES)
                .bean(DrugDao.class, DRUGS)
                .bean(DrugReasonDao.class, REASONS)
                .bean(CodingSystemManager.class, CODES)
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(PartialDateDao.class, DATES)
                .bean(DemographicManager.class, demographics)
                .bean(DemographicMergeResolver.class, merges)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void listOfThisTest() {
        when(NOTES.getCurrentPrescriptions(PATIENT)).thenAnswer(call -> new ArrayList<>(stored));
        when(NOTES.getPrescriptions(any(LoggedInInfo.class), eq(PATIENT), eq(true)))
                .thenAnswer(call -> new ArrayList<>(stored));
        reset(DATES, REASONS);
    }

    private Drug stored(int id, LocalDate started, Integer position) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(PATIENT);
        drug.setBrandName("FAKE drug " + id);
        drug.setSpecial("FAKE drug " + id);
        drug.setCreateDate(Date.valueOf(started));
        drug.setRxDate(Date.valueOf(started));
        drug.setEndDate(Date.valueOf(started.plusYears(1)));
        drug.setPosition(position);
        stored.add(drug);
        return drug;
    }

    private static Document list(String... parameters) throws Exception {
        return renderList(PAGE, parameters);
    }

    private static Document renderList(String path, String... parameters) throws Exception {
        return renderLocalizedList(path, "en", parameters);
    }

    private static Document renderLocalizedList(String path, String language, String... parameters) throws Exception {
        JspRenderServer.Request page = server.request(path).header("Accept-Language", language)
                .parameter("demographicNo", String.valueOf(PATIENT));
        for (int i = 0; i < parameters.length; i += 2) {
            page.parameter(parameters[i], parameters[i + 1]);
        }
        return page.render(request -> {
            Provider provider = new Provider();
            provider.setProviderNo(PROVIDER);
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(provider);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", PROVIDER);
            RxSessionBean bean = new RxSessionBean();
            bean.setDemographicNo(PATIENT);
            bean.setProviderNo(PROVIDER);
            RxSessionBeanResolver.register(request.getSession(), bean);
        }).assertOk().document();
    }

    /** The arrows of the list from top to bottom, as the call each one makes. */
    private static List<String> arrows(Document page) {
        return page.select("img[onclick]").eachAttr("onclick").stream().map(call -> call.replace(";return false;", ""))
                .toList();
    }

    @Test
    void shouldLocalizeSectionLabels_withoutChangingTheTableIdentifiers() throws Exception {
        for (var section : java.util.Map.of("Long Term Meds", "Traitements au long cours",
                "Acute", "Traitements aigus", "Inactive", "Médicaments inactifs",
                "External", "Médicaments externes").entrySet()) {
            var page = renderLocalizedList(CARLOS_PAGE, "fr-CA", "heading", section.getKey());
            assertThat(page.select("h4").text()).isEqualTo(section.getValue());
            assertThat(page.getElementById("Drug_table" + section.getKey())).isNotNull();
        }
        var portuguese = renderLocalizedList(CARLOS_PAGE, "pt-BR", "heading", "Long Term Meds");
        assertThat(portuguese.select("h4").text()).isEqualTo("Medicamentos de uso contínuo");
        var polish = renderLocalizedList(CARLOS_PAGE, "pl", "heading", "External");
        assertThat(polish.select("h4").text()).isEqualTo("Leki zewnętrzne");
        var spanish = renderLocalizedList(CARLOS_PAGE, "es", "heading", "Acute");
        assertThat(spanish.select("h4").text()).isEqualTo("Tratamientos agudos");
    }

    @Test
    void shouldLabelVoidedOrdersWithoutThePrintWarning_inBothEditors() throws Exception {
        Drug drug = stored(1, EARLIER, 1);
        drug.setArchived(true);
        drug.setArchivedReason(Drug.DELETED);
        for (String path : List.of(PAGE, CARLOS_PAGE)) {
            var page = renderList(path, "show", "all");
            assertThat(page.select(".rx-import-status").text()).isEqualTo("Voided order");
        }
    }

    @Test
    void shouldOfferArrowsInSavedPositionOrder_whenStartDatesDiffer() throws Exception {
        stored(1, EARLIER, 5);
        stored(2, LATER, 4);
        stored(3, LATER, 3);
        stored(4, EARLIER, 2);

        Document page = list();

        assertThat(page.select("[id^=rxDate_]").eachAttr("id"))
                .containsExactly("rxDate_1", "rxDate_2", "rxDate_3", "rxDate_4");
        assertThat(arrows(page)).containsExactly("moveDrugDown(1,2,41)", "moveDrugDown(2,3,41)",
                "moveDrugUp(2,1,41)", "moveDrugDown(3,4,41)", "moveDrugUp(3,2,41)", "moveDrugUp(4,3,41)");
    }

    @Test
    void shouldOfferOnlyTheOwningChartLinkForLinkedRows() throws Exception {
        stored(1, LATER, 2);
        stored(2, LATER, 1).setDemographicId(42);
        Document page = list();
        Element linked = page.selectFirst("tr:has(#rxDate_2)");
        assertThat(linked.select("a[href]").eachAttr("href"))
                .singleElement().asString().endsWith("/rx/choosePatient?demographicNo=42");
        assertThat(linked.select("[id^=reRxCheckBox_], a[onclick], img[onclick], input:not([disabled])")).isEmpty();
        assertThat(page.select("#reRxCheckBox_1:not([disabled])")).hasSize(1);
    }

    @Test
    void shouldDisplayNestedChartScriptsInHistory_withOnlyLocalActionsEnabled() throws Exception {
        var local = stored(1, LATER, 2);
        local.setScriptNo(77);
        var localScript = new Prescription();
        localScript.setDemographicId(PATIENT);
        var nested = stored(2, EARLIER, 1);
        nested.setDemographicId(43);
        nested.setScriptNo(88);
        var nestedScript = new Prescription();
        nestedScript.setDemographicId(43);
        // Chart 43 was merged into 42, which was merged into the open chart.
        when(DRUGS.findDrugsAndPrescriptions(PATIENT)).thenReturn(List.<Object[]>of(new Object[]{local, localScript}));
        when(DRUGS.findDrugsAndPrescriptions(42)).thenReturn(List.<Object[]>of(new Object[]{nested, nestedScript}));
        when(DRUGS.findDrugsAndPrescriptions(43)).thenReturn(List.<Object[]>of(new Object[]{nested, nestedScript}));
        when(DRUGS.findSelectedForPatient(PATIENT, List.of(1, 2))).thenReturn(List.of(local));

        Document page = renderList(CARLOS_PAGE, "history", "true");

        assertThat(page.select("#reprintHistory .reprintRxItem")).hasSize(2);
        assertThat(page.select("button[data-script=77]:not([disabled])")).hasSize(2);
        assertThat(page.select("button[data-script=88][disabled]")).hasSize(2);
    }

    @Test
    void shouldMovePastRowsThatAreHidden_whenTheListIsFiltered() throws Exception {
        stored(1, LATER, 3).setLongTerm(true);
        stored(2, LATER, 2);
        stored(3, LATER, 1).setLongTerm(true);

        Document page = list("longTermOnly", "true");

        assertThat(page.select("[id^=rxDate_]").eachAttr("id")).containsExactly("rxDate_1", "rxDate_3");
        assertThat(arrows(page)).containsExactly("moveDrugDown(1,3,41)", "moveDrugUp(3,1,41)");
    }

    /** An import stores the same position with every drug, so there is nothing to exchange. */
    @Test
    void shouldOfferNoArrow_whenThePositionsAreTheSame() throws Exception {
        stored(1, LATER, 0);
        stored(2, LATER, 0);

        assertThat(arrows(list())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CARLOS_PAGE})
    void shouldBatchVisibleRowsAndKeepSwitchLabels_whenRenderingBothProfiles(String path) throws Exception {
        List<Integer> ids = IntStream.rangeClosed(1001, 1049).boxed().toList();
        ids.forEach(id -> stored(id, LATER, 1050 - id));
        stored(1050, EARLIER, 0).setArchived(true);
        stored.getLast().setArchivedReason(Drug.DOSE_CHANGE);
        DrugReason reason = new DrugReason();
        reason.setCode("FAKE");
        when(DATES.findFormatsByTableFieldAndIds(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, ids))
                .thenReturn(Map.of(1001, PartialDate.YEARONLY, 1049, PartialDate.YEARMONTH));
        when(REASONS.findActiveReasonsByDrugIds(ids)).thenReturn(Map.of(1049, List.of(reason)));

        Document page = renderList(path);
        verify(DATES).findFormatsByTableFieldAndIds(PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, ids);
        verify(REASONS).findActiveReasonsByDrugIds(ids);
        verifyNoMoreInteractions(DATES, REASONS);
        assertThat(page.select("[id^=createDate_]").eachAttr("id"))
                .containsExactlyElementsOf(ids.stream().map(id -> "createDate_" + id).toList());
        assertThat(page.selectFirst("tr:has(#createDate_1001) td:nth-child(2)").text()).isEqualTo("2032");
        assertThat(page.selectFirst("tr:has(#createDate_1002) td:nth-child(2)").text()).isEqualTo("2032-02-09");
        assertThat(page.selectFirst("tr:has(#createDate_1049) td:nth-child(2)").text()).isEqualTo("2032-02");
        assertThat(page.selectFirst("tr:has(#createDate_1049) [onclick^=popupRxReasonWindow]").attr("title"))
                .isEqualTo("FAKE");
        assertThat(page.select(".drug-maintenance-switch-input").eachAttr("id")).hasSize(49).doesNotHaveDuplicates();
        for (Integer id : ids) {
            Element input = page.selectFirst("input[name=checkBox_" + id + "]");
            assertThat(page.getElementById("drugMaintenanceSwitchLbl_" + id).attr("for")).isEqualTo(input.id());
        }
    }

    @Test
    void shouldShowStoredTextsAsText_onTheMedicationList() throws Exception {
        Drug outside = stored(1, LATER, 2);
        outside.setOutsideProviderName("FAKE Dr. " + SCRIPT);
        Drug stopped = stored(2, EARLIER, 1);
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.DOSE_CHANGE);
        DrugReason coded = new DrugReason();
        coded.setCodingSystem("icd9");
        coded.setCode("250");
        DrugReason uncoded = new DrugReason();
        uncoded.setCode("9\" onmouseover=\"alert(1)");
        when(CODES.getCodeDescription("icd9", "250")).thenReturn("D\u00e9<b>x</b> & y");
        when(REASONS.findActiveReasonsByDrugIds(any())).thenReturn(Map.of(1, List.of(coded, uncoded)));

        assertThat(list().select("#rxDate_2")).isEmpty();
        Document page = list("show", "all");

        assertThat(page.select("[onerror], [onmouseover]")).isEmpty();
        assertThat(page.selectFirst("span.external").text()).isEqualTo("FAKE Dr. " + SCRIPT);
        Element reason = page.selectFirst("a[onclick^=popupRxReasonWindow][onclick*=',1)']");
        assertThat(reason.attr("title")).isEqualTo("D\u00e9<b>x</b> & y, 9\" onmouseover=\"alert(1)");
        // Shortened first and then encoded, so that no character is cut in half.
        assertThat(reason.text()).isEqualTo("D\u00e9<...");
        assertThat(page.select("tr:has(#rxDate_2)").text()).contains(Drug.DOSE_CHANGE);
    }
}
