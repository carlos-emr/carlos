/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The staff page's device list reads the whole approval history, a page at a time, however many devices the patient
 * has had. The approval core returns at most 50 devices per call.
 */
@Tag("unit")
class PortalMyCarlosStaffApprovalHistoryUnitTest {
    private static final int PATIENT = 42;

    @Test
    void shouldListEveryDevice_whenTheHistoryIsLongerThanOnePage() {
        var info = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(info), anyString(), anyString(), eq(Integer.toString(PATIENT)))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(info, PATIENT)).thenReturn(true);
        var transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
        when(transactions.withApprovalState(any())).thenAnswer(call -> call.<Supplier<?>>getArgument(0).get());
        var core = mock(PortalMyCarlosDeviceApprovalService.class);
        when(core.readPendingForStaff(info, PATIENT)).thenReturn(List.of());
        var firstPage = devices(1, 50);
        var lastPage = devices(51, 52);
        when(core.readCurrentAndRetainedHistory(info, PATIENT, 0L, 50))
                .thenReturn(new PortalMyCarlosDeviceApprovalService.History(firstPage, true));
        when(core.readCurrentAndRetainedHistory(info, PATIENT, 50L, 50))
                .thenReturn(new PortalMyCarlosDeviceApprovalService.History(lastPage, false));
        var staff = new PortalMyCarlosStaffApprovalService(transactions, mock(EntityManagerFactory.class), security,
                mock(PropertyDao.class), () -> {
                    throw new AssertionError("reading the history needs no configuration here");
                }, (source, current) -> core, portal -> null);

        var state = staff.read(info, PATIENT);

        var expected = new ArrayList<String>();
        firstPage.forEach(device -> expected.add(device.kid()));
        lastPage.forEach(device -> expected.add(device.kid()));
        assertThat(state.devices()).as("every device, in id order, none twice")
                .extracting(PortalMyCarlosStaffApprovalService.Device::deviceKeyId).containsExactlyElementsOf(expected);
        verify(core).readCurrentAndRetainedHistory(info, PATIENT, 0L, 50);
        verify(core).readCurrentAndRetainedHistory(info, PATIENT, 50L, 50);
    }

    /** Current devices with ids {@code from..to}; each has its own well-formed key id. */
    private static List<PortalMyCarlosAcceptedDevice> devices(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(id -> {
            byte[] key = new byte[32];
            key[0] = (byte) id;
            var device = mock(PortalMyCarlosAcceptedDevice.class);
            when(device.id()).thenReturn((long) id);
            when(device.kid()).thenReturn(Base64.getUrlEncoder().withoutPadding().encodeToString(key));
            when(device.acceptedAt()).thenReturn(Instant.ofEpochSecond(1_800_000_000L + id));
            when(device.current()).thenReturn(true);
            return device;
        }).toList();
    }
}
