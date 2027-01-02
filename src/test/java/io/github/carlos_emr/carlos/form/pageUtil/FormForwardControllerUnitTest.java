/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.form.data.FrmData;
import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("FormForwardController")
class FormForwardControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RemovedForms removed = mock(RemovedForms.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(true);
        pages = PageServletFixture.with(rights, FormForwardController.class,
                () -> new FormForwardController(rights, removed));
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    private MockHttpServletRequest shortcut(String name) {
        MockHttpServletRequest request = pages.signedIn("GET", "/form/forwardshortcutname");
        request.setParameter("demographic_no", "123");
        if (name != null) {
            request.setParameter("formname", name);
        }
        return request;
    }

    /** The list of forms of the clinic, with one form in it. */
    private static MockedConstruction<FrmData> formOfTheClinic(String name, String... stored) {
        return mockConstruction(FrmData.class,
                (forms, _) -> when(forms.getShortcutFormValue("123", name)).thenReturn(stored));
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE discharge & more", "FAKE%20discharge%20%26%20more", "FAKE+discharge+%26+more"})
    void shouldOpenTheForm_byItsName(String name) throws Exception {
        try (var _ = formOfTheClinic("FAKE discharge & more", "../form/formDischargeSummary.jsp?demographic_no=", "9")) {
            MockHttpServletRequest request = shortcut(name);
            request.setParameter("appointmentNo", "55");
            request.setParameter("provNo", "999998");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo(
                    "/carlos/form/formDischargeSummary?demographic_no=123&formId=9&appointmentNo=55&provNo=999998");
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "%"})
    void shouldReturnBadRequest_whenTheNameIsMissingOrMalformed(String name) throws Exception {
        try (var forms = formOfTheClinic("FAKE")) {
            assertThat(pages.send(shortcut(name)).getStatus()).isEqualTo(400);
            assertThat(forms.constructed()).isEmpty();
        }
    }

    @Test
    void shouldOmitFormName_whenActionPathCannotBeResolved() throws Exception {
        try (var forms = formOfTheClinic("bad\r\nform", "/unknown-form");
             LogCapture capture = LogCapture.forLogger(FormForwardController.class)) {
            assertThat(pages.send(shortcut("bad%0D%0Aform")).getStatus()).isEqualTo(400);

            assertThat(forms.constructed()).hasSize(1);
            assertThat(capture.messages()).containsExactly("Invalid form shortcut path requested");
        }
    }

    @Test
    void shouldExplainTheForm_whenOnlyItsNameIsStillKnown() throws Exception {
        MockHttpServletRequest request = shortcut("FAKE+old+form");
        when(removed.explainName(any(), any(), eq("FAKE+old+form"))).thenAnswer(call -> {
            call.getArgument(1, HttpServletResponse.class).setStatus(503);
            return true;
        });

        try (var forms = formOfTheClinic("FAKE old form", "", "0")) {
            MockHttpServletResponse response = pages.send(request);

            assertThat(forms.constructed()).hasSize(1);
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getErrorMessage()).isNull();
        }
    }

    @Test
    void shouldRefuse_withoutTheRightForThePatient() throws Exception {
        when(rights.hasPrivilege(any(), eq("_form"), eq(SecurityInfoManager.READ), eq("123"))).thenReturn(false);

        try (var forms = formOfTheClinic("FAKE")) {
            assertThat(pages.send(shortcut("FAKE")).getStatus()).isEqualTo(403);
            assertThat(forms.constructed()).isEmpty();
        }
    }
}
