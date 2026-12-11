/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.DocumentManagerImpl;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosSoapTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import jakarta.xml.ws.BindingProvider;
import java.io.IOException;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.apache.cxf.message.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;

/**
 * The three bulk {@link DocumentWs} operations over the real CXF pipeline. A request without the
 * {@code X-Carlos-Document-List-Profile} header is an unmodified client and must receive what it
 * always received: file content inline. The header only adds opt-in behaviour.
 */
@Tag("unit")
class DocumentListContentEndpointTest extends CarlosSoapTestBase {
    @Mock private DocumentManager documents;
    @Mock private PatientConsentManager consent;
    private io.github.carlos_emr.carlos.commn.dao.DocumentDao metadata;
    @Override protected Object getServiceBean() {
        var service = new DocumentWs();
        injectDependency(service, "documentManager", documents);
        injectDependency(service, "patientConsentManager", consent);
        return service;
    }
    @Override protected Class<?> getServiceInterface() { return DocumentWs.class; }
    @BeforeEach void dependencies() {
        registerMock(DocumentManager.class, documents);
        metadata = unfiledDocumentFixtures();
    }

    /** A stored document whose file cannot be read; the failure message stands in for a private filename. */
    private Document row(int id) throws IOException {
        Document result = spy(new Document(id)); result.setDocdesc("Retained metadata");
        when(metadata.find(id)).thenReturn(result);
        doThrow(new IOException("PRIVATE_patient_report.pdf")).when(result).getDocumentFileContentsAsBytes();
        return result;
    }
    private Document readable(int id, byte... content) throws IOException {
        Document result = row(id); doReturn(content).when(result).getDocumentFileContentsAsBytes(); return result;
    }
    private DocumentWs proxy(String... profile) {
        DocumentWs proxy = createClient(DocumentWs.class);
        if (profile.length > 0) ((BindingProvider) proxy).getRequestContext()
                .put(Message.PROTOCOL_HEADERS, Map.of(DocumentListProfile.HEADER, List.of(profile)));
        return proxy;
    }
    @SuppressWarnings("unchecked")
    private static List<String> responseHeader(DocumentWs proxy, String name) {
        var headers = (Map<String, List<String>>) ((BindingProvider) proxy).getResponseContext().get(Message.PROTOCOL_HEADERS);
        for (var header : headers.entrySet()) if (name.equalsIgnoreCase(header.getKey())) return header.getValue();
        return null;
    }
    private void stubPages(List<Document> page) {
        when(documents.getDocumentsUpdateAfterDateForSync(any(), any(), anyInt(), any()))
                .thenAnswer(call -> call.<Function<List<Document>, List<Document>>>getArgument(3).apply(page));
        when(documents.getDocumentsByProgramProviderDemographicDateForSync(any(), any(), any(), any(), any(),
                anyInt(), any())).thenAnswer(call -> call.<Function<List<Document>, List<Document>>>getArgument(6).apply(page));
        when(documents.getDocumentsByDemographicIdUpdateAfterDate(any(), any(), any())).thenReturn(page);
    }
    /** Every bulk operation, so a profile cannot be right for one and wrong for another. */
    private static List<Function<DocumentWs, DocumentTransfer[]>> bulkOperations() {
        return List.of(proxy -> proxy.getDocumentsUpdateAfterDate(new Date(), 2),
                proxy -> proxy.getDocumentsByProgramProviderDemographicDate(1, "p", 42, Calendar.getInstance(), 2),
                proxy -> proxy.getDocumentsByDemographicIdAfter(Calendar.getInstance(), 42));
    }

