/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.documentManager.DocumentPagePictureService;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Document 42 and the controllers that read it. The signed-in provider 999998 may read documents, but not of a patient. */
abstract class StoredDocumentReadTestBase extends CarlosUnitTestBase {

    protected final DocumentDao documents = mock(DocumentDao.class);
    protected final CtlDocumentDao owners = mock(CtlDocumentDao.class);
    protected final PatientLabRoutingDao routes = mock(PatientLabRoutingDao.class);
    protected final QueueDocumentLinkDao queues = mock(QueueDocumentLinkDao.class);
    protected final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    protected final DocumentPagePictureService pictures = mock(DocumentPagePictureService.class);

    @TempDir
    protected Path directory;
    private String directoryBefore;

    @BeforeEach
    void storeDocuments() {
        directoryBefore = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        registerMock(DocumentDao.class, documents);
        registerMock(CtlDocumentDao.class, owners);
        registerMock(PatientLabRoutingDao.class, routes);
        registerMock(QueueDocumentLinkDao.class, queues);
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));
        registerMock(SecurityInfoManager.class, rights);
        when(documents.find(42)).thenReturn(new Document());
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void restoreDirectory() {
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directoryBefore);
        }
    }

    protected void letTheUserReadDocumentsOf(int... patients) {
        for (int patient : patients) {
            when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), eq(String.valueOf(patient)))).thenReturn(true);
            when(rights.isAllowedAccessToPatientRecord(any(), eq(patient))).thenReturn(true);
        }
    }

    protected void letTheUserFindDocumentsOf(int patient) {
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), nullable(String.class))).thenReturn(true);
        when(rights.hasPrivilegeReadOnly(any(), eq("_edoc"), eq("r"), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> call.getArgument(1, Integer.class) == patient);
    }

    /** Files the document under these patients. */
    protected void fileUnder(int documentNo, int... patients) {
        List<CtlDocument> links = IntStream.of(patients).mapToObj(patient -> link("demographic", patient, documentNo)).toList();
        when(owners.findByDocumentNoAndModule(documentNo, "demographic")).thenReturn(links);
        when(owners.getCtrlDocument(documentNo)).thenReturn(links.getFirst());
    }

    protected static CtlDocument link(String module, int owner, int documentNo) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK(module, owner, documentNo));
        return link;
    }

    /** The document is in the inbox under this patient, and not in the chart yet. */
    protected void routeTo(int patient) {
        PatientLabRouting route = new PatientLabRouting();
        route.setDemographicNo(patient);
        route.setLabType("DOC");
        when(routes.findDocByDemographic(42)).thenReturn(List.of(route));
    }

    /** @param parameters names and values by turns */
    protected MockHttpServletResponse get(String address, String... parameters) throws Exception {
        try (PageServletFixture pages = pages(address)) {
            return pages.send(request(pages, address, parameters));
        }
    }

    protected PageServletFixture pages(String address) {
        return address.contains("Page") || address.contains("Display") || address.endsWith("ManageDocument")
                ? PageServletFixture.with(rights, DocumentDisplayController.class,
                        () -> new DocumentDisplayController(documents, owners, pictures, rights))
                : PageServletFixture.with(rights, DocumentInformationController.class,
                        () -> new DocumentInformationController(documents, rights));
    }

    protected static MockHttpServletRequest request(PageServletFixture pages, String address, String... parameters) {
        MockHttpServletRequest request = pages.signedIn("GET", "/documentManager/" + address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }
}
