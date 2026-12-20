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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The prescribing screen's DHDR links (plan section 11.2): the legacy page gains only a taglib
 * line, a script include and an Ontario-only placeholder, with no scriptlet expression; the
 * fragment encodes every value and opens the coverage links without a referrer.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrRxLinksJspRegressionUnitTest {

    private static final Path JSP_ROOT = Path.of("src/main/webapp/WEB-INF/jsp");
    private static final String PLACEHOLDER = "<oscar:oscarPropertiesCheck property=\"billregion\" value=\"ON\">"
            + "<span id=\"dhdrRxLinks\" hidden></span></oscar:oscarPropertiesCheck>";
    private static final Pattern EL = Pattern.compile("\\$\\{([^}]*)}");

    private static String read(String relative) throws IOException {
        return Files.readString(JSP_ROOT.resolve(relative), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should hold the DHDR placeholder beside Timeline Drug Profile on Ontario installs only")
    void shouldPlacePlaceholder_besideTimelineDrugProfile() throws IOException {
        String page = read("rx/SearchDrug3.jsp");

        assertThat(page).contains("<%@ taglib uri=\"/WEB-INF/oscar-tag.tld\" prefix=\"oscar\" %>");
        int timeline = page.indexOf("<fmt:message key=\"SearchDrug.timelineDrugProfile\"/></a>");
        assertThat(timeline).isPositive();
        assertThat(page.indexOf(PLACEHOLDER)).isGreaterThan(timeline);
        assertThat(page.substring(timeline, page.indexOf(PLACEHOLDER))).doesNotContain("</div>");
        assertThat(page.split(Pattern.quote("id=\"dhdrRxLinks\""), -1)).hasSize(2);
    }

    @Test
    @DisplayName("should load the links script deferred and after the Rx patient context")
    void shouldLoadScript_afterRxPatientContext() throws IOException {
        String page = read("rx/SearchDrug3.jsp");
        String include = "<script src=\"${ctx}/share/javascript/dhdr/dhdr-rx-links.js\" defer></script>";

        assertThat(page.indexOf(include)).isGreaterThan(page.indexOf("/share/javascript/rx-patient-context.js"));
        assertThat(page.indexOf("/share/javascript/rx-patient-context.js")).isPositive();
    }

    @Test
    @DisplayName("should map dhdr/rxLinks to its action and the fragment")
    void shouldMapRoute_toFragment() throws IOException {
        String struts = Files.readString(Path.of("src/main/webapp/WEB-INF/classes/struts-integration.xml"),
                StandardCharsets.UTF_8);

        assertThat(struts).contains("<action name=\"dhdr/rxLinks\" "
                + "class=\"io.github.carlos_emr.carlos.integration.dhdr.web.ViewDhdrRxLinks2Action\">")
                .contains("<result name=\"success\">/WEB-INF/jsp/dhdr/rxLinks.jsp</result>");
    }

    @Test
    @DisplayName("should encode every value the fragment writes")
    void shouldEncodeEveryValue_inFragment() throws IOException {
        String fragment = read("dhdr/rxLinks.jsp");

        assertThat(fragment).doesNotContain("<%=").doesNotContain("<script").doesNotContain("javascript:")
                .doesNotContainPattern("\\son[a-z]+=");
        Matcher matcher = EL.matcher(fragment);
        while (matcher.find()) {
            String expression = matcher.group(1);
            int start = matcher.start();
            boolean inEncodeTag = fragment.lastIndexOf("<carlos:encode value=\"", start) == start - 22;
            boolean control = fragment.lastIndexOf("test=\"", start) == start - 6
                    || fragment.lastIndexOf("items=\"", start) == start - 7
                    || fragment.lastIndexOf("value=\"", start) == start - 7 && expression.startsWith("pageContext.");
            assertThat(expression.startsWith("carlos:forHtmlAttribute(") || inEncodeTag || control)
                    .as("unencoded expression ${%s}", expression).isTrue();
        }
    }

    @Test
    @DisplayName("should open the coverage links in a new window without a referrer")
    void shouldOpenCoverageLinks_withoutReferrer() throws IOException {
        String fragment = read("dhdr/rxLinks.jsp");
        int coverage = fragment.indexOf("data-dhdr-link=\"coverage\"");

        assertThat(coverage).isPositive();
        String anchor = fragment.substring(coverage, fragment.indexOf("</a>", coverage));
        assertThat(anchor).contains("target=\"_blank\"").contains("rel=\"noopener noreferrer\"");
        assertThat(fragment).contains("data-dhdr-link=\"history\"");
    }
}
