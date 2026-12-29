/**
 * Copyright (c) 2026 CARLOS Contributors.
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
package io.github.carlos_emr.carlos.appt;

import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/**
 * {@link ApptStatusData#getNextStatus()} on the database-driven path (appointment status
 * editing is on by default): the schedule click-through must walk the active
 * {@code appointment_status} rows without running off the end of the list, and display metadata
 * must still resolve a status that was deactivated after appointments were booked with it.
 *
 * @since 2026-09-28
 */
@DisplayName("ApptStatusData next status and metadata from appointment_status rows")
@Tag("unit")
@Tag("appointment")
class ApptStatusDataNextStatusUnitTest {

    private MockedStatic<AppointmentStatusMgrImpl> statusMgr;

    @AfterEach
    void tearDown() {
        if (statusMgr != null) {
            statusMgr.close();
        }
    }

    @Test
    void shouldReturnFollowingRow_forMidCycleStatus() {
        serve("t", "T", "H", "P");

        assertThat(nextOf("T")).isEqualTo("H");
    }

    @Test
    void shouldWrapToFirstRow_whenCurrentStatusIsLastActiveRow() {
        // A custom terminal status at the end of the list used to throw
        // IndexOutOfBoundsException from the unguarded increment.
        serve("t", "T", "H", "z");

        assertThat(nextOf("z")).isEqualTo("t");
    }

    @Test
    void shouldKeepSignedSuffix_whenWrapping() {
        serve("t", "T", "z");

        assertThat(nextOf("zS")).isEqualTo("tS");
    }

    @Test
    void shouldReturnEmpty_forBilledStatus() {
        serve("t", "T", "B");

        assertThat(nextOf("B")).isEmpty();
    }

    @Test
    void shouldResolveTitleAndColour_forDeactivatedStatus() {
        AppointmentStatus retired = row("x", 0);
        retired.setDescription("Retired");
        retired.setColor("#123456");
        statusMgr = mockStatic(AppointmentStatusMgrImpl.class);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(List.of(row("t", 1)));
        statusMgr.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(List.of(row("t", 1), retired));

        ApptStatusData data = new ApptStatusData();
        data.setApptStatus("x");

        assertThat(data.getTitleString(Locale.CANADA)).isEqualTo("Retired");
        assertThat(data.getBgColor()).isEqualTo("#123456");
    }

    @Test
    void shouldReturnEmptyTitle_forUnknownStatus() {
        serve("t", "T");

        ApptStatusData data = new ApptStatusData();
        data.setApptStatus("q");

        assertThat(data.getTitleString(Locale.CANADA)).isEmpty();
    }

    @Test
    void shouldReturnWhite_whenStatusHasNoColour() {
        // The day sheet writes the colour into bgcolor, and a browser reads "null" there as black: the
        // visit's name could not be read.
        serve("t", "T");

        for (String status : new String[]{"", "q", "t"}) {
            ApptStatusData data = new ApptStatusData();
            data.setApptStatus(status);
            assertThat(data.getBgColor()).as("status '%s'", status).isEqualTo("#FFFFFF");
        }
    }

    @Test
    void shouldBecomeBilled_whenVisitHadNoStatus() {
        // It used to stay blank, so the schedule went on offering to bill it; the second bill then
        // failed on the blank status.
        ApptStatusData data = new ApptStatusData();

        assertThat(data.billStatus(null)).isEqualTo("B");
        assertThat(data.billStatus("")).isEqualTo("B");
        assertThat(data.billStatus("t")).isEqualTo("B");
        assertThat(data.billStatus("tS")).isEqualTo("BS");
    }

    @Test
    void shouldLeaveTheStatusAsItIs_whenThereIsNoneToSignOrVerify() {
        for (String none : new String[]{null, ""}) {
            ApptStatusData data = new ApptStatusData();
            data.setApptStatus(none);
            assertThat(data.signStatus()).isEqualTo(none);
            assertThat(data.verifyStatus()).isEqualTo(none);
            assertThat(data.unbillStatus(none)).isEmpty();
        }
        ApptStatusData data = new ApptStatusData();
        data.setApptStatus("tV");
        assertThat(data.signStatus()).isEqualTo("tS");
        assertThat(data.unbillStatus("BS")).isEqualTo("PS");
    }

