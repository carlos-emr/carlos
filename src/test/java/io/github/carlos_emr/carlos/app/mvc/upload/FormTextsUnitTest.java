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
