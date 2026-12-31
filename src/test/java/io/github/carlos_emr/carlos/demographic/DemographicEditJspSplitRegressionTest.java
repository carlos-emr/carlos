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
package io.github.carlos_emr.carlos.demographic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source-level regressions for the master demographic edit JSP split.
 *
 * <p>As one page the master record needs a {@code _jspService} method larger
 * than the JVM's 65,535-byte method-code limit. These tests pin the dynamic
 * fragment includes so future edits do not silently reintroduce an oversized
 * JSP target.</p>
 *
 * @since 2026-05-21
 */
@DisplayName("Demographic edit JSP split regression tests")
@Tag("unit")
@Tag("demographic")
class DemographicEditJspSplitRegressionTest {

    private static final Path WEBAPP_ROOT = projectRoot().resolve("src/main/webapp");
    private static final Path MASTER_JSP = WEBAPP_ROOT.resolve("WEB-INF/jsp/demographic/edit.jsp");
    private static final Pattern JSP_INCLUDE = Pattern.compile(
            "(?is)<jsp:include\\b([^>]*)>(.*?)</jsp:include>|<jsp:include\\b([^>]*)/\\s*>");
    private static final Pattern JSP_PAGE_ATTRIBUTE = Pattern.compile("\\bpage\\s*=\\s*(['\"])(.*?)\\1");
    private static final Set<String> REQUIRED_EDIT_FRAGMENTS = Set.of(
            "edit-view.jsp", "edit-form-personal.jsp", "edit-form-clinical.jsp");

    @Test
    @DisplayName("should render demographic edit through dynamic JSP fragments")
    void shouldUseDynamicFragments_forMasterEditPage() throws IOException {
        String masterJsp = Files.readString(MASTER_JSP, StandardCharsets.UTF_8);

        Set<String> editFragmentIncludes = jspIncludePages(masterJsp);
        editFragmentIncludes.removeIf(page -> !page.startsWith("edit-") || !page.endsWith(".jsp"));

        // These fragments are the split contract that keeps the generated _jspService methods below the JVM limit.
        assertThat(editFragmentIncludes)
                .containsExactlyInAnyOrderElementsOf(REQUIRED_EDIT_FRAGMENTS);
    }

    @Test
    @DisplayName("should parse include pages with optional JSP params")
    void shouldParseIncludePages_withOptionalJspParams() {
        String jsp = """
                <jsp:include page="edit-view.jsp">
                    <jsp:param name="section" value="view"/>
                </jsp:include>
                <jsp:include flush="true" page='edit-form-personal.jsp' />
                """;

        assertThat(jspIncludePages(jsp))
                .containsExactlyInAnyOrder("edit-view.jsp", "edit-form-personal.jsp");
    }

    private static String pageAttribute(Matcher jspTagMatcher) {
        String attributes = jspTagMatcher.group(1) != null ? jspTagMatcher.group(1) : jspTagMatcher.group(3);
        Matcher pageMatcher = JSP_PAGE_ATTRIBUTE.matcher(attributes);
        assertThat(pageMatcher.find())
                .as("JSP tag must declare a page attribute")
                .isTrue();
        return pageMatcher.group(2);
    }

    private static Set<String> jspIncludePages(String jsp) {
        Set<String> pages = new HashSet<>();
        Matcher includeMatcher = JSP_INCLUDE.matcher(jsp);
        while (includeMatcher.find()) {
            pages.add(pageAttribute(includeMatcher));
        }
        return pages;
    }

    private static Path projectRoot() {
        try {
            Path location = Path.of(DemographicEditJspSplitRegressionTest.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            Path current = Files.isRegularFile(location) ? location.getParent() : location;
            while (current != null) {
                if (Files.isDirectory(current.resolve("src/main/webapp"))) {
                    return current;
                }
                current = current.getParent();
            }
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Unable to resolve test class location", e);
        }
        throw new IllegalStateException("Unable to locate CARLOS EMR project root from test classpath");
    }
}
