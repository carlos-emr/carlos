/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormErrorControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADDRESS = "/eform/logEformError";

    private final EFormLibraryService library = mock(EFormLibraryService.class);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    /** @param values names and values in turn; a name with the value null is left out */
    private MockHttpServletResponse send(String method, String address, String... values) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) {
                request.addParameter(values[i], values[i + 1]);
            }
        }
        return pages.send(request);
    }

    @BeforeEach
    void open() {
        pages = PageServletFixture.with(rights, EFormErrorController.class, () -> new EFormErrorController(library));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldAnswerPostOnly_withoutChangingTheForm(String method) throws Exception {
        grant("_eform", "r");
        MockHttpServletResponse response = send(method, ADDRESS, "formId", "42");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(library);
    }

    @Test
    void shouldMarkTheForm_andAnswerNothing() throws Exception {
        grant("_eform", "r");
        MockHttpServletResponse response = send("POST", ADDRESS, "formId", "42", "error", "Synthetic error");
        verify(library).markUnstable(42);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getForwardedUrl()).isNull();
    }

    /** The preview of a form that is not stored yet has no number. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "abc", "9999999999999"})
    void shouldAnswerNothing_withoutAFormToMark(String form) throws Exception {
        grant("_eform", "r");
        MockHttpServletResponse response = send("POST", ADDRESS, "formId", form);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(library);
    }

    @Test
    void shouldRefuse_withoutTheRightToReadEForms() throws Exception {
        assertThat(send("POST", ADDRESS, "formId", "42").getStatus()).isEqualTo(403);
        verifyNoInteractions(library);
    }
}
