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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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

/**
 * Clean-room unit tests for {@link ViewOnMohReport2Action} and {@link OnMohReportViewModelAssembler}.
 *
 * @since 2026-12-18
 */
@DisplayName("ViewOnMohReport2Action Unit Tests")
@Tag("unit")
class ViewOnMohReport2ActionUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path tempDir;

    private Path inboxDir;
    private Path archiveDir;
    private String origInbox;
    private String origArchive;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private ViewOnMohReport2Action action;

    @BeforeEach
    void setUp() throws Exception {
        inboxDir = Files.createDirectory(tempDir.resolve("inbox"));
        archiveDir = Files.createDirectory(tempDir.resolve("archive"));
        CarlosProperties props = CarlosProperties.getInstance();
        origInbox = props.getProperty("ONEDT_INBOX");
        origArchive = props.getProperty("ONEDT_ARCHIVE");
        props.setProperty("ONEDT_INBOX", inboxDir.toString());
        props.setProperty("ONEDT_ARCHIVE", archiveDir.toString());

        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        action = new ViewOnMohReport2Action(securityInfoManager, new OnMohReportViewModelAssembler());
    }

    @AfterEach
    void tearDown() {
        restoreProperty("ONEDT_INBOX", origInbox);
        restoreProperty("ONEDT_ARCHIVE", origArchive);
    }

    @Test
    void shouldRejectWithoutAdminBillingWritePrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    void shouldPreferFilenameRequestAttributeAndSelectOuStylesheet() throws Exception {
        Files.writeString(inboxDir.resolve("L1OU1234.XML"), "<REPORT>outside-use</REPORT>", StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/billingLreport");
        request.setAttribute("filename", "L1OU1234.XML");
        request.setParameter("filename", "L1ES9999.XML");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        OnMohReportViewModel model = (OnMohReportViewModel) request.getAttribute("lreportModel");
        assertThat(model.getFilename()).isEqualTo("L1OU1234.XML");
        assertThat(model.getXslName()).isEqualTo("OU");
        assertThat(model.getFileContents()).isEqualTo("<REPORT>outside-use</REPORT>");
        assertThat(request.getAttribute("readError")).isNull();
    }

    @Test
    void shouldReadFromArchiveFolderAndDefaultToEsStylesheet() throws Exception {
        Files.writeString(archiveDir.resolve("L1ES5555.XML"), "<REPORT>es-data</REPORT>", StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("filename", "L1ES5555.XML");
        request.setParameter("folder", "ARCHIVE");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        OnMohReportViewModel model = (OnMohReportViewModel) request.getAttribute("lreportModel");
        assertThat(model.getXslName()).isEqualTo("ES");
        assertThat(model.getFileContents()).isEqualTo("<REPORT>es-data</REPORT>");
    }

    @Test
    void shouldReturnHttp400WithoutModelOnPathTraversalFilename() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("filename", "../secret.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid report filename.");
        assertThat(request.getAttribute("lreportModel")).isNull();
        assertThat(request.getAttribute("readError")).isNull();
    }

    @Test
    void shouldSetFixedReadErrorBannerWhenSelectedFileCannotBeRead() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("filename", ".hidden.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        OnMohReportViewModel model = (OnMohReportViewModel) request.getAttribute("lreportModel");
        assertThat(model.getFileContents()).isEmpty();
        assertThat(request.getAttribute("readError"))
                .isEqualTo("Could not read selected MOH response file.");
    }

    private String executeAction(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            return action.execute();
        }
    }

    private static void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
