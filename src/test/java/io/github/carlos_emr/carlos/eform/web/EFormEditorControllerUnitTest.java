/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService.Template;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormEditorControllerUnitTest extends CarlosUnitTestBase {

    private static final String EDITOR = "/WEB-INF/jsp/eform/efmformmanageredit.jsp";
    private static final String HTML = "<html><body>Synthetic edited template \u0141</body></html>";
    private static final Template TEMPLATE =
            new Template("Synthetic template", "Subject", "template.html", HTML, true, false, "doctor");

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

    private final EFormLibraryViewModelAssembler assembler = mock(EFormLibraryViewModelAssembler.class);

    @BeforeEach
    void open() {
        pages = PageServletFixture.with(rights, EFormEditorController.class,
                () -> new EFormEditorController(library, assembler));
        when(library.find(anyInt())).thenReturn(Optional.empty());
        when(library.update(anyInt(), any())).thenReturn(Optional.empty());
    }

    private MockHttpServletResponse edit(String fid, String name) throws Exception {
        return send("POST", "/eform/editForm", "fid", fid, "formName", name, "formSubject", "Subject",
                "formFileName", "template.html", "formHtml", HTML, "showLatestFormOnly", "true", "roleType", "doctor");
    }

    private static EForm stored(int id) {
        EForm form = new EForm();
        ReflectionTestUtils.setField(form, "id", id);
        form.setFormDate(new GregorianCalendar(2026, Calendar.MARCH, 9, 14, 5, 6).getTime());
        form.setFormTime(form.getFormDate());
        return form;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> submitted() {
        return (Map<String, Object>) request.getAttribute("submitted");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    void shouldAnswerPostOnly_forANewAndAStoredForm(String method) throws Exception {
        grant("_admin.eform", "w");
        for (String fid : new String[] {"", "42"}) {
            MockHttpServletResponse response = send(method, "/eform/editForm", "fid", fid, "formName", "Synthetic template");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(library);
    }

    @Test
    void shouldRefuse_withoutTheRightToChangeTheLibrary() throws Exception {
        grant("_eform", "w");
        grant("_admin.eform", "r");
        assertThat(edit("42", "Synthetic template").getStatus()).isEqualTo(403);
        verifyNoInteractions(library);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldAddANewForm_andGoOnWithItsNumber(String right) throws Exception {
        grant(right, "w");
        when(library.add(TEMPLATE)).thenReturn(stored(43));

        assertThat(edit("", "Synthetic template").getForwardedUrl()).isEqualTo(EDITOR);

        verify(library).add(TEMPLATE);
        assertThat(request.getAttribute("success")).isEqualTo("true");
        assertThat((Map<?, ?>) request.getAttribute("errors")).isEmpty();
        assertThat(submitted()).containsEntry("fid", "43").containsEntry("formHtml", HTML)
                .containsEntry("showLatestFormOnly", true).containsEntry("patientIndependent", false)
                .containsEntry("formDate", "2026-03-09").containsEntry("formTime", "14:05:06");
    }

    @Test
    void shouldChangeTheStoredForm_withItsNumber() throws Exception {
        grant("_admin.eform", "w");
        when(library.update(42, TEMPLATE)).thenReturn(Optional.of(stored(42)));

        assertThat(edit("42", "Synthetic template").getForwardedUrl()).isEqualTo(EDITOR);

        verify(library).update(42, TEMPLATE);
        verify(library, never()).add(any());
        assertThat(request.getAttribute("success")).isEqualTo("true");
        assertThat(submitted()).containsEntry("fid", "42").containsEntry("formDate", "2026-03-09");
    }

    @Test
    void shouldKeepStoredFileName_whenEditorSendsNoFileName() throws Exception {
        grant("_admin.eform", "w");
        EForm existing = stored(42);
        existing.setFileName("original.html");
        Template withoutFileName = new Template("Synthetic template", "Subject", null, HTML, true, false, "doctor");
        when(library.update(42, withoutFileName)).thenReturn(Optional.of(existing));

        MockHttpServletResponse response = send("POST", "/eform/editForm", "fid", "42", "formName", "Synthetic template",
                "formSubject", "Subject", "formHtml", HTML, "showLatestFormOnly", "true", "roleType", "doctor");

        assertThat(response.getForwardedUrl()).isEqualTo(EDITOR);
        verify(library).update(42, withoutFileName);
        assertThat(submitted()).containsEntry("fid", "42").containsEntry("formFileName", "original.html");
    }

    @Test
    void shouldSaySo_whenTheStoredFormDoesNotExist() throws Exception {
        grant("_admin.eform", "w");

        assertThat(edit("42", "Synthetic template").getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("success")).isNull();
        assertThat((List<?>) request.getAttribute("actionErrors")).hasSize(1);
        assertThat(submitted()).containsEntry("fid", "42").containsEntry("formHtml", HTML).containsEntry("formDate", "--");
    }

    /** What was typed stays on the page, with the date of the form that is still stored. */
    @ParameterizedTest
    @CsvSource(value = {"'',formNameMissing,eform.errors.form_name.missing.regular",
        "NULL,formNameMissing,eform.errors.form_name.missing.regular",
        "Synthetic template,formNameExists,eform.errors.form_name.exists.regular"}, nullValues = "NULL")
    void shouldKeepWhatWasTyped_whenTheNameCannotBeUsed(String name, String field, String message) throws Exception {
        grant("_admin.eform", "w");
        when(library.isNameUsedByAnother("Synthetic template", 42)).thenReturn(true);
        when(library.find(42)).thenReturn(Optional.of(stored(42)));

        assertThat(edit("42", name).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("errors")).isEqualTo(Map.of(field, message));
        assertThat(request.getAttribute("success")).isNull();
        assertThat(submitted()).containsEntry("fid", "42").containsEntry("formHtml", HTML).containsEntry("formTime", "14:05:06");
        verify(library, never()).update(anyInt(), any());
        verify(library, never()).add(any());
    }

    @Test
    void shouldStoreNothing_whenTheNumberCannotBeRead() throws Exception {
        grant("_admin.eform", "w");
        assertThat(edit("4x", "Synthetic template").getStatus()).isEqualTo(400);
        verifyNoInteractions(library);
    }

    @Test
    void shouldShowTheReason_whenTheFormIsRefusedBeforeItGetsHere() {
        PageMessages messages = PageRequests.messages();
        UploadRefusedException refusal = new UploadRefusedException(
                List.of(new UploadRefusal("upload.refused.emptyFile", List.of("form.html"))));
        assertThat(new EFormEditorController(library, assembler).refused(refusal, messages)).isEqualTo("common/uploadRejected");
        assertThat(messages.errors()).hasSize(1);
    }
}
