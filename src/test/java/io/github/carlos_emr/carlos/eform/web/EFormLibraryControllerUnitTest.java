/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService.Template;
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
class EFormLibraryControllerUnitTest extends CarlosUnitTestBase {

    private static final String UPLOAD = "eform/partials/upload";

    private final EFormLibraryService library = mock(EFormLibraryService.class);
    private final PageMessages messages = PageRequests.messages(Locale.ENGLISH);
    private final ConcurrentModel model = new ConcurrentModel();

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
        pages = PageServletFixture.with(rights, EFormLibraryController.class, () -> new EFormLibraryController(library, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/uploadHtml", "/eform/delEForm", "/eform/restoreEForm"})
    void shouldAnswerPostOnly_forEveryChange(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, address, "fid", "42", "formName", "FAKE form");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(library, rights);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/uploadHtml", "/eform/delEForm", "/eform/restoreEForm"})
    void shouldRefuse_withoutTheRightToChangeTheLibrary(String address) throws Exception {
        grant("_eform", "w");
        grant("_admin.eform", "r");
        assertThat(send("POST", address, "fid", "42", "formName", "FAKE form").getStatus()).isEqualTo(403);
        verifyNoInteractions(library);
    }

    // Deleting and restoring

    @ParameterizedTest
    @CsvSource({"_admin.eform,/eform/delEForm,false,/carlos/eform/efmformmanager",
        "_admin,/eform/delEForm,false,/carlos/eform/efmformmanager",
        "_admin.eform,/eform/restoreEForm,true,/carlos/eform/efmformmanagerdeleted",
        "_admin,/eform/restoreEForm,true,/carlos/eform/efmformmanagerdeleted"})
    void shouldMoveTheForm_andShowTheListItCameFrom(String right, String address, boolean current, String list) throws Exception {
        grant(right, "w");
        assertThat(send("POST", address, "fid", "42").getRedirectedUrl()).isEqualTo(list);
        verify(library).setCurrent(42, current);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "4x", "1.5", "9999999999999", "  "})
    void shouldRefuse_withoutANumberOfAForm(String fid) throws Exception {
        grant("_admin.eform", "w");
        assertThat(send("POST", "/eform/delEForm", "fid", fid).getStatus()).isEqualTo(400);
        assertThat(send("POST", "/eform/restoreEForm", "fid", fid).getStatus()).isEqualTo(400);
        verifyNoInteractions(library);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5"})
    void shouldRefuseToRestore_aNumberNoFormHas(String fid) throws Exception {
        grant("_admin.eform", "w");
        assertThat(send("POST", "/eform/restoreEForm", "fid", fid).getStatus()).isEqualTo(400);
        verifyNoInteractions(library);
    }

    // Uploading

    private String upload(String formName, String fileName, String html) {
        EFormUploadForm form = new EFormUploadForm(formName, "FAKE subject", true, false, "doctor");
        MockMultipartFile file = fileName == null ? null
                : new MockMultipartFile("formHtml", fileName, "text/html", html.getBytes(StandardCharsets.UTF_8));
        return new EFormLibraryController(library, null).upload(form, PageRequests.noProblems(), file, messages, model);
    }

    private List<String> errors() {
        return messages.errors();
    }

    /** A script in the file keeps its line breaks only with the second backslash. */
    @Test
    void shouldStoreAllThatThePageSent_andDoubleTheBackslashOfALineBreak() {
        when(library.addUnderNewName(any())).thenReturn(true);

        assertThat(upload("FAKE form", "form.html", "<script>alert('a\\nb')</script>\u0141")).isEqualTo(UPLOAD);

        verify(library).addUnderNewName(new Template("FAKE form", "FAKE subject", "form.html",
                "<script>alert('a\\\\nb')</script>\u0141", true, false, "doctor"));
        assertThat(model.getAttribute("status")).isEqualTo("success");
        assertThat(model.getAttribute("uploadForm")).isNull();
        assertThat(errors()).isEmpty();
    }

    @Test
    void shouldNameTheForm_whenItsNameIsTaken() {
        when(library.addUnderNewName(any())).thenReturn(false);

        assertThat(upload("FAKE form", "form.html", "<html></html>")).isEqualTo(UPLOAD);

        assertThat(errors()).singleElement().asString().contains("FAKE form").doesNotContain("{0}");
        assertThat(model.getAttribute("status")).isNull();
        assertThat(model.getAttribute("uploadForm"))
                .isEqualTo(new EFormUploadForm("FAKE form", "FAKE subject", true, false, "doctor"));
    }

    @ParameterizedTest
    @ValueSource(strings = {".hidden.html", "report.pdf.jsp"})
    void shouldRefuseAFile_withANameThatIsNotAllowed(String fileName) {
        assertThat(upload("FAKE form", fileName, "<html></html>")).isEqualTo(UPLOAD);

        assertThat(errors()).singleElement().asString().contains("Invalid filename");
        assertThat(model.getAttribute("status")).isNull();
        assertThat(model.getAttribute("uploadForm"))
                .isEqualTo(new EFormUploadForm("FAKE form", "FAKE subject", true, false, "doctor"));
        verifyNoInteractions(library);
    }

    @Test
    void shouldSayAllThatIsMissing_withoutANameAndAFile() {
        assertThat(upload("", null, "")).isEqualTo(UPLOAD);

        assertThat(errors()).hasSize(2).last().asString().contains("No file was selected");
        assertThat(model.getAttribute("status")).isNull();
        assertThat(model.getAttribute("uploadForm"))
                .isEqualTo(new EFormUploadForm("", "FAKE subject", true, false, "doctor"));
        verifyNoInteractions(library);
    }

    @Test
    void shouldShowTheReasonOnTheSamePage_whenTheFileIsRefusedBeforeItGetsHere() {
        MockHttpServletRequest refusedRequest = new MockHttpServletRequest("POST", "/eform/uploadHtml");
        refusedRequest.setParameter("formName", "FAKE form");
        refusedRequest.setParameter("formSubject", "FAKE subject");
        refusedRequest.setParameter("showLatestFormOnly", "on");
        refusedRequest.setParameter("patientIndependent", "true");
        refusedRequest.setParameter("roleType", "doctor");
        UploadRefusedException refusal = new UploadRefusedException(List.of(new UploadRefusal("upload.refused.emptyFile", List.of("form.html"))));
        assertThat(new EFormLibraryController(library, null).refused(refusal, messages, refusedRequest, model)).isEqualTo(UPLOAD);
        assertThat(errors()).containsExactly("The file \"form.html\" is empty.");
        assertThat(model.getAttribute("uploadForm"))
                .isEqualTo(new EFormUploadForm("FAKE form", "FAKE subject", true, true, "doctor"));
    }
}
