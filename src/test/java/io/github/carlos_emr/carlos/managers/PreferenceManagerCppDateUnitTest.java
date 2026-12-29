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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The CPP item dates a provider's custom summary shows.
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("casemgmt")
class PreferenceManagerCppDateUnitTest {

    @Test
    void shouldShowNoDate_whenTheItemsDateWasRemoved() {
        CaseManagementNoteExt removed = new CaseManagementNoteExt();
        removed.setKeyVal(CaseManagementNoteExt.STARTDATE);
        removed.setValue("");

        assertThat(PreferenceManagerImpl.getNoteExt(CaseManagementNoteExt.STARTDATE, List.of(removed))).isEmpty();
    }

    @Test
    void shouldShowTheDate_whenTheItemHasOne() {
        CaseManagementNoteExt stored = new CaseManagementNoteExt();
        stored.setKeyVal(CaseManagementNoteExt.STARTDATE);
        stored.setValue("");
        stored.setDateValue("2022-01-01");

        assertThat(PreferenceManagerImpl.getNoteExt(CaseManagementNoteExt.STARTDATE, List.of(stored)))
                .isEqualTo("2022-01-01");
    }
}
