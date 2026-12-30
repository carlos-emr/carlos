/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import org.junit.jupiter.api.Test;

/** The demographics UI and clinical notes still share these utilities after export retirement. */
class DemographicPageUtilUnitTest {
    @Test
    void shouldKeepTheDemographicChoiceLists_afterRetiringTheExport() {
        assertThat(Util.spokenLangProperties).isNotNull().isSameAs(SpokenLangProperties.getInstance());
        assertThat(Util.rosterTermReasonProperties).isNotNull().isSameAs(RosterTermReasonProperties.getInstance());
    }

    @Test
    void shouldShowOnlyTheYear_forYearPrecision() {
        assertThat(readDate(PartialDate.YEARONLY)).isEqualTo("2025");
    }

    @Test
    void shouldShowOnlyTheYearAndMonth_forMonthPrecision() {
        assertThat(readDate(PartialDate.YEARMONTH)).isEqualTo("2025-05");
    }

    @Test
    void shouldKeepFullNoteDates_whenPrecisionIsUnspecifiedOrUnrecognized() {
        assertThat(readDate(null)).isEqualTo("2025-05-06");
        assertThat(readDate("")).isEqualTo("2025-05-06");
        assertThat(readDate("YYYY-MM-DD")).isEqualTo("2025-05-06");
    }

    private static String readDate(String precision) {
        var note = new CaseManagementNoteExt();
        note.setDateValue("2025-05-06");
        note.setValue(precision);
        return Util.readPartialDate(note);
    }
}
