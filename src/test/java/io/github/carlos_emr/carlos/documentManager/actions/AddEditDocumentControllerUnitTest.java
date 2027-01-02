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
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.form.FormFields;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentExtraReviewerDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentStorageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.DocumentStorage;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.DocumentEditRevision;
import io.github.carlos_emr.carlos.documentManager.DocumentReviewService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentCreationService;
import io.github.carlos_emr.carlos.documentManager.upload.UploadedDocumentPersister;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.jsp.jstl.core.Config;
import org.apache.commons.io.FilenameUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.web.multipart.MultipartFile;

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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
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
 * Unit tests for {@link AddEditDocumentController} as a plain Spring MVC {@code @Controller}.
 *
 * @since 2026-04-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AddEditDocumentController Unit Tests")
@Tag("unit")
@Tag("documentManager")
class AddEditDocumentControllerUnitTest extends CarlosUnitTestBase {

    private static final String VIEW_DOCUMENT_REPORT = "documentManager/documentReport";
    private static final String VIEW_EDIT_DOCUMENT = "documentManager/editDocument";
    private static final String VIEW_CLOSE_WINDOW = "forward:/documentManager/closeWindow.html";
    private static final String VIEW_UPLOAD_INPUT = "documentManager/uploadInput";
    private static final int DESCRIPTION_MAX = io.github.carlos_emr.carlos.commn.model.Document.DESCRIPTION_MAX_LENGTH;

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
    private AddEditDocumentController action;
    private AddEditDocumentForm form;
    private File tempUploadFile;
    private RecordingTransactions transactions;
    private DocumentDao storedDocuments;
    private DocumentExtraReviewerDao reviewers;
    private DocumentStorageDao storageDao;
    private ProviderInboxRoutingDao inboxRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;

