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
    private static final Path PROVIDER_ROLE_JS =
            Path.of("src", "main", "webapp", "js", "admin", "providerRole.js");

    @Test
    @DisplayName("should only draw what its controller hands over, also the roles that may be given")
    void shouldReadNothingItself_forTheListAndItsChoices() throws IOException {
        assertThat(readFile(PROVIDER_ROLE_JSP))
                .contains("<c:forEach items=\"${roleList.assignableRoles}\" var=\"role\">")
                .doesNotContain("SpringUtils").doesNotContain("LogAction").doesNotContain("Dao");
    }

    @Test
    @DisplayName("should write the primary-role provider and role values through the HTML attribute encoder")
    void shouldEncodeScriptItemValues_inPrimaryRoleScript() throws IOException {
        String jsp = readFile(PROVIDER_ROLE_JSP);

        // Each active row is emitted as encoded data attributes read by providerRole.js.
        assertThat(jsp)
                .contains("data-provider-no=\"${carlos:forHtmlAttribute(entry.providerNo)}\"")
                .contains("data-role-id=\"${carlos:forHtmlAttribute(entry.roleId)}\"")
                .contains("data-role-name=\"${carlos:forHtmlAttribute(entry.roleName)}\"")
                .doesNotContain("<script>");
    }

    @Test
    @DisplayName("should build the primary-role options with DOM APIs so a role name stays text")
    void shouldBuildPrimaryRoleOptions_withDomApis() throws IOException {
        String js = readFile(PROVIDER_ROLE_JS);

        // roleName is read back to its stored characters, so it must not be pasted into HTML.
        assertThat(js)
                .contains("roleSelect.append(window.jQuery('<option>').val(items[i].roleName).text(items[i].roleName));")
                .doesNotContain("'<option value=\"' + items[i].roleName");
    }

    private static String readFile(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
