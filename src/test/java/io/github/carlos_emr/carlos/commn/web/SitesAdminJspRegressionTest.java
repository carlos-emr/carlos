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
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Satellite-sites Admin pages, as pages (issue #4700): the detail form sends the fields of
 * {@link SiteForm} and is filled from the site, and the list opens a site through a link. The
 * browser check {@code admin-manage-sites} drives the same pages live (with {@code multisites=on}).
 */
@Tag("unit")
@Tag("web")
@DisplayName("Satellite-sites Admin JSP regressions")
class SitesAdminJspRegressionTest extends CarlosUnitTestBase {

    private static final Path LIST_JSP = Path.of("src/main/webapp/WEB-INF/jsp/admin/sitesAdmin.jsp");
    private static final Path DETAIL_JSP = Path.of("src/main/webapp/WEB-INF/jsp/admin/sitesAdminDetail.jsp");
    private static final Pattern FIELD = Pattern.compile("<(?:input|select)\\b[^>]*\\bname=\"(\\w+)\"");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** A field that the record does not have would be lost, and one that the page does not have would be stored empty. */
    @Test
    @DisplayName("should send exactly the fields of the form record")
    void shouldSendTheFieldsOfTheRecord_forEveryField() throws IOException {
        List<String> sent = FIELD.matcher(read(DETAIL_JSP)).results().map(field -> field.group(1)).toList();

        assertThat(sent).containsExactlyInAnyOrder(Arrays.stream(SiteForm.class.getRecordComponents())
                .map(RecordComponent::getName).toArray(String[]::new));
    }

    /** An opened site shows its stored values, and its hidden id makes Save update it instead of adding one. */
    @Test
    @DisplayName("should fill each text field and the hidden id from the site, encoded for the attribute")
    void shouldFillFields_fromSite() throws IOException {
        String page = read(DETAIL_JSP);

        for (String field : List.of("name", "shortName", "bgColor", "phone", "fax", "address", "city", "postal",
                "providerIdFrom", "providerIdTo", "siteId")) {
            assertThat(page).containsPattern(Pattern.compile(
                    "name=\"" + field + "\"[^>]*value=\"\\$\\{carlos:forHtmlAttribute\\(site\\." + field + "\\)\\}\""));
        }
        assertThat(page).contains("name=\"status\" value=\"1\" <c:if test=\"${site.status == 1}\">checked</c:if>");
        assertThat(page).contains("<c:if test=\"${site.province == code}\">selected</c:if>");
    }

    /** A longer text would not fit into its column, so the form does not let anybody type one. */
    @Test
    @DisplayName("should take no more characters than the column holds")
    void shouldLimitText_toLengthOfColumn() throws IOException {
        String page = read(DETAIL_JSP);

        Map.of("shortName", 10, "address", 255, "city", 25, "postal", 10).forEach((field, length) ->
                assertThat(page).containsPattern("name=\"" + field + "\" maxlength=\"" + length + "\""));
    }

    /** Each visible field of the form has an id, and its caption is a {@code <label for>} that id. */
    @Test
    @DisplayName("should label every visible site field with its caption")
    void shouldLabelEveryVisibleField_withCaption() throws IOException {
        String page = read(DETAIL_JSP);
        Matcher field = Pattern.compile("<(input|select)\\b(?![^>]*type=\"hidden\")(?![^>]*type=\"submit\")[^>]*name=\"(\\w+)\"[^>]*>").matcher(page);
        int labelled = 0;
        while (field.find()) {
            Matcher id = Pattern.compile("\\bid=\"([^\"]+)\"").matcher(field.group());
            assertThat(id.find()).as("%s has no id", field.group(2)).isTrue();
            assertThat(page).as("%s has no label", field.group(2)).contains("<label for=\"" + id.group(1) + "\">");
            labelled++;
        }
        assertThat(labelled).isEqualTo(12);
    }

    /** A save missing a required field comes back to the form naming each one. */
    @Test
    @DisplayName("should name each missing required field on the form")
    void shouldNameMissingFields_onForm() throws IOException {
        assertThat(read(DETAIL_JSP)).containsSubsequence(
                "<c:forEach items=\"${missingFields}\" var=\"labelKey\">",
                "<li><fmt:message key=\"errors.required\"><fmt:param><fmt:message key=\"${labelKey}\"/></fmt:param></fmt:message></li>");
    }

    @Test
    @DisplayName("should open a site from the list by its number")
    void shouldOpenSite_fromTheList() throws IOException {
        assertThat(read(LIST_JSP)).contains("/admin/ManageSitesEdit?siteId=${carlos:forUriComponent(site.siteId)}");
    }
}
