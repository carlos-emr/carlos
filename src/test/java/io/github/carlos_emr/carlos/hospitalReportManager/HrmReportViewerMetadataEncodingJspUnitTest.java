/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the HRM report viewer to encode every value it reads from the report itself (#7106).
 *
 * <p>An HRM report arrives from an outside sender. Its class, subclasses, authors, message id,
 * sending author, facility numbers, report date text and result status are chosen by that sender,
 * and the viewer printed them raw, several inside {@code <abbr title="...">}. The viewer is also
 * included inline in the inbox ({@code oscarMDS/Page.jsp}), so markup in a report ran in the
 * provider's inbox session. Each row names the raw form that must not come back and the encoded
 * form that replaced it; the category name is clinic data but shares the same select.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("hrm")
@Tag("security")
@DisplayName("HRM report viewer metadata encoding")
class HrmReportViewerMetadataEncodingJspUnitTest {

    private static final Path VIEWER = Path.of("src/main/webapp/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp");

    private static String viewer() throws IOException {
        return Files.readString(VIEWER, StandardCharsets.UTF_8);
    }

    static Stream<Arguments> reportValues() {
        return Stream.of(
                Arguments.of("<td><%=hrmReport.getFirstReportClass() %>",
                        "<td><%= SafeEncode.forHtmlContent(hrmReport.getFirstReportClass()) %>"),
                Arguments.of("<%=(String) subClass.get(1) %>",
                        "<%= SafeEncode.forHtmlContent((String) subClass.get(1)) %>"),
                Arguments.of("<%=(String) subClass.get(2) %>",
                        "<%= SafeEncode.forHtmlContent((String) subClass.get(2)) %>"),
                Arguments.of("title=\"Type: <%=(String) subClass.get(0) %>",
                        "title=\"Type: <%= SafeEncode.forHtmlAttribute((String) subClass.get(0)) %>"),
                Arguments.of("(<%=(String) subClass.get(0) %>",
                        "(<%= SafeEncode.forHtmlContent((String) subClass.get(0)) %>"),
                Arguments.of("<%=((String)subClass.get(4)) %>",
                        "<%= SafeEncode.forHtmlAttribute((String) subClass.get(4)) %>"),
                Arguments.of("title=\"Type: <%=subClass.getSubClass() %>",
                        "title=\"Type: <%= SafeEncode.forHtmlAttribute(subClass.getSubClass()) %>"),
                Arguments.of("(<%=subClass.getSubClass() %>",
                        "(<%= SafeEncode.forHtmlContent(subClass.getSubClass()) %>"),
                Arguments.of("<%=subClass.getSubClassMnemonic() %>",
                        "<%= SafeEncode.forHtmlContent(subClass.getSubClassMnemonic()) %>"),
                Arguments.of("<%=subClass.getSubClassDescription() %>",
                        "<%= SafeEncode.forHtmlContent(subClass.getSubClassDescription()) %>"),
                Arguments.of("title=\"<%=subClassFromReport[0] %>\"",
                        "title=\"<%= SafeEncode.forHtmlAttribute(subClassFromReport[0]) %>\""),
                Arguments.of("title=\"Subclass: <%=subClassFromReport[0] %>\"",
                        "title=\"Subclass: <%= SafeEncode.forHtmlAttribute(subClassFromReport[0]) %>\""),
                Arguments.of("<%=subClassFromReport[1] %>",
                        "<%= SafeEncode.forHtmlContent(subClassFromReport[1]) %>"),
                Arguments.of("<abbr><%=subClassFromReport[0] %>",
                        "<abbr><%= SafeEncode.forHtmlContent(subClassFromReport[0]) %>"),
                Arguments.of("<%=author %>", "<%= SafeEncode.forHtmlContent(author) %>"),
                Arguments.of("<%=hrmCategory.getCategoryName()%>",
                        "<%= SafeEncode.forHtmlContent(hrmCategory.getCategoryName()) %>"),
                Arguments.of("documentLink_status<%=relationshipDocument.getReportStatus() %>",
                        "documentLink_status<%= SafeEncode.forHtmlAttribute(relationshipDocument.getReportStatus()) %>"),
                Arguments.of("<%=hrmReport.getMediaType()%>",
                        "<%= SafeEncode.forHtmlContent(hrmReport.getMediaType()) %>"),
                Arguments.of("<%=hrmReport.getMessageUniqueId() %>",
                        "<%= SafeEncode.forHtmlContent(hrmReport.getMessageUniqueId()) %>"),
                Arguments.of("<%=hrmReport.getSendingAuthor()%>",
                        "<%= SafeEncode.forHtmlContent(hrmReport.getSendingAuthor()) %>"),
                Arguments.of("<%=hrmReport.getSendingFacilityId() %>",
                        "<%= SafeEncode.forHtmlContent(hrmReport.getSendingFacilityId()) %>"),
                Arguments.of("<%=hrmReport.getSendingFacilityReportNo() %>",
                        "<%= SafeEncode.forHtmlContent(hrmReport.getSendingFacilityReportNo()) %>"),
                Arguments.of("<%=HRMReportParser.getAppropriateDateStringFromReport(hrmReport) %>",
                        "<%= SafeEncode.forHtmlContent(HRMReportParser.getAppropriateDateStringFromReport(hrmReport)) %>"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("reportValues")
    @DisplayName("each value read from the report should be printed through the encoder")
    void shouldEncodeReportValue_atEachSink(String rawForm, String encodedForm) throws IOException {
        assertThat(viewer()).contains(encodedForm).doesNotContain(rawForm);
    }

    @Test
    @DisplayName("should print both layouts' report class through the encoder")
    void shouldEncodeReportClass_inBothLayouts() throws IOException {
        String source = viewer();
        int encoded = 0;
        for (int at = source.indexOf("SafeEncode.forHtmlContent(hrmReport.getFirstReportClass())"); at >= 0;
             at = source.indexOf("SafeEncode.forHtmlContent(hrmReport.getFirstReportClass())", at + 1)) {
            encoded++;
        }
        assertThat(encoded).isEqualTo(2);
    }
}
