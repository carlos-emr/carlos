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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Saving a day in the Schedule Setting calendar must not resubmit the week setting (issue #4880).
 * The calendar is the POST result of Next, so reloading it re-posted the week setting and
 * regenerated every rule-made day in the range on each save. The save page now asks the calendar
 * to redisplay its month with the display-only request the month links use.
 *
 * @since 2026-10-17
 */
@DisplayName("Schedule Setting date save JSP regressions")
@Tag("unit")
@Tag("schedule")
class ScheduleDateSaveJspRegressionTest {

    private static final Path SAVE_JSP = Path.of("src/main/webapp/WEB-INF/jsp/schedule/scheduledatesave.jsp");
    private static final Path SAVE_JS = Path.of("src/main/webapp/js/schedule/scheduledatesave.js");

    @Test
    void shouldNotReloadTheCalendar_afterADateIsSaved() throws IOException {
        String jsp = Files.readString(SAVE_JSP, StandardCharsets.UTF_8);
        String script = Files.readString(SAVE_JS, StandardCharsets.UTF_8);

        assertThat(jsp).contains("/js/schedule/scheduledatesave.js")
                .doesNotContain("location.reload(");
        assertThat(script).doesNotContain("location.reload(")
                .contains("opener.showCalendarMonth()");
    }
}
