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
package io.github.carlos_emr.carlos.appointment;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #5134: Print Card and the Preferences page read the appointment card lines through
 * {@link AppointmentCardContact}, so the card prints what Preferences saves.
 *
 * @since 2026-10-21
 */
@Tag("unit")
@Tag("appointment")
class AppointmentCardJspRegressionTest {

    @Test
    @DisplayName("should print the card lines Preferences saves")
    void shouldResolveTheCardLines_throughAppointmentCardContact() throws IOException {
        String card = read("WEB-INF/jsp/appointment/appointmentviewrecordcard.jsp");

        assertThat(card).contains("AppointmentCardContact.resolve(");
        // The card used to read only these keys, which nothing has written since June 2025.
        assertThat(card).doesNotContain("\"APPT_CARD_");
        // The resolved lines are the ones printed, not the defaults computed before them.
        assertThat(card)
                .contains("firstLine = card.name();")
                .contains("phone = card.phone();")
                .contains("fax = card.fax();");
        assertThat(card.substring(card.indexOf("fax = card.fax();")))
                .contains("<carlos:encode value='<%= firstLine %>' context=\"html\"/>")
                .contains("<carlos:encode value='<%= phone %>' context=\"html\"/>")
                .contains("Fax <carlos:encode value='<%= fax %>' context=\"html\"/>");
    }

    @Test
    @DisplayName("should show the values the card prints on the Preferences page")
    void shouldShowTheCardLines_onThePreferencesPage() throws IOException {
        String preferences = read("WEB-INF/jsp/provider/providerpreference.jsp");

        assertThat(preferences)
                .contains("AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.NAME)")
                .contains("AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.PHONE)")
                .contains("AppointmentCardContact.shownValue(props, AppointmentCardContact.Field.FAX)");
        // Each box shows its resolved value, so the next save keeps what the card prints.
        assertBoxShows(preferences, "appointmentCardName", "apptCardName");
        assertBoxShows(preferences, "appointmentCardPhone", "apptCardPhone");
        assertBoxShows(preferences, "appointmentCardFax", "apptCardFax");
    }

    private static void assertBoxShows(String page, String boxName, String variable) {
        assertThat(page)
                .as("the %s box shows %s", boxName, variable)
                .containsPattern(Pattern.compile("name=\"" + boxName + "\"[^>]*value=\"<carlos:encode value='<%= "
                        + variable + " %>' context=\"htmlAttribute\"/>\">"));
    }

    private static String read(String webappPath) throws IOException {
        return Files.readString(projectRoot().resolve("src/main/webapp").resolve(webappPath), StandardCharsets.UTF_8);
    }

    private static Path projectRoot() {
        try {
            Path location = Path.of(AppointmentCardJspRegressionTest.class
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
