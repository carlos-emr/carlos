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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.viewmodel.SplitViewModel;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link ViewSplit2Action}, {@link SplitViewModel}, and the
 * scriptlet-free {@code Split.jsp} / {@code Splitclose.jsp} templates.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("ViewSplit2Action and Split JSP unit tests")
class ViewSplit2ActionUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path documentDir;

    private SecurityInfoManager securityInfoManager;
    private DocumentDao documentDao;
    private CtlDocumentDao ctlDocumentDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private QueueDocumentLinkDao queueDocumentLinkDao;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private String originalDocDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        documentDao = mock(DocumentDao.class);
        ctlDocumentDao = mock(CtlDocumentDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        queueDocumentLinkDao = mock(QueueDocumentLinkDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DocumentDao.class, documentDao);
        registerMock(CtlDocumentDao.class, ctlDocumentDao);
        registerMock(PatientLabRoutingDao.class, patientLabRoutingDao);
        registerMock(QueueDocumentLinkDao.class, queueDocumentLinkDao);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(ctlDocumentDao.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(patientLabRoutingDao.findDocByDemographic(42)).thenReturn(List.of());
        when(queueDocumentLinkDao.getQueueFromDocument(42)).thenReturn(List.of());

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);

        originalDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (originalDocDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocDir);
        }
    }

    @Test
    void shouldReject_whenLabReadPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)).thenReturn(false);
        request.setParameter("document", "42");

        ViewSplit2Action action = new ViewSplit2Action();
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
    }

    @Test
    void shouldReturn400_whenDocumentParameterNonPositiveOrMalformed() {
        request.setParameter("document", "0");
        assertThat(new ViewSplit2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("document", "abc");
        assertThat(new ViewSplit2Action().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldPopulateSplitViewModelWithRevision_whenDocumentAndPdfExist() throws Exception {
        Path pdf = documentDir.resolve("sample.pdf");
        Files.write(pdf, "%PDF-1.4\n%body\n".getBytes(StandardCharsets.UTF_8));
        String expectedRevision = StoredDocumentRevision.sha256(pdf);

        Document doc = new Document();
        doc.setDocfilename("sample.pdf");
        doc.setNumberofpages(4);
        when(documentDao.find(42)).thenReturn(doc);

        request.setParameter("document", "42");
        request.setParameter("queueID", "3");
        request.setParameter("demoName", "Doe, Jane");

        String result = new ViewSplit2Action().execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        SplitViewModel vm = (SplitViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm).isNotNull();
        assertThat(vm.getDocumentId()).isEqualTo("42");
        assertThat(vm.getPageCount()).isEqualTo(4);
        assertThat(vm.getSplitSourceRevision()).isEqualTo(expectedRevision);
        assertThat(vm.getQueueID()).isEqualTo("3");
        assertThat(vm.getDemoName()).isEqualTo("Doe, Jane");
    }

    @Test
    void shouldPopulateEmptyRevisionGracefully_whenDocFilenameNullOrFileUnreadable() {
        when(documentDao.find(42)).thenReturn(null);
        request.setParameter("document", "42");
        assertThatThrownBy(() -> new ViewSplit2Action().execute())
                .isInstanceOf(SecurityException.class);

        Document nullFields = new Document();
        when(documentDao.find(42)).thenReturn(nullFields);
        String result = new ViewSplit2Action().execute();
        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        SplitViewModel vm = (SplitViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vm.getPageCount()).isZero();
        assertThat(vm.getSplitSourceRevision()).isEmpty();

        Document unreadable = new Document();
        unreadable.setDocfilename("missing-file.pdf");
        unreadable.setNumberofpages(2);
        when(documentDao.find(42)).thenReturn(unreadable);

        assertThat(new ViewSplit2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        SplitViewModel vmMissingFile = (SplitViewModel) request.getAttribute(ViewSplit2Action.VIEW_MODEL_ATTRIBUTE);
        assertThat(vmMissingFile.getPageCount()).isEqualTo(2);
        assertThat(vmMissingFile.getSplitSourceRevision()).isEmpty();
    }

    @Test
    void shouldContainZeroRawScriptletsAndPreserveRequiredDomContract_inSplitJsps() throws Exception {
        String splitJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Split.jsp"));
        String splitCloseJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/oscarMDS/Splitclose.jsp"));

        assertThat(splitJsp).doesNotContain("<%=");
        assertThat(splitJsp).doesNotContain("<% ");
        assertThat(splitJsp).doesNotContain("${param.");
        assertThat(splitJsp).contains("id=\"buildercontainer\"");
        assertThat(splitJsp).contains("id=\"pickertoolscontainer\"");
        assertThat(splitJsp).contains("id=\"mastercontainer\"");
        assertThat(splitJsp).contains("id=\"splitSourceRevision\"");
        assertThat(splitJsp).contains("csrf:tokenname");
        assertThat(splitJsp).contains("csrf:tokenvalue");
        assertThat(splitJsp.indexOf("id=\"buildercontainer\""))
                .isLessThan(splitJsp.indexOf("id=\"pickertoolscontainer\""));

        assertThat(splitCloseJsp).doesNotContain("<%=");
        assertThat(splitCloseJsp).doesNotContain("<% ");
        assertThat(splitCloseJsp).contains("window.self.close()");
    }
}
