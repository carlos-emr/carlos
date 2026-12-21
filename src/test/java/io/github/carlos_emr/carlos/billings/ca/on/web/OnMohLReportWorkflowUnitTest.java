/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohLReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.xml.XMLConstants;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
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
 * Clean-room unit tests for Ontario MOH "L"-report action, assembler, PHI redaction, and
 * {@code ES.xsl} / {@code OU.xsl} XSLT 1.0 stylesheets.
 *
 * @since 2026-12-19
 */
@DisplayName("Ontario MOH L-Report Workflow and XSLT Unit Tests")
@Tag("unit")
class OnMohLReportWorkflowUnitTest {

    @TempDir
    Path tempDir;

    private String previousInbox;
    private String previousArchive;
    private SecurityInfoManager security;
    private LoggedInInfo loggedInInfo;
    private OnMohFilenameValidator validator;
    private OnMohLReportViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        CarlosProperties props = CarlosProperties.getInstance();
        previousInbox = props.getProperty("ONEDT_INBOX");
        previousArchive = props.getProperty("ONEDT_ARCHIVE");
        security = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        validator = new OnMohFilenameValidator();
        assembler = new OnMohLReportViewModelAssembler(validator);
    }

    @AfterEach
    void tearDown() {
        restoreProperty("ONEDT_INBOX", previousInbox);
        restoreProperty("ONEDT_ARCHIVE", previousArchive);
    }

    @Test
    void shouldThrowSecurityException_whenAdminBillingWritePrivilegeDenied() {
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    void shouldPreferFilenameAttributeSelectStylesheetAndRedactXmlInToString_whenValidReportRead()
            throws Exception {
        Path inboxDir = tempDir.resolve("inbox");
        Files.createDirectories(inboxDir);
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inboxDir.toString());

        String sensitiveXml = "<REPORT><REPORT-DTL><REPORT-NAME>FAKE-OU</REPORT-NAME>"
                + "<PATIENT-HEALTH-NUMBER>9999999999</PATIENT-HEALTH-NUMBER></REPORT-DTL></REPORT>";
        Files.writeString(inboxDir.resolve("L1OU1234.xml"), sensitiveXml, StandardCharsets.UTF_8);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/billingLreport");
        request.setAttribute("filename", "L1OU1234.xml");
        request.setParameter("filename", "L1ES9999.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        OnMohLReportViewModel vm = (OnMohLReportViewModel) request.getAttribute(OnMohLReport2Action.VIEW_MODEL_ATTR);
        assertThat(vm.getFileName()).isEqualTo("L1OU1234.xml");
        assertThat(vm.getStylesheetName()).isEqualTo("OU");
        assertThat(vm.getReportXml()).isEqualTo(sensitiveXml);
        assertThat(vm.toString())
                .contains("L1OU1234.xml")
                .contains("OU")
                .doesNotContain("9999999999")
                .doesNotContain("FAKE-OU");
        assertThat(request.getAttribute(OnMohLReport2Action.ERROR_MESSAGE_ATTR)).isNull();
    }

    @Test
    void shouldFallbackToIso88591AndSelectEsStylesheet_whenFileContainsLatin1Bytes() throws Exception {
        Path archiveDir = tempDir.resolve("archive");
        Files.createDirectories(archiveDir);
        CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", archiveDir.toString());

        byte[] latin1Bytes = "<REPORT><REPORT-DTL><REPORT-NAME>Clinique \u00e9t\u00e9</REPORT-NAME></REPORT-DTL></REPORT>"
                .getBytes(StandardCharsets.ISO_8859_1);
        Files.write(archiveDir.resolve("L1ES0001.xml"), latin1Bytes);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("folder", "ARCHIVE");
        request.setParameter("filename", "L1ES0001.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        OnMohLReportViewModel vm = (OnMohLReportViewModel) request.getAttribute(OnMohLReport2Action.VIEW_MODEL_ATTR);
        assertThat(vm.getStylesheetName()).isEqualTo("ES");
        assertThat(vm.getReportXml()).contains("Clinique \u00e9t\u00e9");
        assertThat(request.getAttribute(OnMohLReport2Action.ERROR_MESSAGE_ATTR)).isNull();
    }

    @Test
    void shouldReturnHttp400WithoutAttributes_forDisallowedFoldersOrInvalidFilenames() throws Exception {
        for (String badFolder : new String[] {"outbox", "sent", "unknown"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
            request.setParameter("folder", badFolder);
            request.setParameter("filename", "L1ES0001.xml");
            MockHttpServletResponse response = new MockHttpServletResponse();
            executeAndAssertBadRequest(request, response);
        }

        for (String badName : new String[] {"../secret.xml", ".hidden.xml", "a/b.xml", "a\\b.xml", "bad\0.xml"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
            request.setParameter("filename", badName);
            MockHttpServletResponse response = new MockHttpServletResponse();
            executeAndAssertBadRequest(request, response);
        }
    }

    @Test
    void shouldSetGenericReadErrorWithoutXml_whenTargetIsSymlink() throws Exception {
        Path inboxDir = tempDir.resolve("inbox-sym");
        Files.createDirectories(inboxDir);
        Path outsideFile = tempDir.resolve("outside.xml");
        Files.writeString(outsideFile, "<REPORT/>", StandardCharsets.UTF_8);
        Files.createSymbolicLink(inboxDir.resolve("L1ESLINK.xml"), outsideFile);
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inboxDir.toString());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("filename", "L1ESLINK.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        OnMohLReportViewModel vm = (OnMohLReportViewModel) request.getAttribute(OnMohLReport2Action.VIEW_MODEL_ATTR);
        assertThat(vm.getReportXml()).isEmpty();
        assertThat(request.getAttribute(OnMohLReport2Action.ERROR_MESSAGE_ATTR))
                .isEqualTo(OnMohLReportViewModelAssembler.GENERIC_READ_ERROR_MESSAGE);
    }

    @Test
    void shouldLeaveReportEmptyWithoutError_whenInboxDirectoryUnconfigured() throws Exception {
        CarlosProperties.getInstance().remove("ONEDT_INBOX");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        request.setParameter("filename", "L1ES0002.xml");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        }

        OnMohLReportViewModel vm = (OnMohLReportViewModel) request.getAttribute(OnMohLReport2Action.VIEW_MODEL_ATTR);
        assertThat(vm.getReportXml()).isEmpty();
        assertThat(request.getAttribute(OnMohLReport2Action.ERROR_MESSAGE_ATTR)).isNull();
    }

    @Test
    void shouldTransformFullAndMinimalPayloadsAndEscapeXml_withEsAndOuXsltStylesheets() throws Exception {
        Path esXsl = Path.of("src/main/webapp/billing/CA/ON/ES.xsl");
        Path ouXsl = Path.of("src/main/webapp/billing/CA/ON/OU.xsl");

        String esFullXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <REPORT>
                  <REPORT-DTL>
                    <REPORT-NAME>Enrolment Summary &lt;script&gt;alert(1)&lt;/script&gt;</REPORT-NAME>
                    <REPORT-ID>ES-100</REPORT-ID>
                    <REPORT-DATE>2026-12-01</REPORT-DATE>
                    <REPORT-AS-OF-DATE>2026-11-30</REPORT-AS-OF-DATE>
                  </REPORT-DTL>
                  <GROUP>
                    <GROUP-DTL>
                      <GROUP-TYPE>FHO</GROUP-TYPE>
                      <GROUP-ID>G123</GROUP-ID>
                      <GROUP-NAME>FAKE Health Group</GROUP-NAME>
                    </GROUP-DTL>
                    <PROVIDER>
                      <PROVIDER-DTL>
                        <PROVIDER-NUMBER>123456</PROVIDER-NUMBER>
                        <PROVIDER-LAST-NAME>FAKE-DOCTOR</PROVIDER-LAST-NAME>
                        <PROVIDER-FIRST-NAME>Alex</PROVIDER-FIRST-NAME>
                        <PROVIDER-MIDDLE-NAME>M</PROVIDER-MIDDLE-NAME>
                      </PROVIDER-DTL>
                      <MEMBER-DTL>
                        <MEMBER-TYPE>Rostered</MEMBER-TYPE>
                        <MEMBER-TYPE-TOTAL>250</MEMBER-TYPE-TOTAL>
                      </MEMBER-DTL>
                      <TOTAL-DTL>
                        <MEMBER-TOTAL>250</MEMBER-TOTAL>
                      </TOTAL-DTL>
                    </PROVIDER>
                  </GROUP>
                </REPORT>
                """;
        String esHtml = transformXml(esXsl, esFullXml);
        assertThat(esHtml)
                .contains("ES-100")
                .contains("FAKE Health Group")
                .contains("FAKE-DOCTOR")
                .contains("Rostered")
                .contains("250")
                .contains("&lt;script&gt;")
                .doesNotContain("<script>");

        String esMinimalHtml = transformXml(esXsl,
                "<REPORT><REPORT-DTL><REPORT-NAME>MINIMAL ES</REPORT-NAME><REPORT-ID>999</REPORT-ID></REPORT-DTL></REPORT>");
        assertThat(esMinimalHtml).contains("MINIMAL ES").contains("999");

        String ouFullXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <REPORT>
                  <REPORT-DTL>
                    <REPORT-NAME>Outside Use Report</REPORT-NAME>
                    <REPORT-ID>OU-200</REPORT-ID>
                    <REPORT-DATE>2026-12-01</REPORT-DATE>
                    <REPORT-PERIOD-START>2026-11-01</REPORT-PERIOD-START>
                    <REPORT-PERIOD-END>2026-11-30</REPORT-PERIOD-END>
                  </REPORT-DTL>
                  <GROUP>
                    <GROUP-DTL>
                      <GROUP-TYPE>FHO</GROUP-TYPE>
                      <GROUP-ID>G123</GROUP-ID>
                      <GROUP-NAME>FAKE Health Group</GROUP-NAME>
                    </GROUP-DTL>
                    <PROVIDER>
                      <PROVIDER-DTL>
                        <PROVIDER-NUMBER>123456</PROVIDER-NUMBER>
                        <PROVIDER-LAST-NAME>FAKE-DOCTOR</PROVIDER-LAST-NAME>
                        <PROVIDER-FIRST-NAME>Alex</PROVIDER-FIRST-NAME>
                        <PROVIDER-MIDDLE-NAME>M</PROVIDER-MIDDLE-NAME>
                      </PROVIDER-DTL>
                      <PATIENT>
                        <PATIENT-DTL>
                          <PATIENT-LAST-NAME>FAKE-PATIENT</PATIENT-LAST-NAME>
                          <PATIENT-FIRST-NAME>Sam</PATIENT-FIRST-NAME>
                          <PATIENT-HEALTH-NUMBER>1234567890</PATIENT-HEALTH-NUMBER>
                          <PATIENT-BIRTHDATE>1985-05-05</PATIENT-BIRTHDATE>
                          <PATIENT-SEX>F</PATIENT-SEX>
                        </PATIENT-DTL>
                        <SERVICE-DTL1>
                          <SERVICE-DATE>2026-11-15</SERVICE-DATE>
                          <SERVICE-CODE>A007A</SERVICE-CODE>
                          <SERVICE-DESCRIPTION>Intermediate Assessment &lt;b&gt;Test&lt;/b&gt;</SERVICE-DESCRIPTION>
                          <SERVICE-AMT>37.95</SERVICE-AMT>
                        </SERVICE-DTL1>
                      </PATIENT>
                    </PROVIDER>
                  </GROUP>
                </REPORT>
                """;
        String ouHtml = transformXml(ouXsl, ouFullXml);
        assertThat(ouHtml)
                .contains("OU-200")
                .contains("FAKE-PATIENT")
                .contains("1234567890")
                .contains("A007A")
                .contains("$37.95")
                .contains("&lt;b&gt;")
                .doesNotContain("<b>");

        String ouMinimalHtml = transformXml(ouXsl,
                "<REPORT><REPORT-DTL><REPORT-NAME>MINIMAL OU</REPORT-NAME><REPORT-ID>888</REPORT-ID></REPORT-DTL></REPORT>");
        assertThat(ouMinimalHtml).contains("MINIMAL OU").contains("888");
    }

    private void executeAndAssertBadRequest(
            MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohLReport2Action action = new OnMohLReport2Action(security, validator, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute(OnMohLReport2Action.VIEW_MODEL_ATTR)).isNull();
            assertThat(request.getAttribute(OnMohLReport2Action.ERROR_MESSAGE_ATTR)).isNull();
        }
    }

    private static String transformXml(Path xslPath, String xml) throws Exception {
        TransformerFactory factory = TransformerFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        Transformer transformer = factory.newTransformer(new StreamSource(xslPath.toFile()));
        StringWriter writer = new StringWriter();
        transformer.transform(new StreamSource(new StringReader(xml)), new StreamResult(writer));
        return writer.toString();
    }

    private static void restoreProperty(String key, String previousValue) {
        CarlosProperties props = CarlosProperties.getInstance();
        if (previousValue == null) {
            props.remove(key);
        } else {
            props.setProperty(key, previousValue);
        }
    }
}
