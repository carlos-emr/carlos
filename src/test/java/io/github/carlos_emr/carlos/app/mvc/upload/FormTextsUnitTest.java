/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.MultiReadHttpServletRequest;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.body;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.brokenAfter;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.file;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.inChunks;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.part;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.text;
import static io.github.carlos_emr.carlos.app.mvc.upload.PostedForm.withBody;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Text fields of a form with files")
class FormTextsUnitTest {

    private static final UploadRefusal UNREADABLE = UploadRefusal.of(UploadRefusal.UNREADABLE);

    @Test
    @DisplayName("should read every text as it was sent, and pass over the files")
    void shouldReadTexts_inTheirOrder() {
        FormTexts form = read(request(text("note", "caf\u00e9 \u6f22 "), file("scan", "a.txt", "text/plain", "FAKE"),
                text("CSRF-TOKEN", "abc"), text("note", ""), text("note", "\r\n--" + PostedForm.BOUNDARY.substring(1))));

        assertThat(form.refusal()).isEmpty();
        assertThat(form.values()).containsExactly(
                Map.entry("note", List.of("caf\u00e9 \u6f22 ", "", "\r\n--" + PostedForm.BOUNDARY.substring(1))),
                Map.entry("CSRF-TOKEN", List.of("abc")));
    }

    @Test
    @DisplayName("should pass over a part that has no name and a file input left empty")
    void shouldSkipPart_withoutContentForAnybody() {
        FormTexts form = read(request(part("Content-Disposition: form-data", "x"), text("  ", "x"),
                part("Content-Disposition: form-data; filename=\"a.txt\"", "x"), part("X-Other: 1", "x"),
                file("scan", "", "application/octet-stream", ""), text("t", "1")));

        assertThat(form.refusal()).isEmpty();
        assertThat(form.values()).containsOnlyKeys("t");
    }

    /** A parser that looks for name="…" anywhere among the headers of a part would be misled by these. */
    @ParameterizedTest
    @ValueSource(strings = {
            "X-Note: filename=\"a.txt\"\r\nContent-Disposition: form-data; name=\"method\"",
            "X-Note: name=\"other\"\r\nContent-Disposition: form-data; name=\"method\"",
            "Content-Disposition: form-data; name=\"method\"\r\nX-Note: name=\"other\"; filename=\"a.txt\"",
            "Content-Disposition: form-data; x-filename=\"a.txt\"; x-name=\"other\"; name=\"method\"",
            "content-disposition:form-data;NAME=method", "Content-Disposition: form-data;\r\n name=\"method\""})
    @DisplayName("should take the name of a field from its own place alone")
    void shouldNameField_byItsDispositionAlone(String headers) {
        assertThat(read(request(part(headers, "save"))).values()).containsExactly(Map.entry("method", List.of("save")));
    }

    /** The firewall reads the first of two names, or the coded one as it is written; the library reads the last. */
    @ParameterizedTest
    @ValueSource(strings = {
            "form-data; name=\"note\"; name=\"method\"", "form-data; name=\"note\"; NAME=method",
            "form-data; name=\"note\"; name*=UTF-8''method", "form-data; name*=UTF-8''method",
            "form-data; name*=UTF-8''method; name=\"note\"", "form-data; name*0=\"met\"; name*1=\"hod\"",
            "form-data; name=\"=?UTF-8?B?bWV0aG9k?=\"", "form-data; name=\"me =?UTF-8?Q?thod?=\"",
            "form-data; name=\"note\"\r\nContent-Disposition: form-data; name=\"method\"",
            "form-data; name=\"note\\\"; name=\"method\"", "form-data; name=note method", "form-data; name=\"note\"method\"",
            "form-data; name=\"note\" name=\"method\"", "form-data name=\"method\"", "form-dataset; name=\"method\"",
            "form-data; \"x; name=\"method\"", "form-data; x; name=\"method\"", "form-data; name=\"note",
            "form-data; name=\"f\"; filename=\"a.txt\"; filename=\"b.txt\"",
            "form-data; name=\"f\"; filename*=UTF-8''a.txt; filename*=UTF-8''b.txt",
            "form-data; name=\"f\"; filename*0=\"a.\"; filename*1=\"txt\""})
    @DisplayName("should use nothing of a form with a part in which two names could be found")
    void shouldRefuseForm_whenNameIsAmbiguous(String disposition) {
        assertRefused(read(request(text("t", "1"), part("Content-Disposition: " + disposition, "x"))), UNREADABLE);
    }

