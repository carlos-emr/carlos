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
package io.github.carlos_emr.carlos.utility;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import io.github.carlos_emr.CarlosProperties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link BuildInfo}: tag composition, placeholder hygiene, and the guarantee that
 * the build identity cannot be shadowed by a {@code carlos.properties} override.
 */
@DisplayName("BuildInfo build identity tests")
@Tag("unit")
class BuildInfoUnitTest {

    private static BuildInfo of(String version, String date, String job, String number) {
        Properties properties = new Properties();
        if (version != null) properties.setProperty(BuildInfo.VERSION_KEY, version);
        if (date != null) properties.setProperty(BuildInfo.DATE_KEY, date);
        if (job != null) properties.setProperty(BuildInfo.JOB_KEY, job);
        if (number != null) properties.setProperty(BuildInfo.NUMBER_KEY, number);
        return new BuildInfo(properties);
    }

    /** A build of {@code version} at {@code date} whose scripts and styles have the checksum {@code assets}. */
    private static BuildInfo built(String version, String date, String assets) {
        Properties properties = new Properties();
        properties.setProperty(BuildInfo.VERSION_KEY, version);
        properties.setProperty(BuildInfo.DATE_KEY, date);
        if (assets != null) properties.setProperty(BuildInfo.ASSETS_KEY, assets);
        return new BuildInfo(properties);
    }

    @Test
    @DisplayName("should compose tag from version, job and number when all are stamped")
    void shouldComposeTag_withVersionJobAndNumber() {
        BuildInfo info = of("2026.08.0-alpha11-SNAPSHOT", "2026-09-01 10:15 AM", "carlos-emr-deb", "2026.08.0~alpha11");

        assertThat(info.getBuildTag()).isEqualTo("2026.08.0-alpha11-SNAPSHOT (carlos-emr-deb 2026.08.0~alpha11)");
        assertThat(info.getBuildDate()).isEqualTo("2026-09-01 10:15 AM");
    }

    @Test
    @DisplayName("should return bare version when the build carried no CI stamp")
    void shouldReturnBareVersion_whenNoStamp() {
        BuildInfo info = of("2026.08.0-alpha11", "2026-09-01 10:15 AM", "", "");

        assertThat(info.getBuildTag()).isEqualTo("2026.08.0-alpha11");
        assertThat(info.getJobName()).isEmpty();
        assertThat(info.getBuildNumber()).isEmpty();
    }

    @Test
    @DisplayName("should append only the build number when the job name is absent")
    void shouldAppendNumberOnly_whenJobNameAbsent() {
        BuildInfo info = of("2026.08.0-alpha11", null, null, "20260901-101500");

        assertThat(info.getBuildTag()).isEqualTo("2026.08.0-alpha11 (20260901-101500)");
    }

    @Test
    @DisplayName("should treat unsubstituted placeholders as absent so they never reach the login page")
    void shouldIgnorePlaceholders_whenStampUnsubstituted() {
        BuildInfo info = of("2026.08.0-alpha11", "${build.dateTime}", "${env.JOB_NAME}", "${env.BUILD_NUMBER}");

        assertThat(info.getBuildTag()).isEqualTo("2026.08.0-alpha11");
        assertThat(info.getBuildDate()).isEmpty();
    }

    @Test
    @DisplayName("should own only the exact address it gives its static files")
    void shouldOwnAssetQuery_forItsOwnTokenOnly() {
        BuildInfo info = built("2026.08.0", "2026-09-01 10:15:07 AM", "FAKE-checksum-1");
        BuildInfo next = built("2026.08.0", "2026-09-01 10:15:07 AM", "FAKE-checksum-2");
        String own = "v=" + info.getAssetVersion();

        assertThat(info.isAssetQuery(own)).isTrue();
        assertThat(info.isAssetQuery("v=" + next.getAssetVersion())).as("another build's address").isFalse();
        assertThat(info.isAssetQuery(own + "&x=1")).isFalse();
        assertThat(info.isAssetQuery("x=1&" + own)).isFalse();
        assertThat(info.isAssetQuery("")).isFalse();
        assertThat(info.isAssetQuery(null)).isFalse();
    }

    @Test
    @DisplayName("should own no address without a checksum of its files, which other builds may share")
    void shouldOwnNoAssetQuery_whenChecksumMissing() {
        for (String checksum : new String[]{null, "", "${build.assetChecksum}"}) {
            BuildInfo info = built("2026.08.0", "2026-09-01 10:15:07 AM", checksum);

            assertThat(info.isAssetQuery("v=" + info.getAssetVersion())).as("checksum %s", checksum).isFalse();
        }
    }

    @Test
    @DisplayName("should report unknown when nothing is stamped")
    void shouldReportUnknown_whenNothingStamped() {
        BuildInfo info = new BuildInfo(new Properties());

        assertThat(info.getBuildTag()).isEqualTo("unknown");
        assertThat(info.getVersion()).isEmpty();
        assertThat(info.getBuildDate()).isEmpty();
    }

