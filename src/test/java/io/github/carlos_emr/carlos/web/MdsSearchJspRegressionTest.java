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
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the MDS search JSP against server-side tags leaking into JavaScript.
 *
 * @since 2026-05-19
 */
@DisplayName("MDS search JSP regressions")
@Tag("unit")
@Tag("regression")
@Tag("security")
class MdsSearchJspRegressionTest {

    private static final Pattern SCRIPT_BLOCK_PATTERN = Pattern.compile("(?is)<script\\b[^>]*>(.*?)</script>");
    private static final Pattern ENCODED_PROVIDER_INPUT_PATTERN = Pattern.compile(
            "(?is)<input\\s+type=\"hidden\"\\s+name=\"providerNo\"\\s+value=\"\\$\\{carlos:forHtmlAttribute\\(page\\.providerNo\\)\\}\">");
    private static final Pattern SEARCH_PROVIDER_INPUT_PATTERN = Pattern.compile(
            "(?is)<input\\s+type=\"hidden\"\\s+name=\"searchProviderNo\"\\s+id=\"provfind\"\\s*/>");
    private static final Path SEARCH_JSP = projectBaseDirectory()
            .resolve(Path.of("src", "main", "webapp", "WEB-INF", "jsp", "oscarMDS", "Search.jsp"));
    private static final Path SEARCH_JS = projectBaseDirectory()
            .resolve(Path.of("src", "main", "webapp", "js", "mds", "search.js"));

    @Test
    @DisplayName("should encode providerNo as HTML attribute without leaking server tags into JavaScript")
    void shouldEncodeProviderNoAsHtmlAttribute_withoutServerTagsInJavaScript() throws IOException {
        String jsp = Files.readString(SEARCH_JSP, StandardCharsets.UTF_8);
        String js = Files.readString(SEARCH_JS, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("method=\"POST\"")
                .contains("/documentManager/InboxManageIndex")
                .contains("data-provider-search-url=\"${pageContext.request.contextPath}/provider/SearchProviderForLab\"")
                .doesNotContain("request.getParameter")
                .doesNotContain("<%=")
                .doesNotContain("<e:")
                .doesNotContain("<fn:");
        assertThat(ENCODED_PROVIDER_INPUT_PATTERN.matcher(jsp).find())
                .as("providerNo hidden input must OWASP htmlAttribute-encode model property")
                .isTrue();
        assertThat(SEARCH_PROVIDER_INPUT_PATTERN.matcher(jsp).find())
                .as("searchProviderNo hidden input must not echo request parameters")
                .isTrue();
        assertThat(SCRIPT_BLOCK_PATTERN.matcher(jsp).results())
                .as("Search.jsp must have zero inline script blocks")
                .allMatch(m -> m.group(1).isBlank());
        assertThat(js)
                .contains("window.jQuery('#provfind')")
                .contains("provfind.val('-1')")
                .contains("carlosPage.get(url)")
                .doesNotContain("request.getParameter")
                .doesNotContain("<%")
                .doesNotContain("<c:")
                .doesNotContain("<carlos:");
    }

    private static Path projectBaseDirectory() {
        String baseDirectory = System.getProperty(
                "maven.multiModuleProjectDirectory",
                System.getProperty("basedir", System.getProperty("user.dir")));
        Path projectBase = Path.of(baseDirectory).toAbsolutePath().normalize();
        assertThat(projectBase.resolve("pom.xml"))
                .as("CARLOS project base directory should contain pom.xml")
                .exists();
        assertThat(projectBase.resolve("src/main/webapp"))
                .as("CARLOS project base directory should contain web application sources")
                .isDirectory();
        return projectBase;
    }
}
