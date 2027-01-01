/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.lab.service.MrpDeliveryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.pageUtil.InboxReportController;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Clean-room unit tests for {@link SplitViewerViewModelAssembler}, {@link SplitViewerViewModel},
 * and the scriptlet-free {@code Split.jsp} view contracts.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Batch 6a Split Viewer ViewModel and JSP Contract Tests")
class SplitViewerViewModelUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private String prevDocDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        documentDao = createAndRegisterMock(DocumentDao.class);
        CtlDocumentDao ctlDocumentDao = createAndRegisterMock(CtlDocumentDao.class);
        PatientLabRoutingDao patientLabRoutingDao = createAndRegisterMock(PatientLabRoutingDao.class);
        QueueDocumentLinkDao queueDocumentLinkDao = createAndRegisterMock(QueueDocumentLinkDao.class);

        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());

        request = new MockHttpServletRequest("GET", "/oscarMDS/ViewSplit");
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
    }

    @AfterEach
    void tearDown() {
        if (prevDocDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    @Test
    void shouldNormalizeNullStringsAndNegativePageCount_inSplitViewerViewModel() {
        SplitViewerViewModel vm = new SplitViewerViewModel(null, -5, null, null, null);

        assertThat(vm.documentId()).isEmpty();
        assertThat(vm.pageCount()).isZero();
        assertThat(vm.splitSourceRevision()).isEmpty();
        assertThat(vm.queueID()).isEmpty();
        assertThat(vm.demoName()).isEmpty();
    }

    @Test
    void shouldPopulateSplitViewModelWithRevisionHash_whenDocumentFileExists(@TempDir Path docDir) throws Exception {
        Path pdfFile = docDir.resolve("sample_split_42.pdf");
        Files.write(pdfFile, "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.ISO_8859_1));
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("r"), isNull())).thenReturn(true);

        Document doc = new Document();
        doc.setStatus('A');
        doc.setNumberofpages(4);
        doc.setDocfilename("sample_split_42.pdf");
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("document", "42");
        request.setParameter("queueID", "3");
        request.setParameter("demoName", "FAKE, Patient");

        InboxReportController action = new InboxReportController(securityInfoManager,
                new SplitViewerViewModelAssembler(documentDao), mock(MrpDeliveryService.class),
                mock(SelectProviderAltViewModelAssembler.class));
        assertThat(PageRequests.answer(action, "showSplit", securityInfoManager, request, response))
                .isEqualTo("oscarMDS/Split");

        SplitViewerViewModel vm = (SplitViewerViewModel) request.getAttribute("splitViewModel");
        assertThat(vm).isNotNull();
        assertThat(vm.documentId()).isEqualTo("42");
        assertThat(vm.pageCount()).isEqualTo(4);
        assertThat(vm.splitSourceRevision()).matches("^[0-9a-f]{64}$");
        assertThat(vm.queueID()).isEqualTo("3");
        assertThat(vm.demoName()).isEqualTo("FAKE, Patient");
    }

    @Test
    void shouldOfferNoPages_whenDocumentWasDeletedOrIsUnknown() {
        Document deleted = new Document();
        deleted.setStatus('D');
        deleted.setNumberofpages(4);
        deleted.setDocfilename("sample_split_42.pdf");
        when(documentDao.find(42)).thenReturn(deleted);
        SplitViewerViewModelAssembler assembler = new SplitViewerViewModelAssembler(documentDao);

        SplitViewerViewModel nothing = new SplitViewerViewModel("42", 0, "", "3", "FAKE, Patient");
        assertThat(assembler.assemble(42, "3", "FAKE, Patient")).isEqualTo(nothing);
        when(documentDao.find(42)).thenReturn(null);
        assertThat(assembler.assemble(42, "3", "FAKE, Patient")).isEqualTo(nothing);
    }

    @Test
    void shouldShowPagesWithoutRevision_whenFileOfTheDocumentIsGone(@TempDir Path docDir) {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Document document = new Document();
        document.setStatus('A');
        document.setNumberofpages(4);
        document.setDocfilename("not-there.pdf");
        when(documentDao.find(42)).thenReturn(document);

        assertThat(new SplitViewerViewModelAssembler(documentDao).assemble(42, null, null))
                .isEqualTo(new SplitViewerViewModel("42", 4, "", "", ""));
    }

    @Test
    void shouldRenderSplitJspWithZeroScriptletsSemanticWorkspaceAndPreservedContracts() throws Exception {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp"));
        String stripped = jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("<%@", "");

        assertThat(stripped).doesNotContain("<%");
        assertThat(jsp).doesNotContain("jquery.rotate");
        assertThat(jsp).doesNotContain("images/icons/");
        assertThat(jsp).contains("id=\"carlos-split-workspace\"");
        assertThat(jsp).contains("data-document-id=");
        assertThat(jsp).contains("data-queue-id=");
        assertThat(jsp).contains("data-patient-name=");
        assertThat(jsp).contains("id=\"carlos-split-target-pane\"");
        assertThat(jsp).contains("id=\"carlos-split-target-viewport\"");
        assertThat(jsp).contains("id=\"carlos-split-toolbar\"");
        assertThat(jsp).contains("id=\"carlos-split-toolbar-list\"");
        assertThat(jsp).contains("id=\"carlos-split-close\"");
        assertThat(jsp).contains("id=\"carlos-split-source-pane\"");
        assertThat(jsp).contains("id=\"carlos-split-source-viewport\"");
        assertThat(jsp).contains("id=\"builder\"");
        assertThat(jsp).contains("id=\"picker\"");
        assertThat(jsp).contains("id=\"tool_add\"");
        assertThat(jsp).contains("id=\"tool_remove\"");
        assertThat(jsp).contains("id=\"tool_rotate\"");
        assertThat(jsp).contains("id=\"tool_savecontinue\"");
        assertThat(jsp).contains("id=\"splitSourceRevision\"");
        assertThat(jsp).contains("documentMutation.sourceUnavailable");
        assertThat(jsp).contains("csrf:tokenname");
        assertThat(jsp).contains("documentImageLoader.js");
    }
}
