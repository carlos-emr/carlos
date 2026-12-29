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
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins patient, prescriber and fax values on the tickler, Rx, email and fax preference pages to the
 * null-safe encoder (#7109).
 *
 * <p>A patient's name and address can be typed by front-desk staff or arrive on a referral, and
 * these pages printed them raw while other views of the same patient encoded them. Each row names a
 * page, the raw form that must not come back, and the encoded form that replaced it.</p>
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("security")
@DisplayName("Patient name output encoding on tickler, Rx, email and fax pages")
class PatientNameEncodingJspUnitTest {

    private static final String JSP = "src/main/webapp/WEB-INF/jsp/";

    static Stream<Arguments> sinks() {
        return Stream.of(
                Arguments.of("tickler/ticklerDemoMain.jsp", "<%=d.getLastName()%>",
                        "<%= SafeEncode.forHtmlContent(d.getLastName()) %>"),
                Arguments.of("tickler/ticklerDemoMain.jsp", "<%=d.getFirstName()%>",
                        "<%= SafeEncode.forHtmlContent(d.getFirstName()) %>"),
                Arguments.of("tickler/ticklerDemoMain.jsp", "<%=provider%>",
                        "<%= SafeEncode.forHtmlContent(provider) %>"),
                Arguments.of("tickler/ticklerDemoMain.jsp", "<%=taskAssignedTo%>",
                        "<%= SafeEncode.forHtmlContent(taskAssignedTo) %>"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "<%=surname%>, <%=firstName%>",
                        "<carlos:encode value='<%= surname %>'/>, <carlos:encode value='<%= firstName %>'/>"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "<%=address%>", "<carlos:encode value='<%= address %>'/>"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "<%=city%>, <%=province%> <%=postal%>",
                        "<carlos:encode value='<%= city %>'/>, <carlos:encode value='<%= province %>'/> <carlos:encode value='<%= postal %>'/>"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "${userlastname}, ${userfirstname}",
                        "${carlos:forHtmlContent(userlastname)}, ${carlos:forHtmlContent(userfirstname)}"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "${pageScope.profilePatient.age}",
                        "${carlos:forHtmlContent(pageScope.profilePatient.age)}"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "${pageScope.profilePatient.sex}",
                        "${carlos:forHtmlContent(pageScope.profilePatient.sex)}"),
                Arguments.of("rx/PrintDrugProfile2.jsp", "${pageScope.profilePatient.hin}",
                        "${carlos:forHtmlContent(pageScope.profilePatient.hin)}"),
                Arguments.of("rx/SelectPharmacy2.jsp", "<%=surname%>, <%=firstName%>",
                        "<carlos:encode value='<%= surname %>'/>, <carlos:encode value='<%= firstName %>'/>"),
                Arguments.of("common/rxRecordDetails.jspf", "<td><%= demographicDao.getDemographic(",
                        "<td><%= SafeEncode.forHtmlContent(demographicDao.getDemographic(\"\" + drug.getDemographicId()).getDisplayName()) %>"),
                Arguments.of("rx/Preview2.jsp", "<b><%=doctorName%>", "<b><%= SafeEncode.forHtmlContent(doctorName) %>"),
                Arguments.of("email/emailCompose.jsp", "${ receiverName }", "${carlos:forHtmlContent(receiverName)}"),
                Arguments.of("provider/providerFax.jsp", "value=\"<%=faxNum%>\"",
                        "value=\"<carlos:encode value='<%= faxNum %>' context=\"htmlAttribute\"/>\""),
                Arguments.of("provider/providerFax.jsp", "<%=faxNum%> <%", "<carlos:encode value='<%= faxNum %>'/> <%"));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("sinks")
    @DisplayName("each patient, prescriber or fax value should be printed through the encoder")
    void shouldEncodeValue_atEachSink(String page, String rawForm, String encodedForm) throws IOException {
        String source = Files.readString(Path.of(JSP + page), StandardCharsets.UTF_8);

        assertThat(source).contains(encodedForm).doesNotContain(rawForm);
    }
}
