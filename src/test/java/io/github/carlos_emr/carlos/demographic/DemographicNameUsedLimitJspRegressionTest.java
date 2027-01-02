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
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #5128: both Master Record forms stop a Name Used at the alias column (70), where it is
 * stored whole. The add page sets its limit from the shared field-length fragment; the edit form
 * carries it on the box itself (before, it had none).
 *
 * @since 2026-10-21
 */
@Tag("unit")
@Tag("demographic")
class DemographicNameUsedLimitJspRegressionTest {

    @Test
    @DisplayName("should limit the edit form's Name Used box to the alias column")
    void shouldLimitNameUsedToTheAlias_onTheEditForm() throws IOException {
        String jsp = read("WEB-INF/jsp/demographic/edit-form-personal.jsp");
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicEditPageViewModelAssembler.java"));

        int box = jsp.indexOf("name=\"nameUsed\"");
        assertThat(box).as("the edit form renders a Name Used box").isNotNegative();
        String attributes = jsp.substring(box, jsp.indexOf("data-record-blur", box));
        assertThat(attributes).contains("maxlength=\"${carlos:forHtmlAttribute(editPage.aliasMaxLength)}\"");
        assertThat(assembler).contains("Demographic.ALIAS_MAX_LENGTH");
    }

    @Test
    @DisplayName("should limit the add page's Name Used box to the alias column through the shared fragment")
    void shouldLimitNameUsedToTheAlias_onTheAddPage() throws IOException {
        assertThat(read("WEB-INF/jsp/demographic/add.jsp"))
                .contains("/WEB-INF/jspf/demographic-field-length-limits.jspf");
        String fragment = read("WEB-INF/jspf/demographic-field-length-limits.jspf");
        assertThat(fragment)
                .contains("<carlos:script src=\"/js/demographic/field-length-limits.js\"")
                .contains("data-demographic-code-point-limit-message=\"${demographicCodePointLimitMessage}\"")
                .contains("data-last-name=\"" + Demographic.LAST_NAME_MAX_LENGTH + "\"")
                .contains("data-first-name=\"" + Demographic.FIRST_NAME_MAX_LENGTH + "\"")
                .contains("data-middle-names=\"" + Demographic.MIDDLE_NAMES_MAX_LENGTH + "\"")
                .contains("data-name-used=\"" + Demographic.ALIAS_MAX_LENGTH + "\"")
                .contains("data-pronouns=\"" + Demographic.PRONOUN_MAX_LENGTH + "\"")
                .contains("data-gender=\"" + Demographic.GENDER_MAX_LENGTH + "\"")
                .contains("data-address=\"" + Demographic.ADDRESS_MAX_LENGTH + "\"")
                .contains("data-city=\"" + Demographic.CITY_MAX_LENGTH + "\"")
                .contains("data-year-of-birth=\"" + Demographic.YEAR_OF_BIRTH_MAX_LENGTH + "\"")
                .contains("data-residential-address=\"" + Demographic.RESIDENTIAL_ADDRESS_MAX_LENGTH + "\"")
                .contains("data-residential-city=\"" + Demographic.RESIDENTIAL_CITY_MAX_LENGTH + "\"")
                .contains("data-postal=\"" + Demographic.POSTAL_MAX_LENGTH + "\"")
                .contains("data-residential-postal=\"" + Demographic.RESIDENTIAL_POSTAL_MAX_LENGTH + "\"")
                .contains("data-email=\"" + Demographic.EMAIL_MAX_LENGTH + "\"")
                .contains("data-hin=\"" + Demographic.HIN_MAX_LENGTH + "\"")
                .contains("data-ver=\"" + Demographic.VER_MAX_LENGTH + "\"")
                .contains("data-sin=\"" + Demographic.SIN_MAX_LENGTH + "\"")
                .contains("data-chart-no=\"" + Demographic.CHART_NO_MAX_LENGTH + "\"")
                .contains("data-r-doctor=\"" + Demographic.REFERRING_DOCTOR_INPUT_MAX_LENGTH + "\"")
                .contains("data-r-doctor-ohip=\"" + Demographic.REFERRING_DOCTOR_OHIP_INPUT_MAX_LENGTH + "\"")
                .contains("data-alert=\"" + DemographicCust.ALERT_MAX_LENGTH + "\"")
                .contains("data-cust3=\"" + DemographicCust.ALERT_MAX_LENGTH + "\"")
                .contains("data-waiting-list-note=\"" + WaitingList.NOTE_MAX_LENGTH + "\"")
                .doesNotContain("<%=");
    }

    private static String read(String webappPath) throws IOException {
        return Files.readString(projectRoot().resolve("src/main/webapp").resolve(webappPath), StandardCharsets.UTF_8);
    }

    private static Path projectRoot() {
        try {
            Path location = Path.of(DemographicNameUsedLimitJspRegressionTest.class
                    .getProtectionDomain().getCodeSource().getLocation().toURI());
            for (Path current = Files.isRegularFile(location) ? location.getParent() : location;
                 current != null; current = current.getParent()) {
                if (Files.isDirectory(current.resolve("src/main/webapp"))) {
                    return current;
                }
            }
        } catch (URISyntaxException e) {
            throw new IllegalStateException("Unable to resolve test class location", e);
        }
        Path workingDirectory = Path.of(System.getProperty("user.dir"));
        if (Files.isDirectory(workingDirectory.resolve("src/main/webapp"))) {
            return workingDirectory;
        }
        throw new IllegalStateException("Unable to locate CARLOS EMR project root from test classpath");
    }
}
