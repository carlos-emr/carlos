/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import jakarta.servlet.http.HttpSession;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ObecFileService;
import io.github.carlos_emr.carlos.utility.BoundedSessionAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The page for the overnight check of health cards, and who gets the file. */
@Tag("unit")
@Tag("report")
class ObecControllerUnitTest {

    private static final String PAGE = "/oscarReport/obec";
    private static final String DOWNLOAD = "/oscarReport/ObecDownload";
    private static final String NAME = "OBECE1234567890123.TXT";

    @TempDir
    private Path directory;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ObecFileService files = mock(ObecFileService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ObecController.class, () -> new ObecController(files));
    private MockedStatic<LogAction> audit;
    private String province;

    @BeforeEach
    void setUp() throws Exception {
        province = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        when(files.create(any(), any())).thenReturn(NAME);
        when(files.directory()).thenReturn(directory.toFile());
        Files.writeString(directory.resolve(NAME), "FAKE lines");
        audit = mockStatic(LogAction.class);
    }

    @AfterEach
    void tearDown() {
        audit.close();
        pages.close();
        if (province == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().setProperty("billregion", province);
        }
    }

    @Test
    void shouldShowThePage_withoutMakingAFile() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", PAGE);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/obec.jsp");

        assertThat(request.getAttribute("obectxt")).isNull();
        verifyNoInteractions(files);
    }

    /** A file is made by the form's POST only; the same values in a link are refused. */
    @ParameterizedTest
    @CsvSource({"GET,400", "HEAD,400", "PUT,405"})
    void shouldMakeNoFile_withoutPost(String method, int status) throws Exception {
        assertThat(pages.send(form(method, "2026-10-01", "7")).getStatus()).isEqualTo(status);
        verifyNoInteractions(files);
    }

    @Test
    void shouldMakeTheFile_forTheFirstDayAndTheDaysAfterIt() throws Exception {
        MockHttpServletRequest request = form("POST", "2026-02-27", "4");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/obec.jsp");
        assertThat(request.getAttribute("obectxt")).isEqualTo(NAME);
        verify(files).create(LocalDate.of(2026, 2, 27), LocalDate.of(2026, 3, 3));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldShowThePage_forAFormWithoutADate(String date) throws Exception {
        MockHttpServletRequest request = form("POST", date, "7");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("obectxt")).isNull();
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-1-5", "2026-02-30", "tomorrow"})
    void shouldAskForAReadableDate_beforeMakingAFile(String date) throws Exception {
        MockHttpServletRequest request = form("POST", date, "7");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Invalid date format. Please use YYYY-MM-DD format."));
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"-5", "0", "91", "3650"})
    void shouldRefuseAPeriod_outsideTheLimits(String days) throws Exception {
        MockHttpServletRequest request = form("POST", "2026-08-01", days);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Number of days must be between 1 and 90."));
        verifyNoInteractions(files);
    }

    @Test
    void shouldShowThePageWithAnError_forANumberThatCannotBeRead() throws Exception {
        MockHttpServletRequest request = form("POST", "2026-08-01", "four");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/obec.jsp");

        assertThat(request.getAttribute("actionErrors")).asInstanceOf(InstanceOfAssertFactories.LIST).hasSize(1);
        verifyNoInteractions(files);
    }

    @Test
    void shouldSendTheFile_toTheSessionThatMadeIt() throws Exception {
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);

        MockHttpServletResponse response = download("GET", form.getSession(), NAME);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).isEqualTo("FAKE lines");
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getContentLength()).isEqualTo(10);
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment;").contains(NAME);
        audit.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, NAME, "127.0.0.1"));
    }

    /** No file was made, so there is nothing that this session may ask for. */
    @Test
    void shouldAllowNoDownload_whenNoFileWasMade() throws Exception {
        when(files.create(any(), any())).thenReturn("");
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);

        assertThat(form.getAttribute("obectxt")).isEqualTo("");
        assertRefused(download("GET", form.getSession(), ""), 403);
    }

    @ParameterizedTest
    @ValueSource(strings = {NAME, "OBECE0000000000000.TXT", " " + NAME, "../" + NAME, "patient-chart.pdf"})
    void shouldRefuseAFile_thatAnotherSessionMade(String name) throws Exception {
        pages.send(form("POST", "2026-10-01", "7"));
        MockHttpServletRequest other = pages.signedIn("GET", DOWNLOAD);
        // Only the list of this controller counts, not an attribute that happens to have the name.
        other.getSession().setAttribute("obec.generatedDownload." + name, true);

        assertRefused(download("GET", other.getSession(), name), 403);
    }

    @Test
    void shouldForgetTheOldestFile_whenASessionMakesMany() throws Exception {
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);
        for (int i = 0; i < BoundedSessionAttributes.MAX_ENTRIES; i++) {
            when(files.create(any(), any())).thenReturn("OBECE" + (1000 + i) + ".TXT");
            MockHttpServletRequest next = form("POST", "2026-10-01", "7");
            next.setSession(form.getSession());
            pages.send(next);
        }

        assertRefused(download("GET", form.getSession(), NAME), 403);
    }

    /** Both modules use one directory, and the name stands in the list of the billing files. */
    @Test
    void shouldRefuseABillingFile_withThisName() throws Exception {
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);
        when(files.isBillingFile(NAME)).thenReturn(true);

        assertRefused(download("GET", form.getSession(), NAME), 403);
    }

    @Test
    void shouldAnswerNotFound_whenTheFileIsGone() throws Exception {
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);
        Files.delete(directory.resolve(NAME));

        assertRefused(download("GET", form.getSession(), NAME), 404);
    }

    @ParameterizedTest
    @CsvSource({"GET," + PAGE, "POST," + PAGE, "GET," + DOWNLOAD})
    void shouldRefuse_withoutTheRightToReadReports(String method, String address) throws Exception {
        MockHttpServletRequest form = form("POST", "2026-10-01", "7");
        pages.send(form);
        clearInvocations(files);
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setSession(form.getSession());
        request.setParameter("filename", NAME);

        assertRefused(pages.send(request), 403);
        verifyNoInteractions(files);
    }

    @ParameterizedTest
    @CsvSource({"GET," + PAGE, "POST," + PAGE, "GET," + DOWNLOAD})
    void shouldNotExist_outsideOntario(String method, String address) throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "BC");

        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(404);
        verifyNoInteractions(files);
    }

    private MockHttpServletRequest form(String method, String date, String days) {
        MockHttpServletRequest request = pages.signedIn(method, PAGE);
        if (date != null) {
            request.setParameter("xml_vdate", date);
        }
        if (days != null) {
            request.setParameter("numDays", days);
        }
        return request;
    }

    private MockHttpServletResponse download(String method, HttpSession session, String name) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, DOWNLOAD);
        request.setSession(session);
        request.setParameter("filename", name);
        return pages.send(request);
    }

    private void assertRefused(MockHttpServletResponse response, int status) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        audit.verifyNoInteractions();
    }
}
