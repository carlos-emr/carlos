/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;

import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link RtlPreventionsController}.
 *
 * <p>Tests the secure AJAX endpoint that returns OWASP-encoded prevention
 * summaries for the Rich Text Letter eForm. Validates security checks,
 * input validation, output encoding, and edge case handling.</p>
 *
 * @since 2026-03-23
 */
@DisplayName("RtlPreventionsController Unit Tests")
@Tag("unit")
@Tag("eform")
class RtlPreventionsControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private PreventionManager mockPreventionManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    private RtlPreventionsController action;
    private PartialDateDao partialDates;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        // Mock LoggedInInfo.getLoggedInInfoFromSession()
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class)))
            .thenReturn(mockLoggedInInfo);

        // Register mocks in SpringUtils registry (CarlosUnitTestBase handles SpringUtils mocking)
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(PreventionManager.class, mockPreventionManager);
        partialDates = mock(PartialDateDao.class);
        registerMock(PreventionDateService.class, new PreventionDateService(partialDates));

        // Default: allow eform read privilege
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
            .thenReturn(true);

        // Create action (field initializers call SpringUtils)
        action = newController(RtlPreventionsController.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    void shouldRetainPartialTiming_whenNativeMetadataPredatesImport() throws Exception {
        mockRequest.setParameter("demographic_no", "123");
        Prevention p = createPrevention("Td", java.sql.Date.valueOf("2019-01-01"), false);
        when(p.getId()).thenReturn(41);
        when(partialDates.getFormat(4, 41, 7)).thenReturn("YYYY");
        when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123))).thenReturn(List.of(p));
        action.execute(mockRequest, mockResponse);
        assertThat(mockResponse.getContentAsString()).contains("<td>2019</td>").doesNotContain("2019-01-01");
    }

    @Nested
    @DisplayName("Security")
    class Security {

        @Test
        @DisplayName("Should throw SecurityException when eform read privilege denied")
        void shouldThrowSecurityException_whenEformPrivilegeDenied() {
            when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull()))
                .thenReturn(false);

            mockRequest.setParameter("demographic_no", "123");

            assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_eform");
        }

        @Test
        @DisplayName("Should check _eform read privilege before processing")
        void shouldCheckEformPrivilege_beforeProcessing() throws Exception {
            mockRequest.setParameter("demographic_no", "123");
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(new ArrayList<>());

            DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest);
            action.execute(mockRequest, mockResponse);

            verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("r"), isNull());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/rtlPreventions", "/eform/rtlPreventions.do"})
    void shouldShowTheRefusalPage_whenThePreventionManagerRefusesTheRequest(String address) throws Exception {
        when(mockPreventionManager.getPreventionsByDemographicNo(mockLoggedInInfo, 123))
                .thenThrow(new SecurityException("missing required sec object (_prevention)"));

        try (var pages = PageServletFixture.withRegisteredMocks(RtlPreventionsController.class)) {
            var request = pages.signedIn("GET", address);
            request.setParameter("demographic_no", "123");

            var reply = pages.send(request);

            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_eform", "r", null);
            verify(mockPreventionManager).getPreventionsByDemographicNo(mockLoggedInInfo, 123);
            verifyNoInteractions(partialDates);
            assertThat(reply.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            assertThat(reply.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            assertThat(reply.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldKeepTheServerError_whenRetrievingPreventionsFails() throws Exception {
        mockRequest.setParameter("demographic_no", "123");
        var failure = new IllegalStateException("FAKE retrieval failure");
        when(mockPreventionManager.getPreventionsByDemographicNo(mockLoggedInInfo, 123)).thenThrow(failure);

        assertFailedResponse(mockResponse, failure);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("Unable to retrieve prevention data");
        assertThat(mockResponse.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(partialDates);
    }

    static Stream<Arguments> writerFailures() {
        return Stream.of(
                Arguments.of(new IOException("FAKE writer failure"), false),
                Arguments.of(new IOException("FAKE committed writer failure"), true),
                Arguments.of(new SecurityException("FAKE writer failure"), false));
    }

    @ParameterizedTest
    @MethodSource("writerFailures")
    void shouldKeepOutputFailuresSeparateFromPreventionRefusals(Exception failure, boolean committed) throws Exception {
        mockRequest.setParameter("demographic_no", "123");
        when(mockPreventionManager.getPreventionsByDemographicNo(mockLoggedInInfo, 123)).thenReturn(List.of());
        var reply = mock(HttpServletResponse.class);
        when(reply.getWriter()).thenThrow(failure);
        when(reply.isCommitted()).thenReturn(committed);

        assertFailedResponse(reply, failure);
        verify(reply).getWriter();
        if (committed) {
            verify(reply, never()).sendError(anyInt());
            verify(reply, never()).sendError(anyInt(), anyString());
        } else {
            verify(reply).sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to retrieve prevention data");
        }
    }

    private void assertFailedResponse(HttpServletResponse reply, Exception failure) throws IOException {
        try (LogCapture logs = LogCapture.forLogger(RtlPreventionsController.class)) {
            assertThat(action.execute(mockRequest, reply)).isEqualTo(PageSupport.NONE);
            assertThat(logs.events()).filteredOn(event -> event.getLevel() == Level.ERROR)
                    .singleElement().satisfies(event -> {
                        assertThat(event.getThrown()).isNull();
                        assertThat(event.getMessage().getFormattedMessage())
                                .contains(failure.getClass().getName(), "\n  at io.github.carlos_emr.carlos.")
                                .doesNotContain(failure.getMessage());
                    });
        }
    }

    @Nested
    @DisplayName("Input Validation")
    class InputValidation {

        @Test
        @DisplayName("Should return 400 when demographic_no is missing")
        void shouldReturn400_whenDemographicNoMissing() throws Exception {
            // No parameter set

            String result = action.execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
        }

        /** Malformed demographic_no values, each named for why the action must refuse it. */
        static Stream<Arguments> malformedDemographicNumbers() {
            return Stream.of(
                Arguments.of(Named.of("non-numeric", "abc")),
                Arguments.of(Named.of("contains special characters", "123; DROP TABLE preventions;--")),
                Arguments.of(Named.of("overflows integer range", "99999999999")),
                Arguments.of(Named.of("empty string", "")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedDemographicNumbers")
        @DisplayName("Should return 400 when demographic_no is malformed")
        void shouldReturn400_whenDemographicNoMalformed(String demographicNo) throws Exception {
            mockRequest.setParameter("demographic_no", demographicNo);

            String result = action.execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getStatus()).isEqualTo(400);
        }
    }

    @Nested
    @DisplayName("Prevention Output")
    class PreventionOutput {

        @Test
        @DisplayName("Should return HTML table when preventions exist")
        void shouldReturnHtmlTable_whenPreventionsExist() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention p = createPrevention("Flu Shot", new GregorianCalendar(2026, 0, 15).getTime(), false);
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .contains("<table")
                .contains("Flu Shot")
                .contains("2026-01-15")
                .contains("</table>");
        }

        @Test
        @DisplayName("Should return no-preventions message when list is empty")
        void shouldReturnNoPreventionsMessage_whenListEmpty() throws Exception {
            mockRequest.setParameter("demographic_no", "123");
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(new ArrayList<>());

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content).isEqualTo("No preventions on file.");
        }

        @Test
        @DisplayName("Should return no-preventions message when list is null")
        void shouldReturnNoPreventionsMessage_whenListNull() throws Exception {
            mockRequest.setParameter("demographic_no", "123");
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(null);

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content).isEqualTo("No preventions on file.");
        }

        @Test
        @DisplayName("Should filter out deleted preventions from output")
        void shouldFilterDeletedPreventions_fromOutput() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention active = createPrevention("Tetanus", new GregorianCalendar(2026, 2, 1).getTime(), false);
            Prevention deleted = createPrevention("OldVaccine", new GregorianCalendar(2025, 5, 1).getTime(), true);

            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(active, deleted));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .contains("Tetanus")
                .doesNotContain("OldVaccine");
        }

        @Test
        @DisplayName("Should list only preventions that were given (#6922)")
        void shouldLeaveOutRefusedAndIneligiblePreventions_fromLetterList() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention given = createPrevention("Tdap", new GregorianCalendar(2026, 2, 1).getTime(), false);
            Prevention givenElsewhere = createPrevention("HepB", new GregorianCalendar(2025, 8, 9).getTime(), false);
            when(givenElsewhere.isCompletedExternally()).thenReturn(true);
            Prevention refused = createPrevention("Pneumo", new GregorianCalendar(2025, 9, 2).getTime(), false);
            when(refused.isRefused()).thenReturn(true);
            Prevention ineligible = createPrevention("Zoster", new GregorianCalendar(2025, 10, 3).getTime(), false);
            when(ineligible.isIneligible()).thenReturn(true);

            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(given, givenElsewhere, refused, ineligible));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .contains("Tdap", "2026-03-01", "HepB", "2025-09-09")
                .doesNotContain("Pneumo", "2025-10-02", "Zoster", "2025-11-03");
        }

        @Test
        @DisplayName("Should emit table header but no data rows when all preventions are deleted")
        void shouldEmitTableWithoutDataRows_whenAllPreventionsDeleted() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention deleted1 = createPrevention("A", new Date(), true);
            Prevention deleted2 = createPrevention("B", new Date(), true);

            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(deleted1, deleted2));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            // Table is still emitted (with header) because the list is non-empty,
            // but no data rows appear for deleted preventions
            assertThat(content)
                .contains("<table")
                .doesNotContain("<td>");
        }

        @Test
        @DisplayName("Should render multiple preventions in table rows")
        void shouldRenderMultiplePreventions_inTableRows() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention p1 = createPrevention("Flu Shot", new GregorianCalendar(2026, 0, 15).getTime(), false);
            Prevention p2 = createPrevention("COVID-19", new GregorianCalendar(2026, 2, 22).getTime(), false);

            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p1, p2));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .contains("Flu Shot")
                .contains("COVID-19")
                .contains("2026-01-15")
                .contains("2026-03-22");
        }
    }

    @Nested
    @DisplayName("Output Encoding")
    class OutputEncoding {

        @Test
        @DisplayName("Should OWASP-encode prevention type with HTML special characters")
        void shouldOwaspEncodePreventionType_withHtmlSpecialChars() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention p = createPrevention("<script>alert('xss')</script>", new Date(), false);
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .doesNotContain("<script>")
                .contains("&lt;script&gt;");
        }

        @Test
        @DisplayName("Should handle null prevention type gracefully")
        void shouldHandleNullPreventionType_gracefully() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention p = createPrevention(null, new Date(), false);
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content).contains("<td></td>");
        }

        @Test
        @DisplayName("Should handle null prevention date gracefully")
        void shouldHandleNullPreventionDate_gracefully() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            Prevention p = createPrevention("Flu Shot", null, false);
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content)
                .contains("Flu Shot")
                .contains("<td>Unknown</td>");
        }
    }

    @Nested
    @DisplayName("Response Headers")
    class ResponseHeaders {

        @Test
        @DisplayName("Should set content type to text/html with UTF-8")
        void shouldSetContentType_toTextHtmlUtf8() throws Exception {
            mockRequest.setParameter("demographic_no", "123");
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(new ArrayList<>());

            action.execute(mockRequest, mockResponse);

            assertThat(mockResponse.getContentType()).isEqualTo("text/html; charset=UTF-8");
        }

        @Test
        @DisplayName("Should return NONE result (writes directly to response)")
        void shouldReturnNone_afterWritingTheAnswer() throws Exception {
            mockRequest.setParameter("demographic_no", "123");
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(new ArrayList<>());

            String result = action.execute(mockRequest, mockResponse);

            assertThat(result).isEqualTo(PageSupport.NONE);
        }
    }

    @Nested
    @DisplayName("Date Formatting")
    class DateFormatting {

        @Test
        @DisplayName("Should format prevention date as yyyy-MM-dd")
        void shouldFormatDate_asYyyyMmDd() throws Exception {
            mockRequest.setParameter("demographic_no", "123");

            // March 5, 2026
            Prevention p = createPrevention("Test", new GregorianCalendar(2026, 2, 5).getTime(), false);
            when(mockPreventionManager.getPreventionsByDemographicNo(any(), eq(123)))
                .thenReturn(List.of(p));

            action.execute(mockRequest, mockResponse);

            String content = mockResponse.getContentAsString();
            assertThat(content).contains("2026-03-05");
        }
    }

    /**
     * Creates a mock Prevention with the given type, date, and deleted status.
     */
    private Prevention createPrevention(String type, Date date, boolean deleted) {
        Prevention p = mock(Prevention.class);
        when(p.getPreventionType()).thenReturn(type);
        when(p.getPreventionDate()).thenReturn(date);
        when(p.isDeleted()).thenReturn(deleted);
        return p;
    }
}
