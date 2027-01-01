// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.prevention.web;

import java.sql.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpSession;

import org.hl7.fhir.dstu3.model.Bundle;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.CVCMedication;
import io.github.carlos_emr.carlos.commn.model.CVCMedicationLotNumber;
import io.github.carlos_emr.carlos.commn.model.WorkFlow;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionSubmissionGuard;
import io.github.carlos_emr.carlos.prevention.service.DhirReviewService;
import io.github.carlos_emr.carlos.prevention.service.PreventionCommand;
import io.github.carlos_emr.carlos.prevention.service.PreventionRecordService;
import io.github.carlos_emr.carlos.provider.model.PreventionManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The window of a prevention and the injections of the RH form: what is stored, and what is refused. */
@DisplayName("Storing the preventions of a patient")
@Tag("unit")
@Tag("prevention")
class PreventionRecordControllerUnitTest extends CarlosUnitTestBase {

    private static final String SAVE = "/prevention/AddPrevention";
    private static final String SUBMIT = "/prevention/AddPreventionAndSubmit";
    private static final String DELETE = "/prevention/DeletePrevention";
    private static final String CLOSED = "/WEB-INF/jsp/prevention/close.jsp";
    private static final String WINDOW = "/WEB-INF/jsp/prevention/AddPreventionData.jsp";
    private static final String REFUSED = "/WEB-INF/jsp/error/securityError.jsp";
    private static final String NO_RIGHT_TO_FORMS = "missing required sec object (_form)";
    private static final String CHART_REFUSED = "refusal message withheld";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicDao demographic = mock(DemographicDao.class);
    private final PreventionDao preventions = mock(PreventionDao.class);
    private final PreventionManager manager = mock(PreventionManager.class);
    private final CanadianVaccineCatalogueManager catalogue = mock(CanadianVaccineCatalogueManager.class);
    private final WorkFlowDao workflows = mock(WorkFlowDao.class);
    private final DhirReviewService dhirReviews = mock(DhirReviewService.class);
    private final AddPreventionViewModelAssembler addAssembler = mock(AddPreventionViewModelAssembler.class);
    private final DhirReviewViewModelAssembler reviewAssembler = mock(DhirReviewViewModelAssembler.class);
    private final Map<String, String> fields = new HashMap<>();
    private MockedStatic<PreventionData> data;
    private MockedStatic<PreventionDisplayConfig> display;
    private PreventionRecordController controller;
    private PageServletFixture pages;
    private HttpSession session;
    private String httpMethod = "POST";
    private String address = SAVE;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUpPrevention() {
        when(rights.hasPrivilege(any(), eq("_prevention"), eq("w"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(true);
        fields.putAll(Map.of("demographic_no", "42", "prevention", "Flu", "prevDate", "2026-09", "provider", "999998",
                "given", "given"));
        when(demographic.clientExists(42)).thenReturn(true);
        // Both classes with static mocks look for their collaborators when they are loaded, which may happen in this test.
        registerMock(PreventionDao.class, preventions);
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        registerMock(CVCImmunizationDao.class, mock(CVCImmunizationDao.class));
        registerMock(CVCMappingDao.class, mock(CVCMappingDao.class));
        registerMock(CanadianVaccineCatalogueManager.class, catalogue);
        data = mockStatic(PreventionData.class);
        display = mockStatic(PreventionDisplayConfig.class);
        data.when(() -> PreventionData.storedPreventionDemographicId(anyInt())).thenReturn(42);
        PreventionDisplayConfig config = mock(PreventionDisplayConfig.class);
        when(config.getPrevention("Flu")).thenReturn(new HashMap<>());
        display.when(PreventionDisplayConfig::getInstance).thenReturn(config);
        when(addAssembler.assemble(any(), any(), any())).thenAnswer(call -> {
            @SuppressWarnings("unchecked")
            List<String> errors = call.getArgument(2);
            return new AddPreventionViewModel(
                    null, false, errors, false, false,
                    "", "", "", "", "", "", "", null, null, "default", "",
                    "", "", "", "", false, "0", false, "", "", "", false, "", "",
                    List.of(), false, List.of(), "", "", false, "", "", "", "", "", "", "",
                    "", List.of(), "", "", "", "", "", "", false, false, "", false, false,
                    "", false, false, false, false, false, false, "", "pending", "",
                    false, false, new AddPreventionViewModel.ClientSettings("", false, false, ""));
        });
        when(reviewAssembler.assemble(any(), any(), any(), any(), any(Boolean.class)))
                .thenAnswer(call -> mock(DhirReviewViewModel.class));
        controller = new PreventionRecordController(inTransactions(
                new PreventionRecordService(rights, demographic, preventions, workflows, catalogue)),
                dhirReviews, manager, addAssembler, reviewAssembler);
        pages = PageServletFixture.with(rights, PreventionRecordController.class, () -> controller);
        session = pages.signedIn("POST", SAVE).getSession();
    }

    @AfterEach
    void closeStaticMocks() {
        if (pages != null) pages.close();
        if (display != null) display.close();
        if (data != null) data.close();
    }

    /** A form may be saved again only after a failure that is known to have stored nothing. */
    private static PreventionRecordService inTransactions(PreventionRecordService service) {
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new RecordingTransactionManager(), new AnnotationTransactionAttributeSource()));
        return (PreventionRecordService) proxy.getProxy();
    }

    /** Sends the fields in the session of the user; the page of the answer, or {@code null} if there is none. */
    private String answer() throws Exception {
        request = pages.request(httpMethod, address);
        request.setSession(session);
        fields.forEach(request::setParameter);
        response = pages.send(request);
        return response.getForwardedUrl();
    }

    /** @param reason what the log says, which is the only place that tells why */
    private void assertRefused(String reason) throws Exception {
        try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            assertThat(answer()).isEqualTo(REFUSED);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(log.messages()).singleElement().asString().endsWith(": " + reason);
        }
    }

