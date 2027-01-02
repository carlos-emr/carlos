/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * <p>Both pages migrated from scriptlets to Spring MVC view models rendered via {@code <carlos:encode>} and
 * {@code carlos:forHtmlAttribute}. PathNet's results, notes and header lines carry {@code <br/>} markers for
 * the HL7 {@code \.br\} escape, so those use {@code context="htmlWithBreakMarkers"}; every other field is plain
 * text and no raw {@code <%= expression %>} output remains.</p>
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

    private static Arguments encoded(String file, String rawPattern, String encodedForm) {
        return Arguments.of(file, rawPattern, encodedForm);
    }

    static Stream<Arguments> labValues() {
        return Stream.of(
                encoded(CML, "<%=\\s*lab\\.pLastName", "<carlos:encode value=\"${page.patientLastName}\"/>"),
                encoded(CML, "<%=\\s*lab\\.pFirstName", "<carlos:encode value=\"${page.patientFirstName}\"/>"),
                encoded(CML, "<%=\\s*lab\\.pDOB", "<carlos:encode value=\"${page.patientDob}\"/>"),
                encoded(CML, "<%=\\s*lab\\.getAge\\(\\)", "<carlos:encode value=\"${page.patientAge}\"/>"),
                encoded(CML, "<%=\\s*lab\\.pSex", "<carlos:encode value=\"${page.patientSex}\"/>"),
                encoded(CML, "<%=\\s*lab\\.pHealthNum", "<carlos:encode value=\"${page.healthNumber}\"/>"),
                encoded(CML, "<%=\\s*lab\\.pPhone", "<carlos:encode value=\"${page.homePhone}\"/>"),
                encoded(CML, "<%=\\s*lab\\.serviceDate", "<carlos:encode value=\"${page.serviceDate}\"/>"),
                encoded(CML, "<%=\\s*lab\\.docNum", "<carlos:encode value=\"${page.docNum}\"/>"),
                encoded(CML, "<%=\\s*lab\\.accessionNum", "<carlos:encode value=\"${page.accessionNum}\"/>"),
                encoded(CML, "<%=\\s*lab\\.docName", "<carlos:encode value=\"${page.docName}\"/>"),
                encoded(CML, "<%=\\s*report\\.getProviderName\\(\\)", "<carlos:encode value=\"${ack.providerName}\"/>"),
                encoded(CML, "<%=\\s*report\\.getStatus\\(\\)", "<carlos:encode value=\"${ack.status}\"/>"),
                encoded(CML, "<%=\\s*report\\.getTimestamp\\(\\)", "<carlos:encode value=\"${ack.timestamp}\"/>"),
                encoded(CML, "<%=\\s*gResults\\.groupName", "<carlos:encode value=\"${group.groupName}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.testName", "<carlos:encode value=\"${row.testName}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.result", "<carlos:encode value=\"${row.result}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.abn", "<carlos:encode value=\"${row.abn}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.getReferenceRange\\(\\)", "<carlos:encode value=\"${row.referenceRange}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.units", "<carlos:encode value=\"${row.units}\"/>"),
                encoded(CML, "<%=\\s*lab\\.collectionDate", "<carlos:encode value=\"${row.collectionDate}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.locationId", "<carlos:encode value=\"${row.locationId}\"/>"),
                encoded(CML, "<%=\\s*thisResult\\.description", "<carlos:encode value=\"${row.description}\"/>"),
                encoded(CML, "<%=\\s*\\(report\\.getComment\\(\\)", "<carlos:encode value=\"${ack.commentText}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.pName", "<carlos:encode value=\"${page.patientName}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.pDOB", "<carlos:encode value=\"${page.patientDob}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.getAge\\(\\)", "<carlos:encode value=\"${page.patientAge}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.pSex", "<carlos:encode value=\"${page.patientSex}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.pHealthNum", "<carlos:encode value=\"${page.healthNumber}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.pPhone", "<carlos:encode value=\"${page.homePhone}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.patientLocation", "<carlos:encode value=\"${page.patientLocation}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.serviceDate", "<carlos:encode value=\"${page.serviceDate}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.status", "<carlos:encode value=\"${page.reportStatus}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.docNum", "<carlos:encode value=\"${page.docNum}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.accessionNum", "<carlos:encode value=\"${page.accessionNum}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.docName", "<carlos:encode value=\"${page.docName}\"/>"),
                encoded(PATHNET, "<%=\\s*lab\\.ccedDocs", "<carlos:encode value=\"${page.ccedDocs}\"/>"),
                encoded(PATHNET, "<%=\\s*rs\\.getStatus\\(\\)", "<carlos:encode value=\"${ack.status}\"/>"),
                encoded(PATHNET, "<%=\\s*rs\\.getTimestamp\\(\\)", "<carlos:encode value=\"${ack.timestamp}\"/>"),
                encoded(PATHNET, "<%=\\s*gResults\\.groupName", "<carlos:encode value=\"${group.groupName}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.service_name", "<carlos:encode value=\"${row.testName}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.abn", "<carlos:encode value=\"${row.abn}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.getReferenceRange\\(\\)", "<carlos:encode value=\"${row.referenceRange}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.units", "<carlos:encode value=\"${row.units}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.timeStamp", "<carlos:encode value=\"${row.timeStamp}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.locationId", "<carlos:encode value=\"${row.locationId}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.resultStatus", "<carlos:encode value=\"${row.resultStatus}\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.result\\b", "<carlos:encode value=\"${row.result}\" context=\"htmlWithBreakMarkers\"/>"),
                encoded(PATHNET, "<%=\\s*thisResult\\.notes", "<carlos:encode value=\"${row.notes}\" context=\"htmlWithBreakMarkers\"/>"),
                encoded(PATHNET, "<%=\\s*msg%>", "<carlos:encode value=\"${msg}\" context=\"htmlWithBreakMarkers\"/>"),
                encoded(PATHNET, "testName=<%=thisResult\\.testName%>", "href=\"${carlos:forHtmlAttribute(row.testHistoryUrl)}\""),
                encoded(PATHNET, "<%=\\s*thisResult\\.testName", "<carlos:encode value=\"${row.testName}\"/>"),
                encoded(PATHNET, "value=\"<%=\\s*lab\\.multiLabId", "value=\"${carlos:forHtmlAttribute(page.multiLabId)}\""));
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
                .contains("<carlos:encode value=\"${page.patientLastName}\"/>")
                .doesNotContain("<carlos:encode value='<%= SafeEncode.");
    }
}