    @Test
    @DisplayName("should load a placeholder-free stamp from the classpath")
    void shouldLoadStamp_fromClasspath() {
        // The project version is written into target/classes/carlos-build.properties by Maven
        // resource filtering, which pom.xml enables unconditionally for src/main/resources, and the
        // tests only run under that build. So the version MUST be present here: an "unknown" tag
        // is exactly the "build version never updates" regression this PR fixes, and accepting it
        // (as an earlier version of this test did for unfiltered IDE builds) let a renamed key or
        // disabled filtering pass silently.
        BuildInfo info = BuildInfo.fromClasspath();

        assertThat(info.getVersion()).isNotEmpty().doesNotContain("${");
        assertThat(info.getBuildDate()).matches("\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d .+");
        // Written by the checksum step of pom.xml. Without it no browser may keep this build's scripts and styles.
        assertThat(info.isAssetQuery("v=" + info.getAssetVersion())).as("the stamp has the checksum of the static files").isTrue();
        assertThat(info.getBuildTag()).isNotEqualTo("unknown").doesNotContain("${").startsWith(info.getVersion());
    }

    @Test
    @DisplayName("should checksum every script and style sheet of the application in the build")
    void shouldChecksumAllScriptsAndStyles_inTheBuildStep() throws Exception {
        // A file that the step leaves out could change without a new address.
        assertThat(Files.readString(Path.of(System.getProperty("basedir", "."), "pom.xml"))).containsPattern(
                "<checksum [^>]*totalproperty=\"build\\.assetChecksum\\.value\"[^>]*>\\s*"
                        + "<fileset dir=\"src/main/webapp\" includes=\"\\*\\*/\\*\\.js,\\*\\*/\\*\\.css\"/>");
    }

    @Test
    @DisplayName("should not let a carlos.properties buildVersion override shadow the WAR build tag")
    void shouldIgnoreLegacyOverride_forBuildTag() {
        String previous = CarlosProperties.getInstance().getProperty("buildVersion", null);
        try {
            CarlosProperties.getInstance().setProperty("buildVersion", "stale-first-install 2026.08.0~alpha4");

            assertThat(CarlosProperties.getBuildTag()).isEqualTo(BuildInfo.getInstance().getBuildTag());
            assertThat(CarlosProperties.getBuildTag()).doesNotContain("stale-first-install");
        } finally {
            if (previous == null) {
                CarlosProperties.getInstance().remove("buildVersion");
            } else {
                CarlosProperties.getInstance().setProperty("buildVersion", previous);
            }
        }
    }

    @Test
    @DisplayName("should give changed files a new address when both builds carry the same version and date")
    void shouldDeriveAssetVersion_fromTheContentOfTheFiles() {
        // dpkg-buildpackage fixes the build date to the changelog entry, so these two builds differ only in their files.
        BuildInfo first = built("2026.08.0", "2026-09-01 10:15:42 AM", "FAKE-checksum-1");
        BuildInfo changedFiles = built("2026.08.0", "2026-09-01 10:15:42 AM", "FAKE-checksum-2");
        BuildInfo sameFiles = built("2026.08.1", "2026-09-02 11:16:43 AM", "FAKE-checksum-1");

        assertThat(first.getAssetVersion()).matches("[0-9a-f]{10}");
        assertThat(changedFiles.getAssetVersion()).matches("[0-9a-f]{10}").isNotEqualTo(first.getAssetVersion());
        assertThat(sameFiles.getAssetVersion()).as("the same files keep their address").isEqualTo(first.getAssetVersion());
        assertThat(BuildInfo.assetVersion())
                .matches("[0-9a-f]{10}")
                .isEqualTo(BuildInfo.getInstance().getAssetVersion());
    }

    @Test
    @DisplayName("should derive the asset version from build tag and date when the build has no checksum")
    void shouldDeriveAssetVersion_withoutChecksum() {
        BuildInfo first = of("2026.08.0", "2026-09-01 10:15:42 AM", "carlos-emr-deb", "42");
        BuildInfo same = of("2026.08.0", "2026-09-01 10:15:42 AM", "carlos-emr-deb", "42");
        BuildInfo nextSecond = of("2026.08.0", "2026-09-01 10:15:43 AM", "carlos-emr-deb", "42");
        BuildInfo differentNumber = of("2026.08.0", "2026-09-01 10:15:42 AM", "carlos-emr-deb", "43");
        BuildInfo differentVersion = of("2026.08.1", "2026-09-01 10:15:42 AM", "carlos-emr-deb", "42");

        assertThat(first.getAssetVersion()).matches("[0-9a-f]{10}").isEqualTo(same.getAssetVersion());
        assertThat(first.getAssetVersion()).isNotEqualTo(nextSecond.getAssetVersion());
        assertThat(first.getAssetVersion()).isNotEqualTo(differentNumber.getAssetVersion());
        assertThat(first.getAssetVersion()).isNotEqualTo(differentVersion.getAssetVersion());
    }

    @Test
    @DisplayName("should fall back to CI stamp when version is absent")
    void shouldReturnStamp_whenVersionAbsent() {
        BuildInfo info = of("", "2026-09-01 10:15 AM", "carlos-emr-deb", "42");

        assertThat(info.getBuildTag()).isEqualTo("carlos-emr-deb 42");
        assertThat(info.getAssetVersion()).matches("[0-9a-f]{10}");
    }
}