    /** The library takes it off together with the blanks around the name. */
    @ParameterizedTest
    @ValueSource(strings = {
            "name=\"=?UTF-8?B?bWV0aG9kAA==?=\"", "name=\"=?UTF-8?Q?=00method?=\"", "name*=UTF-8''method%00",
            "name=\"f\"; filename*=UTF-8''report.pdf%00", "name=\"f\"; filename*=UTF-8''%00report.pdf",
            "name=\"f\"; filename=\"=?UTF-8?B?cmVwb3J0LnBkZgA=?=\""})
    @DisplayName("should use nothing of a form with a NUL character at the edge of a coded name")
    void shouldRefuseForm_whenCodedNameHidesNul(String names) {
        assertRefused(read(request(text("t", "1"), part("Content-Disposition: form-data; " + names, "x"))), UNREADABLE);
    }

    /** The firewall takes such a character for a part of the name, and other programs do not show it. */
    @ParameterizedTest
    @ValueSource(strings = {"\tmethod", "method\t", "\u0001method", "method\u001f", "meth\u0001od", "method\u007f"})
    @DisplayName("should use nothing of a form with a control character in the name of a field")
    void shouldRefuseForm_whenNameHasControlCharacter(String field) {
        assertRefused(read(request(text("t", "1"), text(field, "x"))), UNREADABLE);
        assertRefused(read(request(text("t", "1"), file(field, "a.txt", null, "x"))), UNREADABLE);
    }

