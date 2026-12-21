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
package io.github.carlos_emr.carlos.lab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the legacy CML and PathNet lab pages to encode every value they read from the lab message (#7108).
 *
 * <p>Both pages printed patient, physician, test, result and comment fields raw. They are reached
 * only where a CML (Ontario) or PathNet (BC) feed is received, but there every field is chosen by
 * the message's sender. PathNet's results, notes and header lines carry {@code <br/>} markers for
 * the HL7 {@code \.br\} escape, so those use the break-marker encoder; every other field is plain
 * text. Each row names the raw form that must not come back and the encoded form that replaced it.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("lab")
@Tag("security")
@DisplayName("CML and PathNet lab page encoding")
class LegacyLabDisplayEncodingJspUnitTest {

    private static final String CML = "src/main/webapp/WEB-INF/jsp/lab/CA/ON/CMLDisplay.jsp";
    private static final String PATHNET = "src/main/webapp/WEB-INF/jsp/lab/CA/BC/labDisplay.jsp";

    private static String read(String file) throws IOException {
        return Files.readString(Path.of(file), StandardCharsets.UTF_8);
    }

    /** A plain-text field: the raw {@code <%= expression %>} form, with any spacing, must be gone outside {@code carlos:encode}. */
    private static Arguments html(String file, String expression) {
        return Arguments.of(file, "(?<!value=')<%=\\s*" + Pattern.quote(expression) + "\\s*%>",
                "<%= SafeEncode.forHtmlContent(" + expression + ") %>");
    }

    private static Arguments literal(String file, String rawForm, String encodedForm) {
        return Arguments.of(file, Pattern.quote(rawForm), encodedForm);
    }

    static Stream<Arguments> labValues() {
        return Stream.of(
                html(CML, "lab.pLastName"), html(CML, "lab.pFirstName"), html(CML, "lab.pDOB"),
                html(CML, "lab.getAge()"), html(CML, "lab.pSex"), html(CML, "lab.pHealthNum"),
                html(CML, "lab.pPhone"), html(CML, "lab.serviceDate"), html(CML, "lab.docNum"),
                html(CML, "lab.accessionNum"), html(CML, "lab.docName"), html(CML, "report.getProviderName()"),
                html(CML, "report.getStatus()"), html(CML, "report.getTimestamp()"),
                html(CML, "gResults.groupName"), html(CML, "thisResult.testName"), html(CML, "thisResult.result"),
                html(CML, "thisResult.abn"), html(CML, "thisResult.getReferenceRange()"), html(CML, "thisResult.units"),
                html(CML, "lab.collectionDate"), html(CML, "thisResult.locationId"), html(CML, "thisResult.description"),
                literal(CML, "<%= (report.getComment().equals(\"\")",
                        "<%= SafeEncode.forHtmlContent((report.getComment().equals(\"\") ? \"no comment\" : \"comment : \" + report.getComment())) %>"),
                html(PATHNET, "lab.pName"), html(PATHNET, "lab.pDOB"), html(PATHNET, "lab.getAge()"),
                html(PATHNET, "lab.pSex"), html(PATHNET, "lab.pHealthNum"), html(PATHNET, "lab.pPhone"),
                html(PATHNET, "lab.patientLocation"), html(PATHNET, "lab.serviceDate"), html(PATHNET, "lab.status"),
                html(PATHNET, "lab.docNum"), html(PATHNET, "lab.accessionNum"), html(PATHNET, "lab.docName"),
                html(PATHNET, "lab.ccedDocs"), html(PATHNET, "rs.getStatus()"), html(PATHNET, "rs.getTimestamp()"),
                html(PATHNET, "gResults.groupName"), html(PATHNET, "thisResult.service_name"),
                html(PATHNET, "thisResult.abn"), html(PATHNET, "thisResult.getReferenceRange()"),
                html(PATHNET, "thisResult.units"), html(PATHNET, "thisResult.timeStamp"),
                html(PATHNET, "thisResult.locationId"), html(PATHNET, "thisResult.resultStatus"),
                literal(PATHNET, "<%=thisResult.result", "<%= SafeEncode.forHtmlContentWithBreakMarkers(thisResult.result) %>"),
                literal(PATHNET, "<%=thisResult.notes", "<%= SafeEncode.forHtmlContentWithBreakMarkers(thisResult.notes) %>"),
                literal(PATHNET, "<%=msg%>", "<%= SafeEncode.forHtmlContentWithBreakMarkers(msg) %>"),
                literal(PATHNET, "testName=<%=thisResult.testName%>",
                        "testName=<%= SafeEncode.forUriComponent(thisResult.testName) %>"),
                literal(PATHNET, "<%=thisResult.testName %>", "<%= SafeEncode.forHtmlContent(thisResult.testName) %>"),
                literal(PATHNET, "value=\"<%= lab.multiLabId %>\"",
                        "value=\"<%= SafeEncode.forHtmlAttribute(lab.multiLabId) %>\""));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("labValues")
    @DisplayName("each value read from the lab message should be printed through the encoder")
    void shouldEncodeLabValue_atEachSink(String file, String rawPattern, String encodedForm) throws IOException {
        String source = read(file);
        assertThat(source).contains(encodedForm);
        assertThat(Pattern.compile(rawPattern).matcher(source).find()).as("raw form %s", rawPattern).isFalse();
    }

    @Test
    @DisplayName("should not encode the patient name twice where carlos:encode already prints it")
    void shouldEncodePatientNameOnce_insideEncodeTags() throws IOException {
        assertThat(read(CML))
                .contains("<carlos:encode value='<%= lab.pLastName %>' context=\"html\"/>")
                .doesNotContain("<carlos:encode value='<%= SafeEncode.");
        assertThat(read(PATHNET)).doesNotContain("<carlos:encode value='<%= SafeEncode.");
    }
}