    @Test void shouldReturnFileContentsInline_forHeaderlessCallsOnEveryBulkOperation() throws Exception {
        stubPages(List.of(readable(1, (byte) 1, (byte) 2, (byte) 3), readable(2, (byte) 4, (byte) 5)));
        for (var operation : bulkOperations()) {
            DocumentWs proxy = proxy();
            DocumentTransfer[] page = operation.apply(proxy);
            assertThat(page).extracting(DocumentTransfer::getDocumentNo).containsExactly(1, 2);
            assertThat(page[0].getFileContents()).containsExactly(1, 2, 3);
            assertThat(page[1].getFileContents()).containsExactly(4, 5);
            assertThat(page).allSatisfy(row -> assertThat(row.getDocdesc()).isEqualTo("Retained metadata"));
            // Nothing was selected, so nothing is acknowledged.
            assertThat(responseHeader(proxy, DocumentListProfile.HEADER)).isNull();
        }
    }
    @Test void shouldLeaveAnUnreadableDocumentOut_forHeaderlessCallsAsBefore() throws Exception {
        stubPages(List.of(readable(1, (byte) 1), row(2), readable(3, (byte) 3)));
        try (LogCapture log = LogCapture.forLogger(DocumentTransfer.class)) {
            for (var operation : bulkOperations()) {
                DocumentTransfer[] page = operation.apply(proxy());
                // The published behaviour: no fault for the page, the unreadable item is absent.
                assertThat(page).extracting(DocumentTransfer::getDocumentNo).containsExactly(1, 3);
                assertThat(page[0].getFileContents()).containsExactly(1);
                assertThat(page[1].getFileContents()).containsExactly(3);
            }
            // An operator can find the document; the private filename in the failure is not written.
            assertThat(log.messages()).hasSize(3).allSatisfy(message ->
                    assertThat(message).contains("documentNo=2").doesNotContain("PRIVATE"));
        }
    }
    @Test void shouldReturnEveryMetadataRow_whenTheMetadataProfileIsExplicit() throws Exception {
        Document first = row(1), second = row(2); stubPages(List.of(first, second));
        for (var operation : bulkOperations()) {
            DocumentWs proxy = proxy("metadata");
            DocumentTransfer[] page = operation.apply(proxy);
            assertThat(page).extracting(DocumentTransfer::getDocumentNo).containsExactly(1, 2);
            assertThat(page).allSatisfy(row -> {
                assertThat(row.getFileContents()).isNull(); assertThat(row.getDocdesc()).isEqualTo("Retained metadata");
            });
            assertThat(responseHeader(proxy, DocumentListProfile.HEADER)).containsExactly("metadata");
        }
        verify(first, never()).getDocumentFileContentsAsBytes(); verify(second, never()).getDocumentFileContentsAsBytes();
    }
    @Test void shouldRetainInlineBytes_whenLegacyProfileIsExplicit() throws Exception {
        stubPages(List.of(readable(1, (byte) 1, (byte) 2, (byte) 3), readable(2, (byte) 4, (byte) 5)));
        DocumentWs proxy = proxy("legacy-inline");
        DocumentTransfer[] page = proxy.getDocumentsUpdateAfterDate(new Date(),2);
        assertThat(page).hasSize(2); assertThat(page[0].getFileContents()).containsExactly(1,2,3);
        assertThat(page[1].getFileContents()).containsExactly(4,5);
        assertThat(responseHeader(proxy, DocumentListProfile.HEADER)).containsExactly("legacy-inline");
    }
    @Test void shouldFaultTheWholePage_whenTheExplicitLegacyProfileMeetsAnUnreadableDocument() throws Exception {
        Document first = readable(1, (byte) 1), second = row(2); stubPages(List.of(first,second));
        assertThatThrownBy(() -> proxy("legacy-inline").getDocumentsUpdateAfterDate(new Date(),2))
                .hasMessageContaining("Document content could not be read").hasMessageNotContaining("PRIVATE");
        verify(second).getDocumentFileContentsAsBytes();
    }
    @Test void shouldFaultSingleDocumentRead_withoutExposingTheFilename() throws Exception {
        Document unreadable = row(1);
        when(documents.getDocument(any(),eq(1))).thenReturn(unreadable);
        assertThatThrownBy(() -> proxy().getDocument(1)).hasMessageContaining("Document content could not be read")
                .hasMessageNotContaining("PRIVATE");
    }
    @Test void shouldFaultInsteadOfReturningAnIncompletePage_whenQueuePolicyIsUnavailable() throws Exception {
        Document stored = readable(1, (byte) 1);
        stubPages(List.of(stored));
        QueueDocumentLink queue = new QueueDocumentLink();
        queue.setDocId(1);
        queue.setQueueId(27);
        queue.setStatus("A");
        when(SpringUtils.getBean(QueueDocumentLinkDao.class).findQueueLinksByDocumentIds(List.of(1)))
                .thenReturn(List.of(queue));
        when(SpringUtils.getBean(SecurityInfoManager.class)
                .hasPrivilegeReadOnlyOrThrow(mockLoggedInInfo, "_queue.27", "r", null))
                .thenThrow(new IllegalStateException("Queue policy backend unavailable"));

        assertThatThrownBy(() -> proxy("metadata").getDocumentsUpdateAfterDate(new Date(), 2))
                .hasMessageContaining("Document access could not be verified")
                .hasMessageNotContaining("Queue policy backend");
        verify(stored, never()).getDocumentFileContentsAsBytes();
    }