    private void savesAs(int number) {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(number);
    }

    private void submitCatalogueLot(String date) {
        CVCMedication medication = mock(CVCMedication.class);
        when(catalogue.getMedicationBySnomedConceptId("123456")).thenReturn(medication);
        when(medication.getLotNumberList()).thenReturn(Set.of(
                new CVCMedicationLotNumber(null, "DATED", Date.valueOf("2022-01-31")),
                new CVCMedicationLotNumber(null, "UNDATED", null)));
        fields.put("cvcName", "123456");
        fields.put("prevDate", date);
        fields.put("lot", "DATED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseExpiredCatalogueLot_evenWhenPostedExpiryIsLater(boolean branded) throws Exception {
        submitCatalogueLot("2022-02-01");
        if (!branded) {
            fields.remove("cvcName");
            fields.put("snomedId", "123456");
        }
        fields.put("expiryDate", "2030-01-31");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("expired");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @CsvSource({"2022-01-30,DATED", "2022-01-31,DATED", "2026-04-07,UNDATED", "2026-04-07,''"})
    void shouldSaveCatalogueLot_whenHistoricalOnExpiryUndatedOrBlank(String date, String lot) throws Exception {
        submitCatalogueLot(date);
        fields.put("lot", lot);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(answer()).isEqualTo(CLOSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-04-07", "2026-04-08"})
    void shouldAllowOnlyUnchangedAdministration_whenCatalogueExpiryWasCorrected(String date) throws Exception {
        submitCatalogueLot(date);
        fields.put("id", "100");
        fields.put("snomedId", "123");
        data.when(() -> PreventionData.matchesRecordedLot("100", "123", "123456", "DATED", "2026-04-07")).thenReturn(true);
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of(
                "brandSnomedId", "123456", "lot", "DATED", "expiryDate", "2027-01-31"));
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);
        if (date.equals("2026-04-07")) {
            assertThat(answer()).isEqualTo(CLOSED);
        } else {
            assertThat(answer()).isNull();
            assertThat(response.getStatus()).isEqualTo(409);
            data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(),
                    any(), any(), any(), any(), any(), any()), never());
        }
    }

