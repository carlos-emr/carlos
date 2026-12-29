/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The printed drug profile, rendered for a FAKE patient. */
@Tag("integration")
@Tag("prescript")
class PrintDrugProfileJspIntegrationTest {
    private static final String PROFILE = "/WEB-INF/jsp/rx/PrintDrugProfile2.jsp";
    private static final String CARLOS_PROFILE = "/WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp";
    /** Opens Rx for the patient in the page's own class loader, as the search page does, and shows the profile. */
    private static final String OPEN_RX = "/WEB-INF/jsp/rx/openRxAndPrint.jsp";
    private static final int PATIENT = 41;
    private final DrugDao drugs = mock(DrugDao.class);
    private final DemographicMergeResolver merges = mock(DemographicMergeResolver.class);

    @TempDir
    Path directory;

    @BeforeEach
    void openPrimaryChart() {
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
    }

    /** The chart stores the code of its province list; an address on paper has the symbol of Canada Post. */
    @ParameterizedTest(name = "{0} is printed as {1}")
    @CsvSource({"CA-BC, BC", "ON, ON", "US-WA, US-WA"})
    void shouldPrintTheProvinceSymbol_inThePatientAddress(String stored, String printed) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        patient.setCity("Victoria");
        patient.setProvince(stored);
        patient.setPostal("V8V 1A1");

