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
package io.github.carlos_emr.carlos.schedule;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Booking from the waiting list keeps the selected patient across Flip View navigation (issue
 * #4994). Make Appointment opens Flip View with demographic_no and demographic_name; the month
 * links and the provider change dropped them, so the slot then opened Add Appointment with an
 * empty patient.
 *
 * @since 2026-10-21
 */
@DisplayName("Flip View patient carry JSP regressions")
@Tag("unit")
@Tag("schedule")
class ScheduleFlipViewPatientCarryJspRegressionTest {

    private static final Path FLIP_VIEW_JSP = Path.of("src/main/webapp/WEB-INF/jsp/schedule/scheduleflipview.jsp");
    private static final Path FLIP_VIEW_JS = Path.of("src/main/webapp/js/schedule/scheduleflipview.js");
    private static final Path FLIP_VIEW_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/schedule/web/ScheduleFlipViewViewModelAssembler.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String functionBody(String source, String name) {
        Matcher function = Pattern.compile("function " + name + "\\([^)]*\\)\\s*\\{").matcher(source);
        assertThat(function.find()).as("Flip View defines " + name + "()").isTrue();
        int bodyStart = function.end();
        int depth = 1;
        for (int i = bodyStart; i < source.length(); i++) {
            char ch = source.charAt(i);
            if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) {
                    return source.substring(bodyStart, i);
                }
            }
        }
        throw new AssertionError("Flip View function " + name + "() has no closing brace");
    }

    @Test
    void shouldCarryThePatient_whenTheProviderChanges() throws IOException {
        String body = functionBody(read(FLIP_VIEW_JS), "changeProvider");

        assertThat(body).contains("params.set('originalpage', config.originalPage);")
                .contains("params.set('provider_no', providerNo);")
                .contains("if (config.demographicNo)")
                .contains("params.set('demographic_no', config.demographicNo);")
                .doesNotContain("demographic_name")
                .contains("window.location.href = config.flipUrl + '?' + params.toString();");
    }

    @Test
    void shouldOmitStartDate_whenNoStartDateIsGiven() throws IOException {
        String body = functionBody(read(FLIP_VIEW_JS), "changeProvider");

        assertThat(body).contains("if (config.startDate)")
                .contains("params.set('startDate', config.startDate);");
    }

    @Test
    void shouldUseChangeProvider_whenAProviderIsSelected() throws IOException {
        String script = read(FLIP_VIEW_JS);

        assertThat(script).contains("'schedule.flipSelectProvider'")
                .contains("changeProvider(select.options[select.selectedIndex].value)");
    }

    @Test
    void shouldBookFromASlotButton_withDataAttributes() throws IOException {
        String page = read(FLIP_VIEW_JSP);

        assertThat(page).contains("<!DOCTYPE html>")
                .contains("<button type=\"button\" class=\"flipview-slot\"")
                .contains("data-on-click=\"schedule.flipBookSlot\"")
                .contains("data-allow-week=\"${carlos:forHtmlAttribute(slot.allowWeek)}\"")
                .doesNotContain("onclick=")
                .doesNotContain("javascript:")
                .doesNotContain("waitingList");
    }

    @Test
    void shouldCarryThePatient_onEveryMonthLinkAndDropWaitingListDeadBranch() throws IOException {
        String page = read(FLIP_VIEW_JSP);
        String assembler = read(FLIP_VIEW_ASSEMBLER);

        assertThat(page.split("page\\.prevMonthUrl", -1)).hasSize(3);
        assertThat(page.split("page\\.nextMonthUrl", -1)).hasSize(3);
        assertThat(assembler).contains(".withOptional(\"demographic_no\", demographicNo)")
                .doesNotContain("demographic_name")
                .doesNotContain("SetupDisplayWaitingList");
    }
}
