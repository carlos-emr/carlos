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
package io.github.carlos_emr;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.lang.reflect.Constructor;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that retired legacy CAISI / Toronto RFQ / program-location / facility-filtering
 * settings are warned about and forcibly stripped when loaded into {@link CarlosProperties}.
 *
 * @since 2026-12-13
 */
@Tag("unit")
@Tag("fast")
@Isolated
@DisplayName("CarlosProperties retired legacy keys")
class CarlosPropertiesRetiredLegacyKeysUnitTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("should warn and strip retired caisi, TORONTO_RFQ, useProgramLocation, FILTER_ON_FACILITY, and ModuleNames=Caisi")
    void shouldWarnAndStripRetiredSettings_whenLegacyKeysEnabled() throws Exception {
        Path propsFile = tempDir.resolve("carlos-legacy.properties");
        Files.writeString(propsFile,
                "caisi=on\n"
                        + "TORONTO_RFQ=yes\n"
                        + "useProgramLocation=true\n"
                        + "FILTER_ON_FACILITY=true\n"
                        + "ModuleNames=Tickler,Caisi,Inbox\n");

        CarlosProperties configuration = freshProperties();
        try (LogCapture capture = LogCapture.forLogger(CarlosProperties.class)) {
            configuration.readFromFile(propsFile.toString());

            assertThat(configuration.getProperty("caisi")).isEqualTo("off");
            assertThat(configuration.getProperty("TORONTO_RFQ")).isEqualTo("no");
            assertThat(configuration.getProperty("useProgramLocation")).isEqualTo("false");
            assertThat(configuration.getProperty("FILTER_ON_FACILITY")).isEqualTo("false");
            assertThat(configuration.getProperty("ModuleNames")).isEqualTo("Tickler,Inbox");
            assertThat(configuration.isPropertyActive("caisi")).isFalse();
            assertThat(configuration.isPropertyActive("TORONTO_RFQ")).isFalse();
            assertThat(configuration.isPropertyActive("useProgramLocation")).isFalse();
            assertThat(configuration.isFacilityFilteringEnabled()).isFalse();

            String joinedWarnings = String.join("\n", capture.messages());
            assertThat(joinedWarnings)
                    .contains("Legacy 'caisi' setting is retired")
                    .contains("Legacy 'TORONTO_RFQ' setting is retired")
                    .contains("Legacy 'useProgramLocation' setting is retired")
                    .contains("Legacy 'FILTER_ON_FACILITY' setting is retired")
                    .contains("Legacy 'Caisi' entry in 'ModuleNames' is retired");
        }
    }

    @Test
    @DisplayName("should not warn when retired settings are already off or absent")
    void shouldNotWarn_whenRetiredSettingsDisabledOrAbsent() throws Exception {
        Path propsFile = tempDir.resolve("carlos-clean.properties");
        Files.writeString(propsFile,
                "caisi=off\n"
                        + "TORONTO_RFQ=no\n"
                        + "useProgramLocation=false\n"
                        + "ModuleNames=Tickler,Inbox\n");

        CarlosProperties configuration = freshProperties();
        try (LogCapture capture = LogCapture.forLogger(CarlosProperties.class)) {
            configuration.readFromFile(propsFile.toString());

            assertThat(configuration.getProperty("ModuleNames")).isEqualTo("Tickler,Inbox");
            assertThat(capture.messages())
                    .noneMatch(msg -> msg.contains("is retired"));
        }
    }

    private static CarlosProperties freshProperties() throws Exception {
        Constructor<CarlosProperties> ctor = CarlosProperties.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
}
