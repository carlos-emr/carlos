/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.utility.BuildInfo;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockServletContext;

/**
 * Unit tests for {@link ChartSpaceAssetVersion}: the token changes with the build and with a
 * replaced ChartSpace file, and stays the same otherwise.
 */
@Tag("unit")
@DisplayName("ChartSpaceAssetVersion")
class ChartSpaceAssetVersionUnitTest {

    @TempDir
    Path webapp;

    private static BuildInfo build(String tag, String date) {
        BuildInfo build = mock(BuildInfo.class);
        when(build.getBuildTag()).thenReturn(tag);
        when(build.getBuildDate()).thenReturn(date);
        return build;
    }

    /** An unpacked web application holding the ChartSpace stylesheet and two scripts. */
    private MockServletContext unpacked() throws IOException {
        Files.createDirectories(webapp.resolve("js/chartspace"));
        Files.createDirectories(webapp.resolve("css"));
        for (String file : new String[] {"js/chartspace/chartspace.js", "js/chartspace/chartspace-rows.js", "css/chartspace.css"}) {
            Path path = Files.writeString(webapp.resolve(file), "/* FAKE */");
            Files.setLastModifiedTime(path, FileTime.fromMillis(1_000_000L));
        }
        return new MockServletContext("file:" + webapp.toAbsolutePath());
    }

    @Test
    @DisplayName("should give a short hex token that hides the build version")
    void shouldGiveShortHexToken_withoutBuildVersion() {
        String token = ChartSpaceAssetVersion.of(null, build("2026.12.0-FAKE", "2026-12-04 10:00 AM"));

        assertThat(token).matches("[0-9a-f]{10}").doesNotContain("2026");
    }

    @Test
    @DisplayName("should change when the build changes, and only then")
    void shouldChangeToken_whenBuildChanges() {
        String first = ChartSpaceAssetVersion.of(null, build("2026.12.0-FAKE", "2026-12-04 10:00 AM"));

        assertThat(ChartSpaceAssetVersion.of(null, build("2026.12.0-FAKE", "2026-12-04 10:00 AM"))).isEqualTo(first);
        assertThat(ChartSpaceAssetVersion.of(null, build("2026.12.0-FAKE", "2026-12-04 11:00 AM"))).isNotEqualTo(first);
        assertThat(ChartSpaceAssetVersion.of(null, build("2026.12.1-FAKE", "2026-12-04 10:00 AM"))).isNotEqualTo(first);
    }

    @Test
    @DisplayName("should change when a ChartSpace script is replaced without a rebuild")
    void shouldChangeToken_whenScriptReplaced() throws IOException {
        MockServletContext context = unpacked();
        BuildInfo build = build("2026.12.0-FAKE", "2026-12-04 10:00 AM");
        String before = ChartSpaceAssetVersion.of(context, build);

        Files.setLastModifiedTime(webapp.resolve("js/chartspace/chartspace-rows.js"), FileTime.fromMillis(2_000_000L));

        assertThat(ChartSpaceAssetVersion.changes(context)).contains("/js/chartspace/chartspace-rows.js=2000000;");
        assertThat(ChartSpaceAssetVersion.of(context, build)).isNotEqualTo(before);
    }

    @Test
    @DisplayName("should change when a replaced script is still older than another ChartSpace file")
    void shouldChangeToken_whenReplacedFileIsNotNewest() throws IOException {
        MockServletContext context = unpacked();
        BuildInfo build = build("2026.12.0-FAKE", "2026-12-04 10:00 AM");
        Files.setLastModifiedTime(webapp.resolve("css/chartspace.css"), FileTime.fromMillis(3_000_000L));
        String before = ChartSpaceAssetVersion.of(context, build);

        Files.setLastModifiedTime(webapp.resolve("js/chartspace/chartspace.js"), FileTime.fromMillis(2_000_000L));

        assertThat(ChartSpaceAssetVersion.of(context, build)).isNotEqualTo(before);
    }

    @Test
    @DisplayName("should read the stylesheet's change time too")
    void shouldReadStylesheetTime_forChanges() throws IOException {
        MockServletContext context = unpacked();
        Files.setLastModifiedTime(webapp.resolve("css/chartspace.css"), FileTime.fromMillis(3_000_000L));

        assertThat(ChartSpaceAssetVersion.changes(context)).startsWith("/css/chartspace.css=3000000;");
    }

    @Test
    @DisplayName("should fall back to the build stamp when the files are not on disk")
    void shouldUseBuildOnly_whenFilesNotOnDisk() {
        MockServletContext packed = new MockServletContext("file:" + webapp.resolve("missing").toAbsolutePath());

        assertThat(ChartSpaceAssetVersion.changes(packed)).isEmpty();
        assertThat(ChartSpaceAssetVersion.changes(null)).isEmpty();
    }
}