        assertThat(profileOf(patient, PROFILE, null, null).body().text()).contains("Victoria, " + printed + " V8V 1A1");
    }

    @ParameterizedTest
    @CsvSource({"CA-BC, BC", "ON, ON", "US-WA, US-WA"})
    void shouldUsePostalProvinceSymbolsOnTheCarlosRxProfile(String stored, String printed) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setCity("Victoria");
        patient.setProvince(stored);
        patient.setPostal("V8V 1A1");
        assertThat(profileOf(patient, CARLOS_PROFILE, null, null).select(".rx-summary").text())
                .contains("Victoria " + printed + " V8V 1A1");
    }

    @ParameterizedTest
    @CsvSource({",,false", ",all,true", "11,all,false"})
    void shouldPrintPrimaryChartOrdersFromLegacyChildProfile(String ids, String show, boolean includeEarlier) throws Exception {
        Demographic child = new Demographic();
        child.setDemographicNo(PATIENT);
        child.setLastName("FAKE-Child");
        int primary = 40;
        when(merges.findHead(PATIENT)).thenReturn(primary);
        when(merges.getTail(primary)).thenReturn(new ArrayList<>(List.of(String.valueOf(PATIENT))));
        Drug current = order(11, "FAKE parent dose", null);
        Drug earlier = order(12, "FAKE earlier dose", Drug.DOSE_CHANGE);
        current.setDemographicId(primary);
        earlier.setDemographicId(primary);
        when(drugs.findByDemographicIdOrderByPosition(primary, false)).thenReturn(List.of(current));
        when(drugs.getPrescriptions(String.valueOf(primary), true)).thenReturn(List.of(current, earlier));

        Document profile = profileOf(child, PROFILE, ids, show);
        String text = profile.body().text();
        assertThat(text).contains("FAKE-Child").containsOnlyOnce("FAKE parent dose");
        assertThat(text.contains("FAKE earlier dose")).isEqualTo(includeEarlier);
    }

    @Test
    void shouldCombineChartsBeforeCollapsingDuplicatesOnTheLegacyCurrentPrintout() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Parent");
        when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("42")));
        when(merges.findHead(42)).thenReturn(PATIENT);
        Drug first = order(11, "FAKE duplicate dose", null);
        Drug linked = order(12, "FAKE duplicate dose", null);
        first.setGcnSeqNo("1234");
        linked.setGcnSeqNo("1234");
        linked.setDemographicId(42);
        when(drugs.findByDemographicIdOrderByPosition(PATIENT, false)).thenReturn(List.of(first, linked));
        when(drugs.findByDemographicIdOrderByPosition(42, false)).thenReturn(List.of(linked));
        assertThat(profileOf(patient, PROFILE, null, null).body().text()).containsOnlyOnce("FAKE duplicate dose");
    }

    @ParameterizedTest
    @CsvSource({"12,,All", "12,current,Current", ",current,Current", ",all,All"})
    void shouldRepeatScopeInThePrintableHeader_whenFilteringCarlosRx(String ids, String show, String scope) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        Document profile = profileOf(patient, CARLOS_PROFILE, ids, show);
        String header = profile.select(".rx-sheet thead").text();
        assertThat(header).contains("Medications", scope);
        assertThat(header.contains("Only the selected medications are listed.")).isEqualTo(ids != null);
    }

    @ParameterizedTest
    @CsvSource({
            ",all,false,true",
            "'11,12,13,14,15,16',,true,true",
            "'11,12',all,true,false",
            "16,,false,true"
    })
    void shouldOmitVoidedOrdersAndWarnOnlyForAffectedSelections(String ids, String show, boolean warn,
                                                              boolean includeHistory) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        Drug earlier = order(16, "FAKE earlier dose", Drug.DOSE_CHANGE);
        earlier.setNoSubs(true);
        earlier.setRefillQuantity(10);
        earlier.setRefillDuration(7);
        Drug nullified = order(15, "FAKE invalid status", null);
        nullified.setRxStatus("Nullified");
        when(drugs.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(List.of(
                order(11, "FAKE invalid deletion", Drug.DELETED),
                order(12, "FAKE invalid entry", "enteredInError"),
                order(13, "FAKE invalid prescription", Drug.PRESCRIBING_ERROR),
                order(14, "FAKE invalid import", "cds:Nullified"),
                nullified,
                earlier,
                order(17, "FAKE current dose", null)));

        Document profile = profileOf(patient, CARLOS_PROFILE, ids, show);
        String sheet = profile.select(".rx-sheet").text();
        assertThat(sheet).doesNotContain("FAKE invalid");
        assertThat(sheet.contains("FAKE earlier dose")).isEqualTo(includeHistory);
        assertThat(sheet.contains("SUBSTITUTION NOT ALLOWED")).isEqualTo(includeHistory);
        assertThat(sheet.contains("Refill: Qty:10 Duration:7 Days")).isEqualTo(includeHistory);
        assertThat(sheet.contains("FAKE current dose")).isEqualTo(ids == null);
        assertThat(sheet.contains("No matching medications.")).isEqualTo(!includeHistory);
        assertThat(sheet.contains("deleted, voided or entered in error")).isEqualTo(warn);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {PROFILE, CARLOS_PROFILE})
    void shouldNotPrintAnOlderStatusVersion_whenItsReplacementWasEnteredInError(String profile) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Patient");
        List<Drug> rows = List.of(order(11, "FAKE original", Drug.ARCHIVED_REASON_LT_ENABLED),
                order(12, "FAKE replacement", "enteredInError"), order(13, "FAKE earlier dose", Drug.DOSE_CHANGE));
        when(drugs.findByDemographicIdOrderByDate(PATIENT, null)).thenReturn(rows);
        when(drugs.getPrescriptions(String.valueOf(PATIENT), true)).thenReturn(rows);
        String text = profileOf(patient, profile, "11,12,13", "all").body().text();
        assertThat(text).doesNotContain("FAKE original", "FAKE replacement")
                .contains("FAKE earlier dose", "superseded, deleted, voided or entered in error");
    }

    private static Drug order(int id, String directions, String archivedReason) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(PATIENT);
        drug.setSpecial(directions);
        drug.setArchived(archivedReason != null);
        drug.setArchivedReason(archivedReason);
        return drug;
    }

    private Document profileOf(Demographic patient, String profile, String ids, String show) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), any(Integer.class))).thenReturn(patient);
        when(demographics.getDemographic(any(), anyString())).thenReturn(patient);

        try (JspRenderServer server = JspRenderServer.builder(directory)
                .jsp(profile)
                .file(OPEN_RX.substring(1), """
                        <%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
                        <%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %>
                        <%
                            RxSessionBean bean = new RxSessionBean();
                            bean.setDemographicNo(41);
                            bean.setProviderNo("990001");
                            RxSessionBeanResolver.register(session, bean);
                        %><jsp:include page="PROFILE_PATH"/>""".replace("PROFILE_PATH", profile))
                .isolateClass(CarlosRxAllergyWrite.class)
                .isolateClass(io.github.carlos_emr.carlos.prescript.data.RxMedicationReview.class)
                .isolateClass(RxPatientData.class)
                .isolateClass(RxSessionBean.class)
                .isolateClass(RxSessionBeanResolver.class)
                .isolateClass(RxReprintWorkspace.class)
                .isolateClass(RxRequestedPatientAccess.class)
                .grantRole("doctor", "r", security)
                .bean(DemographicManager.class, demographics)
                .bean(DemographicMergeResolver.class, merges)
                .bean(DrugDao.class, drugs)
                .bean(AllergyDao.class, mock(AllergyDao.class))
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .bean(PharmacyInfoDao.class, mock(PharmacyInfoDao.class))
                .bean(DemographicPharmacyDao.class, mock(DemographicPharmacyDao.class))
                .start()) {
            var page = server.request(OPEN_RX).parameter("demographicNo", String.valueOf(PATIENT));
            if (ids != null) page.parameter("ids", ids);
            if (show != null) page.parameter("show", show);
            return page.render(request -> {
                Provider provider = new Provider();
                provider.setProviderNo("990001");
                LoggedInInfo user = new LoggedInInfo();
                user.setLoggedInProvider(provider);
                LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
                request.getSession().setAttribute("userrole", "doctor");
                request.getSession().setAttribute("user", "990001");
            }).assertOk().document();
        }
    }
}