    /** As in a form without files, and as the firewall sees it. An installed eForm can have such a name. */
    @ParameterizedTest
    @ValueSource(strings = {" method", "method ", "  method  ", " a=?b "})
    @DisplayName("should take a name with a blank at its edge for the name of another field")
    void shouldKeepBlank_atEdgeOfName(String field) {
        assertThat(read(request(text(field, "0"), text(field.trim(), "1"))).values())
                .containsExactly(Map.entry(field, List.of("0")), Map.entry(field.trim(), List.of("1")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a=?b", "=?", "=?a", "=?UTF-8?X?bWV0aG9k?=", "a;b", "a'b", "name=x", "filename*=UTF-8''x", "a\\b",
            "\u6f22 \u00e9", "a%22b", "a\\\"b"})
    @DisplayName("should keep a field name with marks that mean something elsewhere")
    void shouldKeepName_withUnusualMarks(String field) {
        assertThat(read(request(text(field, "x"))).values()).containsExactly(Map.entry(field, List.of("x")));
    }

    @Test
    @DisplayName("should accept an eForm with pictures in its fields")
    void shouldAcceptLongTexts_upToTheirLimit() {
        String half = "x".repeat(FormTexts.MAX_BYTES / 2);

        assertThat(read(request(text("a", half), text("b", half))).values().get("b").get(0)).hasSize(half.length());
        assertRefused(read(request(text("a", half), text("b", half), text("c", "x"))),
                UploadRefusal.of(UploadRefusal.TEXT_TOO_LONG, 16));
    }

    @Test
    @DisplayName("should use nothing of a form with too many fields or files")
    void shouldRefuseForm_withTooManyParts() {
        IntFunction<byte[]> field = i -> text("t" + i, "1");
        IntFunction<byte[]> file = i -> file("f", i + ".txt", null, "1");
        IntFunction<byte[]> nobody = i -> part("Content-Disposition: form-data", "1");

        assertThat(read(request(parts(256, field))).values()).hasSize(256);
        assertThat(read(request(parts(256, file), parts(255, field), parts(1, nobody))).refusal()).isEmpty();
        assertRefused(read(request(parts(257, field))), UploadRefusal.of(UploadRefusal.TOO_MANY_FIELDS, 256));
        assertRefused(read(request(parts(1, field), parts(257, file))), UploadRefusal.of(UploadRefusal.TOO_MANY_FILES, 256));
        assertRefused(read(request(parts(1, field), parts(512, nobody))), UploadRefusal.of(UploadRefusal.TOO_MANY_FIELDS, 256));
    }

    @Test
    @DisplayName("should allow long file names, and refuse a part with a huge header")
    void shouldLimitHeaders_ofOnePart() {
        String name = "\u6f22".repeat(255);

        assertThat(read(request(text("t", "1"), file("f", name, null, "x"))).refusal()).isEmpty();
        assertRefused(read(request(text("t", "1"), part("X-Long: " + "x".repeat(MultipartParts.MAX_PART_HEADER_BYTES)
                + "\r\nContent-Disposition: form-data; name=\"a\"", "x"))), UNREADABLE);
    }

    private static Stream<Arguments> formsThatDidNotArrive() {
        byte[] whole = body(text("t", "1"), text("method", "delete"), text("confirmed", "no"));
        int secondField = new String(whole, StandardCharsets.UTF_8).indexOf("delete");
        MockHttpServletRequest noBoundary = withBody(whole);
        noBoundary.setContentType("multipart/form-data");
        MockHttpServletRequest twoBoundaries = withBody(whole);
        twoBoundaries.setContentType(PostedForm.TYPE + "; boundary=other");
        return Stream.of(
                Arguments.of("the body ends inside a field", withBody(Arrays.copyOf(whole, secondField + 3))),
                Arguments.of("the body ends inside the headers", withBody(Arrays.copyOf(whole, secondField - 10))),
                Arguments.of("the last line is missing", withBody(Arrays.copyOf(whole, whole.length - 5))),
                Arguments.of("the body ends inside the first line", withBody(Arrays.copyOf(whole, 5))),
                Arguments.of("the body is empty", withBody(new byte[0])),
                Arguments.of("the body is something else", withBody("t=1&method=delete".getBytes(StandardCharsets.UTF_8))),
                Arguments.of("a part has parts of its own", request(text("t", "1"), file("f", "a.txt", "Multipart/Mixed; boundary=in", "x"),
                        text("method", "delete"))),
                Arguments.of("the connection broke", brokenAfter(secondField + 3, text("t", "1"), text("method", "delete"))),
                Arguments.of("there is no boundary", noBoundary),
                Arguments.of("there are two boundaries", twoBoundaries),
                Arguments.of("a file name has a NUL character", request(text("t", "1"), file("f", "a\0.txt", null, "x"))),
                Arguments.of("a field name has a NUL character", request(text("t", "1"), text("me\0thod", "delete"))),
                Arguments.of("a field name ends with a NUL character", request(text("t", "1"), text("method\0", "delete"))),
                Arguments.of("a coded field name has a NUL character",
                        request(text("t", "1"), text("=?UTF-8?B?bWUAdGhvZA==?=", "delete"))),
                Arguments.of("a field name is coded wrongly", request(text("t", "1"), text("=?UTF-8?B?a?=", "x"))),
                Arguments.of("a file name is coded wrongly", request(text("t", "1"), file("f", "=?UTF-8?B?a?=", null, "x"))),
                Arguments.of("the name of a file input is coded wrongly",
                        request(text("t", "1"), file("=?UTF-8?B?a?=", "a.txt", null, "x"))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formsThatDidNotArrive")
    @DisplayName("should use nothing of a form that did not arrive whole")
    void shouldRefuseForm_whenIncomplete(String why, MockHttpServletRequest request) {
        try (LogCapture log = LogCapture.forLogger(FormTexts.class)) {
            assertRefused(read(request), UNREADABLE);

            assertThat(log.messages()).singleElement().asString()
                    .startsWith("A form with files was refused: upload.refused.unreadable")
                    .doesNotContain("FAKE").doesNotContain("a.txt").doesNotContain("method");
        }
    }

    @Test
    @DisplayName("should notice a body above 50 MiB, whether it says so or not")
    void shouldRefuseForm_whenBodyIsTooLarge() {
        byte[] head = ("--" + PostedForm.BOUNDARY + "\r\nContent-Disposition: form-data; name=\"f\"; filename=\"big\"\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        InputStream endless = new InputStream() {
            private long sent;

            @Override
            public int read() {
                return sent++ < head.length ? head[(int) sent - 1] : 'x';
            }
        };
        MockHttpServletRequest announced = new MockHttpServletRequest("POST", "/upload") {
            @Override
            public long getContentLengthLong() {
                return MultipartParts.MAX_BODY_BYTES + 1;
            }
        };
        announced.setContentType(PostedForm.TYPE);
        announced.setContent(body(text("t", "1")));

        assertRefused(read(announced), UploadRefusal.of(UploadRefusal.TOO_LARGE, 50L));
        assertRefused(read(inChunks(endless)), UploadRefusal.of(UploadRefusal.TOO_LARGE, 50L));
    }

    @Test
    @DisplayName("should accept a form without fields")
    void shouldFindNothing_whenFormHasNoFields() {
        FormTexts form = read(request(new byte[0][]));

        assertThat(form.values()).isEmpty();
        assertThat(form.refusal()).isEmpty();
    }

    /** Reads it as the filters do, through the wrapper that keeps the body for the next reader. */
    private static FormTexts read(HttpServletRequest request) {
        return new MultiReadHttpServletRequest(request).texts();
    }

    private static byte[][] parts(int count, IntFunction<byte[]> part) {
        return IntStream.range(0, count).mapToObj(part).toArray(byte[][]::new);
    }

    private static MockHttpServletRequest request(byte[][]... parts) {
        return PostedForm.request(Arrays.stream(parts).flatMap(Arrays::stream).toArray(byte[][]::new));
    }

    private static MockHttpServletRequest request(byte[]... parts) {
        return PostedForm.request(parts);
    }

    private static void assertRefused(FormTexts form, UploadRefusal reason) {
        assertThat(form.refusal()).contains(reason);
        assertThat(form.values()).isEmpty();
    }
}