    @Test void shouldReportFailedSave_withoutClosingPopupOrClearingCache() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("synthetic failure"));
        assertThat(answer()).isEqualTo(WINDOW);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(((AddPreventionViewModel) request.getAttribute("page")).errors()).hasSize(1);
        assertThat(request.getAttribute("completedPrevention")).isNull();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"refused", "given_ext", "ineligible", "never", "previous", ""})
    void shouldNotReportCompletion_whenSavingOtherPreventionStatuses(String given) throws Exception {
        fields.put("given", given);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(request.getAttribute("completedPrevention")).isNull();
    }

    @Test void shouldPreservePartialDateInput_whenSavingNewRecord() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), eq("2026-09"), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(answer()).isEqualTo(CLOSED);
        verify(manager).removePrevention("42");
    }

    /** The audit call any prevention write makes: the signed-in user, the record and its patient. */
    private void assertAudited(String action, String recordId, String data) {
        logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq(action), eq(LogConst.CON_PREVENTION),
                eq(recordId), eq("42"), eq(data)));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test void shouldAuditNewRecordAgainstPatient_withoutItsClinicalDetail() throws Exception {
        fields.put("comments", "FAKE-COMMENT declined by patient");
        fields.put("lot", "FAKE-LOT-77");
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(answer()).isEqualTo(CLOSED);
        // The record id and the patient; never the type, comment, lot or result.
        assertAudited(LogConst.ADD, "100", null);
    }

    @Test void shouldAuditReplacementNamingTheRecordItReplaces_whenRecordIsEdited() throws Exception {
        fields.put("id", "100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);
        assertThat(answer()).isEqualTo(CLOSED);
        assertAudited(LogConst.UPDATE, "101", "previousId=100");
    }

    @Test void shouldAuditDeletionAgainstPatient_whenRecordIsDeleted() throws Exception {
        fields.put("id", "100");
        address = DELETE;
        assertThat(answer()).isEqualTo(CLOSED);
        assertAudited(LogConst.DELETE, "100", null);
    }

    @Test void shouldNotAudit_whenNothingWasSaved() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("synthetic failure"));
        assertThat(answer()).isEqualTo(WINDOW);
        logActionMock.verifyNoInteractions();
    }

    @Test void shouldAuditOnce_whenOneRenderingIsSubmittedTwice() throws Exception {
        String token = PreventionSubmissionGuard.issue(session, "42", null);
        fields.put(PreventionSubmissionGuard.PARAMETER, token);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);
        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(answer()).isEqualTo(CLOSED);
        // The repeat is answered from the first save: one record, one audit row.
        assertAudited(LogConst.ADD, "100", null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "bad", "-1", "2147483648", "43"})
    void shouldRejectInvalidPatient_withoutWriting(String patient) throws Exception {
        fields.put("demographic_no", patient);
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectUnrelatedRecord_beforeDelete() throws Exception {
        fields.put("id", "100");
        address = DELETE;
        fields.remove("prevDate");
        fields.remove("prevention");
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("unrelated patient"));
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.deletePreventionData(any(), any()), never());
        verifyNoInteractions(manager);
    }

    @Test void shouldDeleteOnlyValidatedChartRecord_whenRhFormPostsNoCreationFields() throws Exception {
        fields.put("id", "100");
        address = DELETE;
        fields.remove("prevDate");
        fields.remove("prevention");
        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(response.getStatus()).isEqualTo(200);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
        verify(manager).removePrevention("42");
    }

    @Test void shouldRejectDeleteWithoutRecordId_insteadOfCreatingAPrevention() throws Exception {
        address = DELETE;
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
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
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(true);
        fields.put("prevention", PreventionCommand.INJECTION);
        fields.put("workflowId", "5");
        WorkFlow pregnancy = new WorkFlow();
        pregnancy.setWorkflowType("RH");
        pregnancy.setDemographicNo("42");
        pregnancy.setCurrentState("1");
        when(workflows.findForUpdate(5)).thenReturn(pregnancy);
        return pregnancy;
    }

    /** Record 100 is an injection of pregnancy 5. */
    private void storedInjection() {
        data.when(() -> PreventionData.storedPreventionType(100)).thenReturn("RH");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of("workflowId", "5"));
        fields.put("id", "100");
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
        address = DELETE;
        if (posted.isEmpty()) fields.remove("prevention");
        else fields.put("prevention", posted);
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingWritten();
    }

    @Test void shouldRefuseToReplaceAnRhInjection_withAnotherType() throws Exception {
        rhRequest();
        storedInjection();
        fields.put("prevention", "Flu");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingWritten();
    }

    @Test void shouldRefuseAnRhInjection_withoutTheRightToChangeForms() throws Exception {
        rhRequest();
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        assertRefused(NO_RIGHT_TO_FORMS);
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
        fields.put("workflowId", named);
        Map<String, String> stored = Map.of("workflowId", named);
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(stored);
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertNothingWritten();
    }

    /** Nothing opens a closed pregnancy again, and no other page lists these injections. */
    @ParameterizedTest
    @ValueSource(strings = {"closed", "unknown", "none"})
    void shouldDeleteAnInjectionRecordedByMistake_whenItsPregnancyIsNotOpen(String state) throws Exception {
        rhRequest().setCurrentState("C");
        storedInjection();
        address = DELETE;
        Map<String, String> stored = "none".equals(state) ? Map.of() : Map.of("workflowId", "closed".equals(state) ? "5" : "6");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(stored);
        assertThat(answer()).isEqualTo(CLOSED);
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldRefuseAnEditedInjection_thatNamesAnotherPregnancy() throws Exception {
        rhRequest();
        storedInjection();
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of("workflowId", "6"));
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertNothingWritten();
        verifyNoInteractions(workflows);
    }

    @Test void shouldLockTheStoredPregnancy_beforeAnInjectionIsDeleted() throws Exception {
        rhRequest();
        storedInjection();
        fields.remove("workflowId");
        address = DELETE;
        assertThat(answer()).isEqualTo(CLOSED);
        verify(workflows).findForUpdate(5);
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldSaveRhInjection_whenTypeIsNotAPreventionsPageItem() throws Exception {
        // The RH form's injection editor posts type RH, which PreventionItems.xml does not list (#4992).
        rhRequest();
        data.when(() -> PreventionData.insertPreventionData(any(), eq("42"), eq("2026-09"), any(), any(),
                eq("RH"), any(), any(), any(), any(), any(), any())).thenReturn(101);
        assertThat(answer()).isEqualTo(CLOSED);
        data.verify(() -> PreventionData.insertPreventionData(any(), eq("42"), eq("2026-09"), any(), any(),
                eq("RH"), any(), any(), any(), any(), any(), any()));
    }

    @Test void shouldDeleteRhInjection_fromTheRhFormPanel() throws Exception {
        rhRequest();
        storedInjection();
        address = DELETE;
        assertThat(answer()).isEqualTo(CLOSED);
        data.verify(() -> PreventionData.requirePreventionType(100, "RH"));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
    }

    @Test void shouldDeleteTypedRhRecord_withoutCreationDateOrConfiguredType() throws Exception {
        // The forward merge must combine main's date-free delete with release's RH type guard.
        rhRequest();
        storedInjection();
        address = DELETE;
        fields.remove("prevDate");
        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(response.getStatus()).isEqualTo(200);
        data.verify(() -> PreventionData.requirePreventionInChart(100, 42));
        data.verify(() -> PreventionData.requirePreventionType(100, "RH"));
        data.verify(() -> PreventionData.deletePreventionData("100", "42"));
        verify(manager).removePrevention("42");
    }

    /** The question which methods an address has is answered without the handler. */
    @Test void shouldTouchNoRecord_whenAskedForTheMethodsOfAnAddress() throws Exception {
        httpMethod = "OPTIONS";
        fields.put("id", "100");
        address = DELETE;
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Allow")).isEqualTo("POST, OPTIONS");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectTypedRhDeleteOnReadMethods_beforeAnyRecordAccess(String method) throws Exception {
        httpMethod = method;
        fields.put("prevention", PreventionCommand.INJECTION);
        fields.put("id", "100");
        address = DELETE;
        fields.remove("prevDate");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectRhDelete_whenRecordIsAnotherType() throws Exception {
        // The RH type is accepted without a Preventions-page item, so it must not reach another type's record.
        rhRequest();
        fields.put("id", "100");
        address = DELETE;
        data.when(() -> PreventionData.requirePreventionType(100, "RH"))
                .thenThrow(new IllegalArgumentException("not an RH record"));
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.deletePreventionData(any(), any()), never());
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectUnconfiguredType_withoutWriting() throws Exception {
        unconfigured("NotAPrevention");
        fields.put("prevention", "NotAPrevention");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectRhDeleteOnGet_beforeReadingOrDeletingRecords() throws Exception {
        httpMethod = "GET";
        fields.put("id", "100");
        address = DELETE;
        fields.remove("prevDate");
        fields.remove("prevention");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test void shouldRejectMissingInteractiveDate_withoutWriting() throws Exception {
        fields.remove("prevDate");
        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verifyNoInteractions();
    }

    @Test void shouldReportInvalidClinicalDate_withoutClearingCache() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalArgumentException("invalid date"));
        assertThat(answer()).isEqualTo(WINDOW);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"half\nvial", "half\rvial", "half\r\nvial", "\nleading", "trailing\r", "first\rsecond\nthird\r\nfourth"})
    void shouldPreserveStoredLineEndings_whenAnUnchangedDoseIsSubmitted(String original) throws Exception {
        fields.put("id", "100");
        fields.put("dose", original.replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\r\n"));
        fields.put("doseUnit", "");
        fields.put("comments", "FAKE unrelated comment");
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of("dose", original));
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenAnswer(call -> {
                    List<Map<String, String>> values = call.getArgument(10);
                    assertThat(values).contains(Map.of("comments", "FAKE unrelated comment"));
                    assertThat(values.stream().filter(entry -> entry.containsKey("dose")).findFirst().orElseThrow().get("dose"))
                            .isEqualTo(original);
                    return 101;
                });
        assertThat(answer()).isEqualTo(CLOSED);
        verify(manager).removePrevention("42");
    }

    @Test void shouldPreservePreviousRecordLink_whenUpdating() throws Exception {
        fields.put("id", "100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), eq("999998"), eq("42"), eq("2026-09"),
                any(), any(), any(), any(), any(), any(), argThat(extra -> extra.stream()
                    .anyMatch(entry -> "100".equals(entry.get("previousId")))), any())).thenReturn(101);
        assertThat(answer()).isEqualTo(CLOSED);
        verify(manager).removePrevention("42");
    }

    @Test void shouldRejectAnUnpersistedResult_withoutReportingSuccess() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(-1);
        assertThat(answer()).isEqualTo(WINDOW);
        assertThat(response.getStatus()).isEqualTo(500);
        verifyNoInteractions(manager);
    }

    private String issueToken(String record) {
        String token = PreventionSubmissionGuard.issue(session, "42", record);
        fields.put(PreventionSubmissionGuard.PARAMETER, token);
        return token;
    }

    @Test
    void shouldSaveOnce_whenTheSameRenderedFormIsSubmittedTwice() throws Exception {
        issueToken(null);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(100);

        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(request.getAttribute("completedPrevention")).isEqualTo(Map.of(
                "patient", "42", "provider", "999998", "type", "Inf", "date", "2026-09"));
        // The repeat closes the popup as the first save did, and writes nothing.
        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(request.getAttribute("completedPrevention")).isNull();

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), times(1));
        verify(manager, times(1)).removePrevention("42");
    }

    @Test
    void shouldLetTheRepeatSave_whenTheFirstSaveRolledBack() throws Exception {
        issueToken(null);
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic failure"))
                .thenReturn(100);

        assertThat(answer()).isEqualTo(WINDOW);
        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), times(2));
    }

    @Test
    void shouldDeleteOnce_whenTheDeleteIsSubmittedTwice() throws Exception {
        fields.put("id", "100");
        address = DELETE;
        fields.remove("prevDate");
        fields.remove("prevention");
        issueToken("100");

        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.deletePreventionData("100", "42"), times(1));
    }

    @Test
    void shouldAnswerRepeatAsSaved_whenTheEditedRecordIsAlreadyReplaced() throws Exception {
        fields.put("id", "100");
        issueToken("100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);

        assertThat(answer()).isEqualTo(CLOSED);
        assertThat(request.getAttribute("completedPrevention")).isNull();
        // The first save replaced record 100, so it no longer validates; the repeat must not ask.
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("record already replaced"));
        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()), times(1));
    }

    @Test
    void shouldFreeTheToken_whenTheRequestFailsValidation() throws Exception {
        fields.put("id", "100");
        issueToken("100");
        data.when(() -> PreventionData.requirePreventionInChart(100, 42))
                .thenThrow(new IllegalArgumentException("not in this chart yet"))
                .thenAnswer(invocation -> null);
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenReturn(101);

        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        // Nothing was written, so the same form may be submitted again and is saved.
        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any()), times(1));
    }

    @Test
    void shouldKeepTheValidationStatus_whenATamperedRequestCarriesTheFormToken() throws Exception {
        issueToken(null);
        fields.put("demographic_no", "43");

        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), never());
    }

    @Test
    void shouldRefuseWithoutWriting_whenTheTokenWasIssuedForAnotherRecord() throws Exception {
        issueToken("100");

        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).startsWith("text/plain");
        assertThat(response.getContentAsString()).contains("Nothing was saved");
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), never());
        verifyNoInteractions(manager);
    }


    @Test
    void shouldRefusePreventionWrite_whenTheChartIsRestricted() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        assertRefused(CHART_REFUSED);
        data.verifyNoInteractions();
        verifyNoInteractions(manager);
    }

    @Test
    void shouldNotRevealStoredRhType_whenRecordBelongsToAnotherChart() throws Exception {
        // Record 999 is an RH injection belonging to another patient; caller has no _form:w privilege.
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        fields.put("id", "999");
        fields.put("prevention", "Flu");
        data.when(() -> PreventionData.storedPreventionType(999)).thenReturn("RH");
        data.when(() -> PreventionData.requirePreventionInChart(999, 42))
                .thenThrow(new IllegalArgumentException("unrelated patient"));

        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(400);
        data.verify(() -> PreventionData.storedPreventionType(999), never());
        data.verify(() -> PreventionData.storedPreventionDemographicId(999), never());
        assertNothingWritten();
    }

    @Test
    void shouldRequireFormWritePrivilege_whenDeletingStoredRhInjectionWithoutRhType() throws Exception {
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), any())).thenReturn(false);
        storedInjection();
        address = DELETE;
        fields.remove("prevention");

        assertRefused(NO_RIGHT_TO_FORMS);
        assertNothingWritten();
    }

    @Test
    void shouldRefuseEditingMergedChildPrevention_whenMergedChildChartIsBlocked() throws Exception {
        fields.put("id", "100");
        data.when(() -> PreventionData.storedPreventionDemographicId(100)).thenReturn(43);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(false);

        assertRefused(CHART_REFUSED);
        assertNothingWritten();
    }

    @Test
    void shouldRefuseEditingMergedChildRhInjection_whenMergedChildFormPrivilegeIsDenied() throws Exception {
        rhRequest();
        storedInjection();
        data.when(() -> PreventionData.storedPreventionDemographicId(100)).thenReturn(43);
        when(rights.hasPrivilege(any(), eq("_form"), eq("w"), eq("43"))).thenReturn(false);

        assertRefused(NO_RIGHT_TO_FORMS);
        assertNothingWritten();
    }

    @Test
    void shouldRefuseRhInjectionOnMergedChildPregnancy_whenMergedChildChartIsBlocked() throws Exception {
        WorkFlow pregnancy = rhRequest();
        pregnancy.setDemographicNo("43");
        when(demographic.getMergedDemographics(42)).thenReturn(List.of(43));
        when(rights.isAllowedAccessToPatientRecord(any(), eq(43))).thenReturn(false);

        assertRefused(CHART_REFUSED);
        assertNothingWritten();
    }

    @Test
    void shouldRejectRhInjectionOnMergedChildPregnancy_whenWorkflowDemographicIsNonCanonical() throws Exception {
        WorkFlow pregnancy = rhRequest();
        pregnancy.setDemographicNo("043");
        when(demographic.getMergedDemographics(42)).thenReturn(List.of(43));

        assertThat(answer()).isNull();
        assertThat(response.getStatus()).isEqualTo(409);
        assertNothingWritten();
    }

    @Test
    void shouldNeedTheRightToChangePreventions_always() {
        for (String handler : List.of("save", "saveAndSubmit", "delete")) {
            DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.WRITE, "_prevention");
        }
    }

    /** A window that was open during an update still names its buttons: nothing is saved where Delete was pressed. */
    @ParameterizedTest
    @CsvSource({"delete,Delete", "delete,delete", "action,Save & Submit"})
    void shouldRefuse_whenAnotherButtonIsSentToTheAddressOfSave(String name, String value) throws Exception {
        fields.put("id", "100");
        fields.put(name, value);

        assertThat(answer()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertNothingWritten();
    }

    @ParameterizedTest
    @CsvSource({"given,0", "refused,1", "never,1", "ineligible,2", "previous,2", "given_ext,3", "yes,0", "other,0", "'',0"})
    void shouldStoreTheOutcome_asItsNumber(String given, String stored) throws Exception {
        fields.put("given", given);
        savesAs(100);

        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                eq(stored), any(), any(), any(), any(), any()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "other"})
    void shouldAskForTheOutcome_whenAnImportedRecordHasNone(String given) throws Exception {
        fields.put("id", "100");
        fields.put("given", given);
        data.when(() -> PreventionData.hasUnknownStatus(100)).thenReturn(true);

        assertThat(answer()).isNull();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("given", "refused");
        assertNothingWritten();
    }

    @Test
    void shouldReplaceAnImportedRecord_whenTheOutcomeIsNamed() throws Exception {
        fields.put("id", "100");
        fields.put("given", "refused");
        data.when(() -> PreventionData.hasUnknownStatus(100)).thenReturn(true);
        data.when(() -> PreventionData.getPreventionKeyValues("100")).thenReturn(Map.of());
        data.when(() -> PreventionData.updatetPreventionData(any(), any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any())).thenReturn(101);

        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                eq("1"), any(), any(), any(), any()));
    }

    @Test
    void shouldStoreEveryDetailUnderItsName_andNothingElse() throws Exception {
        List<String> details = List.of("location", "location2", "din", "route", "comments", "result", "reason", "neverReason",
                "manufacture", "dosage", "product", "workflowId", "formId", "dose1", "dose2", "chronic", "pregnant", "remote",
                "healthcareworker", "householdcontact", "firstresponderpolice", "firstresponderfire", "swineworker",
                "poultryworker", "firstnations", "name", "expiryDate", "providerName");
        details.forEach(name -> fields.put(name, "FAKE " + name));
        fields.put("neverWarn", "neverRemind");
        fields.put("nextDate", "2027-09-01");
        fields.put("snomedId", "123");
        fields.put("cvcName", "456");
        fields.put("lotItem", "FAKE chosen");
        fields.put("lot", "FAKE typed");
        fields.put("dose", "0.5");
        fields.put("doseUnit", "mL");
        fields.put("summary", "FAKE summary");
        Map<String, String> stored = new HashMap<>();
        data.when(() -> PreventionData.insertPreventionData(eq("999998"), eq("42"), eq("2026-09"), eq("999998"),
                eq("FAKE providerName"), eq("Flu"), eq("0"), eq("2027-09-01"), eq("1"), any(), eq("123"), isNull()))
                .thenAnswer(call -> {
                    List<Map<String, String>> rows = call.getArgument(9);
                    rows.forEach(stored::putAll);
                    return 100;
                });

        assertThat(answer()).isEqualTo(CLOSED);

        Map<String, String> expected = new HashMap<>();
        details.forEach(name -> expected.put(name, "FAKE " + name));
        expected.putAll(Map.of("lot", "FAKE chosen", "dose", "0.5 mL", "brandSnomedId", "456"));
        assertThat(stored).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"-1,FAKE typed", "0,FAKE typed", "FAKE chosen,FAKE chosen"})
    void shouldStoreTheTypedLot_unlessOneWasChosen(String chosen, String stored) throws Exception {
        fields.put("lotItem", chosen);
        fields.put("lot", "FAKE typed");
        fields.put("cvcName", "-1");
        savesAs(100);

        assertThat(answer()).isEqualTo(CLOSED);

        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(), any(), any(), any(),
                argThat(rows -> rows.contains(Map.of("lot", stored)) && rows.stream().noneMatch(row -> row.containsKey("brandSnomedId"))),
                any(), any()));
    }

    @Test
    void shouldLockTheRecord_beforeItIsReplacedOrDeleted() throws Exception {
        fields.put("id", "100");
        data.when(() -> PreventionData.updatetPreventionData(eq("100"), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any())).thenAnswer(call -> {
                    verify(preventions).findForUpdate(100);
                    return 101;
                });
        assertThat(answer()).isEqualTo(CLOSED);

        clearInvocations(preventions);
        address = DELETE;
        data.when(() -> PreventionData.deletePreventionData("100", "42")).thenAnswer(call -> {
            verify(preventions).findForUpdate(100);
            return null;
        });
        assertThat(answer()).isEqualTo(CLOSED);
    }

    @Test
    void shouldShowWhatWouldBeSent_whenThePatientAgreedToTheRepository() throws Exception {
        address = SUBMIT;
        fields.put(PreventionSubmissionGuard.PARAMETER, PreventionSubmissionGuard.issue(session, "42", null));
        savesAs(100);
        Bundle bundle = new Bundle();
        bundle.setId("FAKE-message");
        when(dhirReviews.prepare(any(), any(), eq(100))).thenReturn(Optional.of(bundle));

        // The second submission of the same window is answered from the first save.
        for (int submission = 0; submission < 2; submission++) {
            assertThat(answer()).isEqualTo("/WEB-INF/jsp/prevention/review.jsp");
            assertThat(request.getAttribute("page")).isInstanceOf(DhirReviewViewModel.class);
            verify(reviewAssembler, times(submission + 1)).assemble(any(), eq(bundle), eq(100), eq("42"), eq(false));
        }

        assertThat(session.getAttribute("bundles")).isEqualTo(Map.of("FAKE-message", bundle));
        data.verify(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any()), times(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldPrepareDhirReview_forSaveAndSubmitInEverySupportedLocale(String languageTag) throws Exception {
        address = SUBMIT;
        String translatedLabel = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(languageTag))
                .getString("oscarprevention.addpreventiondata.saveandsubmit");
        fields.put("action", translatedLabel);
        savesAs(100);
        Bundle bundle = new Bundle();
        bundle.setId("FAKE-message-" + languageTag);
        when(dhirReviews.prepare(any(), any(), eq(100))).thenReturn(Optional.of(bundle));

        assertThat(answer()).isEqualTo("/WEB-INF/jsp/prevention/review.jsp");
        assertThat(request.getAttribute("page")).isInstanceOf(DhirReviewViewModel.class);
        verify(dhirReviews).prepare(any(), any(), eq(100));
    }

    @Test
    void shouldCloseTheWindow_whenNothingMayBeSentToTheRepository() throws Exception {
        address = SUBMIT;
        savesAs(100);
        when(dhirReviews.prepare(any(), any(), eq(100))).thenReturn(Optional.empty());

        assertThat(answer()).isEqualTo(CLOSED);

        assertThat(session.getAttribute("bundles")).isNull();
    }

    @Test
    void shouldNotPrepareASubmission_whenThePreventionIsOnlySaved() throws Exception {
        savesAs(100);

        assertThat(answer()).isEqualTo(CLOSED);

        verifyNoInteractions(dhirReviews);
    }

    @Test
    void shouldLogNoTextOfAFailure_whenSavingFails() throws Exception {
        data.when(() -> PreventionData.insertPreventionData(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("FAKE patient text"));
        try (LogCapture log = LogCapture.forLogger(PreventionRecordController.class)) {
            assertThat(answer()).isEqualTo(WINDOW);
            assertThat(log.messages()).isNotEmpty().noneMatch(line -> line.contains("FAKE patient text"));
        }
    }
}
