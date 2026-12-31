// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.prevention.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("prevention")
class AddPreventionControllerUnitTest extends CarlosWebTestBase {
    private MockedStatic<PreventionData> data;
    private MockedStatic<PreventionDisplayConfig> display;
    private DemographicDao demographic;
    private PreventionManager manager;
    private CanadianVaccineCatalogueManager catalogue;
    private WorkFlowDao workflows;

    @BeforeEach void setUpPrevention() {
        allowPrivilege("_prevention", "w");
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(true);
        mockRequest.setMethod("POST");
        mockRequest.getSession().setAttribute("user", "999998");
        mockRequest.setParameter("demographic_no", "42");
        mockRequest.setParameter("prevention", "Flu");
        mockRequest.setParameter("prevDate", "2026-09");
        mockRequest.setParameter("provider", "999998");
        mockRequest.setParameter("given", "given");
        demographic = mock(DemographicDao.class);
        when(demographic.clientExists(42)).thenReturn(true);
        replaceSpringUtilsBean(DemographicDao.class, demographic);
        manager = mock(PreventionManager.class);
        replaceSpringUtilsBean(PreventionManager.class, manager);
        catalogue = mock(CanadianVaccineCatalogueManager.class);
        replaceSpringUtilsBean(CanadianVaccineCatalogueManager.class, catalogue);
        try (MockedStatic<io.github.carlos_emr.carlos.utility.SpringUtils> ignored =
                mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            data = mockStatic(PreventionData.class);
            display = mockStatic(PreventionDisplayConfig.class);
        }
        data.when(() -> PreventionData.storedPreventionDemographicId(anyInt())).thenReturn(42);
        PreventionDisplayConfig config = mock(PreventionDisplayConfig.class);
        when(config.getPrevention("Flu")).thenReturn(new HashMap<>());
        display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
    }

    @AfterEach void closeStaticMocks() {
        if (display != null) display.close();
        if (data != null) data.close();
    }

