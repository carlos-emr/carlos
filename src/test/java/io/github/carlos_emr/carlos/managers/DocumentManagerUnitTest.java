/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link DocumentManagerImpl} business logic.
 *
 * <p>Tests security enforcement, document retrieval, save logic (new vs update),
 * patient-scoped access, queue assignment, and provider acknowledgement filtering.</p>
 *
 * @since 2026-03-31
 * @see DocumentManagerImpl
 * @see DocumentManager
 */
@ExtendWith(MockitoExtension.class)
@Execution(ExecutionMode.SAME_THREAD)
@DisplayName("DocumentManager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("document")
@SuppressWarnings("java:S8692")
class DocumentManagerUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldDeclineDocumentSync_whenReadIsUnavailable() {
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", "")).thenReturn(false);
        assertThatThrownBy(() -> manager.getDocumentsUpdateAfterDateForSync(loggedInInfo,
                new Date(1000), 2, rows -> rows)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldReturnOnlyReadableRecords_fromAnOrderedSyncBatch() {
        Date after = new Date(1000);
        Document first = mock(Document.class);
        Document second = mock(Document.class);
        when(first.getId()).thenReturn(1);
        when(second.getId()).thenReturn(2);
        when(first.getUpdatedatetime()).thenReturn(new Date(2000));
        when(second.getUpdatedatetime()).thenReturn(new Date(2000));
        when(mockDocumentDao.findByUpdateDateAndId(after, Integer.MAX_VALUE, 3)).thenReturn(List.of(first, second));
        when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", "")).thenReturn(true);

        List<Document> visible = manager.getDocumentsUpdateAfterDateForSync(loggedInInfo, after, 2,
                rows -> rows.stream().filter(row -> row == second).toList());

        assertThat(visible).containsExactly(second);
    }

    @Mock private DocumentDao mockDocumentDao;
    @Mock private CtlDocumentDao mockCtlDocumentDao;
    @Mock private NioFileManager mockNioFileManager;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private ProviderInboxRoutingDao mockProviderInboxRoutingDao;

    @Mock private ProviderLabRoutingDao mockProviderLabRoutingDao;
    @Mock private PatientLabRoutingDao mockPatientLabRoutingDao;
    @Mock private QueueDocumentLinkDao mockQueueDocumentLinkDao;

    private DocumentManagerImpl manager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        registerMock(DocumentDao.class, mockDocumentDao);
        registerMock(CtlDocumentDao.class, mockCtlDocumentDao);
        registerMock(NioFileManager.class, mockNioFileManager);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(ProviderInboxRoutingDao.class, mockProviderInboxRoutingDao);
        registerMock(ProviderLabRoutingDao.class, mockProviderLabRoutingDao);
        registerMock(PatientLabRoutingDao.class, mockPatientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, mockQueueDocumentLinkDao);

        manager = new DocumentManagerImpl();
        injectDependency(manager, "documentDao", mockDocumentDao);
        injectDependency(manager, "ctlDocumentDao", mockCtlDocumentDao);
        injectDependency(manager, "nioFileManager", mockNioFileManager);
        injectDependency(manager, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(manager, "providerInboxRoutingDao", mockProviderInboxRoutingDao);
        injectDependency(manager, "providerLabRoutingDao", mockProviderLabRoutingDao);
        injectDependency(manager, "patientLabRoutingDao", mockPatientLabRoutingDao);
        injectDependency(manager, "queueDocumentLinkDAO", mockQueueDocumentLinkDao);

        loggedInInfo = mock(LoggedInInfo.class);
        lenient().when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
    }

    private void grantEdocReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("r"), eq("")))
                .thenReturn(true);
    }

    private void denyEdocReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("r"), eq("")))
                .thenReturn(false);
    }

    private void grantEdocWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), eq("")))
                .thenReturn(true);
    }

    private void denyEdocWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("w"), eq("")))
                .thenReturn(false);
    }

    private void grantEdocExecutePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("x"), eq("")))
                .thenReturn(true);
    }

    private void grantDocumentsReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_newCasemgmt.documents"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
    }

    private void denyDocumentsReadPrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_newCasemgmt.documents"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(false);
    }

    private Document createTestDocument(Integer id, String filename) {
        Document doc = new Document();
        doc.setDocumentNo(id);
        doc.setDocfilename(filename);
        doc.setDocdesc("Test document");
        doc.setNumberofpages(1);
        return doc;
    }

    // -----------------------------------------------------------------------
    // getDocument
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocument")
    class GetDocument {

        @Test
        @DisplayName("should return document when valid ID and read privilege")
        void shouldReturnDocument_whenValidIdAndPrivilege() {
            grantEdocReadPrivilege();
            Document expected = createTestDocument(1, "test.pdf");
            when(mockDocumentDao.find((Object) 1)).thenReturn(expected);

            Document result = manager.getDocument(loggedInInfo, 1);

            assertThat(result).isSameAs(expected);
            verify(mockDocumentDao).find((Object) 1);
        }

        @Test
        @DisplayName("should return null when document not found")
        void shouldReturnNull_whenDocumentNotFound() {
            grantEdocReadPrivilege();
            when(mockDocumentDao.find((Object) 999)).thenReturn(null);

            Document result = manager.getDocument(loggedInInfo, 999);

            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should throw RuntimeException when read privilege denied")
        void shouldThrowException_whenReadPrivilegeDenied() {
            denyEdocReadPrivilege();

            assertThatThrownBy(() -> manager.getDocument(loggedInInfo, 1))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Read Access Denied _edoc");
        }
    }

    // -----------------------------------------------------------------------
    // getDocumentsByDemographicNo
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocumentsByDemographicNo")
    class GetDocumentsByDemographicNo {

        @Test
        @DisplayName("should return documents for demographic number")
        void shouldReturnDocuments_whenDemographicNoProvided() {
            List<Document> expected = List.of(createTestDocument(1, "a.pdf"), createTestDocument(2, "b.pdf"));
            when(mockDocumentDao.findByDemographicId("123")).thenReturn(expected);

            List<Document> result = manager.getDocumentsByDemographicNo(loggedInInfo, 123);

            assertThat(result).hasSize(2);
            verify(mockDocumentDao).findByDemographicId("123");
        }

        @Test
        @DisplayName("should return null when dao returns null")
        void shouldReturnNull_whenDaoReturnsNull() {
            when(mockDocumentDao.findByDemographicId("999")).thenReturn(null);

            List<Document> result = manager.getDocumentsByDemographicNo(loggedInInfo, 999);

            assertThat(result).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // getCtlDocumentByDocumentId
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getCtlDocumentByDocumentId")
    class GetCtlDocumentByDocumentId {

        @Test
        @DisplayName("should return ctl document when valid ID and privilege")
        void shouldReturnCtlDocument_whenValidIdAndPrivilege() {
            grantEdocReadPrivilege();
            CtlDocument expected = new CtlDocument();
            when(mockCtlDocumentDao.getCtrlDocument(42)).thenReturn(expected);

            CtlDocument result = manager.getCtlDocumentByDocumentId(loggedInInfo, 42);

            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("should throw RuntimeException when read privilege denied")
        void shouldThrowException_whenReadPrivilegeDenied() {
            denyEdocReadPrivilege();

            assertThatThrownBy(() -> manager.getCtlDocumentByDocumentId(loggedInInfo, 42))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Read Access Denied _edoc");
        }
    }

    // -----------------------------------------------------------------------
    // getDocumentsUpdateAfterDate
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocumentsUpdateAfterDate")
    class GetDocumentsUpdateAfterDate {

        @Test
        @DisplayName("should return documents updated after date")
        void shouldReturnDocuments_whenUpdatedAfterDate() {
            grantEdocReadPrivilege();
            Date cutoff = new Date();
            List<Document> expected = List.of(createTestDocument(1, "new.pdf"));
            when(mockDocumentDao.findByUpdateDate(cutoff, 10)).thenReturn(expected);

            List<Document> result = manager.getDocumentsUpdateAfterDate(loggedInInfo, cutoff, 10);

            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should throw RuntimeException when read privilege denied")
        void shouldThrowException_whenReadPrivilegeDenied() {
            denyEdocReadPrivilege();

            Date cutoff = new Date();

            assertThatThrownBy(() -> manager.getDocumentsUpdateAfterDate(loggedInInfo, cutoff, 10))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getDocumentsByDemographicIdUpdateAfterDate (patient-scoped)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocumentsByDemographicIdUpdateAfterDate")
    class GetDocumentsByDemographicIdUpdateAfterDate {

        @Test
        void shouldReturnDocuments_whenChartIsReadable() {
            when(mockSecurityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", "100")).thenReturn(true);
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 100)).thenReturn(true);
            Date cutoff = new Date();
            Document document = createTestDocument(1, "doc.pdf");
            when(mockDocumentDao.findByDemographicUpdateAfterDate(100, cutoff)).thenReturn(List.of(document));

            assertThat(manager.getDocumentsByDemographicIdUpdateAfterDate(loggedInInfo, 100, cutoff))
                    .containsExactly(document);
        }

        @Test
        void shouldRefuseBeforeQueryingDocuments_whenChartIsRestricted() {
            assertThatThrownBy(() -> manager.getDocumentsByDemographicIdUpdateAfterDate(loggedInInfo, 100, new Date()))
                    .isInstanceOf(SecurityException.class);

            verify(mockDocumentDao, never()).findByDemographicUpdateAfterDate(anyInt(), any(Date.class));
        }
    }

    // -----------------------------------------------------------------------
    // saveDocument(LoggedInInfo, Document, CtlDocument)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("saveDocument with Document and CtlDocument")
    class SaveDocumentWithCtlDocument {

        @Test
        @DisplayName("should persist new document when ID is null")
        void shouldPersistNewDocument_whenIdIsNull() {
            grantEdocWritePrivilege();
            Document doc = createTestDocument(null, "new.pdf");
            CtlDocument ctlDoc = new CtlDocument();
            ctlDoc.setId(new CtlDocumentPK());

            // simulate ID assignment during persist
            doAnswer(inv -> {
                Document d = inv.getArgument(0);
                d.setDocumentNo(42);
                return null;
            }).when(mockDocumentDao).persist(any(Document.class));

            Integer result = manager.saveDocument(loggedInInfo, doc, ctlDoc);

            assertThat(result).isEqualTo(42);
            verify(mockDocumentDao).persist(doc);
            verify(mockDocumentDao, never()).merge(any());
            verify(mockCtlDocumentDao).persist(ctlDoc);
        }

        @Test
        @DisplayName("should merge existing document when ID is positive")
        void shouldMergeDocument_whenIdIsPositive() {
            grantEdocWritePrivilege();
            Document doc = createTestDocument(10, "existing.pdf");
            CtlDocument ctlDoc = new CtlDocument();
            ctlDoc.setId(new CtlDocumentPK());

            Integer result = manager.saveDocument(loggedInInfo, doc, ctlDoc);

            assertThat(result).isEqualTo(10);
            verify(mockDocumentDao).merge(doc);
            verify(mockDocumentDao, never()).persist(any());
            verify(mockCtlDocumentDao).persist(ctlDoc);
        }

        @Test
        @DisplayName("should skip persistence when document ID is zero")
        void shouldSkipPersistence_whenDocumentIdIsZero() {
            grantEdocWritePrivilege();
            Document doc = createTestDocument(0, "zero.pdf");
            CtlDocument ctlDoc = new CtlDocument();
            ctlDoc.setId(new CtlDocumentPK());

            Integer result = manager.saveDocument(loggedInInfo, doc, ctlDoc);

            assertThat(result).isNull();
            verify(mockDocumentDao, never()).persist(any());
            verify(mockDocumentDao, never()).merge(any());
            verify(mockCtlDocumentDao, never()).persist(any());
        }

        @Test
        @DisplayName("should throw RuntimeException when write privilege denied")
        void shouldThrowException_whenWritePrivilegeDenied() {
            denyEdocWritePrivilege();
            Document doc = createTestDocument(1, "test.pdf");
            CtlDocument ctlDoc = new CtlDocument();

            assertThatThrownBy(() -> manager.saveDocument(loggedInInfo, doc, ctlDoc))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Write Access Denied _edoc");
        }

        @Test
        @DisplayName("should roll back document save when CtlDocument persistence fails")
        void shouldRollbackDocumentSave_whenCtlDocumentPersistFails() {
            grantEdocWritePrivilege();
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
            TransactionStatus status = mock(TransactionStatus.class);
            when(transactions.getTransaction(any())).thenReturn(status);
            Document doc = createTestDocument(null, "new.pdf");
            CtlDocument ctlDoc = new CtlDocument();
            ctlDoc.setId(new CtlDocumentPK());
            doAnswer(inv -> {
                Document d = inv.getArgument(0);
                d.setDocumentNo(42);
                return null;
            }).when(mockDocumentDao).persist(any(Document.class));
            doThrow(new IllegalStateException("FAKE failure")).when(mockCtlDocumentDao).persist(ctlDoc);
            ProxyFactory factory = new ProxyFactory(manager);
            factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
            DocumentManager proxied = (DocumentManager) factory.getProxy();

            assertThatThrownBy(() -> proxied.saveDocument(loggedInInfo, doc, ctlDoc))
                    .isInstanceOf(IllegalStateException.class);

            verify(transactions).getTransaction(any());
            verify(transactions).rollback(status);
            verify(transactions, never()).commit(any());
        }

        @Test
        @DisplayName("should commit EDoc save in one transaction")
        void shouldCommitEdocSave_inOneTransaction() {
            grantEdocWritePrivilege();
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
            TransactionStatus status = mock(TransactionStatus.class);
            when(transactions.getTransaction(any())).thenReturn(status);
            Document doc = createTestDocument(null, "new.pdf");
            CtlDocument ctlDoc = new CtlDocument();
            ctlDoc.setId(new CtlDocumentPK());
            EDoc edoc = mock(EDoc.class);
            when(edoc.getDocument()).thenReturn(doc);
            when(edoc.getCtlDocument()).thenReturn(ctlDoc);
            doAnswer(inv -> {
                Document d = inv.getArgument(0);
                d.setDocumentNo(42);
                return null;
            }).when(mockDocumentDao).persist(any(Document.class));
            ProxyFactory factory = new ProxyFactory(manager);
            factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
            DocumentManager proxied = (DocumentManager) factory.getProxy();

            assertThat(proxied.saveDocument(loggedInInfo, edoc)).isEqualTo(42);

            verify(transactions).getTransaction(any());
            verify(transactions).commit(status);
            verify(mockCtlDocumentDao).persist(ctlDoc);
        }
    }

    // -----------------------------------------------------------------------
    // getDocumentsByProgramProviderDemographicDate
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocumentsByProgramProviderDemographicDate")
    class GetDocumentsByProgramProviderDemographicDate {

        @Test
        void shouldFillScopedPageAfterFilteringAndKeepItsVisibleTimestampGroup() {
            Date after = new Date(1_000);
            Date shared = new Date(2_000);
            Document deniedFirst = new Document(1);
            deniedFirst.setUpdatedatetime(shared);
            Document deniedSecond = new Document(2);
            deniedSecond.setUpdatedatetime(shared);
            Document readableFirst = new Document(3);
            readableFirst.setUpdatedatetime(shared);
            Document readableSecond = new Document(4);
            readableSecond.setUpdatedatetime(shared);
            when(mockSecurityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_edoc", "r", null))
                    .thenReturn(true);
            when(mockDocumentDao.findByProgramProviderDemographicUpdateDateAndId(
                    5, "999998", 100, after, Integer.MAX_VALUE, 2))
                    .thenReturn(List.of(deniedFirst, deniedSecond));
            when(mockDocumentDao.findByProgramProviderDemographicUpdateDateAndId(
                    5, "999998", 100, shared, 2, 2))
                    .thenReturn(List.of(readableFirst, readableSecond));
            when(mockDocumentDao.findByProgramProviderDemographicUpdateDateAndId(
                    eq(5), eq("999998"), eq(100), eq(shared), eq(3), anyInt()))
                    .thenReturn(List.of(readableSecond));

            assertThat(manager.getDocumentsByProgramProviderDemographicDateForSync(
                    loggedInInfo, 5, "999998", 100, after, 1,
                    rows -> rows.stream().filter(row -> row.getDocumentNo() >= 3).toList()))
                    .containsExactly(readableFirst, readableSecond);
        }

        @Test
        void shouldRequireDocumentReadPrivilegeBeforeOpeningAScopedPage() {
            assertThatThrownBy(() -> manager.getDocumentsByProgramProviderDemographicDateForSync(
                    loggedInInfo, 5, "999998", 100, new Date(1_000), 1, List::copyOf))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("_edoc");
            verifyNoInteractions(mockDocumentDao);
        }

        @Test
        @DisplayName("should return documents for program-provider-demographic-date criteria")
        void shouldReturnDocuments_whenCriteriaProvided() {
            grantEdocReadPrivilege();
            Calendar cal = Calendar.getInstance();
            List<Document> expected = List.of(createTestDocument(1, "doc.pdf"));
            when(mockDocumentDao.findByProgramProviderDemographicUpdateDate(
                    eq(5), eq("999998"), eq(100), any(Date.class), eq(20)))
                    .thenReturn(expected);

            List<Document> result = manager.getDocumentsByProgramProviderDemographicDate(
                    loggedInInfo, 5, "999998", 100, cal, 20);

            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should throw RuntimeException when read privilege denied")
        void shouldThrowException_whenReadPrivilegeDenied() {
            denyEdocReadPrivilege();

            Calendar updateDate = Calendar.getInstance();

            assertThatThrownBy(() -> manager.getDocumentsByProgramProviderDemographicDate(
                    loggedInInfo, 5, "999998", 100, updateDate, 20))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getDemographicDocumentsByDocumentType
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDemographicDocumentsByDocumentType")
    class GetDemographicDocumentsByDocumentType {

        @Test
        @DisplayName("should return documents filtered by type and demographic")
        void shouldReturnDocuments_whenFilteredByType() {
            grantDocumentsReadPrivilege();
            List<Document> expected = List.of(createTestDocument(1, "lab.pdf"));
            when(mockDocumentDao.findByDemographicAndDoctype(100, DocumentDao.DocumentType.LAB))
                    .thenReturn(expected);

            List<Document> result = manager.getDemographicDocumentsByDocumentType(
                    loggedInInfo, 100, DocumentDao.DocumentType.LAB);

            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should leave out documents restricted to a program the reader does not work in")
        void shouldLeaveOutDocuments_whenRestrictedToAnotherProgram() {
            grantDocumentsReadPrivilege();
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
            ProgramManager2 programs = createAndRegisterMock(ProgramManager2.class);
            injectDependency(manager, "programManager2", programs);
            io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider own =
                    new io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider();
            own.setProgramId(10L);
            when(programs.getProgramDomain(loggedInInfo, "999998")).thenReturn(List.of(own));
            Document open = createTestDocument(1, "open.pdf");
            Document ownProgram = createTestDocument(2, "own.pdf");
            ownProgram.setRestrictToProgram(true);
            ownProgram.setProgramId(10);
            Document otherProgram = createTestDocument(3, "other.pdf");
            otherProgram.setRestrictToProgram(true);
            otherProgram.setProgramId(11);
            when(mockDocumentDao.findByDemographicAndDoctype(100, DocumentDao.DocumentType.ECONSULT))
                    .thenReturn(List.of(open, ownProgram, otherProgram));

            assertThat(manager.getDemographicDocumentsByDocumentType(loggedInInfo, 100, DocumentDao.DocumentType.ECONSULT))
                    .containsExactly(open, ownProgram);
        }

        @Test
        @DisplayName("should throw RuntimeException when documents read privilege denied")
        void shouldThrowException_whenDocumentsReadDenied() {
            denyDocumentsReadPrivilege();

            assertThatThrownBy(() -> manager.getDemographicDocumentsByDocumentType(
                    loggedInInfo, 100, DocumentDao.DocumentType.LAB))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Access Denied");
        }
    }

    // -----------------------------------------------------------------------
    // getDocumentByDemographicAndFilename
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getDocumentByDemographicAndFilename")
    class GetDocumentByDemographicAndFilename {

        @Test
        @DisplayName("should return document matching demographic and filename")
        void shouldReturnDocument_whenMatchFound() {
            grantDocumentsReadPrivilege();
            Document expected = createTestDocument(1, "report.pdf");
            when(mockDocumentDao.findByDemographicAndFilename(100, "report.pdf")).thenReturn(expected);

            Document result = manager.getDocumentByDemographicAndFilename(loggedInInfo, 100, "report.pdf");

            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("should throw RuntimeException when privilege denied")
        void shouldThrowException_whenPrivilegeDenied() {
            denyDocumentsReadPrivilege();

            assertThatThrownBy(() -> manager.getDocumentByDemographicAndFilename(loggedInInfo, 100, "report.pdf"))
                    .isInstanceOf(RuntimeException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getProvidersThatHaveAcknowledgedDocument
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("getProvidersThatHaveAcknowledgedDocument")
    class GetProvidersThatHaveAcknowledgedDocument {

        @Test
        @DisplayName("should return only acknowledged provider numbers")
        void shouldReturnOnlyAcknowledgedProviders_forTheDocument() {
            ProviderInboxItem ackItem = mock(ProviderInboxItem.class);
            when(ackItem.getStatus()).thenReturn(ProviderInboxItem.ACK);
            when(ackItem.getProviderNo()).thenReturn("111");

            ProviderInboxItem pendingItem = mock(ProviderInboxItem.class);
            when(pendingItem.getStatus()).thenReturn("N");

            when(mockProviderInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", 42))
                    .thenReturn(List.of(ackItem, pendingItem));

            List<String> result = manager.getProvidersThatHaveAcknowledgedDocument(loggedInInfo, 42);

            assertThat(result).containsExactly("111");
        }

        @Test
        @DisplayName("should return empty list when no providers acknowledged")
        void shouldReturnEmptyList_whenNoneAcknowledged() {
            ProviderInboxItem pendingItem = mock(ProviderInboxItem.class);
            when(pendingItem.getStatus()).thenReturn("N");

            when(mockProviderInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", 42))
                    .thenReturn(List.of(pendingItem));

            List<String> result = manager.getProvidersThatHaveAcknowledgedDocument(loggedInInfo, 42);

            assertThat(result).isEmpty();
        }
    }

    // -----------------------------------------------------------------------
    // addDocumentToQueue
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("addDocumentToQueue")
    class AddDocumentToQueue {

        @Test
        @DisplayName("should add document to queue when valid queueId")
        void shouldAddToQueue_whenValidQueueId() {
            grantEdocWritePrivilege();

            Integer result = manager.addDocumentToQueue(loggedInInfo, 10, 5);

            assertThat(result).isEqualTo(5);
            verify(mockQueueDocumentLinkDao).addActiveQueueDocumentLink(5, 10);
        }

        @Test
        @DisplayName("should return null when queueId is null")
        void shouldReturnNull_whenQueueIdIsNull() {
            grantEdocWritePrivilege();

            Integer result = manager.addDocumentToQueue(loggedInInfo, 10, null);

            assertThat(result).isNull();
            verify(mockQueueDocumentLinkDao, never()).addActiveQueueDocumentLink(anyInt(), anyInt());
        }

        @Test
        @DisplayName("should return null when queueId is zero or negative")
        void shouldReturnNull_whenQueueIdIsZeroOrNegative() {
            grantEdocWritePrivilege();

            Integer result = manager.addDocumentToQueue(loggedInInfo, 10, 0);

            assertThat(result).isNull();
            verify(mockQueueDocumentLinkDao, never()).addActiveQueueDocumentLink(anyInt(), anyInt());
        }

        @Test
        @DisplayName("should throw RuntimeException when write privilege denied")
        void shouldThrowException_whenWritePrivilegeDenied() {
            denyEdocWritePrivilege();

            assertThatThrownBy(() -> manager.addDocumentToQueue(loggedInInfo, 10, 5))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Write Access Denied _edoc");
        }
    }

    // -----------------------------------------------------------------------
    // moveDocument
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("moveDocument")
    class MoveDocument {

        @Test
        @DisplayName("should move document when execute privilege granted")
        void shouldMoveDocument_whenExecutePrivilegeGranted(@TempDir Path tempDir) throws IOException {
            grantEdocExecutePrivilege();
            Path fromDirectory = Files.createDirectory(tempDir.resolve("from"));
            Path toDirectory = Files.createDirectory(tempDir.resolve("to"));
            Path source = fromDirectory.resolve("test.pdf");
            Files.writeString(source, "pdf content");
            Document doc = createTestDocument(1, "test.pdf");

            manager.moveDocument(loggedInInfo, doc, fromDirectory.toString(), toDirectory.toString());

            assertThat(source).doesNotExist();
            assertThat(toDirectory.resolve("test.pdf")).exists();
            assertThat(Files.readString(toDirectory.resolve("test.pdf"))).isEqualTo("pdf content");
        }

        @Test
        @DisplayName("should throw RuntimeException when execute privilege denied")
        void shouldThrowException_whenExecutePrivilegeDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_edoc"), eq("x"), eq("")))
                    .thenReturn(false);

            Document doc = createTestDocument(1, "test.pdf");

            assertThatThrownBy(() -> manager.moveDocument(loggedInInfo, doc, "/from", "/to"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Access Denied _edoc");
        }
    }

    // -----------------------------------------------------------------------
    // renderDocument (by documentId string)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("renderDocument security")
    class RenderDocumentSecurity {

        @Test
        @DisplayName("should refuse an attached document before rendering when denied")
        void shouldRefuseBeforeRendering_whenAttachedDocumentReadIsDenied() {
            denyDocumentsReadPrivilege();
            EDoc document = mock(EDoc.class);

            assertThatThrownBy(() -> manager.renderDocument(loggedInInfo, document))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage("Access Denied");
            verifyNoInteractions(document);
        }

        @Test
        @DisplayName("should throw RuntimeException when documents read privilege denied for render")
        void shouldThrowException_whenRenderPrivilegeDenied() {
            denyDocumentsReadPrivilege();

            assertThatThrownBy(() -> manager.renderDocument(loggedInInfo, "42"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("Access Denied");
        }
    }
}
