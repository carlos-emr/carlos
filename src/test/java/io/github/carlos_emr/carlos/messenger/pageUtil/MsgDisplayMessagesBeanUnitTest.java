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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Vector;

import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@code getCurrentLocationId} logic on
 * {@link MsgDisplayMessagesBean}, covering the fix from reference equality
 * ({@code currentLocationId == "0"}) to value equality
 * ({@code "0".equals(currentLocationId)}).
 */
@Tag("unit")
@Tag("messenger")
class MsgDisplayMessagesBeanUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should resolve default location when currentLocationId equals sentinel \"0\"")
    void shouldResolveDefaultLocation_whenCurrentLocationIdIsZero() {
        OscarCommLocationsDao dao = mock(OscarCommLocationsDao.class);
        OscarCommLocations loc = new OscarCommLocations();
        loc.setId(42);
        when(dao.findByCurrent1(1)).thenReturn(Collections.singletonList(loc));

        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();

        String result = bean.getCurrentLocationId(dao);

        assertThat(result).isEqualTo("42");
        verify(dao).findByCurrent1(1);
    }

    @Test
    @DisplayName("should not query DAO when currentLocationId already set to a non-sentinel value")
    void shouldSkipDaoLookup_whenCurrentLocationIdAlreadySet() {
        OscarCommLocationsDao dao = mock(OscarCommLocationsDao.class);
        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();
        injectDependency(bean, "currentLocationId", "7");

        String result = bean.getCurrentLocationId(dao);

        assertThat(result).isEqualTo("7");
        verify(dao, never()).findByCurrent1(1);
    }

    @Test
    @DisplayName("should return sentinel when DAO returns null")
    void shouldReturnSentinel_whenDaoReturnsNull() {
        OscarCommLocationsDao dao = mock(OscarCommLocationsDao.class);
        when(dao.findByCurrent1(1)).thenReturn(null);

        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();

        String result = bean.getCurrentLocationId(dao);

        assertThat(result).isEqualTo("0");
    }

    @Test
    @DisplayName("should return sentinel when DAO returns empty list (no IndexOutOfBoundsException)")
    void shouldReturnSentinel_whenDaoReturnsEmptyList() {
        OscarCommLocationsDao dao = mock(OscarCommLocationsDao.class);
        when(dao.findByCurrent1(1)).thenReturn(Collections.emptyList());

        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();

        String result = bean.getCurrentLocationId(dao);

        assertThat(result).isEqualTo("0");
    }

    @Test
    @DisplayName("should resolve default location when sentinel set via a different String instance")
    void shouldResolveDefaultLocation_whenSentinelIsDifferentStringInstance() {
        OscarCommLocationsDao dao = mock(OscarCommLocationsDao.class);
        OscarCommLocations loc = new OscarCommLocations();
        loc.setId(9);
        when(dao.findByCurrent1(1)).thenReturn(List.of(loc));

        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();
        // A non-interned "0" instance - reference equality (== "0") would have failed here.
        injectDependency(bean, "currentLocationId", String.valueOf(new char[]{'0'}));

        String result = bean.getCurrentLocationId(dao);

        assertThat(result).isEqualTo("9");
        verify(dao).findByCurrent1(1);
    }

    @Test
    @DisplayName("should list every inbox message when one message has no type")
    void shouldListEveryInboxMessage_whenOneMessageHasNoType() {
        OscarCommLocationsDao locationsDao = mock(OscarCommLocationsDao.class);
        FormsDao formsDao = mock(FormsDao.class);
        List<Object[]> rows = new ArrayList<>();
        rows.add(inboxRow(301, 2));
        rows.add(inboxRow(302, null));
        rows.add(inboxRow(303, 3));
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);

        Vector<MsgDisplayMessage> listed = localBean().estInbox(locationsDao, formsDao, null, 1);

        assertThat(listed).extracting(MsgDisplayMessage::getMessageId).containsExactly("301", "302", "303");
        assertThat(listed).extracting(MsgDisplayMessage::getType).containsExactly(2, 0, 3);
    }

    @Test
    @DisplayName("should list every deleted message when one message has no type")
    void shouldListEveryDeletedMessage_whenOneMessageHasNoType() {
        OscarCommLocationsDao locationsDao = mock(OscarCommLocationsDao.class);
        FormsDao formsDao = mock(FormsDao.class);
        List<Object[]> rows = new ArrayList<>();
        rows.add(inboxRow(401, null));
        rows.add(inboxRow(402, 2));
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);

        Vector<MsgDisplayMessage> listed = localBean().estDeletedInbox(locationsDao, formsDao, null, 1);

        assertThat(listed).extracting(MsgDisplayMessage::getMessageId).containsExactly("401", "402");
    }

    @Test
    @DisplayName("should list every patient message when one message has no type")
    void shouldListEveryPatientMessage_whenOneMessageHasNoType() {
        FormsDao formsDao = mock(FormsDao.class);
        List<Object[]> rows = new ArrayList<>();
        rows.add(patientRow(501, null));
        rows.add(patientRow(502, 3));
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(rows);

        Vector<MsgDisplayMessage> listed = localBean().estDemographicInbox(formsDao, null, "77");

        assertThat(listed).extracting(MsgDisplayMessage::getMessageId).containsExactly("501", "502");
        assertThat(listed).extracting(MsgDisplayMessage::getType).containsExactly(0, 3);
    }

    @Test
    @DisplayName("should sort patient messages newest first when the Status heading is chosen")
    void shouldSortPatientMessagesNewestFirst_whenStatusHeadingIsChosen() {
        FormsDao formsDao = mock(FormsDao.class);
        when(formsDao.runParameterizedNativeQuery(anyString(), anyMap())).thenReturn(new ArrayList<>());
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);

        localBean().estDemographicInbox(formsDao, "status", "77");
        localBean().estDemographicInbox(formsDao, "!status", "77");

        verify(formsDao, times(2)).runParameterizedNativeQuery(sql.capture(), anyMap());
        assertThat(sql.getAllValues()).allSatisfy(query -> {
            assertThat(query).endsWith("order by  m.messageid desc");
            assertThat(query).doesNotContain("order by status");
        });
    }

    @Test
    @DisplayName("should read a message type from a number, text or nothing")
    void shouldReadMessageType_fromNumberTextOrNothing() {
        assertThat(MsgDisplayMessagesBean.messageType(3)).isEqualTo(3);
        assertThat(MsgDisplayMessagesBean.messageType(3L)).isEqualTo(3);
        assertThat(MsgDisplayMessagesBean.messageType(" 2 ")).isEqualTo(2);
        assertThat(MsgDisplayMessagesBean.messageType(null)).isZero();
        assertThat(MsgDisplayMessagesBean.messageType("null")).isZero();
    }

    @Test
    @DisplayName("should fall back cleanly to newest message order for empty, bang-only, and unknown orders")
    void shouldFallBackToMessageIdDesc_forEmptyOrUnknownOrders() {
        MsgDisplayMessagesBean bean = localBean();

        assertThat(bean.getOrderBy(null)).isEqualTo(" m.messageid desc");
        assertThat(bean.getOrderBy("")).isEqualTo(" m.messageid desc");
        assertThat(bean.getOrderBy("!")).isEqualTo(" m.messageid desc");
        assertThat(bean.getOrderBy("unknown")).isEqualTo(" m.messageid desc");
        assertThat(bean.getOrderBy("!unknown")).isEqualTo(" m.messageid desc");
        assertThat(bean.getOrderBy("!date")).isEqualTo("thedate desc , m.messageid desc");
        assertThat(bean.getOrderBy("linked")).isEqualTo("isnull, m.messageid desc");
    }

    private MsgDisplayMessagesBean localBean() {
        MsgDisplayMessagesBean bean = new MsgDisplayMessagesBean();
        bean.setProviderNo("999998");
        injectDependency(bean, "currentLocationId", "1");
        return bean;
    }

    /** isnull, demographic_no, message, status, subject, date, time, attachment, pdf, sentby, type. */
    private static Object[] inboxRow(int messageId, Integer type) {
        return new Object[] {1, null, messageId, "read", "FAKE subject", "2026-12-01", "09:00:00",
                null, null, "FAKE Sender", type};
    }

    /** isnull, demographic_no, messageid, subject, date, time, attachment, pdf, sentby, type. */
    private static Object[] patientRow(int messageId, Integer type) {
        return new Object[] {0, 77, messageId, "FAKE subject", "2026-12-01", "09:00:00",
                null, null, "FAKE Sender", type};
    }
}