    @Test
    void shouldRequireAStatus_whenEditingAnUnclassifiedImport() throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.removeParameter("given");
        data.when(() -> PreventionData.hasUnknownStatus(100)).thenReturn(true);

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentAsString()).contains("given", "refused");
    }

    private void submitCatalogueLot(String date) {
        CVCMedication medication = mock(CVCMedication.class);
        when(catalogue.getMedicationBySnomedConceptId("123456")).thenReturn(medication);
        when(medication.getLotNumberList()).thenReturn(java.util.Set.of(
                new CVCMedicationLotNumber(null, "DATED", java.sql.Date.valueOf("2022-01-31")),
                new CVCMedicationLotNumber(null, "UNDATED", null)));
        mockRequest.setParameter("cvcName", "123456");
        mockRequest.setParameter("prevDate", date);
        mockRequest.setParameter("lot", "DATED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseExpiredCatalogueLot_evenWhenPostedExpiryIsLater(boolean branded) throws Exception {
        submitCatalogueLot("2022-02-01");
        if (!branded) {
            mockRequest.removeParameter("cvcName");
            mockRequest.setParameter("snomedId", "123456");
        }
        mockRequest.setParameter("expiryDate", "2030-01-31");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentAsString()).contains("expired");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({"2022-01-30,DATED", "2022-01-31,DATED", "2026-04-07,UNDATED", "2026-04-07,''"})
    void shouldSaveCatalogueLot_whenHistoricalOnExpiryUndatedOrBlank(String date, String lot) throws Exception {
        submitCatalogueLot(date);
        mockRequest.setParameter("lot", lot);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-04-07", "2026-04-08"})
    void shouldAllowOnlyUnchangedAdministration_whenCatalogueExpiryWasCorrected(String date) throws Exception {
        submitCatalogueLot(date);
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("snomedId", "123");
        data.when(() -> PreventionData.matchesRecordedLot("100", "123", "123456", "DATED", "2026-04-07")).thenReturn(true);
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of(
                "brandSnomedId", "123456", "lot", "DATED", "expiryDate", "2027-01-31"));
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);
        if (date.equals("2026-04-07")) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        } else {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
            assertThat(mockResponse.getStatus()).isEqualTo(409);
            data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any()), never());
        }
    }

    @Test void shouldReportFailedSave_withoutClosingPopupOrClearingCache() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("synthetic failure"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("form");
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat((List<?>) mockRequest.getAttribute("errors")).hasSize(1);
        assertThat(mockRequest.getAttribute("completedPrevention")).isNull();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"refused", "given_ext", "ineligible", "never", "previous", ""})
    void shouldNotReportCompletion_whenSavingOtherPreventionStatuses(String given) throws Exception {
        mockRequest.setParameter("given", given);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockRequest.getAttribute("completedPrevention")).isNull();
    }

    @Test void shouldPreservePartialDateInput_whenSavingNewRecord() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), eq("2026-09"), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        verify(manager).removePrevention("42");
    }

    /** The audit call any prevention write makes: the signed-in user, the record and its patient. */
    private void assertAudited(MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit, String action,
                               String recordId, String data) {
        audit.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(mockLoggedInInfo, action,
                io.github.carlos_emr.carlos.log.LogConst.CON_PREVENTION, recordId, "42", data));
        audit.verifyNoMoreInteractions();
    }

    @Test void shouldAuditNewRecordAgainstPatient_withoutItsClinicalDetail() throws Exception {
        mockRequest.setParameter("comments", "FAKE-COMMENT declined by patient");
        mockRequest.setParameter("lot", "FAKE-LOT-77");
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        try (MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit =
                     mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
            // The record id and the patient; never the type, comment, lot or result.
            assertAudited(audit, io.github.carlos_emr.carlos.log.LogConst.ADD, "100", null);
        }
    }

    @Test void shouldAuditReplacementNamingTheRecordItReplaces_whenRecordIsEdited() throws Exception {
        mockRequest.setParameter("id", "100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);
        try (MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit =
                     mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
            assertAudited(audit, io.github.carlos_emr.carlos.log.LogConst.UPDATE, "101", "previousId=100");
        }
    }

    @Test void shouldAuditDeletionAgainstPatient_whenRecordIsDeleted() throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "delete");
        try (MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit =
                     mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
            assertAudited(audit, io.github.carlos_emr.carlos.log.LogConst.DELETE, "100", null);
        }
    }

    @Test void shouldNotAudit_whenNothingWasSaved() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("synthetic failure"));
        try (MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit =
                     mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("form");
            audit.verifyNoInteractions();
        }
    }

    @Test void shouldAuditOnce_whenOneRenderingIsSubmittedTwice() throws Exception {
        String token = PreventionSubmissionGuard.issue(mockRequest.getSession(), "42", null);
        mockRequest.setParameter(PreventionSubmissionGuard.PARAMETER, token);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        try (MockedStatic<io.github.carlos_emr.carlos.log.LogAction> audit =
                     mockStatic(io.github.carlos_emr.carlos.log.LogAction.class)) {
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
            assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
            // The repeat is answered from the first save: one record, one audit row.
            assertAudited(audit, io.github.carlos_emr.carlos.log.LogConst.ADD, "100", null);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "bad", "-1", "2147483648", "43"})
    void shouldRejectInvalidPatient_withoutWriting(String patient) throws Exception {
        mockRequest.setParameter("demographic_no", patient);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectUnrelatedRecord_beforeDelete() throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "true");
        mockRequest.removeParameter("prevDate");
        mockRequest.removeParameter("prevention");
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("unrelated patient"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.deletePreventionData(any(), any()), never());
        verifyNoInteractions(manager);
    }

    @Test void shouldDeleteOnlyValidatedChartRecord_whenRhFormPostsNoCreationFields() throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "delete");
        mockRequest.removeParameter("prevDate");
        mockRequest.removeParameter("prevention");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
        verify(manager).removePrevention("42");
    }

    @Test void shouldRejectDeleteWithoutRecordId_insteadOfCreatingAPrevention() throws Exception {
        mockRequest.setParameter("delete", "delete");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    /** Makes {@code type} unknown to the display config; the mock's default answer is an empty map. */
    private static void unconfigured(String type) {
        when(PreventionDisplayConfig.getInstance().getPrevention(type)).thenReturn(null);
    }

    /** The request of the RH form for an injection of pregnancy 5, by somebody who may change forms. */
    private WorkFlow rhRequest() {
        unconfigured("RH");
        allowPrivilege("_form", "w");
        mockRequest.setParameter("prevention", AddPreventionController.RH_INJECTION_TYPE);
        mockRequest.setParameter("workflowId", "5");
        WorkFlow pregnancy = new WorkFlow();
        pregnancy.setWorkflowType("RH");
        pregnancy.setDemographicNo("42");
        pregnancy.setCurrentState("1");
        workflows = mock(WorkFlowDao.class);
        when(workflows.findForUpdate(5)).thenReturn(pregnancy);
        replaceSpringUtilsBean(WorkFlowDao.class, workflows);
        return pregnancy;
    }

    /** Record 100 is an injection of pregnancy 5. */
    private void storedInjection() {
        data.when(() -> PreventionData.storedPreventionType(100)).thenReturn("RH");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of("workflowId", "5"));
        mockRequest.setParameter("id", "100");
    }

    private void assertNothingWritten() {
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), never());
        data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()), never());
        data.verify(() -> PreventionData.deletePreventionData(any(), any()), never());
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Flu", "rh"})
    void shouldRefuseToDeleteAnRhInjection_whenTheRequestNamesAnotherType(String posted) throws Exception {
        rhRequest();
        storedInjection();
        mockRequest.setParameter("delete", "delete");
        if (posted.isEmpty()) mockRequest.removeParameter("prevention");
        else mockRequest.setParameter("prevention", posted);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertNothingWritten();
    }

    @Test void shouldRefuseToReplaceAnRhInjection_withAnotherType() throws Exception {
        rhRequest();
        storedInjection();
        mockRequest.setParameter("prevention", "Flu");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertNothingWritten();
    }

    @Test void shouldRefuseAnRhInjection_withoutTheRightToChangeForms() {
        rhRequest();
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        var action = newController(AddPreventionController.class);
        assertThatThrownBy(() -> executeAction(action)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertNothingWritten();
    }

    static Stream<Arguments> pregnanciesThatAreNotOpen() {
        return Stream.of("closed", "no state", "another workflow", "another patient", "unknown", "none", "bad")
                .flatMap(fault -> Stream.of("add", "edit").map(request -> Arguments.of(request, fault)));
    }

    @ParameterizedTest
    @MethodSource("pregnanciesThatAreNotOpen")
    void shouldRefuseAnRhInjection_whenItsPregnancyIsNotOpenInThisChart(String request, String fault) throws Exception {
        WorkFlow pregnancy = rhRequest();
        String named = "5";
        switch (fault) {
            case "closed" -> pregnancy.setCurrentState("C");
            case "no state" -> pregnancy.setCurrentState(null);
            case "another workflow" -> pregnancy.setWorkflowType("FAKE");
            case "another patient" -> pregnancy.setDemographicNo("43");
            case "unknown" -> named = "6";
            case "none" -> named = "";
            default -> named = "5 or 1";
        }
        if (!"add".equals(request)) storedInjection();
        mockRequest.setParameter("workflowId", named);
        Map<String, String> stored = Map.of("workflowId", named);
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(stored);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertNothingWritten();
    }

    /** Nothing opens a closed pregnancy again, and no other page lists these injections. */
    @ParameterizedTest
    @ValueSource(strings = {"closed", "unknown", "none"})
    void shouldDeleteAnInjectionRecordedByMistake_whenItsPregnancyIsNotOpen(String state) throws Exception {
        rhRequest().setCurrentState("C");
        storedInjection();
        mockRequest.setParameter("delete", "delete");
        Map<String, String> stored = "none".equals(state) ? Map.of() : Map.of("workflowId", "closed".equals(state) ? "5" : "6");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(stored);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldRefuseAnEditedInjection_thatNamesAnotherPregnancy() throws Exception {
        rhRequest();
        storedInjection();
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of("workflowId", "6"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertNothingWritten();
        verifyNoInteractions(workflows);
    }

    @Test void shouldLockTheStoredPregnancy_beforeAnInjectionIsDeleted() throws Exception {
        rhRequest();
        storedInjection();
        mockRequest.removeParameter("workflowId");
        mockRequest.setParameter("delete", "delete");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        verify(workflows).findForUpdate(5);
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldSaveRhInjection_whenTypeIsNotAPreventionsPageItem() throws Exception {
        // The RH form's injection editor posts type RH, which PreventionItems.xml does not list (#4992).
        rhRequest();
        data.when(() -> PreventionData.insertPreventionData(any(), eq("42"), eq("2026-09"), any(), any(),
                eq("RH"), any(), any(), any(), any(), any(), any())).thenReturn(101);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        data.verify(() -> PreventionData.insertPreventionData(any(), eq("42"), eq("2026-09"), any(), any(),
                eq("RH"), any(), any(), any(), any(), any(), any()));
    }

    @Test void shouldDeleteRhInjection_fromTheRhFormPanel() throws Exception {
        rhRequest();
        storedInjection();
        mockRequest.setParameter("delete", "delete");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        data.verify(() -> PreventionData.requirePreventionType(100, "RH"));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldDeleteTypedRhRecord_withoutCreationDateOrConfiguredType() throws Exception {
        // The forward merge must combine main's date-free delete with release's RH type guard.
        rhRequest();
        storedInjection();
        mockRequest.setParameter("delete", "delete");
        mockRequest.removeParameter("prevDate");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.requirePreventionType(100, "RH"));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
        verify(manager).removePrevention("42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
    void shouldRejectTypedRhDeleteOnReadMethods_beforeAnyRecordAccess(String method) throws Exception {
        mockRequest.setMethod(method);
        mockRequest.setParameter("prevention", AddPreventionController.RH_INJECTION_TYPE);
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "delete");
        mockRequest.removeParameter("prevDate");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectRhDelete_whenRecordIsAnotherType() throws Exception {
        // The RH type is accepted without a Preventions-page item, so it must not reach another type's record.
        rhRequest();
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "delete");
        data.when(() -> PreventionData.requirePreventionType(100, "RH"))
                .thenThrow(new IllegalArgumentException("not an RH record"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.deletePreventionData(any(), any()), never());
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectUnconfiguredType_withoutWriting() throws Exception {
        unconfigured("NotAPrevention");
        mockRequest.setParameter("prevention", "NotAPrevention");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectRhDeleteOnGet_beforeReadingOrDeletingRecords() throws Exception {
        mockRequest.setMethod("GET");
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "delete");
        mockRequest.removeParameter("prevDate");
        mockRequest.removeParameter("prevention");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(405);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectMissingInteractiveDate_withoutWriting() throws Exception {
        mockRequest.removeParameter("prevDate");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
    }

    @Test void shouldReportInvalidClinicalDate_withoutClearingCache() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalArgumentException("invalid date"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("form");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"half\nvial", "half\rvial", "half\r\nvial", "\nleading", "trailing\r", "first\rsecond\nthird\r\nfourth"})
    void shouldPreserveStoredLineEndings_whenAnUnchangedDoseIsSubmitted(String original) throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("dose", original.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n"));
        mockRequest.setParameter("doseUnit", "");
        mockRequest.setParameter("comments", "FAKE unrelated comment");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(java.util.Map.of("dose", original));
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenAnswer(call -> {
                    java.util.ArrayList<java.util.Map<String, String>> values = call.getArgument(10);
                    assertThat(values).contains(java.util.Map.of("comments", "FAKE unrelated comment"));
                    assertThat(values.stream().filter(entry -> entry.containsKey("dose")).findFirst().orElseThrow().get("dose"))
                            .isEqualTo(original);
                    return 101;
                });
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        verify(manager).removePrevention("42");
    }

    @Test void shouldPreservePreviousRecordLink_whenUpdating() throws Exception {
        mockRequest.setParameter("id", "100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), eq("999998"), eq("42"), eq("2026-09"),
                any(), any(), any(), any(), any(), any(), argThat(extra -> extra.stream()
                    .anyMatch(entry -> "100".equals(entry.get("previousId")))), any())).thenReturn(101);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        verify(manager).removePrevention("42");
    }

    @Test void shouldRejectAnUnpersistedResult_withoutReportingSuccess() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(-1);
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("form");
        assertThat(mockResponse.getStatus()).isEqualTo(500);
        verifyNoInteractions(manager);
    }

    // The submission tests run outside the base class's test transaction, as the action does in
    // production: its save then commits or rolls back on its own and the claim sees the outcome
    // (PreventionData itself is mocked and writes nothing). Inside the test transaction the outcome
    // is unknown and the claim, correctly, never frees the token.
    private String issueToken(String record) {
        String token = PreventionSubmissionGuard.issue(mockRequest.getSession(), "42", record);
        mockRequest.setParameter(PreventionSubmissionGuard.PARAMETER, token);
        return token;
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSaveOnce_whenTheSameRenderedFormIsSubmittedTwice() throws Exception {
        issueToken(null);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockRequest.getAttribute("completedPrevention")).isEqualTo(Map.of(
                "patient", "42", "provider", "999998", "type", "Inf", "date", "2026-09"));
        // The repeat closes the popup as the first save did, and writes nothing.
        mockRequest.removeAttribute("completedPrevention");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockRequest.getAttribute("completedPrevention")).isNull();

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), times(1));
        verify(manager, times(1)).removePrevention("42");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldLetTheRepeatSave_whenTheFirstSaveRolledBack() throws Exception {
        issueToken(null);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic failure"))
                .thenReturn(100);

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("form");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), times(2));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldDeleteOnce_whenTheDeleteIsSubmittedTwice() throws Exception {
        mockRequest.setParameter("id", "100");
        mockRequest.setParameter("delete", "true");
        mockRequest.removeParameter("prevDate");
        mockRequest.removeParameter("prevention");
        issueToken("100");

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");

        data.verify(() -> PreventionData.deletePreventionData("100", "42"), times(1));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldAnswerRepeatAsSaved_whenTheEditedRecordIsAlreadyReplaced() throws Exception {
        mockRequest.setParameter("id", "100");
        issueToken("100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");
        assertThat(mockRequest.getAttribute("completedPrevention")).isNull();
        // The first save replaced record 100, so it no longer validates; the repeat must not ask.
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("record already replaced"));
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");

        data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()), times(1));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldFreeTheToken_whenTheRequestFailsValidation() throws Exception {
        mockRequest.setParameter("id", "100");
        issueToken("100");
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("not in this chart yet"))
                .thenAnswer(invocation -> null);
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        // Nothing was written, so the same form may be submitted again and is saved.
        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("success");

        data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()), times(1));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldKeepTheValidationStatus_whenATamperedRequestCarriesTheFormToken() throws Exception {
        issueToken(null);
        mockRequest.setParameter("demographic_no", "43");

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), never());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRefuseWithoutWriting_whenTheTokenWasIssuedForAnotherRecord() throws Exception {
        issueToken("100");

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentType()).startsWith("text/plain");
        assertThat(mockResponse.getContentAsString()).contains("Nothing was saved");
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), never());
        verifyNoInteractions(manager);
    }


    @Test
    void shouldRefusePreventionWrite_whenTheChartIsRestricted() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        var action = newController(AddPreventionController.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldNotRevealStoredRhType_whenRecordBelongsToAnotherChart() throws Exception {
        // Record 999 is an RH injection belonging to another patient; caller has no _form:w privilege.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        mockRequest.setParameter("id", "999");
        mockRequest.setParameter("prevention", "Flu");
        data.when(() -> PreventionData.storedPreventionType(999)).thenReturn("RH");
        data.when(() -> PreventionData.requirePreventionInChart(999, 42))
                .thenThrow(new IllegalArgumentException("unrelated patient"));

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.storedPreventionType(999), never());
        data.verify(() -> PreventionData.storedPreventionDemographicId(999), never());
        assertNothingWritten();
    }

    @Test
    void shouldRequireFormWritePrivilege_whenDeletingStoredRhInjectionWithoutRhType() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        storedInjection();
        mockRequest.setParameter("delete", "delete");
        mockRequest.removeParameter("prevention");

        var action = newController(AddPreventionController.class);
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertNothingWritten();
    }

    @Test
    void shouldRefuseEditingMergedChildPrevention_whenMergedChildChartIsBlocked() {
        mockRequest.setParameter("id", "100");
        data.when(() -> PreventionData.storedPreventionDemographicId(100)).thenReturn(43);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(false);

        var action = newController(AddPreventionController.class);
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        assertNothingWritten();
    }

    @Test
    void shouldRefuseEditingMergedChildRhInjection_whenMergedChildFormPrivilegeIsDenied() {
        rhRequest();
        storedInjection();
        data.when(() -> PreventionData.storedPreventionDemographicId(100)).thenReturn(43);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_form"), eq("w"), eq("43"))).thenReturn(false);

        var action = newController(AddPreventionController.class);
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertNothingWritten();
    }

    @Test
    void shouldRefuseRhInjectionOnMergedChildPregnancy_whenMergedChildChartIsBlocked() {
        WorkFlow pregnancy = rhRequest();
        pregnancy.setDemographicNo("43");
        when(demographic.getMergedDemographics(42)).thenReturn(List.of(43));
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(false);

        var action = newController(AddPreventionController.class);
        assertThatThrownBy(() -> executeAction(action))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        assertNothingWritten();
    }

    @Test
    void shouldRejectRhInjectionOnMergedChildPregnancy_whenWorkflowDemographicIsNonCanonical() throws Exception {
        WorkFlow pregnancy = rhRequest();
        pregnancy.setDemographicNo("043");
        when(demographic.getMergedDemographics(42)).thenReturn(List.of(43));

        assertThat(executeAction(newController(AddPreventionController.class))).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertNothingWritten();
    }
}
