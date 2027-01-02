/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import jakarta.servlet.jsp.JspWriter;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
class ScreenInputUnitTest {
    @Test
    void shouldAcceptOnlyPositiveIntegers_whenParsingIds() {
        assertThat(ScreenInput.positiveId("1")).isEqualTo(1);
        assertThat(ScreenInput.positiveId("0")).isNull();
        assertThat(ScreenInput.positiveId("-1")).isNull();
        assertThat(ScreenInput.positiveId("2147483648")).isNull();
        assertThat(ScreenInput.positiveId(null)).isNull();
    }

    @Test
    void shouldDiscardPagePreamble_whenRejectingMissingInput() throws Exception {
        var response = new MockHttpServletResponse();
        var out = mock(JspWriter.class);
        ScreenInput.badRequest(response, out, "A selection is required.");
        var writes = inOrder(out);
        writes.verify(out).clearBuffer();
        writes.verify(out).write("A selection is required.");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).startsWith("text/plain");
        assertThat(response.getContentAsString()).isEmpty();
    }
}
