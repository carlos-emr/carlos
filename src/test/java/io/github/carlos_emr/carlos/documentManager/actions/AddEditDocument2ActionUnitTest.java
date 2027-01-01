/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import org.springframework.web.context.WebApplicationContext;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentStorageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.DocumentStorage;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.TicklerLinkDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.io.FilenameUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AddEditDocument2Action}.
 *
 * @since 2026-04-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AddEditDocument2Action Unit Tests")
@Tag("unit")
@Tag("documentManager")
class AddEditDocument2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private ProgramManager2 mockProgramManager;

    @Mock
    private ProgramManager mockLegacyProgramManager;

    @Mock
    private CaseManagementNoteLinkDAO mockCaseManagementNoteLinkDao;

    @Mock
    private CaseManagementNoteDAO mockCaseManagementNoteDao;

    @Mock
    private TicklerLinkDao mockTicklerLinkDao;

    @Mock
    private TicklerManager mockTicklerManager;

    @Mock
    private ProviderDao mockProviderDao;

    @Mock
    private CtlDocTypeDao mockCtlDocTypeDao;

    @Mock
    private DemographicManager mockDemographicManager;

    @Mock
    private CtlDocumentDao mockCtlDocumentDao;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private AddEditDocument2Action action;
    private File tempUploadFile;
    private RecordingTransactions transactions;

    /** Records whether the edit's locked save committed or rolled back. */
    private static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private int begun;
        private boolean committed;
        private boolean rolledBack;
        private boolean failCommit;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { begun++; }
        @Override protected void doCommit(DefaultTransactionStatus status) {
            committed = true;
            if (failCommit) throw new org.springframework.transaction.TransactionSystemException("synthetic lost commit acknowledgement");
        }
        @Override protected void doRollback(DefaultTransactionStatus status) { rolledBack = true; }
    }

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(ProgramManager2.class, mockProgramManager);
        registerMock(ProgramManager.class, mockLegacyProgramManager);
        registerMock(CaseManagementNoteLinkDAO.class, mockCaseManagementNoteLinkDao);
        registerMock(CaseManagementNoteDAO.class, mockCaseManagementNoteDao);
        registerMock(TicklerLinkDao.class, mockTicklerLinkDao);
        registerMock(TicklerManager.class, mockTicklerManager);
        registerMock(ProviderDao.class, mockProviderDao);
        registerMock(CtlDocTypeDao.class, mockCtlDocTypeDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(CtlDocumentDao.class, mockCtlDocumentDao);
        DocumentDao storedDocuments = mock(DocumentDao.class);
        registerMock(DocumentDao.class, storedDocuments);
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));
        var defaultStored = new io.github.carlos_emr.carlos.commn.model.Document(123);
        request.setParameter("metadataRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.metadata(defaultStored));
        defaultStored.setStatus('H'); defaultStored.setDocxml("Synthetic review content");
        lenient().when(storedDocuments.find(123)).thenReturn(defaultStored);
        lenient().when(storedDocuments.findForPageMutation(123)).thenReturn(defaultStored);
        transactions = new RecordingTransactions();
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(DocumentExtraReviewerDao.class, mock(DocumentExtraReviewerDao.class));
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class,
            new io.github.carlos_emr.carlos.documentManager.DocumentReviewService(storedDocuments,
                (DocumentExtraReviewerDao) mockedBeans.get(DocumentExtraReviewerDao.class), mockCtlDocumentDao,
                mockSecurityInfoManager, transactions));
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", "123")).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        lenient().when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        action = new AddEditDocument2Action();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempUploadFile != null) {
            Files.deleteIfExists(tempUploadFile.toPath());
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should persist exactly the file bytes when the estimated length is stale")
    void shouldPersistExactlyTheFileBytes_whenTheLengthEstimateIsStale(
            @org.junit.jupiter.api.io.TempDir Path directory) throws IOException {
        byte[] content = {12, 42, -4, 18};
        Path upload = Files.write(directory.resolve("FAKE-document.bin"), content);
        File file = new File(upload.toString()) {
            @Override
            public long length() {
                return content.length + 10;
            }
        };
        DocumentStorageDao storageDao = createAndRegisterMock(DocumentStorageDao.class);
        doAnswer(invocation -> {
            DocumentStorage stored = invocation.getArgument(0);
            ReflectionTestUtils.setField(stored, "id", 19);
            return null;
        }).when(storageDao).persist(any(DocumentStorage.class));

        assertThat(AddEditDocument2Action.storeDocumentInDatabase(file, 21)).isEqualTo(19);

        var saved = ArgumentCaptor.forClass(DocumentStorage.class);
        verify(storageDao).persist(saved.capture());
        assertThat(saved.getValue().getDocumentNo()).isEqualTo(21);
        assertThat(saved.getValue().getFileContents()).containsExactly(content);
    }

    @Test
    void deniedStoredPatientCannotWriteReviewerMetadataContentOrAuditUsingForgedFunctionId() {
        CtlDocument link = new CtlDocument(); link.setId(new CtlDocumentPK("demographic", 987, 123));
        when(mockCtlDocumentDao.findByDocumentNoAndModule(123, "demographic")).thenReturn(List.of(link));
        DocumentExtraReviewerDao reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        action.setMode("123"); action.setFunction("demographic"); action.setFunctionId("123");
        action.setReviewDoc(true); action.setExtraReviewDoc(true); action.setExtraReviewerId("999998");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions(); logActionMock.verifyNoInteractions();
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            assertThat(request.getAttribute("docerrors")).isNull();
        }
    }

    @Test
    void inaccessibleNewPatientIsDeniedBeforeUploadValidationOrClinicalWrites() {
        action.setMode("add"); action.setFunction("demographic"); action.setFunctionId("987");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions(); logActionMock.verifyNoInteractions();
            assertThat(request.getAttribute("docerrors")).isNull();
        }
    }

    @Test
    void mixedCaseAndWhitespaceDemographicTargetCannotBypassPatientAuthorization() {
        action.setMode("add"); action.setFunction(" DeMoGrApHiC "); action.setFunctionId("987");
        assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class);
        org.mockito.Mockito.verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 987);
    }

    @Test
    void collationLookalikeModuleCannotBypassPatientAuthorization() {
        action.setMode("add"); action.setFunction("demograph\u0131c"); action.setFunctionId("987");
        assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class).hasMessageContaining("module");
    }

    @Test
    void accessiblePatientWithoutDocumentWritePrivilegeCannotUpload() {
        action.setMode("add"); action.setFunction("demographic"); action.setFunctionId("123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", "123")).thenReturn(false);
        assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class);
    }

    @Test
    void authorizedStoredMetadataEditRemainsAvailableWhenContentUpdatesAreDisabled() {
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        action.setMode("123"); action.setFunction("provider"); action.setFunctionId("999998");
        action.setDocDesc("Owned metadata edit"); action.setDocType("Consultant Report"); action.setAppointmentNo("0");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.execute2()).isEqualTo("successEdit");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(false)));
        } finally {
            if (previous == null) CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            else CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
        }
    }

    /**
     * Review mode is decided from the stored document under its row lock, never from the flag the
     * page chose or the reviewer it rendered (issue #6081). Each case posts forged reviewer fields.
     */
    @org.junit.jupiter.params.ParameterizedTest(name = "posted reviewDoc={0} extraReviewDoc={1}")
    @org.junit.jupiter.params.provider.CsvSource({"true,false", "false,true", "true,true"})
    void shouldRecordFirstReviewBySessionActor_whenStoredReviewWasCleared(boolean reviewDoc, boolean extraReviewDoc) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        var documentsDao = storedDocument(stored);
        var reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        prepareReviewPost(reviewDoc, extraReviewDoc);
        java.util.Date before = new java.util.Date((System.currentTimeMillis() / 1000) * 1000);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("successEdit");
            var saved = org.mockito.ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo("999998");
            java.util.Date reviewed = io.github.carlos_emr.carlos.util.UtilDateUtilities.StringToDate(
                    saved.getValue().getReviewDateTime(), EDocUtil.REVIEW_DATETIME_FORMAT);
            assertThat(reviewed).isNotNull().isAfterOrEqualTo(before).isBeforeOrEqualTo(new java.util.Date());
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            var order = org.mockito.Mockito.inOrder(documentsDao);
            order.verify(documentsDao).findForPageMutation(123);
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.REVIEWED), eq(LogConst.CON_DOCUMENT),
                    eq("123"), org.mockito.ArgumentMatchers.nullable(String.class), eq("")));
            assertThat(transactions.committed).isTrue();
            assertThat(transactions.rolledBack).isFalse();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "posted reviewDoc={0} extraReviewDoc={1}")
    @org.junit.jupiter.params.provider.CsvSource({"true,false", "false,true", "true,true"})
    void shouldAddExtraReviewAndKeepFirstReview_whenAnotherProviderAlreadyReviewed(boolean reviewDoc, boolean extraReviewDoc) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        stored.setReviewer("999997");
        stored.setReviewdatetime(new java.util.Date(1700000000000L));
        storedDocument(stored);
        var reviewers = mock(DocumentExtraReviewerDao.class);
        when(reviewers.findByDocumentNo(123)).thenReturn(List.of(extraReview("999996")));
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        prepareReviewPost(reviewDoc, extraReviewDoc);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("successEdit");
            var saved = org.mockito.ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo("999997");
            assertThat(saved.getValue().getReviewDateTime()).isEqualTo(
                    io.github.carlos_emr.carlos.util.UtilDateUtilities.DateToString(
                            stored.getReviewdatetime(), EDocUtil.REVIEW_DATETIME_FORMAT));
            verify(reviewers).persist(argThat((io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer review) ->
                    review.getDocumentNo() == 123 && "999998".equals(review.getReviewerProviderNo())
                            && review.getReviewDateTime() != null));
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.REVIEWED), eq(LogConst.CON_DOCUMENT),
                    eq("123"), org.mockito.ArgumentMatchers.nullable(String.class), eq("")));
            assertThat(transactions.committed).isTrue();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "actor is the {0} reviewer")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"first", "additional"})
    void shouldNotRecordSecondReview_whenActorAlreadyReviewed(String existingRole) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        stored.setReviewer("first".equals(existingRole) ? "999998" : "999997");
        stored.setReviewdatetime(new java.util.Date(1700000000000L));
        storedDocument(stored);
        var reviewers = mock(DocumentExtraReviewerDao.class);
        lenient().when(reviewers.findByDocumentNo(123)).thenReturn(
                "first".equals(existingRole) ? List.of() : List.of(extraReview("999998")));
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        // A double click or a second tab posts Reviewed again.
        prepareReviewPost(true, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("successEdit");
            var saved = org.mockito.ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo(stored.getReviewer());
            verify(reviewers, never()).persist(any());
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.REVIEWED), any(String.class),
                    any(String.class), org.mockito.ArgumentMatchers.nullable(String.class), any(String.class)), never());
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.UPDATE), eq(LogConst.CON_DOCUMENT),
                    eq("123"), org.mockito.ArgumentMatchers.nullable(String.class), eq("")));
        }
    }

    @Test
    void shouldNotRecordReview_whenOnlyMetadataIsUpdated() {
        var reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        prepareReviewPost(false, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("successEdit");
            // A plain Update still clears the stored review, as it always has.
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(false)));
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.REVIEWED), any(String.class),
                    any(String.class), org.mockito.ArgumentMatchers.nullable(String.class), any(String.class)), never());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "review requested={0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldReportMissingDocument_whenDocumentVanishesBeforeTheLockedSave(boolean reviewRequested) {
        var documentsDao = mock(DocumentDao.class);
        when(documentsDao.find(123)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document());
        when(documentsDao.findForPageMutation(123)).thenReturn(null);
        registerMock(DocumentDao.class, documentsDao);
        var reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        prepareReviewPost(false, reviewRequested);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            assertThat(request.getAttribute("docerrors")).isEqualTo(
                    new Hashtable<>(java.util.Map.of("documentmissing", "dms.error.documentMissing")));
            assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.rolledBack).isTrue();
            assertThat(transactions.committed).isFalse();
        }
    }

    @Test
    void shouldRollBackReviewAndSkipAudit_whenMetadataSaveFails() {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        stored.setReviewer("999997");
        storedDocument(stored);
        var reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentExtraReviewerDao.class, reviewers);
        prepareReviewPost(true, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(true)))
                    .thenThrow(new IllegalStateException("synthetic database failure"));
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            // The extra-reviewer row was written inside the transaction that rolled back.
            verify(reviewers).persist(any());
            assertThat(transactions.rolledBack).isTrue();
            assertThat(transactions.committed).isFalse();
            logActionMock.verifyNoInteractions();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
    void shouldResolveMissingDocumentMessage_forEveryShippedLocale(String locale) throws IOException {
        java.util.Properties bundle = new java.util.Properties();
        try (InputStream in = getClass().getResourceAsStream("/oscarResources_" + locale + ".properties")) {
            assertThat(in).isNotNull();
            bundle.load(in);
        }
        assertThat(bundle.getProperty("dms.error.documentMissing")).isNotBlank().doesNotContain("\\u");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "malformed", "0000000000000000000000000000000000000000000000000000000000000000"})
    void shouldRefuseReviewWithoutCurrentContentBaseline_beforeSaving(String revision) {
        prepareReviewPost(true, false);
        request.setParameter("contentRevision", revision);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("dms.error.documentChanged")).isTrue();
            documents.verifyNoInteractions();
            logActionMock.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        }
    }

    @Test
    void shouldReportUnavailableSource_whenReviewTargetsAMissingStoredFile(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        prepareReviewPost(true, false);
        var stored = ((DocumentDao) mockedBeans.get(DocumentDao.class)).find(123);
        stored.setStatus('A'); stored.setDocfilename("missing-original.txt");
        String original = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("documentMutation.sourceUnavailable")).isTrue();
            documents.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        } finally {
            if (original == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", original);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"success", "rollback", "unconfirmed"})
    void shouldRetainOnlyTheCorrectReplacementFiles_whenSaveOutcomeChanges(String outcome,
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        prepareReviewPost(true, false);
        var stored = ((DocumentDao) mockedBeans.get(DocumentDao.class)).find(123);
        stored.setStatus('A'); stored.setDocxml(null); stored.setDocfilename("original.txt");
        Path originalFile = directory.resolve("original.txt");
        Files.writeString(originalFile, "original clinical source");
        tempUploadFile = File.createTempFile("replacement-source", ".txt");
        Files.writeString(tempUploadFile.toPath(), "replacement clinical source");
        bindDocFileUpload(tempUploadFile, "replacement.txt", "text/plain");
        String previousDirectory = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousUpdates = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        AtomicReference<EDoc> saved = new AtomicReference<>();
        transactions.failCommit = "unconfirmed".equals(outcome);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            request.setParameter("contentRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.content(stored));
            request.setParameter("metadataRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.metadata(stored));
            documents.when(() -> EDocUtil.getDoctypes("provider")).thenReturn(new ArrayList<>(List.of("Consultant Report")));
            documents.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(true))).thenAnswer(call -> {
                saved.set(call.getArgument(0));
                if ("rollback".equals(outcome)) throw new IllegalStateException("synthetic save failure");
                return null;
            });
            assertThat(action.execute2()).isEqualTo("success".equals(outcome) ? "successEdit" : "failEdit");
            assertThat(saved.get()).isNotNull();
            assertThat(saved.get().getReviewerId()).isEqualTo("999998");
            assertThat(saved.get().getContentType()).isEqualTo("text/plain");
            assertThat(saved.get().getFileName()).isNotEqualTo("original.txt");
            Path published = directory.resolve(saved.get().getFileName());
            assertThat(Files.readString(originalFile)).isEqualTo("original clinical source");
            if ("rollback".equals(outcome)) {
                assertThat(published).doesNotExist();
                assertThat(transactions.rolledBack).isTrue();
            } else {
                assertThat(Files.readString(published)).isEqualTo("replacement clinical source");
            }
            if (!"success".equals(outcome)) assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("unconfirmed".equals(outcome) ? "dms.error.saveUnconfirmed" : "dms.error.saveFailed")).isTrue();
        } finally {
            if (previousDirectory == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDirectory);
            if (previousUpdates == null) CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            else CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previousUpdates);
        }
    }

    @Test
    void shouldExposeSaveError_whenPostedAppointmentIsInvalid() {
        prepareReviewPost(false, false);
        action.setAppointmentNo("invalid");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            @SuppressWarnings("unchecked")
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsValue("dms.error.saveFailed");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectAnUploadThatStopsBeingAFile_beforePublishingOrReviewing(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        prepareReviewPost(false, false);
        Path upload = directory.resolve("upload.tmp");
        Files.writeString(upload, "synthetic uploaded source");
        bindDocFileUpload(upload.toFile(), "directory.txt", "text/plain");
        Files.delete(upload);
        Files.createDirectory(upload);
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(action::execute2).isInstanceOf(SecurityException.class)
                    .hasMessage("Uploaded file is not a regular file");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        } finally {
            if (previous == null) CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            else CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
        }
    }

    @Test
    void shouldRefuseAConcurrentMetadataOverwrite_withAVisibleConflict() {
        prepareReviewPost(false, false);
        ((DocumentDao) mockedBeans.get(DocumentDao.class)).find(123).setDocdesc("Another clinician's newer description");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(action::execute2)).isEqualTo("failEdit");
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("dms.error.documentChanged")).isTrue();
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.rolledBack).isTrue();
        }
    }

    @Test
    void shouldRecheckWritePermission_afterTheStoredDocumentLockIsAcquired() {
        prepareReviewPost(true, false);
        var revoked = new java.util.concurrent.atomic.AtomicBoolean();
        var dao = (DocumentDao) mockedBeans.get(DocumentDao.class);
        var stored = dao.find(123);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", (String) null))
                .thenAnswer(call -> !revoked.get());
        when(dao.findForPageMutation(123)).thenAnswer(call -> { revoked.set(true); return stored; });
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> withContentUpdatesDisabled(action::execute2))
                    .hasCauseInstanceOf(SecurityException.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()), never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.rolledBack).isTrue();
        }
    }

    private DocumentDao storedDocument(io.github.carlos_emr.carlos.commn.model.Document stored) {
        var documentsDao = mock(DocumentDao.class);
        // Stored-document authorization and the pre-upload existence check read the row; the save locks it.
        lenient().when(documentsDao.find(123)).thenReturn(stored);
        when(documentsDao.findForPageMutation(123)).thenReturn(stored);
        registerMock(DocumentDao.class, documentsDao);
        return documentsDao;
    }

    private void prepareReviewPost(boolean reviewDoc, boolean extraReviewDoc) {
        var docs = (DocumentDao) mockedBeans.get(DocumentDao.class);
        if (!mockedBeans.containsKey(DocumentExtraReviewerDao.class)) registerMock(DocumentExtraReviewerDao.class, mock(DocumentExtraReviewerDao.class));
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class,
                new io.github.carlos_emr.carlos.documentManager.DocumentReviewService(docs,
                    (DocumentExtraReviewerDao) mockedBeans.get(DocumentExtraReviewerDao.class), mockCtlDocumentDao,
                    mockSecurityInfoManager, transactions));
        if (docs != null) {
            var stored = docs.find(123);
            if (stored != null) {
                stored.setDocumentNo(123); stored.setStatus('H'); stored.setDocxml("Synthetic review content");
                request.setParameter("contentRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.digest("Synthetic review content"));
                request.setParameter("metadataRevision", io.github.carlos_emr.carlos.documentManager.DocumentEditRevision.metadata(stored));
            }
        }
        action.setMode("123");
        action.setFunction("provider");
        action.setFunctionId("999998");
        action.setDocDesc("Synthetic review");
        action.setDocType("Consultant Report");
        action.setAppointmentNo("0");
        action.setReviewDoc(reviewDoc);
        action.setExtraReviewDoc(extraReviewDoc);
        // Forged page values: none of them may reach the stored review.
        action.setReviewerId("999995");
        action.setExtraReviewerId("999994");
        action.setReviewDateTime("2001/01/01 00:00:00");
    }

    private static io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer extraReview(String provider) {
        var review = new io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer();
        review.setDocumentNo(123);
        review.setReviewerProviderNo(provider);
        review.setReviewDateTime(new java.util.Date(1700000500000L));
        return review;
    }

    private static <T> T withContentUpdatesDisabled(java.util.concurrent.Callable<T> call) {
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        try {
            return call.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            if (previous == null) {
                CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            } else {
                CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
            }
        }
    }

    @Test
    void shouldRefuseMissingReviewedDocument_beforePublishingReplacementContent() throws Exception {
        tempUploadFile = File.createTempFile("missing-reviewed-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "synthetic replacement");
        bindDocFileUpload(tempUploadFile, "replacement.txt", "text/plain");
        var documentsDao = mock(DocumentDao.class);
        when(documentsDao.find(123)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(), null);
        registerMock(DocumentDao.class, documentsDao);
        action.setMode("123"); action.setFunction("provider"); action.setFunctionId("999998");
        action.setDocDesc("Synthetic review"); action.setDocType("Consultant Report");
        action.setAppointmentNo("0"); action.setExtraReviewDoc(true);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.execute2()).isEqualTo("failEdit");
            paths.verifyNoInteractions();
            documents.verifyNoInteractions();
            // Issue #6081: the user is told why nothing was saved.
            assertThat(request.getAttribute("docerrors")).isEqualTo(
                    new Hashtable<>(java.util.Map.of("documentmissing", "dms.error.documentMissing")));
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should capture Struts 7 docFile upload metadata")
    void shouldCaptureMetadata_whenStruts7DocFileUploaded() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn("echart-upload.pdf");
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFile().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(action.getDocFileFileName()).isEqualTo("echart-upload.pdf");
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should capture Struts 7 filedata upload metadata when docFile is absent")
    void shouldCaptureStruts7FiledataUploadMetadata_whenDocFileAbsent() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("filedata");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn("html5-upload.pdf");
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFile().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(action.getDocFileFileName()).isEqualTo("html5-upload.pdf");
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should fall back to temp filename when Struts 7 original name is null")
    void shouldFallBackToTempFilename_whenStruts7OriginalNameIsNull() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn(null);
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFile().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(action.getDocFileFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should preserve PDF extension when original name is null")
    void shouldPreservePdfExtension_whenOriginalNameIsNull() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "%PDF- test");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn(null);
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFileFileName()).isEqualTo(expectedPdfFallbackName(tempUploadFile));
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should not trust upload content type for PDF fallback extension")
    void shouldNotPreservePdfExtension_whenOnlyContentTypeClaimsPdf() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "not a pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn(null);
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFileFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
        assertThat(action.getDocFileFileName()).doesNotEndWith(".pdf");
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should fall back to temp filename when Struts 7 original name is only a path")
    void shouldFallBackToTempFilename_whenStruts7OriginalNameIsOnlyAPath() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn("/");
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFile().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(action.getDocFileFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
        assertThat(action.getDocFileContentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should preserve sniffed PDF extension when original name is only a path")
    void shouldPreserveSniffedPdfExtension_whenOriginalNameIsOnlyAPath() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "%PDF- test");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn("/");
        when(uploadedFile.getContentType()).thenReturn("application/octet-stream");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFileFileName()).isEqualTo(expectedPdfFallbackName(tempUploadFile));
        assertThat(action.getDocFileContentType()).isEqualTo("application/octet-stream");
    }

    @Test
    @DisplayName("should normalize Struts 7 original names containing path traversal")
    void shouldNormalizeFilename_whenOriginalNameContainsPathTraversal() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn("../patient.pdf");
        when(uploadedFile.getContentType()).thenReturn("application/pdf");

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getDocFile()).isNotNull();
        assertThat(action.getDocFileFileName()).isEqualTo("patient.pdf");
    }

    @Test
    @DisplayName("should reject Struts 7 uploads when content is not file backed")
    void shouldRejectUpload_whenContentIsNotFileBacked() {
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn("not-a-file");
        List<UploadedFile> uploads = List.of(uploadedFile);

        assertThatThrownBy(() -> action.withUploadedFiles(uploads))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("file-backed");
    }

    @Test
    @DisplayName("should reject Struts 7 uploads outside allowed temp directories")
    void shouldRejectUpload_whenSourceIsOutsideAllowedTempDirectory() throws Exception {
        Path outsideUploadDir = createTempDirectoryOutsideAllowedTemp();
        org.junit.jupiter.api.Assumptions.assumeTrue(outsideUploadDir != null,
                "Unable to create an upload directory outside allowed temp directories");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(outsideUploadDir) && Files.isWritable(outsideUploadDir),
                "Outside upload directory is not usable in this environment");
        Path outsideUpload = outsideUploadDir.resolve("document.pdf");
        Files.writeString(outsideUpload, "test");
        try {
            UploadedFile uploadedFile = mock(UploadedFile.class);
            when(uploadedFile.getInputName()).thenReturn("docFile");
            when(uploadedFile.getContent()).thenReturn(outsideUpload.toFile());
            List<UploadedFile> uploads = List.of(uploadedFile);

            assertThatThrownBy(() -> action.withUploadedFiles(uploads))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("Invalid upload source");
        } finally {
            Files.deleteIfExists(outsideUpload);
            Files.deleteIfExists(outsideUploadDir);
        }
    }

    @Test
    @DisplayName("should prefer docFile over filedata regardless of list ordering")
    void shouldPreferDocFileOverFiledata_regardlessOfListOrdering() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        UploadedFile filedataUpload = mock(UploadedFile.class);
        when(filedataUpload.getInputName()).thenReturn("filedata");

        UploadedFile docFileUpload = mock(UploadedFile.class);
        when(docFileUpload.getInputName()).thenReturn("docFile");
        when(docFileUpload.getContent()).thenReturn(tempUploadFile);
        when(docFileUpload.getOriginalName()).thenReturn("echart-upload.pdf");
        when(docFileUpload.getContentType()).thenReturn("application/pdf");

        // filedata appears first in the list - docFile must still win
        action.withUploadedFiles(List.of(filedataUpload, docFileUpload));

        assertThat(action.getDocFile().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(action.getDocFileFileName()).isEqualTo("echart-upload.pdf");
    }

    @Test
    @DisplayName("should bind the lowercase functionid spelling to the same property")
    void shouldBindLowercaseFunctionid_toSameProperty() throws NoSuchMethodException {
        // addDocument.jsp posts BOTH functionId and functionid; Struts 7's case-insensitive
        // parameter map collapses them into one entry keyed by the lowercase spelling, and the
        // case-sensitive @StrutsParameter lookup then found no member and dropped the patient id.
        // The document saved with module_id=0 — attached to no patient — and the post-save
        // redirect 400ed. The lowercase alias is what makes the surviving key bind; this pins
        // both its existence and its delegation.
        action.setFunctionid("42");

        assertThat(action.getFunctionId()).isEqualTo("42");

        // Delegation alone is not enough: Struts only binds a request param through a setter that
        // carries @StrutsParameter, so deleting just the annotation re-opens the exact defect while
        // leaving this delegation green. Pin the annotation too.
        assertThat(AddEditDocument2Action.class.getMethod("setFunctionid", String.class)
                .isAnnotationPresent(StrutsParameter.class))
                .as("setFunctionid must be @StrutsParameter-annotated or Struts will not bind it")
                .isTrue();
    }

    @Test
    @DisplayName("should return conflict when html5 upload name is already taken")
    void shouldReturnConflict_whenHtml5UploadNameAlreadyTaken() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "test");

        bindDocFileUpload(tempUploadFile, "echart-upload.pdf");
        action.setAppointmentNo("123");

        // The stored name is the upload's own name prefixed with yyyyMMddHHmmss, so two uploads
        // of the same file inside one second collide. That is the user's situation to resolve,
        // not a server fault: it must answer 409 with actionable text, not the 500 that every
        // handled upload failure used to return.
        try (MockedStatic<AddEditDocument2Action> addEditDocumentActionMock = mockStatic(AddEditDocument2Action.class, CALLS_REAL_METHODS)) {
            addEditDocumentActionMock.when(() -> AddEditDocument2Action.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenThrow(new FileAlreadyExistsException("already there"));

            String result = action.html5MultiUpload();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorDuplicate"));
        }
    }

    @Test
    @DisplayName("should return write error when html5 upload file write fails")
    void shouldReturnWriteError_whenHtml5UploadFileWriteFails() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "test");

        bindDocFileUpload(tempUploadFile, "echart-upload.pdf");
        action.setAppointmentNo("123");

        try (MockedStatic<AddEditDocument2Action> addEditDocumentActionMock = mockStatic(AddEditDocument2Action.class, CALLS_REAL_METHODS)) {
            addEditDocumentActionMock.when(() -> AddEditDocument2Action.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenReturn(null);

            String result = action.html5MultiUpload();

            addEditDocumentActionMock.verify(() -> AddEditDocument2Action.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)));
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
        }
    }

    @Test
    @DisplayName("should return bad request when html5 upload is missing")
    void shouldReturnBadRequest_whenHtml5UploadMissing() throws Exception {
        String result = action.html5MultiUpload();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorZeroSize"));
    }

    @Test
    void shouldRejectInvalidHtml5FilenameAtBinding_whenNoQueueIsSelected() throws Exception {
        request.setParameter("queue", "-1");
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        bindDocFileUpload(tempUploadFile, ".hidden.pdf");
        assertThat(action.getDocFile()).isNull();

        assertInvalidHtml5FilenameWithoutStorage();
    }

    @Test
    void shouldRejectInvalidHtml5FilenameAfterBinding_whenQueueIsAuthorized() throws Exception {
        request.setParameter("queue", "981");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_queue.981", "r", (String) null)).thenReturn(true);
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        bindDocFileUpload(tempUploadFile, "FAKE-report.pdf");
        assertThat(action.getDocFile()).isNotNull();
        action.setDocFileFileName(".hidden.pdf");

        assertInvalidHtml5FilenameWithoutStorage();
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_queue.981", "r", (String) null);
    }

    private void assertInvalidHtml5FilenameWithoutStorage() throws Exception {
        request.addHeader("Accept-Language", "pl");
        request.addPreferredLocale(Locale.of("pl"));
        String reason = ResourceBundle.getBundle("oscarResources", Locale.of("pl")).getString("dms.error.invalidFilename");
        try (MockedStatic<AddEditDocument2Action> files = mockStatic(AddEditDocument2Action.class);
                MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.html5MultiUpload()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getHeader("oscar_error")).isEqualTo("Nieprawid?owa nazwa pliku");
            assertThat(URLDecoder.decode(response.getHeader("oscar_error_utf8"), StandardCharsets.UTF_8)).isEqualTo(reason);
            assertThat(response.getErrorMessage()).isEqualTo(reason);
            assertThat(request.getSession().getAttribute("preferredQueue")).isNull();
            files.verifyNoInteractions();
            documents.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should preserve localized errors in an ASCII-safe response header")
    void shouldPreserveUploadError_whenBrowserRequestsPolish() throws Exception {
        request.addHeader("Accept-Language", "pl");
        request.addPreferredLocale(Locale.of("pl"));
        String localized = ResourceBundle.getBundle("oscarResources", Locale.of("pl"))
                .getString("dms.addDocument.errorZeroSize");
        assertThat(localized).matches(".*[^\\x20-\\x7E].*");

        assertThat(action.html5MultiUpload()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getHeader("oscar_error")).matches("[\\x20-\\x7E]+");
        String encoded = response.getHeader("oscar_error_utf8");
        assertThat(encoded).matches("[\\x21-\\x7E]+");
        assertThat(URLDecoder.decode(encoded, StandardCharsets.UTF_8)).isEqualTo(localized);
        assertThat(response.getErrorMessage()).isEqualTo(localized);
    }

    @Test
    @DisplayName("should return bad request when html5 upload is empty")
    void shouldReturnBadRequest_whenHtml5UploadIsEmpty() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");

        bindDocFileUpload(tempUploadFile, "echart-upload.txt", "text/plain");
        action.setAppointmentNo("123");

        String result = action.html5MultiUpload();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorZeroSize"));
    }

    @Test
    @DisplayName("should delete partial file when html5 upload write is incomplete")
    void shouldDeletePartialFile_whenHtml5UploadWriteIsIncomplete() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "complete-content");
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        File partialFile = documentDir.resolve("echart-upload.pdf").toFile();
        Files.writeString(partialFile.toPath(), "partial");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        bindDocFileUpload(tempUploadFile, "echart-upload.pdf");
        action.setAppointmentNo("123");

        try (MockedStatic<AddEditDocument2Action> addEditDocumentActionMock = mockStatic(AddEditDocument2Action.class, CALLS_REAL_METHODS)) {
            addEditDocumentActionMock.when(() -> AddEditDocument2Action.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenReturn(partialFile);

            String result = action.html5MultiUpload();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(partialFile).doesNotExist();
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            Files.deleteIfExists(partialFile.toPath());
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should write html5 upload using stored document filename")
    void shouldWriteHtml5Upload_usingStoredDocumentFilename() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "complete-content");
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        bindDocFileUpload(tempUploadFile, "echart-upload.txt", "text/plain");
        action.setAppointmentNo("123");
        AtomicReference<EDoc> savedDocument = new AtomicReference<>();

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenAnswer(invocation -> {
                savedDocument.set(invocation.getArgument(0));
                return "321";
            });

            String result = action.html5MultiUpload();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(savedDocument.get()).isNotNull();
            try (var files = Files.list(documentDir)) {
                List<String> writtenFileNames = files.map(path -> path.getFileName().toString()).toList();
                assertThat(writtenFileNames).singleElement()
                        .satisfies(writtenFileName -> {
                            assertThat(writtenFileName).endsWith("echart-upload.txt");
                            assertThat(writtenFileName).isNotEqualTo("echart-upload.txt");
                            assertThat(savedDocument.get().getFileName()).isEqualTo(writtenFileName);
                        });
            }
            assertThat(documentDir.resolve("echart-upload.txt")).doesNotExist();
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            try (var files = Files.list(documentDir)) {
                for (Path writtenFile : files.toList()) {
                    Files.deleteIfExists(writtenFile);
                }
            }
            Files.deleteIfExists(documentDir);
        }
    }

    @ParameterizedTest(name = "providers={0} goes to the inbox of {1}")
    @org.junit.jupiter.params.provider.CsvSource({"101,101", "0,0", "-2,0", "'',0", "999,0"})
    @DisplayName("should file an html5 upload under Unassigned when its provider does not exist")
    void shouldFileHtml5UploadUnderUnassigned_whenProviderDoesNotExist(String posted, String inbox,
            @org.junit.jupiter.api.io.TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        bindDocFileUpload(tempUploadFile, "FAKE-upload.txt", "text/plain");
        request.setParameter("providers", posted);
        lenient().when(mockProviderDao.getProvider("101")).thenReturn(new Provider("101"));
        ProviderInboxRoutingDao inboxes = mock(ProviderInboxRoutingDao.class);
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean(ProviderInboxRoutingDao.class)).thenReturn(inboxes);
        request.getSession().getServletContext()
                .setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.html5MultiUpload()).isEqualTo(ActionSupport.NONE);
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
        }
        verify(inboxes).addToProviderInbox(inbox, 321, "DOC");
        verifyNoMoreInteractions(inboxes);
    }

    @Test
    @DisplayName("should return write error when html5 upload disappears before execution")
    void shouldReturnWriteError_whenHtml5UploadDisappearsBeforeExecution() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        bindDocFileUpload(tempUploadFile, "echart-upload.txt", "text/plain");
        action.setAppointmentNo("123");

        Files.deleteIfExists(tempUploadFile.toPath());

        String result = action.html5MultiUpload();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
    }

    @Test
    @DisplayName("should return write error when html5 upload disappears after validation")
    void shouldReturnWriteError_whenHtml5UploadDisappearsAfterValidation() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        bindDocFileUpload(tempUploadFile, "echart-upload.txt");
        action.setAppointmentNo("123");

        Files.deleteIfExists(tempUploadFile.toPath());

        try (MockedStatic<PathValidationUtils> pathValidationUtilsMock = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            pathValidationUtilsMock.when(() -> PathValidationUtils.validateUpload(any(File.class)))
                    .thenReturn(tempUploadFile);

            String result = action.html5MultiUpload();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
        }
    }

    @Test
    @DisplayName("should preserve existing document when upload write fails")
    void shouldPreserveExistingDocument_whenUploadWriteFails() throws Exception {
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        Path existingDocument = documentDir.resolve("existing.pdf");
        Files.writeString(existingDocument, "original");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (InputStream failingInputStream = new FailingUploadInputStream()) {
            assertThatThrownBy(() -> AddEditDocument2Action.writeLocalFile(failingInputStream, "existing.pdf"))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("simulated write failure");

            assertThat(Files.readString(existingDocument)).isEqualTo("original");
            try (var files = Files.list(documentDir)) {
                assertThat(files.map(path -> path.getFileName().toString()).toList())
                        .containsExactly("existing.pdf");
            }
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            Files.deleteIfExists(existingDocument);
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should reject existing document when new upload target already exists")
    void shouldRejectExistingDocument_whenNewUploadTargetAlreadyExists() throws Exception {
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        Path existingDocument = documentDir.resolve("existing.pdf");
        Files.writeString(existingDocument, "original");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (InputStream replacementInputStream = new ByteArrayInputStream("replacement".getBytes(StandardCharsets.UTF_8))) {
            assertThatThrownBy(() -> AddEditDocument2Action.writeLocalFile(replacementInputStream, "existing.pdf", false))
                    .isInstanceOf(FileAlreadyExistsException.class);

            assertThat(Files.readString(existingDocument)).isEqualTo("original");
            try (var files = Files.list(documentDir)) {
                assertThat(files.map(path -> path.getFileName().toString()).toList())
                        .containsExactly("existing.pdf");
            }
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            Files.deleteIfExists(existingDocument);
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should not count PDF pages outside document directory")
    void shouldNotCountPdfPages_whenFilenameTraversesOutsideDocumentDirectory() throws Exception {
        Path parentDir = Files.createTempDirectory("add-edit-document-pages");
        Path documentDir = Files.createDirectories(parentDir.resolve("docs"));
        Path insidePdf = documentDir.resolve("inside.pdf");
        Path outsidePdf = parentDir.resolve("outside.pdf");
        writeSimplePdf(insidePdf);
        writeSimplePdf(outsidePdf);
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try {
            assertThat(AddEditDocument2Action.countNumOfPages("inside.pdf")).isEqualTo(1);
            assertThat(AddEditDocument2Action.countNumOfPages("../outside.pdf")).isZero();
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            Files.deleteIfExists(insidePdf);
            Files.deleteIfExists(outsidePdf);
            Files.deleteIfExists(documentDir);
            Files.deleteIfExists(parentDir);
        }
    }

    @Test
    @DisplayName("should encode add document redirect query parameters")
    void shouldEncodeRedirectQueryParameters_whenAddDocumentSucceeds() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        action.setMode("add");
        action.setFunction("provider");
        action.setFunctionId("123");
        action.setDocDesc("Consult note");
        action.setDocType("Consultant Report");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setSource("local");
        action.setDocPublic("0");
        action.setObservationDate("2026-05-21");
        action.setAppointmentNo("45");
        action.setCurUser("user+name");
        action.setParentAjaxId("parent&updateParent=false");
        bindDocFileUpload(tempUploadFile, "consult-note.txt", "text/plain");

        request.addParameter("function", "provider&next=bad");
        request.addParameter("functionid", "123 456");
        request.addParameter("curUser", "request-user+name");
        request.addParameter("appointmentNo", "45&bad=true");
        request.addParameter("parentAjaxId", "request-parent&updateParent=false");

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            String result = action.execute2();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getRedirectedUrl())
                    .contains("/documentManager/ViewDocumentReport?docerrors=docerrors")
                    .contains("&function=provider")
                    .contains("&functionid=123")
                    .contains("&appointmentNo=45")
                    .contains("&parentAjaxId=parent%26updateParent%3Dfalse")
                    .contains("&updateParent=true")
                    .doesNotContain("&curUser=")
                    .doesNotContain("provider%26next%3Dbad")
                    .doesNotContain("123%20456")
                    .doesNotContain("45%26bad%3Dtrue")
                    .doesNotContain("request-parent");
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            File[] writtenFiles = documentDir.toFile().listFiles();
            if (writtenFiles != null) {
                for (File writtenFile : writtenFiles) {
                    Files.deleteIfExists(writtenFile.toPath());
                }
            }
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    void shouldRejectChartUpload_whenRequestIsNotPosted() {
        request.setMethod("GET");
        action.setMode("add");
        assertThat(action.execute2()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(transactions.begun).isZero();
    }

    private CaseManagementManager prepareChartUpload() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-note", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        action.setMode("add");
        action.setFunction("demographic");
        action.setFunctionId("987");
        action.setDocDesc("FAKE-DESCRIPTION consult letter");
        action.setDocType("Consultant Report");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setSource("local");
        action.setDocPublic("0");
        action.setObservationDate("2026-05-21");
        action.setAppointmentNo("45");
        bindDocFileUpload(tempUploadFile, "consult-note.txt", "text/plain");
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), eq("987"))).thenReturn(true);
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(987))).thenReturn(true);

        request.getSession().setAttribute("user", "999998");
        return createAndRegisterMock(CaseManagementManager.class);
    }

    private String uploadToChart(Path directory, MockedStatic<EDocUtil> documents) throws Exception {
        String original = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        try {
            documents.when(() -> EDocUtil.getDoctypes("demographic"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenAnswer(call -> {
                assertThat(org.springframework.transaction.support.TransactionSynchronizationManager
                        .isActualTransactionActive()).isTrue();
                return "321";
            });
            return action.execute2();
        } finally {
            if (original == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"configured", "absent", "noId"})
    @Tag("create")
    @DisplayName("should link and audit the saved document with or without a doctor role")
    void shouldLinkChartNoteToTheSavedDocument_whenAnotherUploadIsNewer(String role,
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        CaseManagementManager notes = prepareChartUpload();
        when(notes.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(77L);
        SecRoleDao roles = createAndRegisterMock(SecRoleDao.class);
        if (!"absent".equals(role)) {
            SecRole doctor = mock(SecRole.class);
            when(doctor.getId()).thenReturn("configured".equals(role) ? 5 : null);
            when(roles.findByName("doctor")).thenReturn(doctor);
        }

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            Provider creator = new Provider("999998");
            creator.setFirstName("FAKE");
            creator.setLastName("Provider");
            eDocUtilMock.when(() -> EDocUtil.getProvider("999998")).thenReturn(creator);
            eDocUtilMock.when(EDocUtil::getLastDocumentNo).thenReturn("654");
            eDocUtilMock.when(EDocUtil::getLastDocumentDesc).thenReturn("FAKE-OTHER referral");
            eDocUtilMock.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(uploadToChart(directory, eDocUtilMock)).isEqualTo(ActionSupport.NONE);
            assertThat(transactions.begun).isOne();
            assertThat(transactions.committed).isTrue();
            logActionMock.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, LogConst.CON_DOCUMENT,
                    "321", request.getRemoteAddr(), "987", null));
            ArgumentCaptor<CaseManagementNoteLink> link = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
            eDocUtilMock.verify(() -> EDocUtil.addCaseMgmtNoteLink(link.capture()));
            assertThat(link.getValue().getTableName()).isEqualTo(CaseManagementNoteLink.DOCUMENT);
            assertThat(link.getValue().getTableId()).isEqualTo(321L);
            assertThat(link.getValue().getNoteId()).isEqualTo(77L);
            ArgumentCaptor<CaseManagementNote> note = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(notes).saveNoteSimpleReturnID(note.capture());
            assertThat(note.getValue().getDemographic_no()).isEqualTo("987");
            assertThat(note.getValue().getProgram_no()).isEqualTo("0");
            assertThat(note.getValue().getNote())
                    .startsWith("Document FAKE-DESCRIPTION consult letter created at ")
                    .endsWith(" by FAKE Provider.")
                    .doesNotContain("FAKE-OTHER");
            assertThat(note.getValue().getReporter_caisi_role()).isEqualTo("configured".equals(role) ? "5" : "0");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"note", "missingId", "link", "unconfirmed"})
    @Tag("create")
    void shouldRemoveUploadedFileOnlyOnRollback_whenChartSaveFails(String failure,
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        CaseManagementManager notes = prepareChartUpload();
        createAndRegisterMock(SecRoleDao.class);
        when(notes.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenAnswer(call -> {
            if ("note".equals(failure)) throw new IllegalStateException("synthetic note failure");
            return "missingId".equals(failure) ? null : 77L;
        });
        transactions.failCommit = "unconfirmed".equals(failure);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            documents.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class))).thenAnswer(call -> {
                if ("link".equals(failure)) throw new IllegalStateException("synthetic link failure");
                return null;
            });
            assertThat(uploadToChart(directory, documents)).isEqualTo("failAdd");
            verify(notes).saveNoteSimpleReturnID(any(CaseManagementNote.class));
            if ("link".equals(failure)) {
                documents.verify(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)));
            }
            var errors = (Hashtable<?, ?>) request.getAttribute("docerrors");
            if (transactions.failCommit) {
                assertThat(errors.get("savefailure")).isEqualTo("dms.error.saveUnconfirmed");
                assertThat(directory).isNotEmptyDirectory();
            } else {
                assertThat(transactions.rolledBack).isTrue();
                assertThat(transactions.committed).isFalse();
                assertThat(errors.get("savefailure")).isEqualTo("dms.error.saveFailed");
                assertThat(directory).isEmptyDirectory();
                logActionMock.verifyNoInteractions();
            }
        }
    }

    @Test
    void shouldRollBackLinkedUpload_whenPatientAuditFails(
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        CaseManagementManager notes = prepareChartUpload();
        createAndRegisterMock(SecRoleDao.class);
        when(notes.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(77L);
        logActionMock.when(() -> LogAction.addLogStrict("999998", LogConst.ADD, LogConst.CON_DOCUMENT,
                "321", request.getRemoteAddr(), "987", null)).thenThrow(new IllegalStateException("audit failed"));
        try (var documents = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            documents.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);
            assertThat(uploadToChart(directory, documents)).isEqualTo("failAdd");
            documents.verify(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)));
            assertThat(transactions.rolledBack).isTrue();
            assertThat(directory).isEmptyDirectory();
        }
    }

    @Test
    void shouldDiscardFileBeforeInsert_whenProgramLookupFails(
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        prepareChartUpload();
        when(mockProgramManager.getCurrentProgramInDomain(mockLoggedInInfo, "999998"))
                .thenThrow(new IllegalStateException("synthetic program failure"));
        try (var documents = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            assertThat(uploadToChart(directory, documents)).isEqualTo("failAdd");
            assertThat(directory).isEmptyDirectory();
            assertThat(transactions.begun).isZero();
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors")).get("savefailure"))
                    .isEqualTo("dms.error.saveFailed");
        }
    }

    @Test
    void shouldDiscardFileAndDenyUpload_whenPatientAccessChangesBeforeInsert(
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        prepareChartUpload();
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 987))
                .thenReturn(true, false);
        try (var documents = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            assertThatThrownBy(() -> uploadToChart(directory, documents)).isInstanceOf(SecurityException.class);
            assertThat(transactions.rolledBack).isTrue();
            assertThat(directory).isEmptyDirectory();
            documents.verify(() -> EDocUtil.addDocumentSQL(any()), never());
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should audit an upload that is not filed onto a patient without a patient")
    void shouldAuditUploadWithoutPatient_whenDocumentIsAddedToAProvider() throws Exception {
        addDocumentAndCaptureRedirect(false);

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, LogConst.CON_DOCUMENT, "321",
                request.getRemoteAddr()));
        logActionMock.verify(() -> LogAction.addLog(any(String.class), eq(LogConst.ADD), eq(LogConst.CON_DOCUMENT),
                any(String.class), any(String.class), any(String.class)), never());
    }

    @Test
    @DisplayName("should keep scheduleNav on the add-document success redirect")
    void shouldKeepScheduleNav_whenAddDocumentSucceedsInScheduleShell() throws Exception {
        // The document list renders the shared navigation header only while the request carries
        // scheduleNav=1. The success answer is a REDIRECT, so unless the flag is re-appended the
        // provider lands back on eDoc with the header tabs gone.
        assertThat(addDocumentAndCaptureRedirect(true))
                .contains("&scheduleNav=1");
    }

    @Test
    @DisplayName("should not add scheduleNav to the redirect outside the schedule shell")
    void shouldOmitScheduleNav_whenAddDocumentSucceedsOutsideScheduleShell() throws Exception {
        assertThat(addDocumentAndCaptureRedirect(false))
                .doesNotContain("scheduleNav");
    }

    /**
     * Drives one successful add through {@code execute2()} and returns the redirect it sent,
     * with the schedule-shell flag posted or not as {@code inScheduleShell} says.
     */
    private String addDocumentAndCaptureRedirect(boolean inScheduleShell) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-nav", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        Path documentDir = Files.createTempDirectory("add-edit-document-nav-output");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        action.setMode("add");
        action.setFunction("provider");
        action.setFunctionId("123");
        action.setDocDesc("Consult note");
        action.setDocType("Consultant Report");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setSource("local");
        action.setDocPublic("0");
        action.setObservationDate("2026-05-21");
        action.setAppointmentNo("45");
        bindDocFileUpload(tempUploadFile, "consult-note.txt", "text/plain");

        if (inScheduleShell) {
            request.addParameter("scheduleNav", "1");
        }

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.execute2()).isEqualTo(ActionSupport.NONE);
            return response.getRedirectedUrl();
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            File[] writtenFiles = documentDir.toFile().listFiles();
            if (writtenFiles != null) {
                for (File writtenFile : writtenFiles) {
                    Files.deleteIfExists(writtenFile.toPath());
                }
            }
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should not expose direct upload file setters as Struts parameters")
    void shouldNotExposeDirectUploadFileSetters_asStrutsParameters() throws Exception {
        assertThatThrownBy(() -> AddEditDocument2Action.class.getMethod("setDocFile", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditDocument2Action.class.getMethod("setFiledata", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThat(AddEditDocument2Action.class.getMethod("setDocFileFileName", String.class)
                .isAnnotationPresent(StrutsParameter.class)).isFalse();
        assertThat(AddEditDocument2Action.class.getMethod("setDocFileContentType", String.class)
                .isAnnotationPresent(StrutsParameter.class)).isFalse();
    }

    /** document.docdesc: a utf8mb4 VARCHAR(255), counted in code points. */
    private static final int DESCRIPTION_MAX = io.github.carlos_emr.carlos.commn.model.Document.DESCRIPTION_MAX_LENGTH;

    /**
     * A description longer than document.docdesc was stored cut to 255 characters without a word,
     * because the packaged database is not strict. The add is refused before
     * anything is written, with a docerrors message. "\uD83D\uDE00" is one character, two Java chars.
     */
    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @DisplayName("should refuse to add a document whose description is one character longer than document.docdesc")
    @SuppressWarnings("unchecked")
    void shouldRefuseTheAdd_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String character) {
        action.setMode("add");
        action.setFunction("provider");
        action.setFunctionId("999998");
        action.setDocDesc(character.repeat(DESCRIPTION_MAX + 1));
        action.setDocType("Consultant Report");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.execute2()).isEqualTo("failAdd");
            documents.verifyNoInteractions();
        }

        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        logActionMock.verifyNoInteractions();
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @DisplayName("should add a document whose description fills document.docdesc exactly, storing it whole")
    void shouldStoreTheWholeDescription_whenItFillsTheColumnExactly(String character) throws Exception {
        String description = character.repeat(DESCRIPTION_MAX);
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        Path documentDir = Files.createTempDirectory("add-edit-document-output");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        action.setMode("add");
        action.setFunction("provider");
        action.setFunctionId("999998");
        action.setDocDesc(description);
        action.setDocType("Consultant Report");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setSource("local");
        action.setDocPublic("0");
        action.setObservationDate("2026-11-13");
        action.setAppointmentNo("0");
        bindDocFileUpload(tempUploadFile, "full-description.txt", "text/plain");
        ArgumentCaptor<EDoc> stored = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>());
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.execute2()).isEqualTo(ActionSupport.NONE);

            eDocUtilMock.verify(() -> EDocUtil.addDocTypeSQL("Consultant Report", "provider"));
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(stored.capture()));
        } finally {
            if (originalDocumentDir == null) {
                CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
            }
            File[] writtenFiles = documentDir.toFile().listFiles();
            if (writtenFiles != null) {
                for (File writtenFile : writtenFiles) {
                    Files.deleteIfExists(writtenFile.toPath());
                }
            }
            Files.deleteIfExists(documentDir);
        }
        assertThat(stored.getValue().getDescription()).isEqualTo(description);
        assertThat(request.getAttribute("docerrors")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @DisplayName("should refuse an edit whose description is one character longer than document.docdesc, changing nothing")
    @SuppressWarnings("unchecked")
    void shouldRefuseTheEdit_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String character) {
        action.setMode("123");
        action.setFunction("provider");
        action.setFunctionId("999998");
        action.setDocDesc(character.repeat(DESCRIPTION_MAX + 1));
        action.setDocType("Consultant Report");
        action.setAppointmentNo("0");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.execute2()).isEqualTo("failEdit");
            documents.verifyNoInteractions();
        }

        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
        assertThat(transactions.begun).isZero();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @DisplayName("should save an edit whose description fills document.docdesc exactly")
    void shouldSaveTheEdit_whenTheDescriptionFillsTheColumnExactly(String character) {
        String description = character.repeat(DESCRIPTION_MAX);
        action.setMode("123");
        action.setFunction("provider");
        action.setFunctionId("999998");
        action.setDocDesc(description);
        action.setDocType("Consultant Report");
        action.setAppointmentNo("0");
        ArgumentCaptor<EDoc> stored = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.execute2()).isEqualTo("successEdit");
            documents.verify(() -> EDocUtil.editDocumentSQL(stored.capture(), eq(false)));
        }

        assertThat(stored.getValue().getDescription()).isEqualTo(description);
    }

    @Test
    @DisplayName("should return failAdd when uploaded document is missing")
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedDocumentMissing() {
        action.setMode("add");
        action.setFunction("demographic");
        action.setFunctionId("123");
        action.setDocDesc("Consult note");
        action.setDocType("Consultant Report");

        String result = action.execute2();

        assertThat(result).isEqualTo("failAdd");
        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsEntry("uploaderror", "dms.error.uploadError");
    }

    @Test
    @DisplayName("should return failEdit when replacement upload is empty")
    @SuppressWarnings("unchecked")
    void shouldReturnFailEdit_whenEditReplacementIsEmpty() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        String originalAllowUpdate = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");

        action.setMode("123");
        action.setFunction("demographic");
        action.setFunctionId("456");
        action.setDocDesc("Consult note");
        action.setDocType("Consultant Report");
        action.setDocCreator("999998");
        action.setResponsibleId("999998");
        action.setSource("local");
        action.setDocPublic("0");
        action.setObservationDate("2026-05-25");
        action.setAppointmentNo("0");
        bindDocFileUpload(tempUploadFile, "empty-replacement.txt", "text/plain");

        try {
            String result = action.execute2();

            assertThat(result).isEqualTo("failEdit");
            assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsEntry("uploaderror", "dms.error.uploadError");
        } finally {
            if (originalAllowUpdate == null) {
                CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            } else {
                CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", originalAllowUpdate);
            }
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"add,failAdd", "123,failEdit"})
    void shouldReportInvalidFilename_whenTheNameChangesAfterBinding(String mode, String result) throws Exception {
        prepareReviewPost(false, false);
        action.setMode(mode);
        tempUploadFile = File.createTempFile("synthetic-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "synthetic content");
        bindDocFileUpload(tempUploadFile, "scan.pdf");
        action.setDocFileFileName(".hidden.pdf");

        assertThat(action.execute2()).isEqualTo(result);
        assertInvalidFilenameWithoutSave();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRejectInvalidReplacementNames_beforeSavingAnEdit(boolean rejectedAtBinding) throws Exception {
        prepareReviewPost(false, false);
        tempUploadFile = File.createTempFile("synthetic-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "synthetic content");
        // The long extension fits as supplied but cannot be retained alongside the replacement prefix.
        bindDocFileUpload(tempUploadFile, rejectedAtBinding ? ".hidden.pdf" : "scan." + "a".repeat(220));
        assertThat(action.getDocFile() == null).isEqualTo(rejectedAtBinding);

        assertThat(action.execute2()).isEqualTo("failEdit");
        assertInvalidFilenameWithoutSave();
    }

    private void assertInvalidFilenameWithoutSave() {
        assertThat(request.getAttribute("docerrors")).isEqualTo(
                new Hashtable<>(java.util.Map.of("filenameinvalid", "dms.error.invalidFilename")));
        assertThat(transactions.begun).isZero();
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should return failAdd with filenameinvalid error when uploaded filename is invalid")
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedFilenameIsInvalid() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "pdf");

        // withUploadedFiles must not throw — invalid filenames are a user error, not a
        // security violation, so the error is deferred to execute time for a friendly response.
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(tempUploadFile);
        when(uploadedFile.getOriginalName()).thenReturn(".env");
        action.withUploadedFiles(List.of(uploadedFile));
        assertThat(action.getDocFile()).isNull();

        action.setMode("add");
        action.setFunction("demographic");
        action.setFunctionId("123");
        action.setDocDesc("Consult note");
        action.setDocType("Consultant Report");

        String result = action.execute2();

        assertThat(result).isEqualTo("failAdd");
        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsEntry("filenameinvalid", "dms.error.invalidFilename");
    }

    @Test
    @DisplayName("should return failAdd with filenameinvalid error when uploaded filename has blocked extension")
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedFilenameHasBlockedExtension() throws Exception {
        for (String blockedName : List.of("shell.jsp", "report.pdf.jsp")) {
            tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
            Files.writeString(tempUploadFile.toPath(), "pdf");

            bindDocFileUpload(tempUploadFile, blockedName);
            assertThat(action.getDocFile()).isNull();

            action.setMode("add");
            action.setFunction("demographic");
            action.setFunctionId("123");
            action.setDocDesc("Consult note");
            action.setDocType("Consultant Report");

            String result = action.execute2();

            assertThat(result).isEqualTo("failAdd");
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsEntry("filenameinvalid", "dms.error.invalidFilename");

            Files.deleteIfExists(tempUploadFile.toPath());
            tempUploadFile = null;
            action = new AddEditDocument2Action();
        }
    }

    /**
     * Binds a temporary file through the same {@link AddEditDocument2Action#withUploadedFiles(List)}
     * path used by Struts 7 so tests do not reintroduce direct {@code File} upload setters.
     *
     * @param uploadFile File the temp upload content to expose through the mocked upload
     * @param originalName String the client filename to expose through the mocked upload
     */
    private void bindDocFileUpload(File uploadFile, String originalName) {
        bindDocFileUpload(uploadFile, originalName, "application/pdf");
    }

    private void bindDocFileUpload(File uploadFile, String originalName, String contentType) {
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getInputName()).thenReturn("docFile");
        when(uploadedFile.getContent()).thenReturn(uploadFile);
        when(uploadedFile.getOriginalName()).thenReturn(originalName);
        lenient().when(uploadedFile.getContentType()).thenReturn(contentType);

        action.withUploadedFiles(List.of(uploadedFile));
    }

    private Path createTempDirectoryOutsideAllowedTemp() throws IOException {
        List<Path> candidateParents = List.of(
                Path.of(System.getProperty("user.home", ".")),
                Path.of("/workspace"),
                Path.of(".").toAbsolutePath()
        );

        for (Path candidateParent : candidateParents) {
            if (!Files.isDirectory(candidateParent) || !Files.isWritable(candidateParent)) {
                continue;
            }

            Path candidate = Files.createTempDirectory(candidateParent, "outside-upload-");
            if (!PathValidationUtils.isInAllowedTempDirectory(candidate.toFile())) {
                return candidate;
            }
            Files.deleteIfExists(candidate);
        }

        org.junit.jupiter.api.Assumptions.assumeTrue(false, "Unable to create a test upload directory outside allowed temp roots");
        return null;
    }

    private void writeSimplePdf(Path path) throws Exception {
        try (OutputStream outputStream = Files.newOutputStream(path)) {
            Document document = new Document();
            PdfWriter.getInstance(document, outputStream);
            document.open();
            document.add(new Paragraph("test"));
            document.close();
        }
    }

    private String expectedPdfFallbackName(File uploadFile) {
        String sanitizedTempName = MiscUtils.sanitizeFileName(uploadFile.getName());
        return FilenameUtils.removeExtension(sanitizedTempName) + ".pdf";
    }

    private boolean isGeneratedStoredName(String fileName, String sanitizedBaseName) {
        return fileName != null && fileName.endsWith(sanitizedBaseName) && !fileName.equals(sanitizedBaseName);
    }

    /** The legacy fallback for requests without an Accept-Language header. */
    private static String expectedHeaderFor(String bundleKey) {
        return ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(bundleKey);
    }

    private static class FailingUploadInputStream extends InputStream {
        private boolean deliveredByte;

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (!deliveredByte) {
                buffer[offset] = 'x';
                deliveredByte = true;
                return 1;
            }
            throw new IOException("simulated write failure");
        }

        @Override
        public int read() throws IOException {
            if (!deliveredByte) {
                deliveredByte = true;
                return 'x';
            }
            throw new IOException("simulated write failure");
        }
    }

    @Test
    void shouldRequireQueueAccess_beforeReadingTheUploadedFile() throws Exception {
        request.setMethod("POST");
        request.setParameter("queue", "981");
        var guarded = org.mockito.Mockito.spy(action);
        request.addHeader("Accept-Language", "de-DE,fr;q=0.8");
        request.addPreferredLocale(Locale.FRENCH);
        request.addPreferredLocale(Locale.GERMANY);
        assertThat(guarded.html5MultiUpload()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        String reason = ResourceBundle.getBundle("oscarResources", Locale.FRENCH).getString("dms.error.queueAccessDenied");
        assertThat(response.getHeader("oscar_error")).isNotBlank();
        assertThat(URLDecoder.decode(response.getHeader("oscar_error_utf8"), StandardCharsets.UTF_8)).isEqualTo(reason);
        assertThat(response.getErrorMessage()).isEqualTo(reason);
        org.mockito.Mockito.verify(guarded, org.mockito.Mockito.never()).getDocFile();
        org.mockito.Mockito.verify(mockSecurityInfoManager).hasPrivilege(
                mockLoggedInInfo, "_queue.981", "r", (String) null);
        assertThat(request.getSession().getAttribute("preferredQueue")).isNull();
    }
}
