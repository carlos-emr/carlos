/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.file;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.filesIn;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.text;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@Tag("unit")
@DisplayName("Posted form with files")
class MultipartRequestUnitTest {

    @TempDir
    private Path directory;

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "POST|multipart/form-data; boundary=x|true", "POST|Multipart/Form-Data;boundary=x|true",
            "POST|multipart/form-data|true", "PUT|multipart/form-data; boundary=x|false",
            "POST|multipart/mixed; boundary=x|false", "POST|application/x-www-form-urlencoded|false",
            "POST|text/plain; a=multipart/form-data|false", "POST|NULL|false"})
    @DisplayName("should be needed only for a posted form with files")
    void shouldBeNeeded_forPostedForm(String method, String type, boolean needed) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/upload");
        request.setContentType(type);

        assertThat(MultipartRequest.isNeededFor(request)).isEqualTo(needed);
    }

    @Test
    @DisplayName("should be found below other wrappers, and be needed only once")
    void shouldNotBeNeeded_whenAlreadyThere() {
        MultipartRequest form = around(text("a", "1"));

        HttpServletRequestWrapper later = new HttpServletRequestWrapper(form);

        assertThat(MultipartRequest.isNeededFor(later)).isFalse();
        assertThat(MultipartRequest.of(later)).isSameAs(form);
        assertThat(MultipartRequest.of(new MockHttpServletRequest())).isNull();
    }

    @Test
    @DisplayName("should not touch the body before somebody asks for it")
    void shouldReadNothing_whenWrapped() {
        MultipartRequest form = MultipartRequest.around(new HttpServletRequestWrapper(request(text("a", "1"))) {
            @Override
            public jakarta.servlet.ServletInputStream getInputStream() {
                throw new AssertionError("The body was read");
            }
        });

        assertThat(form.getRequestURI()).isEqualTo("/upload");
        form.close();
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should go on with what the filters have read")
    void shouldShareForm_withTheFilters() {
        MultiReadHttpServletRequest filter = new MultiReadHttpServletRequest(request(text("a", "1"), file("f", "a.txt", null, "x")));
        assertThat(filter.getParameter("a")).isEqualTo("1");

        MultipartRequest form = MultipartRequest.around(new HttpServletRequestWrapper(filter));

        assertThat(form.getParameter("a")).isEqualTo("1");
        assertThat(form.files()).hasSize(1);
        assertThat(filter.texts()).isSameAs(filter.texts());
        form.close();
    }

    @Test
    @DisplayName("should store the files as they were sent, once somebody asks for them")
    void shouldStoreFiles_whenAskedFor() {
        MultipartRequest form = around(text("note", "1"), file("scan", "C:\\FAKE\\r\u00e9sum\u00e9.pdf", "Application/PDF", "%PDF"),
                file("other", "b.txt", null, "b"));
        assertThat(form.getParameter("note")).isEqualTo("1");
        assertThat(form.getParameter("scan")).isNull();
        assertThat(directory).isEmptyDirectory();

        assertThat(form.files()).extracting(UploadedFile::getInputName).containsExactly("scan", "other");
        UploadedFile scan = form.files().get(0);
        assertThat(scan.getOriginalName()).isEqualTo("C:\\FAKE\\r\u00e9sum\u00e9.pdf");
        assertThat(scan.getContentType()).isEqualTo("Application/PDF");
        assertThat(scan.isFile()).isTrue();
        assertThat(scan.getAbsolutePath()).isEqualTo(scan.getContent().getAbsolutePath());
        assertThat(scan.getContent()).hasContent("%PDF").hasParent(directory.toFile());
        assertThat(form.files().get(1).getContentType()).isNull();
        assertThat(form.refusals()).isEmpty();
        assertThat(filesIn(directory)).hasSize(2);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "browser|filename=\"r\u00e9sum\u00e9 (1).pdf\"|r\u00e9sum\u00e9 (1).pdf",
            "browser, quote in the name|filename=\"a%22b.pdf\"|a%22b.pdf",
            "curl, quote in the name|filename=\"a\\\"b.pdf\"|a\\\"b.pdf",
            ".NET|filename=report.pdf; filename*=utf-8''report.pdf|report.pdf",
            ".NET, other letters|filename=\"=?utf-8?B?csOpc3Vtw6kucGRm?=\"; filename*=utf-8''r%C3%A9sum%C3%A9.pdf|r\u00e9sum\u00e9.pdf",
            "Python requests until 2021|filename*=utf-8''r%C3%A9sum%C3%A9.pdf|r\u00e9sum\u00e9.pdf"})
    @DisplayName("should name a file as browsers and HTTP clients name it")
    void shouldNameFile_asRealClientsDo(String client, String parameters, String name) {
        MultipartRequest form = around(PostedForm.part("Content-Disposition: form-data; name=\"f\"; " + parameters, "x"));

        assertThat(form.files()).extracting(UploadedFile::getOriginalName).containsExactly(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"filename=\"plain.pdf\"; filename*=UTF-8''other.jsp", "filename*=UTF-8''other.jsp; filename=\"plain.pdf\""})
    @DisplayName("should take the plain name of a file, which the firewall judges, before a coded one")
    void shouldPreferPlainName_beforeCodedOne(String parameters) {
        MultipartRequest form = around(PostedForm.part("Content-Disposition: form-data; name=\"f\"; " + parameters, "x"));

        assertThat(form.files()).extracting(UploadedFile::getOriginalName).containsExactly("plain.pdf");
    }

    @Test
    @DisplayName("should offer Spring the same files by the name of their field")
    void shouldOfferFiles_toSpring() throws IOException {
        MultipartRequest form = around(file("scan", "a.txt", "text/plain", "a"), file("scan", "b.txt", null, "b"));
        form.offerFiles(true);

        assertThat(form.getFiles("scan")).extracting(file -> file.getOriginalFilename()).containsExactly("a.txt", "b.txt");
        assertThat(form.getFile("scan").getBytes()).isEqualTo("a".getBytes());
        assertThat(form.getMultipartContentType("scan")).isEqualTo("text/plain");
        assertThat(form.getMultipartHeaders("scan").getFirst("Content-Type")).isEqualTo("text/plain");
        assertThat(form.getMultipartContentType("other")).isNull();
        assertThat(form.getMultipartHeaders("other")).isNull();
        assertThat(filesIn(directory)).hasSize(2);
    }

    @Test
    @DisplayName("should store nothing before a handler is known to take files")
    void shouldStoreNothing_whenNobodyWantsFiles() {
        MultipartRequest form = around(text("a", "1"), file("empty", "a.txt", null, ""), file("scan", "b.txt", null, "b"));

        assertThat(form.getFile("scan")).isNull();
        assertThat(form.getMultiFileMap()).isEmpty();
        assertThat(form.getParameter("a")).isEqualTo("1");
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should keep the files private and delete them at the end")
    void shouldDeleteFiles_whenClosed() throws IOException {
        MultipartRequest form = around(file("a", "a.txt", null, "a"), file("b", "b.txt", null, "b"));
        File first = form.files().get(0).getContent();

        assertThat(first.getName()).matches("upload_.*\\.tmp");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(first.toPath()))).isEqualTo("rw-------");
        assertThat(first.delete()).as("moved away by a controller").isTrue();
        form.close();

        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should let the form replace the address, and see what a forward adds later")
    void shouldCombineParameters_fromAddressAndForm() {
        MockHttpServletRequest request = request(text("a", "form"));
        request.addParameter("a", "address", "address 2");
        request.addParameter("b", "address");
        MultipartRequest form = MultipartRequest.around(request);
        assertThat(form.getParameter("c")).isNull();
        request.addParameter("c", "forward");

        assertThat(form.getParameterValues("a")).containsExactly("form");
        assertThat(form.getParameter("b")).isEqualTo("address");
        assertThat(form.getParameter("c")).isEqualTo("forward");
        assertThat(form.getParameterValues("d")).isNull();
        assertThat(Collections.list(form.getParameterNames())).containsExactly("a", "b", "c");
        assertThat(form.getParameterMap()).containsOnlyKeys("a", "b", "c")
                .containsEntry("a", new String[] {"form"}).containsEntry("b", new String[] {"address"});
    }

    @Test
    @DisplayName("should show the parameters of the address as a filter in front leaves them")
    void shouldShowAddress_asFilterInFrontLeavesIt() {
        MockHttpServletRequest request = request(text("a", "form"));
        request.addParameter("b", "address");
        request.addParameter("hidden", "address");

        MultipartRequest form = MultipartRequest.around(new HttpServletRequestWrapper(request) {
            @Override
            public Map<String, String[]> getParameterMap() {
                Map<String, String[]> shown = new HashMap<>(super.getParameterMap());
                shown.remove("hidden");
                shown.put("b", new String[] {"changed"});
                return shown;
            }
        });

        assertThat(form.getParameterMap()).containsOnlyKeys("a", "b").containsEntry("b", new String[] {"changed"});
    }

    @Test
    @DisplayName("should refuse the empty file and keep the rest")
    void shouldKeepOtherParts_whenFileIsEmpty() {
        MultipartRequest form = around(file("a", "FAKE.txt", null, ""), file("a", "FAKE.txt", null, ""),
                file("b", "b.txt", null, "b"), text("t", "1"));
        List<UploadRefusal> reason = List.of(UploadRefusal.of(UploadRefusal.EMPTY_FILE, "FAKE.txt"));

        try (LogCapture log = LogCapture.forLogger(StoredFiles.class)) {
            assertThat(form.refusals()).isEqualTo(reason);
            assertThat(log.messages()).containsExactly("A file of a form was refused: upload.refused.emptyFile");
        }
        form.offerFiles(true);
        assertThat(form.refusal()).as("the form itself").isEmpty();
        assertThat(form.files()).extracting(UploadedFile::getInputName).containsExactly("b");
        assertThat(form.getParameter("t")).isEqualTo("1");
        assertThat(filesIn(directory)).hasSize(1);
        assertThatExceptionOfType(UploadRefusedException.class).isThrownBy(() -> form.getFile("b"))
                .satisfies(refused -> assertThat(refused.refusals()).isEqualTo(reason));
    }

    @Test
    @DisplayName("should keep the reasons in a copy made by serialization")
    void shouldKeepReasons_whenExceptionIsSerialized() {
        List<UploadRefusal> reasons = List.of(UploadRefusal.of(UploadRefusal.EMPTY_FILE, "FAKE.txt"),
                UploadRefusal.of(UploadRefusal.TOO_MANY_FILES, 256));

        assertThat(SerializationUtils.clone(new UploadRefusedException(reasons)).refusals()).isEqualTo(reasons);
    }

    @Test
    @DisplayName("should have neither fields nor files when the form did not arrive whole")
    void shouldHaveNothing_whenFormIsRefused() {
        byte[][] parts = {text("t", "1"), file("whole", "a.txt", null, "a"), file("half", "b.txt", null, "x".repeat(50_000))};
        MultipartRequest form = MultipartRequest.around(inDirectory(PostedForm.brokenAfter(20_000, parts)));
        form.offerFiles(true);

        assertThat(form.refusal()).contains(UploadRefusal.of(UploadRefusal.UNREADABLE));
        assertThat(form.refusals()).containsExactly(UploadRefusal.of(UploadRefusal.UNREADABLE));
        assertThat(form.files()).isEmpty();
        assertThat(form.getParameterMap()).isEmpty();
        assertThatExceptionOfType(UploadRefusedException.class).isThrownBy(form::getFileMap);
        assertThat(directory).as("before the request ends").isEmptyDirectory();
    }

    @Test
    @DisplayName("should leave no file behind when one cannot be stored")
    void shouldDeleteFiles_whenOneCannotBeStored() {
        byte[][] parts = {file("whole", "a.txt", null, "a"), file("half", "b.txt", null, "x".repeat(50_000))};

        assertThatExceptionOfType(UncheckedIOException.class)
                .isThrownBy(() -> StoredFiles.of(PostedForm.brokenAfter(20_000, parts), directory))
                .withMessage("An uploaded file could not be stored");

        assertThat(directory).isEmptyDirectory();
    }

    private MultipartRequest around(byte[]... parts) {
        return MultipartRequest.around(request(parts));
    }

    private MockHttpServletRequest request(byte[]... parts) {
        return inDirectory(PostedForm.request(parts));
    }

    private MockHttpServletRequest inDirectory(MockHttpServletRequest request) {
        request.getServletContext().setAttribute(ServletContext.TEMPDIR, directory.toFile());
        return request;
    }
}
