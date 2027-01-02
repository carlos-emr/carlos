/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

/** Uploaded files as arguments of a handler and in its form object. */
@DisplayName("Uploaded files for a handler")
@Tag("unit")
class UploadArgumentsUnitTest {

    private static String seen;
    private static Path copy;

    @TempDir
    private Path directory;

    private PageServletFixture pages;

    /** The file is optional, the text is not a file. */
    public record ScanForm(String note, MultipartFile scan) {
    }

    /** As many files as the user has chosen. */
    public record ScansForm(String note, List<MultipartFile> scans) {
    }

    /** Has no answer of its own for a refused form. */
    @Controller
    @PublicPage
    public static class Plain {

        @PostMapping("/one")
        public void one(@RequestParam("scan") MultipartFile scan, HttpServletResponse response) throws IOException {
            scan.transferTo(copy.toFile());
            seen = String.join("|", scan.getName(), scan.getOriginalFilename(), scan.getContentType(),
                    Long.toString(scan.getSize()), Boolean.toString(scan.isEmpty()),
                    new String(scan.getBytes(), StandardCharsets.UTF_8), Files.readString(copy));
        }

        @PostMapping("/several")
        public void several(@RequestParam(name = "scan", required = false) List<MultipartFile> scans,
                            HttpServletResponse response) {
            seen = scans == null ? "none" : String.join("|", scans.stream().map(MultipartFile::getOriginalFilename).toList());
        }

        @PostMapping("/form")
        public void form(@ModelAttribute ScanForm form, HttpServletResponse response) {
            seen = form.note() + "|" + (form.scan() == null ? "none" : form.scan().getOriginalFilename());
        }

        @PostMapping("/form-with-several")
        public void formWithSeveral(@ModelAttribute ScansForm form, HttpServletResponse response) {
            seen = form.note() + "|" + (form.scans() == null ? "none"
                    : String.join("|", form.scans().stream().map(MultipartFile::getOriginalFilename).toList()));
        }

        @PostMapping("/text-and-file")
        public void textAndFile(@RequestParam("note") String note, @RequestParam("scan") MultipartFile scan,
                                HttpServletResponse response) {
            seen = note;
        }

        @PostMapping("/number-and-file")
        public void numberAndFile(@RequestParam("note") int note, @RequestParam("scan") MultipartFile scan,
                                  HttpServletResponse response) {
            seen = "" + note;
        }

        @PostMapping("/texts-and-file")
        public void textsAndFile(@RequestParam("note") String[] notes, @RequestParam("scan") MultipartFile scan,
                                 HttpServletResponse response) {
            seen = String.join("|", notes);
        }

        @PostMapping("/list-and-file")
        public void listAndFile(@RequestParam("note") List<String> notes, @RequestParam("scan") MultipartFile scan,
                                HttpServletResponse response) {
            seen = String.join("|", notes);
        }

        @PostMapping("/texts-only")
        public void textsOnly(HttpServletRequest request, HttpServletResponse response) {
            seen = request.getParameter("note");
        }
    }

    /** Shows the reasons on its page. */
    @Controller
    @PublicPage
    public static class Explaining {

        @PostMapping("/explaining")
        public String save(@ModelAttribute ScanForm form) {
            seen = "saved";
            return "redirect:/done";
        }

        @PostMapping("/failing")
        public String fail(HttpServletResponse response) {
            throw new IllegalStateException("FAKE");
        }

        /** Keeps what the user has typed, as far as it arrived. */
        @ExceptionHandler({UploadRefusedException.class, IllegalStateException.class})
        public String refused(Exception failure, PageMessages messages, @RequestParam(required = false) String note,
                              Model model) {
            if (failure instanceof UploadRefusedException refused) {
                messages.addErrors(refused);
            }
            model.addAttribute("note", note);
            return "upload";
        }
    }

    @BeforeEach
    void start() {
        seen = null;
        pages = new PageServletFixture(Plain.class, Explaining.class);
    }

    @AfterEach
    void stop() {
        pages.close();
        assertThat(directory).as("files left behind").isEmptyDirectory();
    }

