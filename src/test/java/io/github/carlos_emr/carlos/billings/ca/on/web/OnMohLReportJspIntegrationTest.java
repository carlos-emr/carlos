/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/**
 * Opens Ontario MOH "L" report files through the action and renders the page it forwards to. Browsers have removed
 * their XSLT support, so the page that leaves the server must already hold the report. The document is read with
 * jsoup, which runs no script.
 */
@Tag("integration")
@Tag("billing")
class OnMohLReportJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private Path inbox;
    private String previousInbox;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void useOwnInbox() throws Exception {
        previousInbox = CarlosProperties.getInstance().getProperty("ONEDT_INBOX");
        inbox = Files.createTempDirectory(directory, "inbox-");
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());
    }

    @AfterEach
    void restoreInbox() {
        if (previousInbox == null) {
            CarlosProperties.getInstance().remove("ONEDT_INBOX");
        } else {
            CarlosProperties.getInstance().setProperty("ONEDT_INBOX", previousInbox);
        }
    }

    @Test
    void shouldShowEveryServiceRow_forAnOutsideUseReport() throws Exception {
        String report = """
                <?xml version="1.0" encoding="UTF-8"?>
                <REPORT>
                  <REPORT-DTL><REPORT-ID>FAKE-OU</REPORT-ID><REPORT-DATE>2026-12-01</REPORT-DATE>
                    <REPORT-NAME>FAKE Outside Use</REPORT-NAME></REPORT-DTL>
                  <GROUP>
                    <GROUP-DTL><GROUP-ID>FAKE</GROUP-ID><GROUP-NAME>FAKE Group</GROUP-NAME></GROUP-DTL>
                    <PROVIDER>
                      <PROVIDER-DTL><PROVIDER-NUMBER>000001</PROVIDER-NUMBER>
                        <PROVIDER-LAST-NAME>FAKE-ONE</PROVIDER-LAST-NAME></PROVIDER-DTL>
                      <PATIENT>
                        <PATIENT-DTL><PATIENT-LAST-NAME>FAKE-ALPHA</PATIENT-LAST-NAME></PATIENT-DTL>
                        <SERVICE-DTL1><SERVICE-DATE>2026-11-02</SERVICE-DATE><SERVICE-CODE>A001A</SERVICE-CODE>
                          <SERVICE-DESCRIPTION>FAKE &lt;script&gt;alert(1)&lt;/script&gt;</SERVICE-DESCRIPTION>
                          <SERVICE-AMT>10.25</SERVICE-AMT></SERVICE-DTL1>
                        <SERVICE-DTL1><SERVICE-DATE>2026-11-03</SERVICE-DATE><SERVICE-CODE>A002A</SERVICE-CODE>
                          <SERVICE-AMT>20.00</SERVICE-AMT></SERVICE-DTL1>
                      </PATIENT>
                      <PATIENT>
                        <PATIENT-DTL><PATIENT-LAST-NAME>FAKE-BETA</PATIENT-LAST-NAME></PATIENT-DTL>
                        <SERVICE-DTL1><SERVICE-DATE>2026-11-04</SERVICE-DATE><SERVICE-CODE>A003A</SERVICE-CODE>
                          <SERVICE-AMT>30.00</SERVICE-AMT></SERVICE-DTL1>
                      </PATIENT>
                    </PROVIDER>
                    <PROVIDER>
                      <PROVIDER-DTL><PROVIDER-NUMBER>000002</PROVIDER-NUMBER>
                        <PROVIDER-LAST-NAME>FAKE-TWO</PROVIDER-LAST-NAME></PROVIDER-DTL>
                      <PATIENT>
                        <PATIENT-DTL><PATIENT-LAST-NAME>FAKE-GAMMA</PATIENT-LAST-NAME></PATIENT-DTL>
                        <SERVICE-DTL1><SERVICE-DATE>2026-11-05</SERVICE-DATE><SERVICE-CODE>A004A</SERVICE-CODE>
                          <SERVICE-AMT>40.00</SERVICE-AMT></SERVICE-DTL1>
                      </PATIENT>
                    </PROVIDER>
                  </GROUP>
                </REPORT>
                """;

        Document page = open("LEOU0001.123", report);

        Element shown = page.selectFirst("#MOHreport");
        assertThat(shown).isNotNull();
        assertThat(shown.select("h1").text()).isEqualTo("FAKE Outside Use");
        assertThat(shown.select("tbody tr")).extracting(row -> row.child(0).text() + " " + row.child(5).text()
                + " " + row.child(7).text()).containsExactly("FAKE-ALPHA A001A $10.25", "FAKE-ALPHA A002A $20.00",
                "FAKE-BETA A003A $30.00", "FAKE-GAMMA A004A $40.00");
        // Text of the report stays text.
        assertThat(shown.select("tbody tr").first().child(6).text()).isEqualTo("FAKE <script>alert(1)</script>");
        assertThat(shown.select("script")).isEmpty();
        // The report's base font and line height hang on this element.
        assertThat(shown.children()).singleElement().satisfies(root ->
                assertThat(root.classNames()).contains("moh-report", "moh-report-ou"));
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @Test
    void shouldShowEveryMemberRow_forASummaryReport() throws Exception {
        String report = """
                <REPORT>
                  <REPORT-DTL><REPORT-ID>FAKE-ES</REPORT-ID><REPORT-NAME>FAKE Clinique \u00e9t\u00e9</REPORT-NAME></REPORT-DTL>
                  <GROUP>
                    <PROVIDER>
                      <PROVIDER-DTL><PROVIDER-LAST-NAME>FAKE-ONE</PROVIDER-LAST-NAME></PROVIDER-DTL>
                      <MEMBER-DTL><MEMBER-TYPE>FAKE type 1</MEMBER-TYPE><MEMBER-TYPE-TOTAL>11</MEMBER-TYPE-TOTAL></MEMBER-DTL>
                      <MEMBER-DTL><MEMBER-TYPE>FAKE type 2</MEMBER-TYPE><MEMBER-TYPE-TOTAL>22</MEMBER-TYPE-TOTAL></MEMBER-DTL>
                      <TOTAL-DTL><MEMBER-TOTAL>33</MEMBER-TOTAL></TOTAL-DTL>
                    </PROVIDER>
                  </GROUP>
                </REPORT>
                """;

        Document page = open("LEES0001.123", report);

        Element shown = page.selectFirst("#MOHreport");
        assertThat(shown).isNotNull();
        assertThat(shown.select("h1").text()).isEqualTo("FAKE Clinique \u00e9t\u00e9");
        assertThat(shown.select("tbody tr").eachText()).containsExactly("FAKE type 1 11", "FAKE type 2 22");
        assertThat(shown.select("tfoot td").text()).isEqualTo("33");
        assertThat(shown.children()).singleElement().satisfies(root ->
                assertThat(root.classNames()).contains("moh-report", "moh-report-es"));
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"<REPORT><REPORT-DTL>FAKE", "<OTHER>FAKE</OTHER>", "<REPORT/>", ""})
    void shouldShowTheErrorInsteadOfABlankPage_whenTheReportCannotBeBuilt(String report) throws Exception {
        Document page = open("LEES0002.123", report);

        Element error = page.selectFirst("#MOHreportError");
        assertThat(error).isNotNull();
        assertThat(error.hasAttr("hidden")).isFalse();
        assertThat(error.text()).startsWith("Unable to display this Ontario MOH XML report.").doesNotContain("FAKE");
        assertThat(page.select("[role=alert]")).hasSize(1);
        assertThat(page.selectFirst("#MOHreport").text()).isEmpty();
    }

    @Test
    void shouldShowOnlyTheReadError_whenTheFileCannotBeRead() throws Exception {
        Files.createDirectory(inbox.resolve("LEES0003.123"));

        Document page = render("LEES0003.123");

        assertThat(page.select("[role=alert]").eachText())
                .containsExactly(OnMohLReportViewModelAssembler.GENERIC_READ_ERROR_MESSAGE);
    }

    private Document open(String fileName, String report) throws Exception {
        Files.writeString(inbox.resolve(fileName), report, StandardCharsets.UTF_8);
        return render(fileName);
    }

    /** Runs the action for a link of the MOH files list, then the page with the attributes that the action left. */
    private static Document render(String fileName) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                new MockServletContext("src/main/webapp", new FileSystemResourceLoader()),
                "POST", "/billing/CA/ON/billingLreport");
        request.setParameter("folder", "inbox");
        request.setParameter("filename", fileName);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        OnMohFilenameValidator validator = new OnMohFilenameValidator();
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class);
             MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            assertThat(new OnMohLReportController(security, validator, new OnMohLReportViewModelAssembler(validator)).execute())
                    .isEqualTo(PageSupport.SUCCESS);
        }
        List<String> attributes = Collections.list(request.getAttributeNames());
        return server.render(PAGE, page -> attributes.forEach(name ->
                page.setAttribute(name, request.getAttribute(name)))).assertOk().document();
    }
}
