/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every DHDR security object the controllers check is created and granted to the admin role by the
 * Ontario migration, so no administration page is unreachable after an upgrade.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrPrivilegesUnitTest {

    private static final Path MIGRATION =
            Path.of("database", "mysql", "migration", "on", "V1.0.59.87__cms_and_dhdr_pcoi_foundation.sql");

    private static String migration() throws IOException {
        return Files.readString(MIGRATION, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should create both administration objects")
    void shouldSeedSecurityObjects_inMigration() throws IOException {
        String sql = migration();

        for (String object : new String[] {DhdrPrivileges.ADMIN_CONFIG, DhdrPrivileges.ADMIN_AUDIT}) {
            assertThat(sql).containsPattern(Pattern.compile(
                    "INSERT INTO secObjectName[^;]*SELECT '" + Pattern.quote(object) + "'", Pattern.DOTALL));
        }
    }

    @Test
    @DisplayName("should grant the settings in full and the report read-only to the admin role")
    void shouldGrantAdminRole_inMigration() throws IOException {
        String sql = migration();

        assertThat(sql).containsPattern(Pattern.compile(
                "INSERT INTO secObjPrivilege[^;]*SELECT 'admin', '" + Pattern.quote(DhdrPrivileges.ADMIN_CONFIG)
                        + "', 'x'", Pattern.DOTALL));
        assertThat(sql).containsPattern(Pattern.compile(
                "INSERT INTO secObjPrivilege[^;]*SELECT 'admin', '" + Pattern.quote(DhdrPrivileges.ADMIN_AUDIT)
                        + "', 'r'", Pattern.DOTALL));
    }
}
