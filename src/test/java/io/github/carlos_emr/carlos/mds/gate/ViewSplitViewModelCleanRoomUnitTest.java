/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.mds.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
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
 * Clean-room unit tests for {@link ViewSplit2Action} ViewModel population and
 * scriptlet-free {@code Split.jsp} / {@code Splitclose.jsp} / {@code sorter.js} contracts.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("Batch 6a ViewSplit2Action ViewModel and split assets tests")
class ViewSplitViewModelCleanRoomUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletContextMock;
    private String prevDocDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, mock(CtlDocumentDao.class));
        registerMock(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class));
        registerMock(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class));

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);

        servletContextMock = mockStatic(ServletActionContext.class);
        servletContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletContextMock.when(ServletActionContext::getResponse).thenReturn(response);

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
    void shouldPopulateSplitViewModelWithRevision_whenDocumentActiveAndPresentOnDisk(@TempDir Path docDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Path file = docDir.resolve("sample.pdf");
        Files.writeString(file, "%PDF-1.4\n%%EOF\n", StandardCharsets.ISO_8859_1);
        String expectedSha = StoredDocumentRevision.sha256(file);

        Document doc = new Document();
        doc.setDocumentNo(42);
        doc.setStatus('A');
        doc.setNumberofpages(4);
        doc.setDocfilename("sample.pdf");
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("document", "42");
        request.setParameter("queueID", "3");
        request.setParameter("demoName", "Test, Patient");

        ViewSplit2Action action = new ViewSplit2Action();
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        SplitViewerViewModel vm = (SplitViewerViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm).isNotNull();
        assertThat(vm.documentId()).isEqualTo("42");
        assertThat(vm.pageCount()).isEqualTo(4);
        assertThat(vm.splitSourceRevision()).isEqualTo(expectedSha);
        assertThat(vm.queueID()).isEqualTo("3");
        assertThat(vm.demoName()).isEqualTo("Test, Patient");
    }

    @Test
    void shouldTreatDeletedDocumentAsUnavailable_withZeroPagesAndEmptyRevision() {
        Document deleted = new Document();
        deleted.setDocumentNo(42);
        deleted.setStatus('D');
        deleted.setNumberofpages(5);
        deleted.setDocfilename("deleted.pdf");
        when(documentDao.find(42)).thenReturn(deleted);

        request.setParameter("document", "42");
        ViewSplit2Action action = new ViewSplit2Action();
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        SplitViewerViewModel vm = (SplitViewerViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm.pageCount()).isZero();
        assertThat(vm.splitSourceRevision()).isEmpty();
        assertThat(vm.queueID()).isEmpty();
        assertThat(vm.demoName()).isEmpty();
    }

    @Test
    void shouldHandleMissingFileGracefully_returningEmptySourceRevision(@TempDir Path docDir) {
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        Document doc = new Document();
        doc.setDocumentNo(42);
        doc.setStatus('A');
        doc.setNumberofpages(2);
        doc.setDocfilename("missing.pdf");
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("document", "42");
        ViewSplit2Action action = new ViewSplit2Action();
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        SplitViewerViewModel vm = (SplitViewerViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm.pageCount()).isEqualTo(2);
        assertThat(vm.splitSourceRevision()).isEmpty();
    }

    @Test
    void shouldSatisfySplitJspAndSorterCleanRoomAssetContracts() throws Exception {
        String splitJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp"));
        String splitCloseJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Splitclose.jsp"));
        String sorterJs = Files.readString(Path.of("src/main/webapp/share/javascript/sorter.js"));
        String sorterCss = Files.readString(Path.of("src/main/webapp/share/css/sorter.css"));

        for (String jsp : List.of(splitJsp, splitCloseJsp)) {
            assertThat(jsp).doesNotContain("<%=");
            assertThat(jsp).doesNotContain("<%!");
            assertThat(jsp.replaceAll("(?s)<%--.*?--%>", "").replaceAll("<%@", "")).doesNotContain("<%");
        }

        // Verify exact structural nesting: #mastercontainer > #buildercontainer > #pickertoolscontainer
        int masterIdx = splitJsp.indexOf("id=\"mastercontainer\"");
        int builderIdx = splitJsp.indexOf("id=\"buildercontainer\"");
        int toolsIdx = splitJsp.indexOf("id=\"pickertoolscontainer\"");
        int pickerIdx = splitJsp.indexOf("id=\"pickercontainer\"");
        assertThat(masterIdx).isPositive().isLessThan(builderIdx);
        assertThat(builderIdx).isLessThan(toolsIdx);
        assertThat(toolsIdx).isLessThan(pickerIdx);

        for (String asset : List.of(splitJsp, splitCloseJsp, sorterJs, sorterCss)) {
            assertThat(asset).doesNotContain("jquery.rotate");
            assertThat(asset).doesNotContain("images/icons/");
            assertThat(asset).doesNotContain("DMSLoader.gif");
            assertThat(asset).doesNotContain("loader.gif");
        }

        assertThat(sorterJs).contains("CarlosDocumentImages.retain");
        assertThat(sorterJs).contains("CarlosDocumentMutation");
        assertThat(sorterJs).contains("canvas.angle");
        assertThat(sorterJs).contains("window.popup");
        assertThat(sorterJs).doesNotContain("innerHTML");
    }
}
