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
package io.github.carlos_emr.carlos.messenger.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Message;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Recipients;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * What {@link MessageDeliveryService} stores of a message, above all of its chart PDF records: the bytes the viewers read back, and never a
 * text the {@code pdfattachment} column would cut off without a word.
 *
 * @since 2026-10-30
 */
@Tag("unit")
@Tag("fast")
@DisplayName("Delivery of a message")
@ExtendWith(MockInvocationReleaseExtension.class)
class MessageDeliveryServiceUnitTest extends CarlosUnitTestBase {

    private static final int MAX = MessageTbl.PDF_ATTACHMENT_MAX_BYTES;

    private final MessageTblDao messageTblDao = mock(MessageTblDao.class);
    private final MessageListDao messageListDao = mock(MessageListDao.class);
    private final MessengerGroupManager groups = mock(MessengerGroupManager.class);
    private final OscarCommLocationsDao locations = mock(OscarCommLocationsDao.class);
    private final MessageDeliveryService service =
            new MessageDeliveryService(groups, locations, messageTblDao, messageListDao);

    @BeforeEach
    void setUp() {
        OscarCommLocations here = mock(OscarCommLocations.class);
        when(here.getId()).thenReturn(1);
        when(locations.findByCurrent1(1)).thenReturn(List.of(here));
    }

    private Integer send(String pdfRecords, String typeLink, MsgProviderData... recipients) {
        return service.send(new Message("FAKE subject", "FAKE body", "FAKE sender", "999998", null, pdfRecords, 1, typeLink),
                new Recipients(List.of(recipients), recipients.length), () -> { });
    }

    /** As a user sends one. */
    private void sendComposed(String pdfRecords) {
        send(pdfRecords, null);
    }

    /** As CARLOS sends one, with what it leads to. */
    private void sendSystem(String pdfRecords) {
        send(pdfRecords, "FAKE link");
    }

