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

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.model.Demographic;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Master Record read view prints its patient, contact and provider values through {@code carlos:encode} or
 * {@code carlos:forHtml*} without scriptlets.
 *
 * @since 2026-10-18
 */
@Tag("unit")
@Tag("demographic")
@DisplayName("Master Record read view output")
class MasterRecordReadViewEncodingJspUnitTest {

    private static String editView() throws IOException, URISyntaxException {
        Path current = Path.of(MasterRecordReadViewEncodingJspUnitTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        while (current != null && !Files.isDirectory(current.resolve("src/main/webapp"))) {
            current = current.getParent();
        }
        assertThat(current).as("project root with src/main/webapp").isNotNull();
        return Files.readString(current.resolve("src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp"), StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "readView.rosterStatusDisplay",
            "readView.title",
            "readView.officialLanguage",
            "readView.spokenLanguage",
            "readView.sin",
            "rel.relation",
            "rel.lastName",
            "rel.firstName",
            "rel.homePhone",
            "rel.formattedWorkPhone",
            "rel.formattedCellPhone",
            "dContact.role",
            "dContact.contactName",
            "readView.patientStatus",
            "readView.chartNo",
            "readView.meditechId",
            "readView.cytolNum",
            "readView.paperChartArchivedDate",
            "readView.paperChartArchivedProgram",
            "readView.privacyConsent",
            "readView.informedConsent",
            "readView.usSigned",
            "readView.phone",
            "readView.hPhoneExt",
            "readView.phone2",
            "readView.wPhoneExt",
            "readView.cellPhone",
            "readView.provinceDisplay",
            "readView.postal",
            "readView.residentialProvinceDisplay",
            "readView.residentialPostal",
            "readView.email",
            "readView.newsletter",
            "readView.hin",
            "readView.ver",
            "readView.hcType",
            "readView.refDoc",
            "readView.refDocNo",
            "readView.enrolledToName",
            "readView.hasPrimaryCarePhysician",
            "readView.employmentStatus",
            "qb.displayName",
            "readView.mrpName",
            "readView.nurseName",
            "readView.midwifeName",
            "readView.residentName",
            "programName"})
    void shouldPrintTheValueThroughTheEncodeTag_forEachValue(String value) throws Exception {
        String jsp = editView();

        assertThat(jsp).contains("<carlos:encode value=\"${" + value + "}\" context=\"html\"/>");
        assertThat(jsp).doesNotContain("<%=").doesNotContain("ccDAO.getCountryCode(");
    }

    @Test
    void shouldEncodeSelectedCountryAndExtensionIds_fromTheReadViewModel() throws Exception {
        assertThat(editView())
                .contains("${carlos:forHtml(readView.selectedCountryName)}")
                .contains("name=\"${carlos:forHtmlAttribute(extId.name)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(extId.value)}\"")
                .doesNotContain("ccDAO.getCountryCode(");
    }

    @Test
    void shouldReturnAnUnknownRosterCodeAsStored_forThePageToEncode() {
        Demographic demographic = new Demographic();
        demographic.setRosterStatus("FAKE<b>XX</b>");

        assertThat(demographic.getRosterStatusDisplay(Locale.ENGLISH)).isEqualTo("FAKE<b>XX</b>");
    }
}
