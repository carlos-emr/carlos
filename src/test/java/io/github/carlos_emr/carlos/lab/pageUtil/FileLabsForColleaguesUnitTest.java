/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.service.CommonLabResultWriteService;
import io.github.carlos_emr.carlos.lab.service.LabFilingService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@DisplayName("Filing a report for colleagues")
class FileLabsForColleaguesUnitTest extends CarlosUnitTestBase {

    private static final String ADDRESS = "/oscarMDS/FileLabsOnBehalf";
    private static final List<String> COLLEAGUES = List.of("100002", "100003");

    private final LabFilingService service = mock(LabFilingService.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        pages = PageServletFixture.with(FileLabsController.class,
                () -> new FileLabsController(service, mock(CommonLabResultWriteService.class)));
        request = filing("POST");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest filing(String method) {
        MockHttpServletRequest filing = pages.signedIn(method, ADDRESS);
        filing.setParameter("labNo", "30");
        filing.setParameter("labType", "HL7");
        filing.setParameter("providerNo", COLLEAGUES.toArray(String[]::new));
        return filing;
    }

    private static LoggedInInfo signedIn() {
        return argThat(user -> user != null && "999998".equals(user.getLoggedInProviderNo()));
    }

    private void assertAnswer(int status, String json) throws Exception {
        MockHttpServletResponse answer = pages.send(request);
        assertThat(answer.getStatus()).isEqualTo(status);
        assertThat(answer.getContentType()).startsWith("application/json");
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(new ObjectMapper().readTree(answer.getContentAsString())).isEqualTo(new ObjectMapper().readTree(json));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldFileNothing_whenItIsNoPost(String method) throws Exception {
        MockHttpServletResponse refused = pages.send(filing(method));

        assertThat(refused.getStatus()).isEqualTo(405);
        assertThat(refused.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(service);
    }

    @Test
    void shouldFileForAllColleaguesAtOnce_inTheNameOfTheSignedInUser() throws Exception {
        request.setParameter("onBehalfOfOtherProvider", "false");
        when(service.fileForProviders(signedIn(), eq(30), eq("HL7"), eq(COLLEAGUES), eq(null), eq(true))).thenReturn(2);

        assertAnswer(200, "{\"success\": true, \"filed\": 2}");
    }

    @Test
    void shouldKeepTheCommentAsItWasTyped_whenThereIsOne() throws Exception {
        request.setParameter("comment", "Clinical <plain> text");
        when(service.fileForProviders(signedIn(), eq(30), eq("HL7"), eq(COLLEAGUES), eq("Clinical <plain> text"), eq(true))).thenReturn(1);

        assertAnswer(200, "{\"success\": true, \"filed\": 1}");
    }

    /** A field with its values; none means that it is not sent. */
    static Stream<List<String>> unclearSelections() {
        return Stream.of(List.of("labNo"), List.of("labNo", "30", "90"), List.of("labNo", ""), List.of("labNo", "0"), List.of("labNo", "030"),
                List.of("labNo", "9999999999"), List.of("labNo", "FAKE"), List.of("labType"), List.of("labType", "HL7", "MDS"),
                List.of("providerNo"), List.of("comment", "one", "two"));
    }

    @ParameterizedTest
    @MethodSource("unclearSelections")
    void shouldFileNothing_whenTheSelectionIsNotClear(List<String> field) throws Exception {
        request.removeParameter(field.getFirst());
        if (field.size() > 1) {
            request.setParameter(field.getFirst(), field.subList(1, field.size()).toArray(String[]::new));
        }

        assertAnswer(400, "{\"success\": false, \"error\": \"Invalid filing selection\"}");
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"java.lang.SecurityException, 403, Filing was refused",
            "java.lang.IllegalArgumentException, 400, Invalid filing selection",
            "java.lang.IllegalStateException, 500, Filing was not confirmed; refresh before trying again"})
    void shouldNotSayWhy_whenTheServiceDoesNotFile(Class<? extends RuntimeException> type, int status, String error) throws Exception {
        RuntimeException failure = type.getConstructor(String.class).newInstance("PRIVATE clinical text");
        when(service.fileForProviders(any(), anyInt(), any(), any(), any(), eq(true))).thenThrow(failure);

        try (LogCapture log = LogCapture.forLogger(FileLabsController.class)) {
            assertAnswer(status, "{\"success\": false, \"error\": \"" + error + "\"}");

            assertThat(log.messages()).hasSize(status == 500 ? 1 : 0).noneMatch(line -> line.contains("PRIVATE"));
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
        verify(service).fileForProviders(any(), anyInt(), any(), any(), any(), eq(true));
    }
}