    @Test
    void shouldSkipDeactivatedRows_whenCycling() {
        // Only active rows take part in the cycle, even though display lookups see all rows.
        statusMgr = mockStatic(AppointmentStatusMgrImpl.class);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(List.of(row("t", 1), row("H", 1)));
        statusMgr.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(List.of(row("t", 1), row("T", 0), row("H", 1)));

        assertThat(nextOf("t")).isEqualTo("H");
    }

    @Test
    void shouldReturnHexColour_forNumericShortLetterColour() {
        assertThat(shortLetterColourOf("16711680")).isEqualTo("#FF0000");
    }

    @Test
    void shouldReturnNoColour_whenShortLetterColourIsNullBlankOrNotANumber() {
        // The column is nullable; a NULL used to throw NumberFormatException from Integer.valueOf
        // and fail every schedule showing an appointment in that status.
        assertThat(shortLetterColourOf(null)).isNull();
        assertThat(shortLetterColourOf(" ")).isNull();
        assertThat(shortLetterColourOf("red")).isNull();
    }

    @Test
    void shouldReadTheFixedList_whenStatusEditingIsOff() {
        ApptStatusData signed = fixed("tS");

        assertThat(signed.getNextStatus()).isEqualTo("TS");
        assertThat(signed.getImageName()).isEqualTo("lts.gif");
        assertThat(signed.getTitle()).isEqualTo("oscar.appt.ApptStatusData.msgSignedTodo");
        assertThat(signed.getBgColor()).isEqualTo("#FDFEC7");
        assertThat(fixed("t").getTitleString(Locale.ENGLISH)).isEqualTo("To Do");
        assertThat(fixed("CV").getNextStatus()).as("the cycle starts again").isEqualTo("tV");
        assertThat(fixed("B").getNextStatus()).as("a billed visit goes no further").isEmpty();
        assertThat(fixed("h").getNextStatus()).isEqualTo("H");
    }

    @Test
    void shouldDrawAnUnknownStatus_whenStatusEditingIsOff() {
        // A status a clinic added while editing was on is not on the fixed list.
        ApptStatusData unknown = fixed("x");

        assertThat(unknown.getNextStatus()).isNull();
        assertThat(unknown.getImageName()).isNull();
        assertThat(unknown.getTitleString(Locale.ENGLISH)).isEmpty();
        assertThat(unknown.getBgColor()).isEqualTo("#FFFFFF");
    }

    private static ApptStatusData fixed(String status) {
        ApptStatusData data = new ApptStatusData();
        data.statusEditable = false;
        data.setApptStatus(status);
        return data;
    }

    private String shortLetterColourOf(String stored) {
        AppointmentStatus status = row("t", 1);
        status.setShortLetters("TD");
        status.setShortLetterColour(stored);
        statusMgr = mockStatic(AppointmentStatusMgrImpl.class);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(List.of(status));
        statusMgr.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(List.of(status));
        try {
            ApptStatusData data = new ApptStatusData();
            data.setApptStatus("t");
            return data.getShortLetterColour();
        } finally {
            statusMgr.close();
            statusMgr = null;
        }
    }

    private void serve(String... codes) {
        List<AppointmentStatus> rows = Arrays.stream(codes).map(code -> row(code, 1)).toList();
        statusMgr = mockStatic(AppointmentStatusMgrImpl.class);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedActiveStatuses).thenReturn(rows);
        statusMgr.when(AppointmentStatusMgrImpl::getCachedAllStatuses).thenReturn(rows);
    }

    private static AppointmentStatus row(String code, int active) {
        AppointmentStatus status = new AppointmentStatus();
        status.setStatus(code);
        status.setActive(active);
        return status;
    }

    private static String nextOf(String current) {
        ApptStatusData data = new ApptStatusData();
        data.setApptStatus(current);
        return data.getNextStatus();
    }
}