    /** Records whether a transaction committed or rolled back. */
    private static final class RecordingTransactions extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private int begun;
        private boolean committed;
        private boolean rolledBack;
        private boolean failCommit;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            begun++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            committed = true;
            if (failCommit) {
                throw new TransactionSystemException("synthetic lost commit acknowledgement");
            }
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rolledBack = true;
        }
    }

    /** File-backed multipart test adapter implementing both {@link MultipartFile} and {@link UploadedFile}. */
    private static final class TestUploadedFile implements MultipartFile, UploadedFile {
        private final File content;
        private final String inputName;
        private final String originalName;
        private final String contentType;

        private TestUploadedFile(File content, String inputName, String originalName, String contentType) {
            this.content = content;
            this.inputName = inputName;
            this.originalName = originalName;
            this.contentType = contentType;
        }

        @Override public File getContent() { return content; }
        @Override public String getAbsolutePath() { return content.getAbsolutePath(); }
        @Override public String getInputName() { return inputName; }
        @Override public String getOriginalName() { return originalName; }
        @Override public String getContentType() { return contentType; }
        @Override public boolean isFile() { return content.isFile(); }
        @Override public String getName() { return inputName; }
        @Override public String getOriginalFilename() { return originalName; }
        @Override public boolean isEmpty() { return content.length() == 0; }
        @Override public long getSize() { return content.length(); }
        @Override public byte[] getBytes() throws IOException {
            try (InputStream in = getInputStream()) {
                return in.readAllBytes();
            }
        }
        @Override public InputStream getInputStream() throws IOException {
            return PathValidationUtils.openValidatedUploadInputStream(content);
        }
        @Override public void transferTo(File dest) throws IOException {
            try (InputStream in = getInputStream()) {
                Files.copy(in, dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        form = new AddEditDocumentForm();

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
        storedDocuments = mock(DocumentDao.class);
        registerMock(DocumentDao.class, storedDocuments);
        storageDao = mock(DocumentStorageDao.class);
        registerMock(DocumentStorageDao.class, storageDao);
        inboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        registerMock(ProviderInboxRoutingDao.class, inboxRoutingDao);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));

        var defaultStored = new io.github.carlos_emr.carlos.commn.model.Document(123);
        request.setParameter("metadataRevision", DocumentEditRevision.metadata(defaultStored));
        defaultStored.setStatus('H');
        defaultStored.setDocxml("Synthetic review content");
        lenient().when(storedDocuments.find(123)).thenReturn(defaultStored);
        lenient().when(storedDocuments.findForPageMutation(123)).thenReturn(defaultStored);

        transactions = new RecordingTransactions();
        registerMock(PlatformTransactionManager.class, transactions);
        reviewers = mock(DocumentExtraReviewerDao.class);
        registerMock(DocumentReviewService.class,
                new DocumentReviewService(storedDocuments, reviewers, mockCtlDocumentDao,
                        mockSecurityInfoManager, transactions));
        registerMock(UploadedDocumentPersister.class,
                new UploadedDocumentPersister(inboxRoutingDao, queueDocumentLinkDao));
        registerMock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class,
                mock(io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler.class));
        registerMock(io.github.carlos_emr.carlos.documentManager.EditDocumentViewModelAssembler.class,
                mock(io.github.carlos_emr.carlos.documentManager.EditDocumentViewModelAssembler.class));

        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 123)).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", "123")).thenReturn(true);
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), isNull()))
                .thenReturn(true);
        lenient().when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        action = newController(AddEditDocumentController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempUploadFile != null) {
            Files.deleteIfExists(tempUploadFile.toPath());
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    @DisplayName("should persist exactly the file bytes when the estimated length is stale")
    void shouldPersistExactlyTheFileBytes_whenTheLengthEstimateIsStale(@TempDir Path directory) throws IOException {
        byte[] content = {12, 42, -4, 18};
        Path upload = Files.write(directory.resolve("FAKE-document.bin"), content);
        File file = new File(upload.toString()) {
            @Override
            public long length() {
                return content.length + 10;
            }
        };
        DocumentStorageDao localStorageDao = mock(DocumentStorageDao.class);
        doAnswer(invocation -> {
            DocumentStorage stored = invocation.getArgument(0);
            ReflectionTestUtils.setField(stored, "id", 19);
            return null;
        }).when(localStorageDao).persist(any(DocumentStorage.class));

        assertThat(newController(AddEditDocumentController.class, localStorageDao).storeDocumentInDatabase(file, 21))
                .isEqualTo(19);

        ArgumentCaptor<DocumentStorage> saved = ArgumentCaptor.forClass(DocumentStorage.class);
        verify(localStorageDao).persist(saved.capture());
        assertThat(saved.getValue().getDocumentNo()).isEqualTo(21);
        assertThat(saved.getValue().getFileContents()).containsExactly(content);
    }

    @Test
    void deniedStoredPatientCannotWriteReviewerMetadataContentOrAuditUsingForgedFunctionId() {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 987, 123));
        when(mockCtlDocumentDao.findByDocumentNoAndModule(123, "demographic")).thenReturn(List.of(link));
        form.setDocumentNo("123");
        form.setFunction("demographic");
        form.setFunctionId("123");
        form.setReviewDoc(true);
        form.setExtraReviewDoc(true);
        form.setExtraReviewerId("999998");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.updateDocument(null, null, form, request, response))
                    .isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions();
            logActionMock.verifyNoInteractions();
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            assertThat(request.getAttribute("docerrors")).isNull();
        }
    }

    @Test
    void inaccessibleNewPatientIsDeniedBeforeUploadValidationOrClinicalWrites() {
        form.setFunction("demographic");
        form.setFunctionId("987");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.addDocument(null, null, form, request, response))
                    .isInstanceOf(SecurityException.class);
            documents.verifyNoInteractions();
            logActionMock.verifyNoInteractions();
            assertThat(request.getAttribute("docerrors")).isNull();
        }
    }

    @Test
    void mixedCaseAndWhitespaceDemographicTargetCannotBypassPatientAuthorization() {
        form.setFunction(" DeMoGrApHiC ");
        form.setFunctionId("987");
        assertThatThrownBy(() -> action.addDocument(null, null, form, request, response))
                .isInstanceOf(SecurityException.class);
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 987);
    }

    @Test
    void collationLookalikeModuleCannotBypassPatientAuthorization() {
        form.setFunction("demograph\u0131c");
        form.setFunctionId("987");
        assertThatThrownBy(() -> action.addDocument(null, null, form, request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("module");
    }

    @Test
    void accessiblePatientWithoutDocumentWritePrivilegeCannotUpload() {
        form.setFunction("demographic");
        form.setFunctionId("123");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", "123")).thenReturn(false);
        assertThatThrownBy(() -> action.addDocument(null, null, form, request, response))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void authorizedStoredMetadataEditRemainsAvailableWhenContentUpdatesAreDisabled() {
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        form.setDocumentNo("123");
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc("Owned metadata edit");
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.updateDocument(null, null, form, request, response)).isEqualTo(VIEW_CLOSE_WINDOW);
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(false)));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            if (previous == null) {
                CarlosProperties.getInstance().remove("ALLOW_UPDATE_DOCUMENT_CONTENT");
            } else {
                CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
            }
        }
    }

    @ParameterizedTest(name = "posted reviewDoc={0} extraReviewDoc={1}")
    @CsvSource({"true,false", "false,true", "true,true"})
    void shouldRecordFirstReviewBySessionActor_whenStoredReviewWasCleared(boolean reviewDoc, boolean extraReviewDoc) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        storedDocument(stored);
        prepareReviewPost(reviewDoc, extraReviewDoc);
        Date before = new Date((System.currentTimeMillis() / 1000) * 1000);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_CLOSE_WINDOW);
            ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo("999998");
            Date reviewed = UtilDateUtilities.StringToDate(
                    saved.getValue().getReviewDateTime(), EDocUtil.REVIEW_DATETIME_FORMAT);
            assertThat(reviewed).isNotNull().isAfterOrEqualTo(before).isBeforeOrEqualTo(new Date());
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            var order = org.mockito.Mockito.inOrder(storedDocuments);
            order.verify(storedDocuments).findForPageMutation(123);
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.REVIEWED),
                    eq(LogConst.CON_DOCUMENT), eq("123"), nullable(String.class), eq("")));
            assertThat(transactions.committed).isTrue();
            assertThat(transactions.rolledBack).isFalse();
        }
    }

    @ParameterizedTest(name = "posted reviewDoc={0} extraReviewDoc={1}")
    @CsvSource({"true,false", "false,true", "true,true"})
    void shouldAddExtraReviewAndKeepFirstReview_whenAnotherProviderAlreadyReviewed(
            boolean reviewDoc, boolean extraReviewDoc) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        stored.setReviewer("999997");
        stored.setReviewdatetime(new Date(1700000000000L));
        storedDocument(stored);
        when(reviewers.findByDocumentNo(123)).thenReturn(List.of(extraReview("999996")));
        prepareReviewPost(reviewDoc, extraReviewDoc);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_CLOSE_WINDOW);
            ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo("999997");
            assertThat(saved.getValue().getReviewDateTime()).isEqualTo(
                    UtilDateUtilities.DateToString(stored.getReviewdatetime(), EDocUtil.REVIEW_DATETIME_FORMAT));
            verify(reviewers).persist(argThat(model ->
                    model instanceof io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer review
                            && review.getDocumentNo() == 123 && "999998".equals(review.getReviewerProviderNo())
                            && review.getReviewDateTime() != null));
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.REVIEWED),
                    eq(LogConst.CON_DOCUMENT), eq("123"), nullable(String.class), eq("")));
            assertThat(transactions.committed).isTrue();
        }
    }

    @ParameterizedTest(name = "actor is the {0} reviewer")
    @ValueSource(strings = {"first", "additional"})
    void shouldNotRecordSecondReview_whenActorAlreadyReviewed(String existingRole) {
        var stored = new io.github.carlos_emr.carlos.commn.model.Document();
        stored.setReviewer("first".equals(existingRole) ? "999998" : "999997");
        stored.setReviewdatetime(new Date(1700000000000L));
        storedDocument(stored);
        lenient().when(reviewers.findByDocumentNo(123)).thenReturn(
                "first".equals(existingRole) ? List.of() : List.of(extraReview("999998")));
        prepareReviewPost(true, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_CLOSE_WINDOW);
            ArgumentCaptor<EDoc> saved = ArgumentCaptor.forClass(EDoc.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(saved.capture(), eq(true)));
            assertThat(saved.getValue().getReviewerId()).isEqualTo(stored.getReviewer());
            verify(reviewers, never()).persist(any());
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.REVIEWED),
                    any(String.class), any(String.class), nullable(String.class), any(String.class)), never());
            logActionMock.verify(() -> LogAction.addLogStrict(eq(mockLoggedInInfo), eq(LogConst.UPDATE),
                    eq(LogConst.CON_DOCUMENT), eq("123"), nullable(String.class), eq("")));
        }
    }

    @Test
    void shouldNotRecordReview_whenOnlyMetadataIsUpdated() {
        prepareReviewPost(false, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_CLOSE_WINDOW);
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(false)));
            verify(reviewers, never()).persist(any());
            verify(reviewers, never()).remove(any());
            logActionMock.verify(() -> LogAction.addLogStrict(any(LoggedInInfo.class), eq(LogConst.REVIEWED),
                    any(String.class), any(String.class), nullable(String.class), any(String.class)), never());
        }
    }

    @ParameterizedTest(name = "review requested={0}")
    @ValueSource(booleans = {false, true})
    void shouldReportMissingDocument_whenDocumentVanishesBeforeTheLockedSave(boolean reviewRequested) {
        when(storedDocuments.find(123)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document());
        when(storedDocuments.findForPageMutation(123)).thenReturn(null);
        prepareReviewPost(false, reviewRequested);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            assertThat(request.getAttribute("docerrors")).isEqualTo(
                    new Hashtable<>(Map.of("documentmissing", "dms.error.documentMissing")));
            assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
            assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc())
                    .isEqualTo("Synthetic review");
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
        prepareReviewPost(true, false);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(true)))
                    .thenThrow(new IllegalStateException("synthetic database failure"));
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            verify(reviewers).persist(any());
            assertThat(transactions.rolledBack).isTrue();
            assertThat(transactions.committed).isFalse();
            logActionMock.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
    void shouldResolveMissingDocumentMessage_forEveryShippedLocale(String locale) throws IOException {
        java.util.Properties bundle = new java.util.Properties();
        try (InputStream in = getClass().getResourceAsStream("/oscarResources_" + locale + ".properties")) {
            assertThat(in).isNotNull();
            bundle.load(in);
        }
        assertThat(bundle.getProperty("dms.error.documentMissing")).isNotBlank().doesNotContain("\\u");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "malformed", "0000000000000000000000000000000000000000000000000000000000000000"})
    void shouldRefuseReviewWithoutCurrentContentBaseline_beforeSaving(String revision) {
        prepareReviewPost(true, false);
        request.setParameter("contentRevision", revision);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("dms.error.documentChanged")).isTrue();
            documents.verifyNoInteractions();
            logActionMock.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        }
    }

    @Test
    void shouldReportUnavailableSource_whenReviewTargetsAMissingStoredFile(@TempDir Path directory) throws Exception {
        prepareReviewPost(true, false);
        var stored = storedDocuments.find(123);
        stored.setStatus('A');
        stored.setDocfilename("missing-original.txt");
        String original = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("documentMutation.sourceUnavailable")).isTrue();
            documents.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        } finally {
            restoreDocumentDir(original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "rollback", "unconfirmed"})
    void shouldRetainOnlyTheCorrectReplacementFiles_whenSaveOutcomeChanges(String outcome, @TempDir Path directory)
            throws Exception {
        prepareReviewPost(true, false);
        var stored = storedDocuments.find(123);
        stored.setStatus('A');
        stored.setDocxml(null);
        stored.setDocfilename("original.txt");
        Path originalFile = directory.resolve("original.txt");
        Files.writeString(originalFile, "original clinical source");
        tempUploadFile = File.createTempFile("replacement-source", ".txt");
        Files.writeString(tempUploadFile.toPath(), "replacement clinical source");
        MultipartFile docFile = uploadOf(tempUploadFile, "replacement.txt", "text/plain");
        String previousDirectory = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        String previousUpdates = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        AtomicReference<EDoc> saved = new AtomicReference<>();
        transactions.failCommit = "unconfirmed".equals(outcome);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            request.setParameter("contentRevision", DocumentEditRevision.content(stored));
            request.setParameter("metadataRevision", DocumentEditRevision.metadata(stored));
            documents.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            documents.when(() -> EDocUtil.editDocumentSQL(any(EDoc.class), eq(true))).thenAnswer(call -> {
                saved.set(call.getArgument(0));
                if ("rollback".equals(outcome)) {
                    throw new IllegalStateException("synthetic save failure");
                }
                return null;
            });
            assertThat(action.updateDocument(docFile, null, form, request, response))
                    .isEqualTo("success".equals(outcome) ? VIEW_CLOSE_WINDOW : VIEW_EDIT_DOCUMENT);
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
            if (!"success".equals(outcome)) {
                assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                        .containsValue("unconfirmed".equals(outcome) ? "dms.error.saveUnconfirmed" : "dms.error.saveFailed"))
                        .isTrue();
            }
        } finally {
            restoreDocumentDir(previousDirectory);
            restoreProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previousUpdates);
        }
    }

    @Test
    void shouldExposeSaveError_whenPostedAppointmentIsInvalid() {
        prepareReviewPost(false, false);
        form.setAppointmentNo("invalid");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            @SuppressWarnings("unchecked")
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsValue("dms.error.saveFailed");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectAnUploadThatStopsBeingAFile_beforePublishingOrReviewing(@TempDir Path directory) throws Exception {
        prepareReviewPost(false, false);
        Path upload = directory.resolve("upload.tmp");
        Files.writeString(upload, "synthetic uploaded source");
        MultipartFile docFile = uploadOf(upload.toFile(), "directory.txt", "text/plain");
        Files.delete(upload);
        Files.createDirectory(upload);
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> action.updateDocument(docFile, null, form, request, response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("Uploaded file is not a regular file");
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.begun).isZero();
        } finally {
            restoreProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
        }
    }

    @Test
    void shouldRefuseAConcurrentMetadataOverwrite_withAVisibleConflict() {
        prepareReviewPost(false, false);
        storedDocuments.find(123).setDocdesc("Another clinician's newer description");
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isEqualTo(VIEW_EDIT_DOCUMENT);
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors"))
                    .containsValue("dms.error.documentChanged")).isTrue();
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.rolledBack).isTrue();
        }
    }

    @Test
    void shouldRecheckWritePermission_afterTheStoredDocumentLockIsAcquired() {
        prepareReviewPost(true, false);
        AtomicBoolean revoked = new AtomicBoolean();
        var stored = storedDocuments.find(123);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_edoc", "w", (String) null))
                .thenAnswer(call -> !revoked.get());
        when(storedDocuments.findForPageMutation(123)).thenAnswer(call -> {
            revoked.set(true);
            return stored;
        });
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThatThrownBy(() -> withContentUpdatesDisabled(() -> action.updateDocument(null, null, form, request, response)))
                    .isInstanceOf(SecurityException.class);
            documents.verify(() -> EDocUtil.editDocumentSQL(any(EDoc.class), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            logActionMock.verifyNoInteractions();
            assertThat(transactions.rolledBack).isTrue();
        }
    }

    @Test
    void shouldRefuseMissingReviewedDocument_beforePublishingReplacementContent() throws Exception {
        tempUploadFile = File.createTempFile("missing-reviewed-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "synthetic replacement");
        MultipartFile docFile = uploadOf(tempUploadFile, "replacement.txt", "text/plain");
        when(storedDocuments.find(123)).thenReturn(new io.github.carlos_emr.carlos.commn.model.Document(),
                (io.github.carlos_emr.carlos.commn.model.Document) null);
        form.setDocumentNo("123");
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc("Synthetic review");
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");
        form.setExtraReviewDoc(true);
        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            assertThat(action.updateDocument(docFile, null, form, request, response)).isEqualTo(VIEW_EDIT_DOCUMENT);
            paths.verifyNoInteractions();
            documents.verifyNoInteractions();
            assertThat(request.getAttribute("docerrors")).isEqualTo(
                    new Hashtable<>(Map.of("documentmissing", "dms.error.documentMissing")));
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should validate docFile upload metadata")
    void shouldCaptureMetadata_whenDocFileUploaded() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, "echart-upload.pdf", "application/pdf"));

        assertThat(upload.fileBacked().getAbsolutePath()).isEqualTo(tempUploadFile.getAbsolutePath());
        assertThat(upload.sanitizedFileName()).isEqualTo("echart-upload.pdf");
        assertThat(upload.contentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should prefer docFile over filedata")
    void shouldPreferDocFileOverFiledata_regardlessOfOrdering() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        MultipartFile filedataUpload = mock(MultipartFile.class);
        MultipartFile docFileUpload = uploadOf(tempUploadFile, "echart-upload.pdf", "application/pdf");

        assertThat(AddEditDocumentController.selectUpload(docFileUpload, filedataUpload)).isSameAs(docFileUpload);
        assertThat(AddEditDocumentController.selectUpload(null, filedataUpload)).isSameAs(filedataUpload);
    }

    @Test
    @DisplayName("should fall back to temp filename when original name is null")
    void shouldFallBackToTempFilename_whenOriginalNameIsNull() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, null, "application/pdf"));

        assertThat(upload.sanitizedFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
        assertThat(upload.contentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should preserve PDF extension when original name is null")
    void shouldPreservePdfExtension_whenOriginalNameIsNull() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "%PDF- test");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, null, "application/pdf"));

        assertThat(upload.sanitizedFileName()).isEqualTo(expectedPdfFallbackName(tempUploadFile));
        assertThat(upload.contentType()).isEqualTo("application/pdf");
    }

    @Test
    @DisplayName("should not trust upload content type for PDF fallback extension")
    void shouldNotPreservePdfExtension_whenOnlyContentTypeClaimsPdf() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "not a pdf");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, null, "application/pdf"));

        assertThat(upload.sanitizedFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
        assertThat(upload.sanitizedFileName()).doesNotEndWith(".pdf");
    }

    @Test
    @DisplayName("should fall back to temp filename when original name is only a path")
    void shouldFallBackToTempFilename_whenOriginalNameIsOnlyAPath() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, "/", "application/pdf"));

        assertThat(upload.sanitizedFileName()).isEqualTo(MiscUtils.sanitizeFileName(tempUploadFile.getName()));
    }

    @Test
    @DisplayName("should preserve sniffed PDF extension when original name is only a path")
    void shouldPreserveSniffedPdfExtension_whenOriginalNameIsOnlyAPath() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".tmp");
        Files.writeString(tempUploadFile.toPath(), "%PDF- test");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, "/", "application/octet-stream"));

        assertThat(upload.sanitizedFileName()).isEqualTo(expectedPdfFallbackName(tempUploadFile));
    }

    @Test
    @DisplayName("should normalize original names containing path traversal")
    void shouldNormalizeFilename_whenOriginalNameContainsPathTraversal() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");

        AddEditDocumentController.ValidatedUpload upload =
                action.validateUpload(uploadOf(tempUploadFile, "../patient.pdf", "application/pdf"));

        assertThat(upload.sanitizedFileName()).isEqualTo("patient.pdf");
    }

    @Test
    @DisplayName("should reject uploads when content is not file backed")
    void shouldRejectUpload_whenContentIsNotFileBacked() {
        TestUploadedFile notBacked = new TestUploadedFile(null, "docFile", "x.pdf", "application/pdf");

        assertThatThrownBy(() -> action.validateUpload(notBacked))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("file-backed");
    }

    @Test
    @DisplayName("should reject uploads outside allowed temp directories")
    void shouldRejectUpload_whenSourceIsOutsideAllowedTempDirectory() throws Exception {
        Path outsideUploadDir = createTempDirectoryOutsideAllowedTemp();
        org.junit.jupiter.api.Assumptions.assumeTrue(outsideUploadDir != null,
                "Unable to create an upload directory outside allowed temp directories");
        Path outsideUpload = outsideUploadDir.resolve("document.pdf");
        Files.writeString(outsideUpload, "test");
        try {
            MultipartFile outside = uploadOf(outsideUpload.toFile(), "document.pdf", "application/pdf");
            assertThatThrownBy(() -> action.validateUpload(outside))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("Invalid upload source");
        } finally {
            Files.deleteIfExists(outsideUpload);
            Files.deleteIfExists(outsideUploadDir);
        }
    }

    @Test
    @DisplayName("should bind the lowercase functionid spelling to AddEditDocumentForm")
    void shouldBindLowercaseFunctionid_toSameProperty() {
        for (String[] typed : new String[][] {{}, {""}}) {
            MockHttpServletRequest req = new MockHttpServletRequest();
            if (typed.length > 0) {
                req.setParameter("functionId", typed);
            }
            req.setParameter("functionid", "42");
            AddEditDocumentForm bound = new AddEditDocumentForm();

            assertThat(FormFields.fill(bound, req, Locale.ENGLISH)).isEmpty();
            assertThat(bound.getFunctionId()).isEqualTo("42");
        }
    }

    @Test
    @DisplayName("should not expose direct File upload setters on controller or form")
    void shouldNotExposeDirectUploadFileSetters_asRequestParameters() {
        assertThatThrownBy(() -> AddEditDocumentController.class.getMethod("setDocFile", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditDocumentController.class.getMethod("setFiledata", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditDocumentForm.class.getMethod("setDocFile", File.class))
                .isInstanceOf(NoSuchMethodException.class);
        assertThatThrownBy(() -> AddEditDocumentForm.class.getMethod("setFiledata", File.class))
                .isInstanceOf(NoSuchMethodException.class);
    }

    @Test
    @DisplayName("should return conflict when html5 upload name is already taken")
    void shouldReturnConflict_whenHtml5UploadNameAlreadyTaken() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "test");
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.pdf", "application/pdf");
        form.setAppointmentNo("123");

        try (MockedStatic<AddEditDocumentController> mockStatic = mockStatic(AddEditDocumentController.class, CALLS_REAL_METHODS)) {
            mockStatic.when(() -> AddEditDocumentController.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenThrow(new FileAlreadyExistsException("already there"));

            action.uploadInboxDocument(docFile, null, form, request, response);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorDuplicate"));
        }
    }

    @Test
    @DisplayName("should return write error when html5 upload file write fails")
    void shouldReturnWriteError_whenHtml5UploadFileWriteFails() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "test");
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.pdf", "application/pdf");
        form.setAppointmentNo("123");

        try (MockedStatic<AddEditDocumentController> mockStatic = mockStatic(AddEditDocumentController.class, CALLS_REAL_METHODS)) {
            mockStatic.when(() -> AddEditDocumentController.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenReturn(null);

            action.uploadInboxDocument(docFile, null, form, request, response);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
        }
    }

    @Test
    @DisplayName("should return bad request when html5 upload is missing")
    void shouldReturnBadRequest_whenHtml5UploadMissing() throws Exception {
        action.uploadInboxDocument(null, null, form, request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorZeroSize"));
    }

    @Test
    void shouldRejectInvalidHtml5Filename_whenNoQueueIsSelected() throws Exception {
        request.setParameter("queue", "-1");
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        assertInvalidHtml5FilenameWithoutStorage(uploadOf(tempUploadFile, ".hidden.pdf", "application/pdf"));
    }

    @Test
    void shouldRejectInvalidHtml5Filename_whenQueueIsAuthorized() throws Exception {
        request.setParameter("queue", "981");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_queue.981", "r", (String) null)).thenReturn(true);
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        assertInvalidHtml5FilenameWithoutStorage(uploadOf(tempUploadFile, ".hidden.pdf", "application/pdf"));
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_queue.981", "r", (String) null);
    }

    private void assertInvalidHtml5FilenameWithoutStorage(MultipartFile upload) throws Exception {
        request.addHeader("Accept-Language", "pl");
        request.addPreferredLocale(Locale.of("pl"));
        String reason = ResourceBundle.getBundle("oscarResources", Locale.of("pl")).getString("dms.error.invalidFilename");
        try (MockedStatic<AddEditDocumentController> files = mockStatic(AddEditDocumentController.class, CALLS_REAL_METHODS);
             MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            action.uploadInboxDocument(upload, null, form, request, response);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getHeader("oscar_error")).isEqualTo("Nieprawid?owa nazwa pliku");
            assertThat(URLDecoder.decode(response.getHeader("oscar_error_utf8"), StandardCharsets.UTF_8)).isEqualTo(reason);
            assertThat(response.getErrorMessage()).isEqualTo(reason);
            assertThat(request.getSession().getAttribute("preferredQueue")).isNull();
            files.verify(() -> AddEditDocumentController.writeLocalFile(any(), any(), org.mockito.ArgumentMatchers.anyBoolean()),
                    never());
            documents.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should strip the oscar_error header to ASCII while the body keeps the localized message")
    void shouldStripErrorHeaderToAscii_forNonLatin1Locale() throws Exception {
        Locale polish = Locale.of("pl");
        Config.set(request.getSession(), Config.FMT_LOCALE, polish);
        request.addHeader("Accept-Language", "en");
        request.addPreferredLocale(Locale.ENGLISH);
        String localized = ResourceBundle.getBundle("oscarResources", polish).getString("dms.addDocument.errorZeroSize");

        action.uploadInboxDocument(null, null, form, request, response);

        assertThat(response.getHeader("oscar_error"))
                .doesNotMatch(".*[^\\x20-\\x7E].*")
                .isEqualTo(localized.replaceAll("[^\\x20-\\x7E]", "?"));
        assertThat(response.getErrorMessage()).isEqualTo(localized);
    }

    @Test
    @DisplayName("should preserve localized errors in an ASCII-safe response header")
    void shouldPreserveUploadError_whenBrowserRequestsPolish() throws Exception {
        request.addHeader("Accept-Language", "pl");
        request.addPreferredLocale(Locale.of("pl"));
        String localized = ResourceBundle.getBundle("oscarResources", Locale.of("pl"))
                .getString("dms.addDocument.errorZeroSize");

        action.uploadInboxDocument(null, null, form, request, response);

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
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.txt", "text/plain");
        form.setAppointmentNo("123");

        action.uploadInboxDocument(docFile, null, form, request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorZeroSize"));
    }

    @Test
    @DisplayName("should delete partial file when html5 upload write is incomplete")
    void shouldDeletePartialFile_whenHtml5UploadWriteIsIncomplete(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "complete-content");
        File partialFile = documentDir.resolve("echart-upload.pdf").toFile();
        Files.writeString(partialFile.toPath(), "partial");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.pdf", "application/pdf");
        form.setAppointmentNo("123");

        try (MockedStatic<AddEditDocumentController> mockStatic = mockStatic(AddEditDocumentController.class, CALLS_REAL_METHODS)) {
            mockStatic.when(() -> AddEditDocumentController.writeLocalFile(
                    any(InputStream.class),
                    argThat(fileName -> isGeneratedStoredName(fileName, "echart-upload.pdf")),
                    eq(false)))
                    .thenReturn(partialFile);

            action.uploadInboxDocument(docFile, null, form, request, response);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(partialFile).doesNotExist();
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should write html5 upload using stored document filename")
    void shouldWriteHtml5Upload_usingStoredDocumentFilename(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "complete-content");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.txt", "text/plain");
        form.setAppointmentNo("123");
        AtomicReference<EDoc> savedDocument = new AtomicReference<>();

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenAnswer(invocation -> {
                savedDocument.set(invocation.getArgument(0));
                return "321";
            });

            action.uploadInboxDocument(docFile, null, form, request, response);

            assertThat(savedDocument.get()).isNotNull();
            try (var files = Files.list(documentDir)) {
                List<String> writtenFileNames = files.map(path -> path.getFileName().toString()).toList();
                assertThat(writtenFileNames).singleElement().satisfies(writtenFileName -> {
                    assertThat(writtenFileName).endsWith("echart-upload.txt");
                    assertThat(writtenFileName).isNotEqualTo("echart-upload.txt");
                    assertThat(savedDocument.get().getFileName()).isEqualTo(writtenFileName);
                });
            }
            assertThat(documentDir.resolve("echart-upload.txt")).doesNotExist();
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @ParameterizedTest(name = "providers={0} goes to the inbox of {1}")
    @CsvSource({"101,101", "0,0", "-2,0", "'',0", "999,0"})
    @DisplayName("should route html5 upload with addToProviderInboxStrict and file unknown provider as Unassigned")
    void shouldFileHtml5UploadUnderUnassigned_whenProviderDoesNotExist(String posted, String inbox,
            @TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "FAKE content");
        MultipartFile docFile = uploadOf(tempUploadFile, "FAKE-upload.txt", "text/plain");
        request.setParameter("providers", posted);
        lenient().when(mockProviderDao.getProvider("101")).thenReturn(new Provider("101"));
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            action.uploadInboxDocument(docFile, null, form, request, response);
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
        verify(inboxRoutingDao).addToProviderInboxStrict(inbox, 321, "DOC");
        verifyNoMoreInteractions(inboxRoutingDao);
    }

    @Test
    @DisplayName("should return write error when html5 upload disappears before execution")
    void shouldReturnWriteError_whenHtml5UploadDisappearsBeforeExecution() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.txt", "text/plain");
        form.setAppointmentNo("123");
        Files.deleteIfExists(tempUploadFile.toPath());

        action.uploadInboxDocument(docFile, null, form, request, response);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
    }

    @Test
    @DisplayName("should return write error when html5 upload disappears after validation")
    void shouldReturnWriteError_whenHtml5UploadDisappearsAfterValidation() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        MultipartFile docFile = uploadOf(tempUploadFile, "echart-upload.txt", "text/plain");
        form.setAppointmentNo("123");
        Files.deleteIfExists(tempUploadFile.toPath());

        try (MockedStatic<PathValidationUtils> pathValidationUtilsMock = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            pathValidationUtilsMock.when(() -> PathValidationUtils.validateUpload(any(File.class)))
                    .thenReturn(tempUploadFile);

            action.uploadInboxDocument(docFile, null, form, request, response);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("oscar_error")).isEqualTo(expectedHeaderFor("dms.addDocument.errorNoWrite"));
        }
    }

    @Test
    @DisplayName("should preserve existing document when upload write fails")
    void shouldPreserveExistingDocument_whenUploadWriteFails(@TempDir Path documentDir) throws Exception {
        Path existingDocument = documentDir.resolve("existing.pdf");
        Files.writeString(existingDocument, "original");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (InputStream failingInputStream = new FailingUploadInputStream()) {
            assertThatThrownBy(() -> AddEditDocumentController.writeLocalFile(failingInputStream, "existing.pdf"))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("simulated write failure");

            assertThat(Files.readString(existingDocument)).isEqualTo("original");
            try (var files = Files.list(documentDir)) {
                assertThat(files.map(path -> path.getFileName().toString()).toList()).containsExactly("existing.pdf");
            }
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should reject existing document when new upload target already exists")
    void shouldRejectExistingDocument_whenNewUploadTargetAlreadyExists(@TempDir Path documentDir) throws Exception {
        Path existingDocument = documentDir.resolve("existing.pdf");
        Files.writeString(existingDocument, "original");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try (InputStream replacement = new ByteArrayInputStream("replacement".getBytes(StandardCharsets.UTF_8))) {
            assertThatThrownBy(() -> AddEditDocumentController.writeLocalFile(replacement, "existing.pdf", false))
                    .isInstanceOf(FileAlreadyExistsException.class);
            assertThat(Files.readString(existingDocument)).isEqualTo("original");
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should not count PDF pages outside document directory")
    void shouldNotCountPdfPages_whenFilenameTraversesOutsideDocumentDirectory(@TempDir Path parentDir) throws Exception {
        Path documentDir = Files.createDirectories(parentDir.resolve("docs"));
        Path insidePdf = documentDir.resolve("inside.pdf");
        Path outsidePdf = parentDir.resolve("outside.pdf");
        writeSimplePdf(insidePdf);
        writeSimplePdf(outsidePdf);
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        try {
            assertThat(AddEditDocumentController.countNumOfPages("inside.pdf")).isEqualTo(1);
            assertThat(AddEditDocumentController.countNumOfPages("../outside.pdf")).isZero();
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should encode add document redirect query parameters")
    void shouldEncodeRedirectQueryParameters_whenAddDocumentSucceeds(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidProviderAddForm();
        form.setCurUser("user+name");
        form.setParentAjaxId("parent&updateParent=false");
        MultipartFile docFile = uploadOf(tempUploadFile, "consult-note.txt", "text/plain");
        request.addParameter("function", "provider&next=bad");
        request.addParameter("functionid", "123 456");
        request.addParameter("curUser", "request-user+name");
        request.addParameter("appointmentNo", "45&bad=true");
        request.addParameter("parentAjaxId", "request-parent&updateParent=false");

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();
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
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should file the add/document audit row under the patient the upload is filed onto")
    void shouldAuditUploadAgainstPatient_whenDocumentIsAddedToAChart(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-audit", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidDemographicAddForm();
        MultipartFile docFile = uploadOf(tempUploadFile, "consult-note.txt", "text/plain");
        registerChartNotes(true);

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");
            eDocUtilMock.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtilMock.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();

            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, LogConst.CON_DOCUMENT, "321",
                    request.getRemoteAddr(), "987"));
            logActionMock.verify(() -> LogAction.addLog(any(String.class), eq(LogConst.ADD), eq(LogConst.CON_DOCUMENT),
                    any(String.class), any(String.class)), never());
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @Tag("create")
    @DisplayName("should name and link the chart note to the document just saved, not the clinic's newest")
    void shouldLinkChartNoteToTheSavedDocument_whenAnotherUploadIsNewer(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-note", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidDemographicAddForm();
        MultipartFile docFile = uploadOf(tempUploadFile, "consult-note.txt", "text/plain");
        CaseManagementManager notes = registerChartNotes(true);

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");
            eDocUtilMock.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtilMock.when(EDocUtil::getLastDocumentNo).thenReturn("654");
            eDocUtilMock.when(EDocUtil::getLastDocumentDesc).thenReturn("FAKE-OTHER referral");
            eDocUtilMock.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();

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
                    .doesNotContain("FAKE-OTHER");
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should succeed and link note with role 0 when doctor role is missing (DEF-078)")
    void shouldSaveDocumentAndNote_whenDoctorRoleIsMissing(@TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-def078", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidDemographicAddForm();
        MultipartFile docFile = uploadOf(tempUploadFile, "consult-note.txt", "text/plain");
        CaseManagementManager notes = registerChartNotes(false);

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("demographic"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("322");
            eDocUtilMock.when(() -> EDocUtil.getProvider("999998")).thenReturn(null);
            eDocUtilMock.when(() -> EDocUtil.addCaseMgmtNoteLink(any(CaseManagementNoteLink.class)))
                    .thenAnswer(call -> null);

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();
            assertThat(response.getRedirectedUrl()).contains("/documentManager/ViewDocumentReport");
            ArgumentCaptor<CaseManagementNote> note = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(notes).saveNoteSimpleReturnID(note.capture());
            assertThat(note.getValue().getReporter_caisi_role()).isEqualTo("0");
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCompensateNewFileOnlyOnConfirmedRollback_whenCreationFails(boolean failCommit,
            @TempDir Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-rollback", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidProviderAddForm();
        MultipartFile docFile = uploadOf(tempUploadFile, "rollback-check.txt", "text/plain");
        transactions.failCommit = failCommit;

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenAnswer(call -> {
                if (!failCommit) {
                    throw new IllegalStateException("synthetic rollback failure");
                }
                return "323";
            });

            assertThat(action.addDocument(docFile, null, form, request, response)).isEqualTo(VIEW_DOCUMENT_REPORT);
            try (var files = Files.list(documentDir)) {
                assertThat(files.toList().isEmpty()).isEqualTo(!failCommit);
            }
            String expectedKey = failCommit ? "dms.error.saveUnconfirmed" : "dms.error.saveFailed";
            assertThat(((Hashtable<?, ?>) request.getAttribute("docerrors")).get("savefailure")).isEqualTo(expectedKey);
            assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc())
                    .isEqualTo("Consult note");
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    @Test
    @DisplayName("should audit an upload that is not filed onto a patient without a patient")
    void shouldAuditUploadWithoutPatient_whenDocumentIsAddedToAProvider(@TempDir Path documentDir) throws Exception {
        addDocumentAndCaptureRedirect(false, documentDir);

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, LogConst.CON_DOCUMENT, "321",
                request.getRemoteAddr()));
        logActionMock.verify(() -> LogAction.addLog(any(String.class), eq(LogConst.ADD), eq(LogConst.CON_DOCUMENT),
                any(String.class), any(String.class), any(String.class)), never());
    }

    @Test
    void shouldKeepScheduleNav_whenAddDocumentSucceedsInScheduleShell(@TempDir Path documentDir) throws Exception {
        assertThat(addDocumentAndCaptureRedirect(true, documentDir)).contains("&scheduleNav=1");
    }

    @Test
    void shouldOmitScheduleNav_whenAddDocumentSucceedsOutsideScheduleShell(@TempDir Path documentDir) throws Exception {
        assertThat(addDocumentAndCaptureRedirect(false, documentDir)).doesNotContain("scheduleNav");
    }

    @ParameterizedTest
    @ValueSource(strings = {"add", "update"})
    void shouldReturnUploadError_whenRequestBodyIsCompletelyEmpty(String endpoint) throws IOException {
        String view = "add".equals(endpoint)
                ? action.addDocument(null, null, form, request, response)
                : action.updateDocument(null, null, form, request, response);

        assertThat(view).isEqualTo(VIEW_EDIT_DOCUMENT);
        assertThat(request.getAttribute("docerrors")).isEqualTo(
                new Hashtable<>(Map.of("uploaderror", "dms.error.uploadError")));
        assertThat(request.getAttribute("editDocumentNo")).isEqualTo("");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-3"})
    void shouldReturnBadRequest_whenUpdateDocumentHasInvalidDocumentNo(String badId) throws IOException {
        form.setDocumentNo(badId);

        assertThat(action.updateDocument(null, null, form, request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldSendRefusalHeadersForHtml5Upload_andReturnInputViewForFormUpload() throws IOException {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage("dms.addDocument.errorZeroSize", Locale.ENGLISH, "File is empty");
        UploadRefusedException refused = new UploadRefusedException(List.of(new UploadRefusal("dms.addDocument.errorZeroSize", List.of())));

        request.setRequestURI("/carlos/documentManager/UploadInboxDocument");
        assertThat(action.handleUploadRefused(refused, new PageMessages(source, Locale.ENGLISH), request, response))
                .isNull();
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("oscar_error")).isEqualTo("File is empty");
        assertThat(response.getHeader("oscar_error_utf8")).isNotBlank();

        MockHttpServletRequest formReq = new MockHttpServletRequest("POST", "/carlos/documentManager/addDocument");
        MockHttpServletResponse formResp = new MockHttpServletResponse();
        assertThat(action.handleUploadRefused(refused, new PageMessages(source, Locale.ENGLISH), formReq, formResp))
                .isEqualTo(VIEW_UPLOAD_INPUT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @SuppressWarnings("unchecked")
    void shouldRefuseTheAdd_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String character) throws IOException {
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc(character.repeat(DESCRIPTION_MAX + 1));
        form.setDocType("Consultant Report");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.addDocument(null, null, form, request, response)).isEqualTo(VIEW_DOCUMENT_REPORT);
            documents.verifyNoInteractions();
        }

        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc())
                .isEqualTo(form.getDocDesc());
        logActionMock.verifyNoInteractions();
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    void shouldStoreTheWholeDescription_whenItFillsTheColumnExactly(String character, @TempDir Path documentDir)
            throws Exception {
        String description = character.repeat(DESCRIPTION_MAX);
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidProviderAddForm();
        form.setFunctionId("999998");
        form.setDocDesc(description);
        form.setObservationDate("2026-11-13");
        form.setAppointmentNo("0");
        MultipartFile docFile = uploadOf(tempUploadFile, "full-description.txt", "text/plain");
        ArgumentCaptor<EDoc> stored = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();
            eDocUtilMock.verify(() -> EDocUtil.addDocumentSQL(stored.capture()));
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
        assertThat(stored.getValue().getDescription()).isEqualTo(description);
        assertThat(request.getAttribute("docerrors")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    @SuppressWarnings("unchecked")
    void shouldRefuseTheEdit_whenTheDescriptionIsOneCharacterLongerThanTheColumn(String character) throws IOException {
        form.setDocumentNo("123");
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc(character.repeat(DESCRIPTION_MAX + 1));
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.updateDocument(null, null, form, request, response)).isEqualTo(VIEW_EDIT_DOCUMENT);
            documents.verifyNoInteractions();
        }

        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsExactly(entry("desctoolong", "dms.error.descriptionTooLong"));
        assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc())
                .isEqualTo(form.getDocDesc());
        assertThat(transactions.begun).isZero();
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"d", "\uD83D\uDE00"})
    void shouldSaveTheEdit_whenTheDescriptionFillsTheColumnExactly(String character) throws IOException {
        String description = character.repeat(DESCRIPTION_MAX);
        form.setDocumentNo("123");
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc(description);
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");
        ArgumentCaptor<EDoc> stored = ArgumentCaptor.forClass(EDoc.class);

        try (MockedStatic<EDocUtil> documents = mockStatic(EDocUtil.class)) {
            assertThat(action.updateDocument(null, null, form, request, response)).isEqualTo(VIEW_CLOSE_WINDOW);
            documents.verify(() -> EDocUtil.editDocumentSQL(stored.capture(), eq(false)));
        }

        assertThat(stored.getValue().getDescription()).isEqualTo(description);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedDocumentMissing() throws IOException {
        form.setFunction("demographic");
        form.setFunctionId("123");
        form.setDocDesc("Consult note");
        form.setDocType("Consultant Report");

        assertThat(action.addDocument(null, null, form, request, response)).isEqualTo(VIEW_DOCUMENT_REPORT);
        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsEntry("uploaderror", "dms.error.uploadError");
        assertThat(((AddEditDocument2Form) request.getAttribute("completedForm")).getDocDesc())
                .isEqualTo("Consult note");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnFailEdit_whenEditReplacementIsEmpty() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".txt");
        String originalAllowUpdate = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true");
        form.setDocumentNo("123");
        form.setFunction("demographic");
        form.setFunctionId("456");
        form.setDocDesc("Consult note");
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");
        MultipartFile docFile = uploadOf(tempUploadFile, "empty-replacement.txt", "text/plain");

        try {
            assertThat(action.updateDocument(docFile, null, form, request, response)).isEqualTo(VIEW_EDIT_DOCUMENT);
            assertThat(request.getAttribute("editDocumentNo")).isEqualTo("123");
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsEntry("uploaderror", "dms.error.uploadError");
        } finally {
            restoreProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", originalAllowUpdate);
        }
    }

    @ParameterizedTest
    @CsvSource({"add,documentManager/documentReport", "123,documentManager/editDocument"})
    void shouldReportInvalidFilename_whenNameIsInvalid(String mode, String expectedView) throws Exception {
        prepareReviewPost(false, false);
        tempUploadFile = File.createTempFile("synthetic-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "synthetic content");
        MultipartFile docFile = uploadOf(tempUploadFile, ".hidden.pdf", "application/pdf");

        String view = "add".equals(mode)
                ? action.addDocument(docFile, null, form, request, response)
                : action.updateDocument(docFile, null, form, request, response);

        assertThat(view).isEqualTo(expectedView);
        assertInvalidFilenameWithoutSave();
    }

    @ParameterizedTest
    @ValueSource(strings = {".hidden.pdf", "scan.pdf.jsp"})
    void shouldRejectInvalidReplacementNames_beforeSavingAnEdit(String badName) throws Exception {
        prepareReviewPost(false, false);
        tempUploadFile = File.createTempFile("synthetic-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "synthetic content");
        MultipartFile docFile = uploadOf(tempUploadFile, badName, "application/pdf");

        assertThat(action.updateDocument(docFile, null, form, request, response)).isEqualTo(VIEW_EDIT_DOCUMENT);
        assertInvalidFilenameWithoutSave();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedFilenameIsInvalid() throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
        Files.writeString(tempUploadFile.toPath(), "pdf");
        form.setFunction("demographic");
        form.setFunctionId("123");
        form.setDocDesc("Consult note");
        form.setDocType("Consultant Report");

        assertThat(action.addDocument(uploadOf(tempUploadFile, ".env", "application/pdf"), null, form, request, response))
                .isEqualTo(VIEW_DOCUMENT_REPORT);
        Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
        assertThat(errors).containsEntry("filenameinvalid", "dms.error.invalidFilename");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnFailAdd_whenUploadedFilenameHasBlockedExtension() throws Exception {
        for (String blockedName : List.of("shell.jsp", "report.pdf.jsp")) {
            tempUploadFile = File.createTempFile("add-edit-document", ".pdf");
            Files.writeString(tempUploadFile.toPath(), "pdf");
            form.setFunction("demographic");
            form.setFunctionId("123");
            form.setDocDesc("Consult note");
            form.setDocType("Consultant Report");

            assertThat(action.addDocument(uploadOf(tempUploadFile, blockedName, "application/pdf"), null, form, request, response))
                    .isEqualTo(VIEW_DOCUMENT_REPORT);
            Hashtable<String, String> errors = (Hashtable<String, String>) request.getAttribute("docerrors");
            assertThat(errors).containsEntry("filenameinvalid", "dms.error.invalidFilename");

            Files.deleteIfExists(tempUploadFile.toPath());
            tempUploadFile = null;
        }
    }

    @Test
    void shouldRequireQueueAccess_beforeReadingTheUploadedFile() throws Exception {
        request.setParameter("queue", "981");
        MultipartFile untouched = mock(MultipartFile.class);
        request.addHeader("Accept-Language", "de-DE,fr;q=0.8");
        request.addPreferredLocale(Locale.FRENCH);
        request.addPreferredLocale(Locale.GERMANY);

        action.uploadInboxDocument(untouched, null, form, request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        String reason = ResourceBundle.getBundle("oscarResources", Locale.FRENCH).getString("dms.error.queueAccessDenied");
        assertThat(response.getHeader("oscar_error")).isNotBlank();
        assertThat(URLDecoder.decode(response.getHeader("oscar_error_utf8"), StandardCharsets.UTF_8)).isEqualTo(reason);
        assertThat(response.getErrorMessage()).isEqualTo(reason);
        org.mockito.Mockito.verifyNoInteractions(untouched);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_queue.981", "r", (String) null);
        assertThat(request.getSession().getAttribute("preferredQueue")).isNull();
    }

    private void assertInvalidFilenameWithoutSave() {
        assertThat(request.getAttribute("docerrors")).isEqualTo(
                new Hashtable<>(Map.of("filenameinvalid", "dms.error.invalidFilename")));
        assertThat(transactions.begun).isZero();
        logActionMock.verifyNoInteractions();
    }

    private void storedDocument(io.github.carlos_emr.carlos.commn.model.Document stored) {
        lenient().when(storedDocuments.find(123)).thenReturn(stored);
        when(storedDocuments.findForPageMutation(123)).thenReturn(stored);
    }

    private void prepareReviewPost(boolean reviewDoc, boolean extraReviewDoc) {
        var stored = storedDocuments.find(123);
        if (stored != null) {
            stored.setDocumentNo(123);
            stored.setStatus('H');
            stored.setDocxml("Synthetic review content");
            request.setParameter("contentRevision", DocumentEditRevision.digest("Synthetic review content"));
            request.setParameter("metadataRevision", DocumentEditRevision.metadata(stored));
        }
        form.setDocumentNo("123");
        form.setFunction("provider");
        form.setFunctionId("999998");
        form.setDocDesc("Synthetic review");
        form.setDocType("Consultant Report");
        form.setAppointmentNo("0");
        form.setReviewDoc(reviewDoc);
        form.setExtraReviewDoc(extraReviewDoc);
        form.setReviewerId("999995");
        form.setExtraReviewerId("999994");
        form.setReviewDateTime("2001/01/01 00:00:00");
    }

    private void prepareValidProviderAddForm() {
        form.setFunction("provider");
        form.setFunctionId("123");
        form.setDocDesc("Consult note");
        form.setDocType("Consultant Report");
        form.setDocCreator("999998");
        form.setResponsibleId("999998");
        form.setSource("local");
        form.setDocPublic("0");
        form.setObservationDate("2026-05-21");
        form.setAppointmentNo("45");
    }

    private void prepareValidDemographicAddForm() {
        form.setFunction("demographic");
        form.setFunctionId("987");
        form.setDocDesc("FAKE-DESCRIPTION consult letter");
        form.setDocType("Consultant Report");
        form.setDocCreator("999998");
        form.setResponsibleId("999998");
        form.setSource("local");
        form.setDocPublic("0");
        form.setObservationDate("2026-05-21");
        form.setAppointmentNo("45");
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), eq("987"))).thenReturn(true);
        lenient().when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(987))).thenReturn(true);
    }

    private CaseManagementManager registerChartNotes(boolean withDoctorRole) {
        request.getSession().setAttribute("user", "999998");
        CaseManagementManager notes = createAndRegisterMock(CaseManagementManager.class);
        when(notes.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(77L);
        SecRoleDao roles = createAndRegisterMock(SecRoleDao.class);
        if (withDoctorRole) {
            SecRole doctor = mock(SecRole.class);
            when(doctor.getId()).thenReturn(5);
            when(roles.findByName("doctor")).thenReturn(doctor);
        } else {
            when(roles.findByName("doctor")).thenReturn(null);
        }
        action = newController(AddEditDocumentController.class);
        return notes;
    }

    private String addDocumentAndCaptureRedirect(boolean inScheduleShell, Path documentDir) throws Exception {
        tempUploadFile = File.createTempFile("add-edit-document-nav", ".txt");
        Files.writeString(tempUploadFile.toPath(), "test");
        String originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
        prepareValidProviderAddForm();
        MultipartFile docFile = uploadOf(tempUploadFile, "consult-note.txt", "text/plain");
        if (inScheduleShell) {
            request.addParameter("scheduleNav", "1");
        }
        try (MockedStatic<EDocUtil> eDocUtilMock = mockStatic(EDocUtil.class, CALLS_REAL_METHODS)) {
            eDocUtilMock.when(() -> EDocUtil.getDoctypes("provider"))
                    .thenReturn(new ArrayList<>(List.of("Consultant Report")));
            eDocUtilMock.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("321");

            assertThat(action.addDocument(docFile, null, form, request, response)).isNull();
            return response.getRedirectedUrl();
        } finally {
            restoreDocumentDir(originalDocumentDir);
        }
    }

    private static io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer extraReview(String provider) {
        var review = new io.github.carlos_emr.carlos.commn.model.DocumentExtraReviewer();
        review.setDocumentNo(123);
        review.setReviewerProviderNo(provider);
        review.setReviewDateTime(new Date(1700000500000L));
        return review;
    }

    private static <T> T withContentUpdatesDisabled(Callable<T> call) {
        String previous = CarlosProperties.getInstance().getProperty("ALLOW_UPDATE_DOCUMENT_CONTENT");
        CarlosProperties.getInstance().setProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "false");
        try {
            return call.call();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            restoreProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", previous);
        }
    }

    private static MultipartFile uploadOf(File uploadFile, String originalName, String contentType) {
        return new TestUploadedFile(uploadFile, "docFile", originalName, contentType);
    }

    private static void restoreDocumentDir(String originalDocumentDir) {
        restoreProperty("DOCUMENT_DIR", originalDocumentDir);
    }

    private static void restoreProperty(String key, String original) {
        if (original == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, original);
        }
    }

    private Path createTempDirectoryOutsideAllowedTemp() throws IOException {
        List<Path> candidateParents = List.of(
                Path.of(System.getProperty("user.home", ".")),
                Path.of("/workspace"),
                Path.of(".").toAbsolutePath());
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
}
