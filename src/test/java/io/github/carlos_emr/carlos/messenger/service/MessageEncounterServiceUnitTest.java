/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.messenger.service;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Guards chart-local message loading without relying on the shared encounter bean. */
@Tag("unit")
class MessageEncounterServiceUnitTest extends CarlosUnitTestBase {
    private final MessageTblDao messages = mock(MessageTblDao.class);
    private final MsgDemoMapDao links = mock(MsgDemoMapDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo caller = mock(LoggedInInfo.class);
    private final MessageEncounterService service = new MessageEncounterService(messages, links, security);

    private void allow() {
        when(security.hasPrivilege(caller, "_msg", "r", null)).thenReturn(true);
        when(security.hasPrivilege(caller, "_msg", "r", "42")).thenReturn(true);
        when(security.hasPrivilege(caller, "_eChart", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(caller, 42)).thenReturn(true);
    }

    private void link(int demographic) {
        var link = new MsgDemoMap();
        link.setDemographic_no(demographic);
        when(links.findByMessageId(7)).thenReturn(List.of(link));
    }

    @Test
    void shouldRejectBeforeReading_whenMessagePermissionMissing() {
        assertThatThrownBy(() -> service.load(caller, 7, 42)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(links, messages);
    }

    @Test
    void shouldRejectBeforeReading_whenChartPermissionMissing() {
        when(security.hasPrivilege(caller, "_msg", "r", null)).thenReturn(true);
        when(security.hasPrivilege(caller, "_msg", "r", "42")).thenReturn(true);
        assertThatThrownBy(() -> service.load(caller, 7, 42)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(links, messages);
    }

    @Test
    void shouldRejectBeforeLinkOrBodyLookup_whenPatientMessageReadIsDenied() {
        allow(); link(42);
        when(security.hasPrivilege(caller, "_msg", "r", "42")).thenReturn(false);
        when(messages.find(7)).thenReturn(message());

        assertThatThrownBy(() -> service.load(caller, 7, 42)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg)");

        verifyNoInteractions(links, messages);
    }

    @Test
    void shouldKeepPatientRefusalScoped_whenOneMessageLinksToAllowedAndDeniedPatients() {
        allow();
        when(security.hasPrivilege(caller, "_eChart", "r", "43")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(caller, 43)).thenReturn(true);
        var allowed = new MsgDemoMap(); allowed.setDemographic_no(42);
        var denied = new MsgDemoMap(); denied.setDemographic_no(43);
        when(links.findByMessageId(7)).thenReturn(List.of(allowed, denied));
        when(messages.find(7)).thenReturn(message());

        assertThatThrownBy(() -> service.load(caller, 7, 43)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg)");
        verifyNoInteractions(links, messages);

        assertThat(service.load(caller, 7, 42)).contains("Subject: Subject <>&", "line one\nline two </script>");
        verify(messages, never()).merge(any());
        verify(messages, never()).persist(any());
    }

    @Test
    void shouldRejectBeforeReading_whenLinkedToAnotherPatient() {
        allow(); link(43);
        assertThatThrownBy(() -> service.load(caller, 7, 42)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(messages);
    }

    @Test
    void shouldRejectBeforeLinkOrBodyLookup_whenPatientRecordIsExcluded() {
        allow();
        when(security.isAllowedAccessToPatientRecord(caller, 42)).thenReturn(false);

        assertThatThrownBy(() -> service.load(caller, 7, 42)).isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");

        verifyNoInteractions(links, messages);
    }

    @Test
    void shouldReportMissingMessage_whenDeletedAfterLinking() {
        allow(); link(42);
        assertThatThrownBy(() -> service.load(caller, 7, 42))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Message no longer exists");
    }

    @Test
    void shouldReturnCompletePlainText_whenAccessAndPatientLinkMatch() {
        allow(); link(42);
        when(messages.find(7)).thenReturn(message());
        assertThat(service.load(caller, 7, 42)).isEqualTo("From: Sender\nTo: Recipient\nDate: 2026-10-03 12:34:56"
                + "\nSubject: Subject <>&\nline one\nline two </script>");
        verify(messages, never()).merge(any());
        verify(messages, never()).persist(any());
    }

    private MessageTbl message() {
        var message = new MessageTbl();
        message.setSentBy("Sender"); message.setSentTo("Recipient");
        message.setDate(java.sql.Date.valueOf("2026-10-03"));
        message.setTime(java.sql.Time.valueOf("12:34:56"));
        message.setSubject("Subject <>&"); message.setMessage("line one\nline two </script>");
        return message;
    }
}
