/**
 * Copyright (c) 2026 CARLOS EMR Project Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins how the Master Record edit form's personal fields (edit-form-personal.jsp) print stored values into
 * {@code value="…"}: through the null-safe encoder in HTML attribute context, so a value holding a double quote,
 * {@code <}, {@code >} or {@code &} is shown and posted back exactly as stored instead of being cut off at the
 * quote and shortened by the next save. The hidden "…Orig" copies of four of them are pinned too; nothing on the
 * server reads them today, but they hold the same stored value and print it the same way.
 *
 * <p>The postal code, phone, work phone, health card number and version code lines are develop's lines
 * (c9b6346229, #2441), so the forward merge leaves them as develop has them.</p>
 *
 * @since 2026-11-17
 */
@DisplayName("Master Record personal form stored-value encoding")
@Tag("unit")
@Tag("demographic")
class MasterRecordPersonalFormEncodingJspUnitTest {

    private static final Path EDIT_FORM_PERSONAL_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp");

    /** Each stored personal value printed into a field: what it is, its expression, and how often it is printed. */
    static Stream<Arguments> storedValues() {
        return Stream.of(
                Arguments.of("postal code", "editPage.postal", 1),
                Arguments.of("residential postal code", "editPage.residentialPostal", 1),
                Arguments.of("home phone", "editPage.phone", 1),
                Arguments.of("home phone extension and its original", "editPage.homePhoneExt", 2),
                Arguments.of("work phone", "editPage.phone2", 1),
                Arguments.of("work phone extension and its original", "editPage.workPhoneExt", 2),
                Arguments.of("cell phone and its original", "editPage.cellPhone", 2),
                Arguments.of("health card number", "editPage.hin", 1),
                Arguments.of("health card version code", "editPage.ver", 1),
                Arguments.of("SIN", "editPage.sin", 1),
                Arguments.of("cytology number and its original", "editPage.cytolNum", 2));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("storedValues")
    @DisplayName("should print each stored personal value through the encoder, never raw")
    void shouldEncodeStoredValue_inFieldAttribute(String field, String expression, int occurrences) throws IOException {
        String jsp = read();

        assertThat(StringUtils.countMatches(jsp,
                "value=\"${carlos:forHtmlAttribute(" + expression + ")}\""))
                .as(field).isEqualTo(occurrences);
        assertThat(jsp).as(field)
                .doesNotContain("value=\"${" + expression + "}\"")
                .doesNotContain("value='${" + expression + "}'")
                .doesNotContain("value=\"<%=")
                .doesNotContain("value='<%=");
    }

    @Test
    @DisplayName("should leave no stored value printed raw into a field value")
    void shouldLeaveNoRawStoredValue_inAnyFieldValue() throws IOException {
        String jsp = read();
        // Every dynamic field value must be encoded for HTML attribute context via
        // ${carlos:forHtmlAttribute(...)} or <carlos:encode value="..." context="htmlAttribute"/>.
        // Any raw EL expression, raw scriptlet expression, unquoted dynamic value, or wrong encoder
        // context fails the scan. The only unencoded EL value allowed is the <jsp:param name="demo">
        // passed to the included First Nations editor rather than rendered into an HTML attribute.
        Pattern unquotedDynamicValue = Pattern.compile("\\bvalue\\s*+=\\s*+[^\"'\\s>]*+(?:\\$\\{|<%)");
        assertThat(unquotedDynamicValue.matcher(jsp).find())
                .as("no unquoted dynamic value attribute").isFalse();

        Pattern valueAttribute = Pattern.compile(
                "(<jsp:param\\b[^>]*?name=\"demo\"\\s+)?(?<!carlos:encode )\\bvalue\\s*+=\\s*+"
                        + "(?:\"(<carlos:encode\\b[^>]*/>|[^\"]*)\"|'(<carlos:encode\\b[^>]*/>|[^']*)')");
        Pattern encodedElValue = Pattern.compile("^\\$\\{carlos:forHtmlAttribute\\([A-Za-z0-9_.]++\\)\\}$");
        Pattern encodedTagValue = Pattern.compile(
                "^<carlos:encode\\s+value=(?:'\\$\\{[A-Za-z0-9_.]++\\}'|\"\\$\\{[A-Za-z0-9_.]++\\}\")"
                        + "\\s+context=[\"']htmlAttribute[\"']\\s*/>$");

        Matcher matcher = valueAttribute.matcher(jsp);
        int checked = 0;
        while (matcher.find()) {
            String attrValue = matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            if (!attrValue.contains("${") && !attrValue.contains("<%") && !attrValue.contains("<carlos:")) {
                continue;
            }
            checked++;
            if (matcher.group(1) != null) {
                assertThat(attrValue).as(matcher.group()).isEqualTo("${editPage.demographicNo}");
            } else {
                assertThat(encodedElValue.matcher(attrValue).matches()
                        || encodedTagValue.matcher(attrValue).matches())
                        .as("expected HTML-attribute-encoded value but found: %s", matcher.group())
                        .isTrue();
            }
        }
        assertThat(checked).as("dynamic field values found by the scan").isPositive();
    }

    private static String read() throws IOException {
        return Files.readString(EDIT_FORM_PERSONAL_JSP, StandardCharsets.UTF_8);
    }
}
