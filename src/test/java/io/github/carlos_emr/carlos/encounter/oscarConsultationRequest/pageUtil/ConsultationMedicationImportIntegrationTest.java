/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The two medication imports of a consultation request, from stored drug rows to the text put in
 * the form. They must name the medications that the chart lists as current: a specialist reads
 * the referral, not the chart.
 */
@Tag("integration")
@Tag("prescription")
class ConsultationMedicationImportIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 910098;
    private static final String ACTIVE = "fetchMedications";
    private static final String LONG_TERM = "fetchLongTermMedications";

    @Autowired
    private DrugDao drugDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST",
            "/oscarConsultationRequest/consultationClinicalData");
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private MockHttpServletResponse response;
    private MockedStatic<SpringUtils> beans;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void openAuthorizedRequest() {
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), any())).thenReturn(true);
        when(security.hasPrivilege(eq(login), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, PATIENT)).thenReturn(true);
        CaseManagementManager charts = mock(CaseManagementManager.class);
        when(charts.isClientInProgramDomain("999998", String.valueOf(PATIENT))).thenReturn(true);

        PrescriptionManagerImpl prescriptions = new PrescriptionManagerImpl();
        ReflectionTestUtils.setField(prescriptions, "drugDao", drugDao);
        ReflectionTestUtils.setField(prescriptions, "securityInfoManager", security);

        beans = mockStatic(SpringUtils.class);
        beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        beans.when(() -> SpringUtils.getBean(PrescriptionManager.class)).thenReturn(prescriptions);
        beans.when(() -> SpringUtils.getBean(CaseManagementManager.class)).thenReturn(charts);
        beans.when(() -> SpringUtils.getBean(AllergyManager.class)).thenReturn(mock(AllergyManager.class));
        audit = mockStatic(LogAction.class);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenAnswer(call -> response);
    }

    @AfterEach
    void closeRequest() {
        servlet.close();
        audit.close();
        beans.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should import a long-term drug whose end date has passed or is empty")
    void shouldImportLongTermDrugs_whenEndDateHasPassedOrIsEmpty(String method) throws Exception {
        store(drug("FAKEOVERDUE 5 MG", LocalDate.now().minusDays(6), true));
        store(drug("FAKEYESTERDAY 5 MG", LocalDate.now().minusDays(1), true));
        store(drug("FAKENOEND 5 MG", null, true));
        store(drug("FAKESUPPLIED 5 MG", LocalDate.now().plusDays(30), true));

        assertThat(imported(method)).containsExactlyInAnyOrder(
                "FAKEOVERDUE 5 MG Take 1 daily", "FAKEYESTERDAY 5 MG Take 1 daily",
                "FAKENOEND 5 MG Take 1 daily", "FAKESUPPLIED 5 MG Take 1 daily");
    }

    @Test
    @DisplayName("should import a short course only while it lasts and only as an active medication")
    void shouldImportShortCourse_onlyWhileItLasts() throws Exception {
        store(drug("FAKECOURSE 250 MG", LocalDate.now().plusDays(3), false));
        store(drug("FAKEFINISHED 250 MG", LocalDate.now().minusDays(3), false));
        store(drug("FAKECHRONIC 5 MG", LocalDate.now().minusDays(3), true));

        assertThat(imported(ACTIVE)).containsExactlyInAnyOrder(
                "FAKECOURSE 250 MG Take 1 daily", "FAKECHRONIC 5 MG Take 1 daily");
        assertThat(imported(LONG_TERM)).containsExactly("FAKECHRONIC 5 MG Take 1 daily");
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should not import a stopped drug or the copy that a renewal replaced")
    void shouldLeaveOutStoppedAndReplacedCopies_whenDrugWasRenewed(String method) throws Exception {
        Drug oldDose = drug("FAKERENEWED 5 MG", LocalDate.now().minusDays(40), true);
        oldDose.setArchived(true);
        oldDose.setArchivedReason(Drug.REPRESCRIBED);
        store(oldDose);
        // Prescribed again by searching for the drug: the earlier copy stays unarchived.
        Drug earlierCopy = drug("FAKERENEWED 10 MG", LocalDate.now().minusDays(10), true);
        earlierCopy.setSpecial("FAKERENEWED 10 MG\nTake 1 daily\nQty:30");
        store(earlierCopy);
        Drug renewal = drug("FAKERENEWED 10 MG", LocalDate.now().plusDays(20), true);
        renewal.setSpecial("FAKERENEWED 10 MG\nTake 1 daily\nQty:90");
        store(renewal);
        Drug stopped = drug("FAKESTOPPED 20 MG", LocalDate.now().plusDays(20), true);
        stopped.setArchived(true);
        stopped.setArchivedReason("adverseReaction");
        store(stopped);

        assertThat(imported(method)).containsExactly("FAKERENEWED 10 MG Take 1 daily Qty:90");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(booleans = false)
    @DisplayName("should import a long-term drug that was prescribed again without the long-term flag")
    void shouldImportLongTermDrug_whenPrescribedAgainWithoutTheFlag(Boolean flag) throws Exception {
        Drug longTerm = drug("FAKEAGAIN 5 MG", LocalDate.now().plusDays(20), true);
        longTerm.setSpecial("FAKEAGAIN 5 MG\nTake 1 daily\nQty:90");
        store(longTerm);
        Drug overdue = drug("FAKELATE 5 MG", LocalDate.now().minusDays(20), true);
        overdue.setSpecial("FAKELATE 5 MG\nTake 1 daily\nQty:90");
        store(overdue);
        // Prescribed by searching for the drug: the long-term copy stays unarchived.
        for (String name : List.of("FAKEAGAIN 5 MG", "FAKELATE 5 MG")) {
            Drug again = drug(name, LocalDate.now().plusDays(30), true);
            again.setLongTerm(flag);
            again.setSpecial(name + "\nTake 1 daily\nQty:30");
            store(again);
        }

        assertThat(imported(LONG_TERM)).containsExactlyInAnyOrder(
                "FAKEAGAIN 5 MG Take 1 daily Qty:90", "FAKELATE 5 MG Take 1 daily Qty:90");
        assertThat(imported(ACTIVE)).containsExactlyInAnyOrder(
                "FAKEAGAIN 5 MG Take 1 daily Qty:30", "FAKELATE 5 MG Take 1 daily Qty:30");
    }

    @Test
    @DisplayName("should not import an earlier dose that ended when the drug is taken at a new dose")
    void shouldLeaveOutEarlierDose_whenItEnded() throws Exception {
        store(drug("FAKEDOSE 5 MG", LocalDate.now().minusDays(2), false));
        store(drug("FAKEDOSE 10 MG", LocalDate.now().plusDays(20), true));

        assertThat(imported(ACTIVE)).containsExactly("FAKEDOSE 10 MG Take 1 daily");
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should import the name of a drug that has no written directions")
    void shouldImportDrugName_whenDirectionsAreEmpty(String method) throws Exception {
        Drug brand = drug("FAKEBRAND 5 MG", LocalDate.now().plusDays(20), true);
        brand.setSpecial(null);
        store(brand);
        Drug custom = drug(null, LocalDate.now().plusDays(20), true);
        custom.setCustomName("FAKECUSTOM CREAM");
        custom.setSpecial(" ");
        store(custom);
        Drug generic = drug("", LocalDate.now().plusDays(20), true);
        generic.setGenericName("FAKEGENERIC 5 MG");
        generic.setSpecial(null);
        store(generic);

        assertThat(imported(method)).containsExactlyInAnyOrder(
                "FAKEBRAND 5 MG OD", "FAKECUSTOM CREAM OD", "FAKEGENERIC 5 MG OD");
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should keep separate application sites and the latest quantity for each site")
    void shouldKeepDistinctWrittenDirections_whenOneSiteWasRenewed(String method) throws Exception {
        for (String directions : List.of("left arm\nQty:30", "right arm\nQty:30", "left arm\nQty:90")) {
            Drug topical = drug("FAKECREAM", LocalDate.now().plusDays(20), true);
            topical.setSpecial("FAKECREAM\nApply 2 mL daily to " + directions);
            store(topical);
        }

        assertThat(imported(method)).containsExactlyInAnyOrder(
                "FAKECREAM Apply 2 mL daily to left arm Qty:90",
                "FAKECREAM Apply 2 mL daily to right arm Qty:30");
    }

    @Test
    @DisplayName("should follow the recorded state of an imported drug, not its dates")
    void shouldFollowRecordedCurrentness_forDrugsFromAnotherSystem() throws Exception {
        Drug current = drug("FAKEIMPORTED 5 MG", LocalDate.now().minusDays(90), true);
        current.setCdsCurrentness("CURRENT");
        store(current);
        Drug uncertain = drug("FAKEUNCERTAIN 5 MG", LocalDate.now().plusDays(90), true);
        uncertain.setCdsCurrentness("UNKNOWN");
        store(uncertain);

        assertThat(imported(ACTIVE)).containsExactly("FAKEIMPORTED 5 MG Take 1 daily");
        assertThat(imported(LONG_TERM)).containsExactly("FAKEIMPORTED 5 MG Take 1 daily");
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should refuse the import rather than report no medications without patient access")
    void shouldRefuseImport_whenPatientIsNotReadable(String method) {
        store(drug("FAKEHIDDEN 5 MG", LocalDate.now().plusDays(20), true));
        when(security.hasPrivilege(login, "_demographic", "r", String.valueOf(PATIENT))).thenReturn(false);

        assertThatThrownBy(() -> imported(method)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {ACTIVE, LONG_TERM})
    @DisplayName("should refuse the import when only this one patient is readable")
    void shouldRefuseImport_whenGeneralPatientAccessIsMissing(String method) {
        store(drug("FAKEHIDDEN 5 MG", LocalDate.now().plusDays(20), true));
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(false);

        assertThatThrownBy(() -> imported(method)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    /** The lines that one press of the import button adds to the form. */
    private List<String> imported(String method) throws Exception {
        response = new MockHttpServletResponse();
        request.setParameter("method", method);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        assertThat(newController(ConsultationClinicalDataController.class).execute()).isNull();
        JsonNode json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.path("noteType").asText())
                .isEqualTo(method.equals(ACTIVE) ? "Medications" : "LongTermMedications");
        return json.path("note").asText().lines().toList();
    }

    private void store(Drug drug) {
        entityManager.persist(drug);
        entityManager.flush();
        entityManager.clear();
    }

    private static Drug drug(String brandName, LocalDate end, boolean longTerm) {
        Date written = java.sql.Date.valueOf(LocalDate.now().minusDays(100));
        Drug drug = new Drug();
        drug.setDemographicId(PATIENT);
        drug.setProviderNo("999998");
        drug.setBrandName(brandName);
        drug.setSpecial(brandName + "\nTake 1 daily");
        drug.setFreqCode("OD");
        drug.setLongTerm(longTerm);
        drug.setArchived(false);
        drug.setRxDate(written);
        drug.setWrittenDate(written);
        drug.setCreateDate(written);
        drug.setEndDate(end == null ? null : java.sql.Date.valueOf(end));
        drug.setNoSubs(false);
        drug.setPrn(false);
        drug.setPosition(0);
        return drug;
    }
}
