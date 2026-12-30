/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.text.MessageFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * A failure after the eForm is stored must not be answered as a replayed submission (issue #4424,
 * {@code docs/ui-tests/app-findings-log.md} finding 168).
 *
 * <p>Once storage has started, {@code AddEFormController} keeps the submission token consumed so a
 * retry cannot save the eForm a second time. It used to answer every such failure with the replay
 * refusal ({@code eform.submitUnavailable}, "This form can no longer be submitted from this page"),
 * so a clinician whose Add to Documents, chart-note or download step failed was told, in effect,
 * that they had pressed Submit twice and nothing had gone wrong.</p>
 *
 * <p>The text asserted here is the shipped English text, formatted through {@link MessageFormat} as the
 * application formats it: the text the clinician reads, apostrophes included. Failure messages carry synthetic patient details and the patient and
 * eForm ids are distinctive numbers, so a log or response that leaked them would be caught.</p>
 *
 * @since 2026-10-19
 */
@DisplayName("AddEFormController failure after the eForm is stored")
@Tag("unit")
@Tag("eform")
class AddEFormControllerPostSaveFailureUnitTest extends CarlosUnitTestBase {

    private static final String PATIENT = "8675309";
    private static final int SAVED_FDID = 9081726;
    /** What DocumentManagerImpl.moveDocument's refusal carries (the provider number), plus synthetic patient details. */
    private static final String PRIVATE_DETAIL = "Read and Write Access Denied _edoc for provider doc1 FAKE-Jane HIN 9876543217";
    private static final String REPLAY_FIRST_SENTENCE = "This form can no longer be submitted from this page";
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private MockedStatic<WebApplicationContextUtils> webApplicationContextUtilsMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private RecordingTransactionManager transactions;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        transactions = new RecordingTransactionManager();
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(EformDataManager.class, mockEformDataManager);
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        registerMock(EmailManager.class, mockEmailManager);
        registerMock(DemographicManager.class, mockDemographicManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "TestForm");
        eformData.put("formHtml", "");
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "test.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        // The template write resolves EctProgram's manager from the servlet context (not SpringUtils);
        // an empty program list keeps it off the database. Same arrangement as AddEFormControllerTemplateWriteUnitTest.
        EctProgramManager programManager = mock(EctProgramManager.class);
        when(programManager.getProgramBeans(anyString(), isNull())).thenReturn(List.of());
        WebApplicationContext applicationContext = mock(WebApplicationContext.class);
        when(applicationContext.getBean("ectProgramManager")).thenReturn(programManager);
        webApplicationContextUtilsMock = mockStatic(WebApplicationContextUtils.class);
        webApplicationContextUtilsMock
                .when(() -> WebApplicationContextUtils.getWebApplicationContext(any()))
                .thenReturn(applicationContext);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any())).thenReturn(SAVED_FDID);

        mockRequest.setParameter("efmfid", "1");
        mockRequest.setParameter("efmdemographic_no", PATIENT);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq(PATIENT))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.valueOf(PATIENT)))).thenReturn(true);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (webApplicationContextUtilsMock != null) webApplicationContextUtilsMock.close();
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    /** The English bundle text for {@code key}, formatted the way the application formats it. */
    private static String bundleText(String key, Object... arguments) {
        return new MessageFormat(ENGLISH.getString(key), Locale.ENGLISH).format(arguments);
    }

    private void failAddToDocuments() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new RuntimeException(PRIVATE_DETAIL)).when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
    }

    private void assertNonSuccessPlainText() {
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        assertThat(mockResponse.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockResponse.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    private void verifyTemplateWrites(int expected) {
        eFormUtilMock.verify(
                () -> EFormUtil.writeEformTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()),
                times(expected));
    }

    private static final String WEIGHT = "m$WT#value";
    private static final String PRESSURE = "m$BP#value";

    private void renderMeasurements() {
        EForm form = new EForm();
        form.setFormHtml("""
                <form><input name="m$WT#value" value="80">
                <input name="m$WT#dateObserved" type="hidden" value="2020-01-01 00:00:00">
                <input name="m$BP#value"><input name="m$BP#comments">
                <input name="height" oscarDB="m$HT#value"></form>
                """);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, null, form.measurementFields()));
        mockRequest.setParameter("faxEForm", "true");
        mockRequest.setParameter(WEIGHT, "82.5");
        mockRequest.setParameter("m$WT#dateObserved", "2020-01-01 00:00:00");
        mockRequest.setParameter(PRESSURE, "136/84");
        mockRequest.setParameter("m$BP#comments", "seated");
        mockRequest.setParameter("m$WT#measuringInstruction", "untrusted");
    }

    private MeasurementDao allowMeasurements() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_measurement", "w", null)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_measurement", "w", PATIENT)).thenReturn(true);
        var catalogue = mock(MeasurementTypeDao.class);
        var rules = mock(ValidationsDao.class);
        var measurements = mock(MeasurementDao.class);
        registerMock(MeasurementTypeDao.class, catalogue);
        registerMock(ValidationsDao.class, rules);
        registerMock(MeasurementDao.class, measurements);
        var weight = new MeasurementType();
        weight.setType("WT");
        weight.setMeasuringInstruction("in kg");
        weight.setValidation("5");
        var pressure = new MeasurementType();
        pressure.setType("BP");
        pressure.setMeasuringInstruction("sitting position");
        pressure.setValidation("6");
        when(catalogue.findByType("WT")).thenReturn(List.of(weight));
        when(catalogue.findByType("BP")).thenReturn(List.of(pressure));
        var range = new Validations();
        range.setNumeric(true);
        range.setMaxValue(300.0);
        var bp = new Validations();
        bp.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
        when(rules.find(Integer.valueOf(5))).thenReturn(range);
        when(rules.find(Integer.valueOf(6))).thenReturn(bp);
        return measurements;
    }

    @Test
    void shouldKeepEditsPending_whenPdfPreviewReturnsTheSavedFormForSubmission() throws Exception {
        renderMeasurements();
        var dao = allowMeasurements();
        mockRequest.removeParameter("faxEForm");
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "true");
        when(mockDemographicManager.getDemographicFormattedName(any(), anyInt())).thenReturn("Test, Patient");
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenReturn(new EformDataManager.EformPdfRender(java.nio.file.Path.of("preview.pdf"),
                        new EFormRenderCompletenessReport(0, 0, 0, 0, false, false, false, false, false)));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("download");
        verify(dao, times(0)).persist(any());

        var source = new EFormSubmissionGuard.CopySource(SAVED_FDID, java.util.Set.of());
        var rendered = java.util.Map.of(WEIGHT, "82.5", PRESSURE, "136/84");
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, source, rendered));
        mockRequest.setParameter("print", "false");
        mockRequest.setParameter("faxEForm", "true");
        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(dao, times(2)).persist(any());
    }

    @Test
    void shouldStoreEachReadingOnce_whenSubmittingWeightAndBloodPressure() {
        renderMeasurements();
        var dao = allowMeasurements();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            return null;
        }).when(dao).persist(any(Measurement.class));

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        assertThat(transactions.commits).isOne();
        var rows = org.mockito.ArgumentCaptor.forClass(Measurement.class);
        verify(dao, times(2)).persist(rows.capture());
        assertThat(rows.getAllValues()).extracting(Measurement::getType, Measurement::getDataField,
                Measurement::getMeasuringInstruction, Measurement::getComments)
                .containsExactlyInAnyOrder(tuple("WT", "82.5", "in kg", ""),
                        tuple("BP", "136/84", "sitting position", "seated"));
        for (Measurement row : rows.getAllValues()) {
            assertThat(row.getDemographicId()).isEqualTo(Integer.valueOf(PATIENT));
            assertThat(row.getProviderNo()).isEqualTo("doc1");
            assertThat(row.getDateObserved()).isToday();
        }
        verify(mockEformDataManager).saveEformData(any(), any());
    }

    @Test
    void shouldRollBackAndPermitCorrection_whenAnotherReadingIsInvalid() throws Exception {
        renderMeasurements();
        allowMeasurements();
        mockRequest.setParameter(PRESSURE, "80/136");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockResponse.getContentAsString()).contains("not saved", "BP").doesNotContain("80/136");
        assertThat(transactions.rollbacks).isOne();
        verify(mockEformDataManager, times(0)).saveEformData(any(), any());
        verifyTemplateWrites(0);

        mockResponse = new MockHttpServletResponse();
        mockRequest.setParameter(PRESSURE, "136/84");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        assertThat(transactions.commits).isOne();
    }

    @Test
    void shouldRefuseBeforeStorage_whenPatientMeasurementPrivilegeIsMissing() {
        renderMeasurements();
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_measurement", "w", null)).thenReturn(true);
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldSaveWithoutMeasurementAccess_whenValuesAreUnchangedBlankOrNotExportControls() {
        renderMeasurements();
        mockRequest.setParameter(WEIGHT, "80");
        mockRequest.setParameter(PRESSURE, " ");
        mockRequest.setParameter("m$HT#value", "177");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(mockSecurityInfoManager, times(0)).hasPrivilege(any(), eq("_measurement"), any(), org.mockito.ArgumentMatchers.nullable(String.class));
    }

    @Test
    void shouldRefuseUnknownTypesAndMissingRules_whenSubmittingMeasurements() {
        renderMeasurements();
        var dao = allowMeasurements();
        mockRequest.setParameter(PRESSURE, "");
        registerMock(ValidationsDao.class, mock(ValidationsDao.class));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);

        mockResponse = new MockHttpServletResponse();
        registerMock(MeasurementTypeDao.class, mock(MeasurementTypeDao.class));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(dao, times(0)).persist(any());
    }

    @Test
    void shouldRejectOutOfRangeWeightAndSkipExactRepeats_whenUsingCatalogueRules() {
        renderMeasurements();
        var dao = allowMeasurements();
        mockRequest.setParameter(PRESSURE, "");
        mockRequest.setParameter(WEIGHT, "301");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);

        mockResponse = new MockHttpServletResponse();
        mockRequest.setParameter(WEIGHT, "82.5");
        when(dao.findMatching(any())).thenReturn(List.of(new Measurement()));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(dao, times(0)).persist(any());
    }

    @Test
    void shouldRecheckTheOriginalOnRetry_whenBrowserOmitsRestrictedLabs() throws Exception {
        var source = new EFormSubmissionGuard.CopySource(66, java.util.Set.of());
        String token = EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, source);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER, token);
        mockRequest.setParameter("fdid", "999");
        when(mockDocumentAttachmentManager.prepareLabCopy(any(), eq(source), eq(Integer.valueOf(PATIENT)), eq(1), any()))
                .thenThrow(new SecurityException("Restricted attachment")).thenReturn(java.util.List.of());
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("error");
        assertThat(mockResponse.getStatus()).isEqualTo(403);
        verify(mockEformDataManager, times(0)).saveEformData(any(), any());

        mockResponse = new MockHttpServletResponse();
        mockRequest.setParameter("faxEForm", "true");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        verify(mockDocumentAttachmentManager, times(2))
                .prepareLabCopy(any(), eq(source), eq(Integer.valueOf(PATIENT)), eq(1), any());
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }

    @Test
    void shouldStopSaveAndDownloadBeforeStorage_whenAnAttachedFormWasHidden() throws Exception {
        var source = new EFormSubmissionGuard.CopySource(66, java.util.Set.of());
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, source));
        mockRequest.setParameter("saveAndDownloadEForm", "true");
        when(mockDocumentAttachmentManager.prepareLabCopy(any(), eq(source), eq(Integer.valueOf(PATIENT)), eq(1), any()))
                .thenThrow(new DocumentAttachmentManager.UnresolvedFormLinksException());

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString()).contains("not saved", "review the attached forms").doesNotContain(PATIENT);
        verify(mockEformDataManager, times(0)).saveEformData(any(), any());
        verifyTemplateWrites(0);
    }

    @Test
    void shouldRequireReviewBeforeSaving_whenImportedLinksCannotBeDistinguished() throws Exception {
        var source = new EFormSubmissionGuard.CopySource(66, java.util.Set.of("UNRESOLVED:77"));
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, source));
        mockRequest.setParameter("labNo", "UNRESOLVED:77", "UNRESOLVED:77");
        when(mockDocumentAttachmentManager.prepareLabCopy(any(), eq(source), eq(Integer.valueOf(PATIENT)), eq(1), any()))
                .thenThrow(new DocumentAttachmentManager.AmbiguousLabLinksException())
                .thenThrow(new IllegalArgumentException(PRIVATE_DETAIL));

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString()).contains("not saved", "Review", "new form")
                .doesNotContain("77", PATIENT);

        // A rolled back preflight keeps the claim retryable and unrelated validation errors generic.
        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("error");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getAttribute("errorMessage").toString()).contains("Reload").doesNotContain(PRIVATE_DETAIL);
        verify(mockEformDataManager, times(0)).saveEformData(any(), any());
        verifyTemplateWrites(0);
    }

    @Test
    void shouldRetainImportedMarkersBeforeSelectionSync_whenCopyingASavedLetter() throws Exception {
        var source = new EFormSubmissionGuard.CopySource(66, java.util.Set.of("UNRESOLVED:77"));
        var marker = mock(DocumentAttachmentManager.RetainedLabMarker.class);
        mockRequest.setParameter(EFormSubmissionGuard.PARAMETER,
                EFormSubmissionGuard.issue(mockRequest.getSession(), "1", PATIENT, source));
        mockRequest.setParameter("labNo", "UNRESOLVED:77");
        mockRequest.setParameter("faxEForm", "true");
        when(mockDocumentAttachmentManager.prepareLabCopy(any(), eq(source), eq(Integer.valueOf(PATIENT)),
                eq(1), eq(new String[]{"UNRESOLVED:77"}))).thenReturn(java.util.List.of(marker));
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");
        var order = org.mockito.Mockito.inOrder(mockEformDataManager, marker, mockDocumentAttachmentManager);
        order.verify(mockEformDataManager).saveEformData(any(), any());
        order.verify(marker).copyTo(SAVED_FDID);
        order.verify(mockDocumentAttachmentManager).attachToEForm(any(),
                eq(io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType.LAB),
                eq(new String[]{"UNRESOLVED:77"}), any(), eq(SAVED_FDID), eq(Integer.valueOf(PATIENT)));
    }

    @Test
    @DisplayName("should answer a replayed submission with the unchanged replay refusal")
    void shouldAnswerReplayWithUnchangedRefusal_whenSavedTokenIsPostedAgain() throws Exception {
        mockRequest.setParameter("faxEForm", "true");
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("faxPreparation");

        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString()).isEqualTo(bundleText("eform.submitUnavailable"))
                .startsWith(REPLAY_FIRST_SENTENCE).contains("Check the patient's eForms");
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }

    @Test
    @DisplayName("should say the eForm was saved but Add to Documents did not complete")
    void shouldNameAddToDocuments_whenEdocStepFailsAfterEFormIsStored() throws Exception {
        failAddToDocuments();

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString())
                .startsWith("The eForm was saved, but Add to Documents did not complete.")
                .contains("patient's")
                .doesNotContain(REPLAY_FIRST_SENTENCE, PRIVATE_DETAIL, "FAKE-Jane", PATIENT);
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verifyTemplateWrites(1);
    }

    @Test
    @DisplayName("should keep the token consumed after a follow-on failure, so a retry is the replay refusal and saves nothing")
    void shouldKeepTokenConsumed_whenFollowOnStepFails() throws Exception {
        failAddToDocuments();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString()).isEqualTo(bundleText("eform.submitUnavailable"));
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verify(mockDocumentAttachmentManager, times(1)).saveEFormAsEDoc(any(), any());
        verifyTemplateWrites(1);
    }

    @Test
    @DisplayName("should log the failed step and the stack trace without the exception message or patient ids")
    void shouldLogStackTraceWithoutPhi_whenFollowOnStepFails() throws Exception {
        failAddToDocuments();

        try (LogCapture logs = LogCapture.forLogger(AddEFormController.class)) {
            assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

            List<LogEvent> errors = logs.events().stream()
                    .filter(event -> event.getLevel() == Level.ERROR).toList();
            assertThat(errors).hasSize(1);
            String logged = errors.getFirst().getMessage().getFormattedMessage();
            assertThat(logged)
                    .contains("ADD_TO_DOCUMENTS", "java.lang.RuntimeException", "\n  at ")
                    .contains("AddEFormController");
            // The throwable itself is never attached: rendering it would print its message and causes.
            assertThat(errors.getFirst().getThrown()).isNull();
            assertThat(logs.messages().toString())
                    .doesNotContain(PRIVATE_DETAIL, "FAKE-Jane", "9876543217", "doc1", PATIENT,
                            String.valueOf(SAVED_FDID));
        }
    }

    @Test
    @DisplayName("should say the eForm was saved but its chart entries were not written when the template write fails")
    void shouldNameChartEntries_whenTemplateWriteFailsAfterEFormIsStored() throws Exception {
        eFormUtilMock.when(() -> EFormUtil.writeEformTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException(PRIVATE_DETAIL));

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString())
                .startsWith("The eForm was saved, but writing its chart notes, ticklers and other entries did not complete.")
                .doesNotContain(REPLAY_FIRST_SENTENCE, PRIVATE_DETAIL);
    }

    @Test
    @DisplayName("should say the eForm was saved but the PDF download did not complete when the download render throws")
    void shouldNameDownload_whenDownloadRenderFailsAfterEFormIsStored() throws Exception {
        mockRequest.setParameter("saveAndDownloadEForm", "true");
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenThrow(new IllegalStateException(PRIVATE_DETAIL));

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString())
                .startsWith("The eForm was saved, but preparing the PDF download did not complete.")
                .doesNotContain(REPLAY_FIRST_SENTENCE, PRIVATE_DETAIL);
        verifyTemplateWrites(0);
    }

    @Test
    @DisplayName("should say the eForm was saved but a follow-on step did not complete when a commit callback throws")
    void shouldNameGenericFollowOnStep_whenCommitCallbackThrows() throws Exception {
        mockRequest.setParameter("faxEForm", "true");
        when(mockEformDataManager.saveEformData(any(), any())).thenAnswer(invocation -> {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    throw new IllegalArgumentException(PRIVATE_DETAIL);
                }
            });
            return SAVED_FDID;
        });

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(mockResponse.getContentAsString())
                .startsWith("The eForm was saved, but a follow-on step did not complete.")
                .doesNotContain(REPLAY_FIRST_SENTENCE, PRIVATE_DETAIL);
    }

    @Test
    @DisplayName("should say the save could not be confirmed, not that it was saved, when the commit outcome is unknown")
    void shouldReportUnconfirmedSave_whenCommitAcknowledgementIsLost() throws Exception {
        mockRequest.setParameter("faxEForm", "true");
        transactions.failCommit = true;

        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");

        assertNonSuccessPlainText();
        assertThat(mockResponse.getContentAsString())
                .startsWith("CARLOS could not confirm whether this eForm was saved.")
                .contains("Check the patient's eForms")
                .doesNotContain(REPLAY_FIRST_SENTENCE, "was saved, but", "not saved");

        mockResponse = new MockHttpServletResponse();
        assertThat(newController(AddEFormController.class).execute(mockRequest, mockResponse, PageRequests.messages())).isEqualTo("none");
        assertThat(mockResponse.getContentAsString()).isEqualTo(bundleText("eform.submitUnavailable"));
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }
}
