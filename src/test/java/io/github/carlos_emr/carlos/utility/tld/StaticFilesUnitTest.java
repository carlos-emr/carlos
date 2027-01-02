/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.tld;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Base64;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.utility.BuildInfo;
import jakarta.servlet.ServletContext;
import jakarta.servlet.jsp.PageContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("Addresses and integrity values of scripts and style sheets")
class StaticFilesUnitTest {

    private static final Path WEBAPP = Path.of(System.getProperty("basedir", "."), "src/main/webapp");
    private static final String BUILD = "?v=" + BuildInfo.assetVersion();
    private static final Pattern VERSION = Pattern.compile("\\d\\.\\d");

    /** A browser that has an old copy asks for the new file only if the address is another one. */
    @Test
    void shouldHaveAVersionInItsAddress_forEachFileOfALibrary() throws IOException {
        List<String> files;
        try (Stream<Path> all = Files.walk(WEBAPP.resolve("library"))) {
            files = all.map(file -> "/" + WEBAPP.relativize(file).toString().replace('\\', '/')).filter(file -> file.matches(".*\\.(?:js|css)")).toList();
        }

        assertThat(files).hasSizeGreaterThan(20).allSatisfy(file -> assertThat(address(file)).isEqualTo(
                "/carlos" + file + (VERSION.matcher(file).find() ? "" : BUILD)));
        assertThat(address("/library/flatpickr/flatpickr.min.css")).endsWith(BUILD);
        assertThat(address("/library/bootstrap/5.3.8/js/bootstrap.min.js")).doesNotContain("?");
        assertThat(address("/js/own-1.2.js")).endsWith(BUILD);
    }

    @Test
    void shouldCalculateTheValueAgain_whenAFileIsReplaced(@TempDir Path folder) throws IOException {
        Path script = Files.writeString(folder.resolve("x.js"), "first");
        Files.setLastModifiedTime(script, FileTime.fromMillis(1_000_000));
        ServletContext application = mock(ServletContext.class);
        when(application.getResource("/js/x.js")).thenReturn(script.toUri().toURL());
        StaticFiles files = StaticFiles.of(application);
        assertThat(files.integrity("/js/x.js")).isEqualTo(integrityOf("first"));

        Files.writeString(script, "second");
        Files.setLastModifiedTime(script, FileTime.fromMillis(2_000_000));

        assertThat(files.integrity("/js/x.js")).isEqualTo(integrityOf("second"));
    }

    private static String integrityOf(String content) {
        return "sha384-" + Base64.getEncoder().encodeToString(DigestUtils.sha384(content));
    }

    private static String address(String file) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        PageContext page = mock(PageContext.class);
        when(page.getRequest()).thenReturn(request);
        return StaticFiles.address(page, file);
    }
}
