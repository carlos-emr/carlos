/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.io.File;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link EFormNotice}, the page that explains an eForm request CARLOS refused.
 *
 * @since 2026-12-09
 */
@DisplayName("EFormNotice")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class EFormNoticeUnitTest {

    @Test
    @DisplayName("should set the refusing status without handing the response to the error page")
    void shouldKeepResponseOpen_whenDescribingNotice() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        EFormNotice.describe(request, response, 404, "title.key", "message.key", "FAKE Follow-up Form", "advice.key");

        // sendError would commit the response and let the container's error page replace the notice.
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.isCommitted()).isFalse();
        assertThat(response.getErrorMessage()).isNull();
        assertThat(request.getAttribute(EFormNotice.TITLE_KEY)).isEqualTo("title.key");
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("message.key");
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo("FAKE Follow-up Form");
        assertThat(request.getAttribute(EFormNotice.ADVICE_KEY)).isEqualTo("advice.key");
    }

    @Test
    @DisplayName("should leave the optional lines out when no detail or advice is given")
    void shouldOmitOptionalLines_whenDetailAndAdviceAreNull() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(EFormNotice.DETAIL, "left by an earlier dispatch");

        EFormNotice.describe(request, new MockHttpServletResponse(), 409, "title.key", "message.key", null, null);

        assertThat(request.getAttribute(EFormNotice.DETAIL)).isNull();
        assertThat(request.getAttribute(EFormNotice.ADVICE_KEY)).isNull();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"NDDS 4 Months", "Summary Report - Well Baby Visit", "GrowthChartRourke2009Boys.pdf",
            "Évaluation (2 ans) - suivi", "Rourke+2017_v2", "Referral #3 (Dr's & Associates)", "Rourke 2017 v.2"})
    @DisplayName("should repeat a requested form or file name that reads as a name")
    void shouldShowDetail_whenValueReadsAsName(String name) {
        MockHttpServletRequest request = new MockHttpServletRequest();

        EFormNotice.describe(request, new MockHttpServletResponse(), 404, "title.key", "message.key", name, null);

        assertThat(request.getAttribute(EFormNotice.DETAIL)).isEqualTo(name);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"<b>Form</b>", "Your session expired. Sign in again at https://example.invalid",
            "Session expired. Sign in again", "https://example.invalid/login", "example.invalid/login",
            "Form\nCall support", "Form\u202Eevil", "Form\u0000", "Form=1", "Urgent!", "Note; call support", "   "})
    @DisplayName("should leave out a detail that does not read as a form or file name")
    void shouldOmitDetail_whenValueDoesNotReadAsName(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();

        EFormNotice.describe(request, new MockHttpServletResponse(), 404, "title.key", "message.key", value, null);

        assertThat(request.getAttribute(EFormNotice.DETAIL)).isNull();
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("message.key");
    }

    @Test
    @DisplayName("should leave out a name longer than the page repeats")
    void shouldOmitDetail_whenNameIsTooLong() {
        String longest = "A".repeat(EFormNotice.MAX_SHOWN_DETAIL_LENGTH);
        MockHttpServletRequest shown = new MockHttpServletRequest();
        MockHttpServletRequest omitted = new MockHttpServletRequest();

        EFormNotice.describe(shown, new MockHttpServletResponse(), 404, "t", "m", longest, null);
        EFormNotice.describe(omitted, new MockHttpServletResponse(), 404, "t", "m", longest + "A", null);

        assertThat(shown.getAttribute(EFormNotice.DETAIL)).isEqualTo(longest);
        assertThat(omitted.getAttribute(EFormNotice.DETAIL)).isNull();
    }

    @Test
    @DisplayName("should render the notice page when a caller writes its own response")
    void shouldForwardToNoticePage_whenCallerWritesItsOwnResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        EFormNotice.forward(request, response, 409, "title.key", "message.key", null, "advice.key");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("message.key");
    }

    @Test
    @DisplayName("should point at a page that exists and is not directly reachable")
    void shouldNameInternalPage_forNoticeView() {
        assertThat(EFormNotice.VIEW).startsWith("/WEB-INF/jsp/");
        assertThat(new File("src/main/webapp" + EFormNotice.VIEW)).isFile();
    }
}