    @Test void shouldReturnOnlyConsentedDocuments_throughThePatientSoapRead() throws Exception {
        var manager = new DocumentManagerImpl();
        injectDependency(manager, "patientConsentManager", consent);
        injectDependency(manager, "documentDao", metadata);
        when(documents.getDocumentsByDemographicIdUpdateAfterDate(any(), any(), any()))
                .thenAnswer(call -> manager.getDocumentsByDemographicIdUpdateAfterDate(
                        call.getArgument(0), call.getArgument(1), call.getArgument(2)));
        when(consent.permitsPatientRead(mockLoggedInInfo, 42)).thenReturn(true);
        var stored = readable(71, (byte) 1);
        when(metadata.findByDemographicUpdateAfterDate(eq(42), any())).thenReturn(List.of(stored));

        var client = proxy();
        assertThat(client.getDocumentsByDemographicIdAfter(Calendar.getInstance(), 42)).hasSize(1);
        // CXF unmarshals a SOAP response without repeated document elements as null.
        assertThat(client.getDocumentsByDemographicIdAfter(Calendar.getInstance(), 43)).isNull();
        verify(consent).permitsPatientRead(mockLoggedInInfo, 43);
        verify(metadata, never()).findByDemographicUpdateAfterDate(eq(43), any());
    }

    @Test void shouldCheckEveryFiledOrRoutedPatientBeforeReadingSoapDocumentContent() throws Exception {
        var links = SpringUtils.getBean(CtlDocumentDao.class);
        var routes = SpringUtils.getBean(PatientLabRoutingDao.class);
        var owned = new CtlDocument();
        owned.setId(new CtlDocumentPK("demographic", 42, 71));
        var shared = new CtlDocument();
        shared.setId(new CtlDocumentPK("demographic", 42, 72));
        var restrictedRoute = new PatientLabRouting();
        restrictedRoute.setLabNo(72);
        restrictedRoute.setDemographicNo(43);

        var permitted = readable(71, (byte) 1);
        var restricted = readable(72, (byte) 2);
        var unfiled = readable(73, (byte) 3);
        stubPages(List.of(permitted, restricted, unfiled));
        when(links.findDemographicLinksByDocumentNos(List.of(71, 72, 73))).thenReturn(List.of(owned, shared));
        when(routes.findDocRoutesByDocumentNos(List.of(71, 72, 73))).thenReturn(List.of(restrictedRoute));
        when(links.findByDocumentNoAndModule(71, "demographic")).thenReturn(List.of(owned));
        when(links.findByDocumentNoAndModule(72, "demographic")).thenReturn(List.of(shared));
        when(routes.findDocByDemographic(72)).thenReturn(List.of(restrictedRoute));
        when(routes.findByLabNoAndLabType(72, "DOC")).thenReturn(List.of(restrictedRoute));
        when(consent.permitsPatientRead(mockLoggedInInfo, 42)).thenReturn(true);
        when(documents.getDocument(mockLoggedInInfo, 71)).thenReturn(permitted);
        when(documents.getDocument(mockLoggedInInfo, 73)).thenReturn(unfiled);

        var client = proxy();
        for (var operation : bulkOperations()) {
            assertThat(operation.apply(client)).extracting(DocumentTransfer::getDocumentNo).containsExactly(71, 73);
            assertThat(operation.apply(proxy("metadata"))).extracting(DocumentTransfer::getDocumentNo).containsExactly(71, 73);
        }
        assertThat(client.getDocument(71).getFileContents()).containsExactly(1);
        assertThat(client.getDocument(73).getFileContents()).containsExactly(3);
        assertThatThrownBy(() -> client.getDocument(72)).hasMessageContaining("Document read access is required");
        verify(documents, never()).getDocument(any(), eq(72));
        verify(restricted, never()).getDocumentFileContentsAsBytes();
    }

    @Test void shouldWriteDenialAuditInAnIndependentTransaction() {
        var noEdocAccess = mock(SecurityInfoManager.class);
        DocumentWs service = new DocumentWs() {
            @Override protected LoggedInInfo getLoggedInInfo() { return mockLoggedInInfo; }
            @Override protected SecurityInfoManager getSecurityInfoManager() { return noEdocAccess; }
        };
        assertThatThrownBy(() -> service.getDocumentsUpdateAfterDate(new Date(), 2))
                .isInstanceOf(SecurityException.class);
        logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(mockLoggedInInfo,
                "ws.accessDenied", "object=_edoc privilege=r"));
    }

    @Test void shouldRejectInvalidAndDuplicateProfiles_beforeQueryingDocuments() {
        for (String value : List.of("", "unknown", "metadata,legacy-inline")) {
            assertThatThrownBy(() -> proxy(value).getDocumentsUpdateAfterDate(new Date(),2))
                    .hasMessageContaining("Unsupported document list profile");
        }
        assertThatThrownBy(() -> proxy("metadata","legacy-inline").getDocumentsUpdateAfterDate(new Date(),2))
                .hasMessageContaining("Unsupported document list profile");
        verifyNoInteractions(documents);
    }
}
