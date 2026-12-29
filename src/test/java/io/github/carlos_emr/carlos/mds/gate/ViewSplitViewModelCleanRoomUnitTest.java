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
package io.github.carlos_emr.carlos.mds.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Clean-room unit tests for {@link ViewSplitController}, {@link SplitViewerViewModel},
 * and the scriptlet-free {@code Split.jsp} view contracts.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Batch 6a Split Viewer ViewModel and JSP Contract Tests")
class ViewSplitViewModelCleanRoomUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletContextMock;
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

        servletContextMock = mockStatic(CurrentRequest.class);
        servletContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
    }

    @AfterEach
    void tearDown() {
        if (servletContextMock != null) {
            servletContextMock.close();
        }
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

        ViewSplitController action = new ViewSplitController(securityInfoManager, documentDao);
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);

        SplitViewerViewModel vm = (SplitViewerViewModel) request.getAttribute(ViewSplitController.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm).isNotNull();
        assertThat(vm.documentId()).isEqualTo("42");
        assertThat(vm.pageCount()).isEqualTo(4);
        assertThat(vm.splitSourceRevision()).matches("^[0-9a-f]{64}$");
        assertThat(vm.queueID()).isEqualTo("3");
        assertThat(vm.demoName()).isEqualTo("FAKE, Patient");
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
