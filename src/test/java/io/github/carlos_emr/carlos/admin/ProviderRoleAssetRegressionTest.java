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
package io.github.carlos_emr.carlos.admin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards Assign Role JSP behavior that is otherwise only exercised when the
 * container renders the page (JSPs compile under the {@code jspc} profile, not
 * in the default build).
 *
 * @since 2026-09-04
 */
@DisplayName("Provider role asset regressions")
@Tag("unit")
@Tag("admin")
class ProviderRoleAssetRegressionTest {

    private static final Path PROVIDER_ROLE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "admin", "providerRole.jsp");

    @Test
    @DisplayName("should only draw what its controller hands over, also the roles that may be given")
    void shouldReadNothingItself_forTheListAndItsChoices() throws IOException {
        assertThat(readProviderRoleJsp())
                .contains("<c:forEach items=\"${roleList.assignableRoles}\" var=\"role\">")
                .doesNotContain("SpringUtils").doesNotContain("LogAction").doesNotContain("Dao");
    }

    @Test
    @DisplayName("should write the primary-role script's provider and role values through the JavaScript encoder")
    void shouldEncodeScriptItemValues_inPrimaryRoleScript() throws IOException {
        String jsp = readProviderRoleJsp();

        // Each row becomes a JavaScript string literal in the items array, so every value needs the block encoder.
        assertThat(jsp)
                .contains("providerNo: \"<carlos:encode value=\"${entry.providerNo}\" context=\"javaScriptBlock\"/>\"")
                .contains("role_id: \"<carlos:encode value=\"${entry.roleId}\" context=\"javaScriptBlock\"/>\"")
                .contains("roleName: \"<carlos:encode value=\"${entry.roleName}\" context=\"javaScriptBlock\"/>\"")
                .doesNotContainPattern("(providerNo|role_id|roleName): \"(<%=|\\$)");
    }

    @Test
    @DisplayName("should build the primary-role options with DOM APIs so a role name stays text")
    void shouldBuildPrimaryRoleOptions_withDomApis() throws IOException {
        String jsp = readProviderRoleJsp();

        // roleName is decoded back to its stored characters in the script, so it must not be pasted into HTML.
        assertThat(jsp)
                .contains("$(\"#primaryRoleRole\").append($('<option>').val(items[i].roleName).text(items[i].roleName));")
                .doesNotContain("'<option value=\"' + items[i].roleName");
    }

    private static String readProviderRoleJsp() throws IOException {
        return Files.readString(PROVIDER_ROLE_JSP, StandardCharsets.UTF_8);
    }
}
