/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;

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
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The page that opens the Visual eForm Editor, empty or with a form of the library. */
@Tag("unit")
@Tag("eform")
class VisualEFormEditorControllerUnitTest extends CarlosUnitTestBase {

    private static final String EDITOR = "/WEB-INF/jsp/eform/visualEformEditor.jsp";
    private static final String FID = VisualEFormEditorController.INITIAL_FID_ATTRIBUTE;

    private final EFormDao forms = mock(EFormDao.class);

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
        pages = PageServletFixture.with(rights, VisualEFormEditorController.class,
                () -> new VisualEFormEditorController(forms, rights));
        grant("_admin.eform", "w");
        grant("_eform", "r");
    }

    private MockHttpServletResponse show(String fid) throws Exception {
        return send("GET", "/eform/visualEformEditor", "fid", fid);
    }

    private static EForm form(boolean current) {
        EForm form = new EForm();
        form.setCurrent(current);
        return form;
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldOpenEmpty_withoutAForm(String fid) throws Exception {
        assertThat(show(fid).getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute(FID)).isNull();
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"42", "2147483647"})
    void shouldHandOverTheNumber_ofAFormOfTheLibrary(String fid) throws Exception {
        when(forms.findById(Integer.valueOf(fid))).thenReturn(form(true));
        assertThat(show(fid).getForwardedUrl()).isEqualTo(EDITOR);
        assertThat(request.getAttribute(FID)).isEqualTo(Integer.valueOf(fid));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5", "01", "12 ", "<script>", "2147483648", "99999999999",
        "99999999999999999999"})
    void shouldRefuse_whatIsNotANumberOfAForm(String fid) throws Exception {
        MockHttpServletResponse response = show(fid);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getAttribute(FID)).isNull();
        verifyNoInteractions(forms);
    }

    @Test
    void shouldAnswerNotFound_forAFormThatIsMissingOrDeleted() throws Exception {
        when(forms.findById(8)).thenReturn(form(false));
        assertThat(show("7").getStatus()).isEqualTo(404);
        assertThat(show("8").getStatus()).isEqualTo(404);
        assertThat(request.getAttribute(FID)).isNull();
    }

    /** The page reads the form through a service that asks for this right. */
    @Test
    void shouldOpenOnlyAnEmptyEditor_withoutTheRightToReadEForms() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(false);
        assertThat(show("42").getStatus()).isEqualTo(403);
        assertThat(show(null).getForwardedUrl()).isEqualTo(EDITOR);
        verifyNoInteractions(forms);
    }

    @Test
    void shouldRefuse_withoutTheRightToChangeTheLibrary() throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.eform"), eq("w"), isNull())).thenReturn(false);
        assertThat(show("42").getStatus()).isEqualTo(403);
        grant("_admin", "w");
        assertThat(show(null).getForwardedUrl()).isEqualTo(EDITOR);
        verifyNoInteractions(forms);
    }

    @Test
    void shouldOnlyBeRead_byGetAndHead() throws Exception {
        for (String method : List.of("POST", "PUT", "DELETE")) {
            assertThat(send(method, "/eform/visualEformEditor", "fid", "42").getStatus()).as(method).isEqualTo(405);
        }
        assertThat(send("HEAD", "/eform/visualEformEditor").getForwardedUrl()).isEqualTo(EDITOR);
        verifyNoInteractions(forms);
    }
}
