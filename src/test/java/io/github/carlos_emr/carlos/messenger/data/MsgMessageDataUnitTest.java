/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.messenger.data;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What {@link MsgMessageData} stores of a message's chart PDF records: the bytes the viewers read back, and never a
 * text the {@code pdfattachment} column would cut off without a word.
 *
 * @since 2026-10-30
 */
@Tag("unit")
@Tag("fast")
@DisplayName("MsgMessageData unit tests")
@ExtendWith(MockInvocationReleaseExtension.class)
class MsgMessageDataUnitTest extends CarlosUnitTestBase {

    private static final int MAX = MessageTbl.PDF_ATTACHMENT_MAX_BYTES;

    private MessageTblDao messageTblDao;
    private MsgMessageData data;

    @BeforeEach
    void setUp() {
        messageTblDao = mock(MessageTblDao.class);
        registerMock(MessageTblDao.class, messageTblDao);
        registerMock(MessageListDao.class, mock(MessageListDao.class));
        registerMock(MessengerGroupManager.class, mock(MessengerGroupManager.class));
        OscarCommLocationsDao locations = mock(OscarCommLocationsDao.class);
        OscarCommLocations here = mock(OscarCommLocations.class);
        when(here.getId()).thenReturn(1);
        when(locations.findByCurrent1(1)).thenReturn(List.of(here));
        registerMock(OscarCommLocationsDao.class, locations);
        data = new MsgMessageData();
    }

    private void sendMessage2(String pdfRecords) {
        data.sendMessage2("FAKE body", "FAKE subject", "FAKE sender", "FAKE recipient", "999998", new ArrayList<>(), null,
                pdfRecords, 1);
    }

    private void sendMessageReview(String pdfRecords) {
        data.sendMessageReview("FAKE body", "FAKE subject", "FAKE sender", "FAKE recipient", "999998", new ArrayList<>(),
                null, pdfRecords, 1, null);
    }

    @Test
    @DisplayName("should store PDF records that fill the column exactly, as the UTF-8 bytes the viewers read")
    void shouldStoreRecordsAsUtf8_whenTheyFillTheColumnExactly() {
        // "é" is two bytes: the column's size is odd, so this is exactly full.
        String exact = "é".repeat(MAX / 2) + "A";

        sendMessage2(exact);
        sendMessageReview(exact);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao, times(2)).persist(stored.capture());
        for (MessageTbl message : stored.getAllValues()) {
            assertThat(message.getPdfAttachment()).hasSize(MAX).isEqualTo(exact.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("should refuse PDF records longer than the column, in bytes, and store nothing")
    void shouldRefuseRecordsLongerThanTheColumn_andStoreNothing() {
        String oneByteOver = "A".repeat(MAX + 1);
        String multiByteOver = "é".repeat(MAX / 2 + 1);

        assertThatThrownBy(() -> sendMessage2(oneByteOver)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining((MAX + 1) + " bytes");
        assertThatThrownBy(() -> sendMessage2(multiByteOver)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sendMessageReview(oneByteOver)).isInstanceOf(IllegalArgumentException.class);

        verify(messageTblDao, never()).persist(any());
    }

    @Test
    @DisplayName("should judge whether staged PDF records fit by the text the send stores, with each backslash doubled")
    void shouldJudgeFit_byTheQuotedRecords() {
        assertThat(MsgMessageData.pdfAttachmentFits(null)).isTrue();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX))).isTrue();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX + 1))).isFalse();
        // A near-limit record with one backslash in its title: MAX characters as staged, one byte over as stored; with
        // a character fewer it is exactly full. An apostrophe is quoted the same way.
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 1) + "\\")).isFalse();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 2) + "\\")).isTrue();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 1) + "'")).isFalse();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 2) + "'")).isTrue();
        // Two of them, in the middle of the text and not at its end.
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 4) + "\\x\\")).isFalse();
        assertThat(MsgMessageData.pdfAttachmentFits("A".repeat(MAX - 5) + "\\x\\")).isTrue();
    }

    @Test
    @DisplayName("should store records whose backslashes are doubled up to the column's size, and refuse one byte more")
    void shouldStoreQuotedRecords_upToTheColumnAndNoFurther() {
        String exact = "A".repeat(MAX - 2) + "\\";
        String oneOver = "A".repeat(MAX - 1) + "\\";

        sendMessage2(exact);
        sendMessageReview(exact);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao, times(2)).persist(stored.capture());
        for (MessageTbl message : stored.getAllValues()) {
            assertThat(message.getPdfAttachment()).hasSize(MAX)
                    .isEqualTo(("A".repeat(MAX - 2) + "\\\\").getBytes(StandardCharsets.UTF_8));
        }
        assertThatThrownBy(() -> sendMessage2(oneOver)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining((MAX + 1) + " bytes");
        assertThatThrownBy(() -> sendMessageReview(oneOver)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should store a message without PDF records as it did")
    void shouldStoreNoPdfAttachment_whenThereAreNoRecords() {
        sendMessage2(null);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao).persist(stored.capture());
        assertThat(stored.getValue().getPdfAttachment()).isNull();
    }

    @Test
    @DisplayName("should record the location marked current as the one a message is sent from")
    void shouldSendFromTheCurrentLocation_whenOneIsMarkedCurrent() {
        sendMessageReview(null);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao).persist(stored.capture());
        assertThat(stored.getValue().getSentByLocation()).isEqualTo(1);
    }

    @Test
    @DisplayName("should send from location 0, not fail, when no Messenger location is marked current")
    void shouldSendFromLocationZero_whenNoLocationIsMarkedCurrent() {
        OscarCommLocationsDao none = mock(OscarCommLocationsDao.class);
        when(none.findByCurrent1(1)).thenReturn(List.of());
        registerMock(OscarCommLocationsDao.class, none);
        MsgMessageData messageData = new MsgMessageData();

        assertThat(messageData.getCurrentLocationId()).isZero();
        messageData.sendMessageReview("FAKE body", "FAKE subject", "FAKE sender", "FAKE recipient", "999998",
                new ArrayList<>(), null, null, 1, null);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao).persist(stored.capture());
        assertThat(stored.getValue().getSentByLocation()).isZero();
    }

    @Test
    @DisplayName("should send from location 0 when the location lookup answers null")
    void shouldSendFromLocationZero_whenTheLocationLookupAnswersNull() {
        OscarCommLocationsDao unanswered = mock(OscarCommLocationsDao.class);
        when(unanswered.findByCurrent1(1)).thenReturn(null);
        registerMock(OscarCommLocationsDao.class, unanswered);

        assertThat(new MsgMessageData().getCurrentLocationId()).isZero();
    }

    @Test
    @DisplayName("should leave out a deactivated recipient instead of adding an empty entry")
    void shouldLeaveOutDeactivatedRecipient_whenBuildingTheRecipientList() {
        MessengerGroupManager groups = mock(MessengerGroupManager.class);
        registerMock(MessengerGroupManager.class, groups);
        MsgProviderData active = mock(MsgProviderData.class);
        when(active.getFirstName()).thenReturn("FAKE");
        when(active.getLastName()).thenReturn("Active");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(call -> {
            ContactIdentifier contact = call.getArgument(1);
            return "999101".equals(contact.getContactId()) ? active : null;
        });
        MsgMessageData messageData = new MsgMessageData();

        List<MsgProviderData> recipients = messageData.getProviderStructure(user, new String[] {"999101", "999102"});

        assertThat(recipients).containsExactly(active);
        assertThat(messageData.createSentToString(new ArrayList<>(recipients))).isEqualTo("FAKE Active.");
    }
}