    private MessageTbl stored() {
        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao).persist(stored.capture());
        return stored.getValue();
    }

    private static MsgProviderData provider(String number, String firstName, String lastName) {
        MsgProviderData provider = new MsgProviderData();
        provider.setId(new ContactIdentifier(number));
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        return provider;
    }

    /** These numbers, and no others, belong to active providers. */
    private void active(MsgProviderData... providers) {
        when(groups.getMemberData(any(LoggedInInfo.class), any(ContactIdentifier.class))).thenAnswer(call -> {
            ContactIdentifier contact = call.getArgument(1);
            return Stream.of(providers).filter(provider -> provider.getId().getContactId().equals(contact.getContactId()))
                    .findFirst().orElse(null);
        });
    }

    @Test
    @DisplayName("should store PDF records that fill the column exactly, as the UTF-8 bytes the viewers read")
    void shouldStoreRecordsAsUtf8_whenTheyFillTheColumnExactly() {
        // "é" is two bytes: the column's size is odd, so this is exactly full.
        String exact = "é".repeat(MAX / 2) + "A";

        sendComposed(exact);
        sendSystem(exact);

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

        assertThatThrownBy(() -> sendComposed(oneByteOver)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining((MAX + 1) + " bytes");
        assertThatThrownBy(() -> sendComposed(multiByteOver)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sendSystem(oneByteOver)).isInstanceOf(IllegalArgumentException.class);

        verify(messageTblDao, never()).persist(any());
    }

    @Test
    @DisplayName("should judge whether staged PDF records fit by the text the send stores, with each backslash doubled")
    void shouldJudgeFit_byTheQuotedRecords() {
        assertThat(MessageDeliveryService.pdfRecordsFit(null)).isTrue();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX))).isTrue();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX + 1))).isFalse();
        // A near-limit record with one backslash in its title: MAX characters as staged, one byte over as stored; with
        // a character fewer it is exactly full. An apostrophe is quoted the same way.
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 1) + "\\")).isFalse();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 2) + "\\")).isTrue();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 1) + "'")).isFalse();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 2) + "'")).isTrue();
        // Two of them, in the middle of the text and not at its end.
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 4) + "\\x\\")).isFalse();
        assertThat(MessageDeliveryService.pdfRecordsFit("A".repeat(MAX - 5) + "\\x\\")).isTrue();
    }

    @Test
    @DisplayName("should store records whose backslashes are doubled up to the column's size, and refuse one byte more")
    void shouldStoreQuotedRecords_upToTheColumnAndNoFurther() {
        String exact = "A".repeat(MAX - 2) + "\\";
        String oneOver = "A".repeat(MAX - 1) + "\\";

        sendComposed(exact);
        sendSystem(exact);

        ArgumentCaptor<MessageTbl> stored = ArgumentCaptor.forClass(MessageTbl.class);
        verify(messageTblDao, times(2)).persist(stored.capture());
        for (MessageTbl message : stored.getAllValues()) {
            assertThat(message.getPdfAttachment()).hasSize(MAX)
                    .isEqualTo(("A".repeat(MAX - 2) + "\\\\").getBytes(StandardCharsets.UTF_8));
        }
        assertThatThrownBy(() -> sendComposed(oneOver)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining((MAX + 1) + " bytes");
        assertThatThrownBy(() -> sendSystem(oneOver)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should store a message without PDF records as it did")
    void shouldStoreNoPdfAttachment_whenThereAreNoRecords() {
        sendComposed(null);

        assertThat(stored().getPdfAttachment()).isNull();
    }

    @Test
    @DisplayName("should record the location marked current as the one a message is sent from")
    void shouldSendFromTheCurrentLocation_whenOneIsMarkedCurrent() {
        sendSystem(null);

        assertThat(stored().getSentByLocation()).isEqualTo(1);
    }

    @Test
    @DisplayName("should send from location 0, not fail, when no Messenger location is marked current")
    void shouldSendFromLocationZero_whenNoLocationIsMarkedCurrent() {
        when(locations.findByCurrent1(1)).thenReturn(List.of());

        sendSystem(null);

        assertThat(stored().getSentByLocation()).isZero();
    }

    @Test
    @DisplayName("should send from location 0 when the location lookup answers null")
    void shouldSendFromLocationZero_whenTheLocationLookupAnswersNull() {
        when(locations.findByCurrent1(1)).thenReturn(null);

        sendSystem(null);

        assertThat(stored().getSentByLocation()).isZero();
    }

    @Test
    void shouldStoreTheMessageAndOneRowForEachRecipient_withTheirAddresses() {
        doAnswer(call -> {
            call.<MessageTbl>getArgument(0).setId(77);
            return null;
        }).when(messageTblDao).persist(any(MessageTbl.class));
        List<String> steps = new ArrayList<>();
        doAnswer(call -> steps.add("stored")).when(messageListDao).persist(any(MessageList.class));

        Integer messageId = service.send(
                new Message("FAKE subject", "FAKE body", "FAKE sender", "999998", "<root>it's FAKE</root>", null, 3, "FAKE link"),
                new Recipients(List.of(provider("999101", "FAKE", "Doe"), provider("999102-7-5", "", "FAKE-Roe")), 3),
                () -> steps.add("starts"));

        assertThat(messageId).isEqualTo(77);
        assertThat(steps).containsExactly("starts", "stored", "stored");
        assertThat(stored()).returns("FAKE subject", MessageTbl::getSubject).returns("FAKE body", MessageTbl::getMessage)
                .returns("FAKE sender", MessageTbl::getSentBy).returns("999998", MessageTbl::getSentByNo)
                .returns("FAKE Doe, FAKE-Roe.", MessageTbl::getSentTo).returns("<root>it\\'s FAKE</root>", MessageTbl::getAttachment)
                .returns(3, MessageTbl::getType).returns("FAKE link", MessageTbl::getType_link)
                .satisfies(message -> assertThat(message.getDate()).isToday());
        ArgumentCaptor<MessageList> rows = ArgumentCaptor.forClass(MessageList.class);
        verify(messageListDao, times(2)).persist(rows.capture());
        assertThat(rows.getAllValues())
                .extracting(MessageList::getMessage, MessageList::getProviderNo, MessageList::getStatus,
                        MessageList::getDestinationFacilityId, MessageList::getRemoteLocation)
                .containsExactly(tuple(77L, "999101", "new", 0, 0), tuple(77L, "999102", "new", 7, 5));
    }

    @Test
    void shouldStoreNoRow_whenTheMessageGetsNoNumber() {
        assertThat(send(null, null, provider("999101", "FAKE", "Doe"))).isNull();

        verifyNoInteractions(messageListDao);
    }

    @Test
    @DisplayName("should leave out a deactivated recipient instead of adding an empty entry")
    void shouldLeaveOutADeactivatedRecipient_whenLookingForTheRecipients() {
        MsgProviderData active = provider("999101", "FAKE", "Active");
        active(active);

        Recipients recipients = service.find(mock(LoggedInInfo.class), List.of("999101", "999102"));

        assertThat(recipients.reached()).containsExactly(active);
        assertThat(recipients.missed()).isEqualTo(1);
        assertThat(recipients.names()).isEqualTo("FAKE Active.");
    }

    @Test
    void shouldFindEachRecipientOnce_whenAnIdRepeats() {
        active(provider("111", "FAKE", "A"), provider("222", "FAKE", "B"), provider("333", "FAKE", "C"));

        Recipients recipients = service.find(mock(LoggedInInfo.class), List.of("111", "222", "111", "333", "222"));

        assertThat(recipients.reached()).extracting(provider -> provider.getId().getContactId()).containsExactly("111", "222", "333");
        assertThat(recipients.chosen()).isEqualTo(3);
        assertThat(recipients.missed()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1-x", "5-", "-", "999101-0-x", "999101-99999999999"})
    void shouldCountAnUnreadableIdAsNotReached_forEachForm(String unreadable) {
        MsgProviderData active = provider("999101", "FAKE", "Active");
        active(active);

        Recipients recipients = service.find(mock(LoggedInInfo.class), List.of(unreadable, "999101"));

        assertThat(recipients.reached()).containsExactly(active);
        assertThat(recipients.missed()).isEqualTo(1);
    }
}