    private MockHttpServletRequest upload(String address, String... parts) {
        MockHttpServletRequest request = pages.request("POST", address);
        request.getServletContext().setAttribute(ServletContext.TEMPDIR, directory.toFile());
        request.setContentType("multipart/form-data; boundary=----FAKE");
        StringBuilder body = new StringBuilder();
        for (String part : parts) {
            body.append("------FAKE\r\nContent-Disposition: form-data; ").append(part).append("\r\n");
        }
        request.setContent(body.append("------FAKE--\r\n").toString().getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private static String text(String name, String value) {
        return "name=\"" + name + "\"\r\n\r\n" + value;
    }

    private static String file(String name, String fileName, String content) {
        return "name=\"" + name + "\"; filename=\"" + fileName + "\"\r\nContent-Type: text/plain\r\n\r\n" + content;
    }

    @Test
    @DisplayName("should give a handler the file with its name, type and content")
    void shouldPassFile_asArgument(@TempDir Path target) throws Exception {
        copy = Files.writeString(target.resolve("copy.txt"), "an older file");

        MockHttpServletResponse response = pages.send(upload("/one", file("scan", "r\u00e9sum\u00e9.txt", "FAKE")));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(seen).isEqualTo("scan|r\u00e9sum\u00e9.txt|text/plain|4|false|FAKE|FAKE");
    }

    @Test
    @DisplayName("should give a handler all files of one name in their order")
    void shouldPassFiles_asList() throws Exception {
        pages.send(upload("/several", file("scan", "1.txt", "a"), file("other", "2.txt", "b"), file("scan", "3.txt", "c")));
        assertThat(seen).isEqualTo("1.txt|3.txt");

        pages.send(upload("/several", file("scan", "1.txt", "a")));
        assertThat(seen).isEqualTo("1.txt");

        pages.send(upload("/several", text("note", "x")));
        assertThat(seen).isEqualTo("none");
    }

    @Test
    @DisplayName("should put texts and files into the form object")
    void shouldFillForm_withFile() throws Exception {
        pages.send(upload("/form", text("note", "x"), file("scan", "1.txt", "a")));
        assertThat(seen).isEqualTo("x|1.txt");

        pages.send(upload("/form", text("note", "x"), file("scan", "", "")));
        assertThat(seen).as("no file chosen").isEqualTo("x|none");
    }

    @Test
    @DisplayName("should put one or several files into the list of a form object")
    void shouldFillForm_withFiles() throws Exception {
        pages.send(upload("/form-with-several", text("note", "x"), file("scans", "1.txt", "a")));
        assertThat(seen).isEqualTo("x|1.txt");

        pages.send(upload("/form-with-several", file("scans", "1.txt", "a"), text("note", "x"), file("scans", "2.txt", "b")));
        assertThat(seen).isEqualTo("x|1.txt|2.txt");

        pages.send(upload("/form-with-several", text("note", "x")));
        assertThat(seen).isEqualTo("x|none");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/text-and-file", "/number-and-file", "/texts-and-file", "/list-and-file", "/form",
            "/form-with-several"})
    @DisplayName("should refuse a file where a text belongs")
    void shouldAnswerBadRequest_forFileInPlaceOfText(String address) throws Exception {
        String scan = file("scan", "1.txt", "a");

        assertThat(pages.send(upload(address, text("note", "1"), scan)).getStatus()).isEqualTo(200);
        assertThat(seen).startsWith("1");
        seen = null;

        assertThat(pages.send(upload(address, file("note", "2.txt", "1"), scan)).getStatus()).isEqualTo(400);
        assertThat(pages.send(upload(address, file("note", "2.txt", "1"), file("note", "3.txt", "1"), scan)).getStatus())
                .isEqualTo(400);
        assertThat(seen).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/one", "/several", "/form"})
    @DisplayName("should not run a handler that uses files when a part was refused")
    void shouldAnswerBadRequest_whenPartWasRefused(String address) throws Exception {
        MockHttpServletResponse response = pages.send(
                upload(address, text("note", "x"), file("scan", "1.txt", "a"), file("other", "FAKE-empty.txt", "")));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should let the controller show why")
    void shouldShowReason_onPageOfController() throws Exception {
        MockHttpServletRequest request = upload("/explaining", text("note", "x"), file("scan", "FAKE-empty.txt", ""));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/upload.jsp");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("The file \"FAKE-empty.txt\" is empty."));
        assertThat(request.getAttribute("note")).isEqualTo("x");
        assertThat(seen).isNull();
    }

    @Test
    @DisplayName("should let the controller show why nothing of the form can be used")
    void shouldShowReason_withoutTheFieldsOfRefusedForm() throws Exception {
        MockHttpServletRequest request = upload("/explaining", text("note", "x"), file("scan", "1\0.txt", "a"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/upload.jsp");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("The form could not be received. Please try again."));
        assertThat(request.getAttribute("note")).isNull();
    }

    @Test
    @DisplayName("should store no file for the answer to a failure")
    void shouldIgnoreFiles_whenHandlerHasFailed() throws Exception {
        MockHttpServletRequest request = upload("/failing", text("note", "x"), file("scan", "FAKE-empty.txt", ""));

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/upload.jsp");
        assertThat(request.getAttribute("note")).isEqualTo("x");
    }

    /** A handler that only passes the request on has not taken the files. */
    @ParameterizedTest
    @EnumSource(value = DispatcherType.class, names = {"FORWARD", "INCLUDE"})
    @DisplayName("should give the files to a handler that is reached from another one as well")
    void shouldPassFile_afterForward(DispatcherType dispatch) throws Exception {
        MockHttpServletRequest request = upload("/several", file("scan", "1.txt", "a"));
        request.setDispatcherType(dispatch);

        pages.send(request);

        assertThat(seen).isEqualTo("1.txt");
    }

    @Test
    @DisplayName("should run a handler that reads only the texts, whatever happened to the files")
    void shouldIgnoreRefusal_forTexts() throws Exception {
        pages.send(upload("/texts-only", text("note", "x"), file("scan", "FAKE-empty.txt", "")));

        assertThat(seen).isEqualTo("x");
    }

    @Test
    @DisplayName("should refuse a request that is no upload or lacks the needed file")
    void shouldAnswerBadRequest_withoutFile() throws Exception {
        assertThat(pages.send(pages.request("POST", "/one")).getStatus()).isEqualTo(400);
        assertThat(pages.send(upload("/one", text("scan", "a text"))).getStatus()).isEqualTo(400);
        assertThat(seen).isNull();
    }
}
