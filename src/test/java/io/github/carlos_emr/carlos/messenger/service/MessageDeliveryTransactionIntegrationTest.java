/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.messenger.service;

import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MessageListDao;
import io.github.carlos_emr.carlos.commn.dao.MessageTblDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Message;
import io.github.carlos_emr.carlos.messenger.service.MessageDeliveryService.Recipients;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A message is stored with a row for each recipient or not at all. The test has no transaction of its own. */
@DisplayName("Transaction of a message")
@Tag("integration")
@Tag("messenger")
@Tag("create")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MessageDeliveryTransactionIntegrationTest extends CarlosTestBase {

    private static final String SUBJECT = "FAKE transaction of a message";

    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private MessageTblDao messages;
    @Autowired
    private MessageListDao rows;
    @Autowired
    private DataSource dataSource;
    private JdbcTemplate database;
    private MessageDeliveryService deliveries;

    @BeforeEach
    void startTheService() {
        database = new JdbcTemplate(dataSource);
        deliveries = (MessageDeliveryService) beans.applyBeanPostProcessorsAfterInitialization(
                new MessageDeliveryService(mock(MessengerGroupManager.class), mock(OscarCommLocationsDao.class), messages, rows),
                "messageDeliveryService");
    }

    @AfterEach
    void removeTheMessages() {
        database.update("DELETE FROM messagelisttbl WHERE message IN (SELECT messageid FROM messagetbl WHERE thesubject = ?)", SUBJECT);
        database.update("DELETE FROM messagetbl WHERE thesubject = ?", SUBJECT);
    }

    private static MsgProviderData provider(String number) {
        MsgProviderData provider = new MsgProviderData();
        provider.setId(new ContactIdentifier(number));
        provider.setFirstName("FAKE");
        provider.setLastName("Recipient");
        return provider;
    }

    private Integer send(MsgProviderData... recipients) {
        return deliveries.send(new Message(SUBJECT, "FAKE body", "FAKE Sender", "999998", null, null, 1, null),
                new Recipients(List.of(recipients), recipients.length), () -> { });
    }

    @Test
    void shouldStoreTheMessageAndItsRows_forEachRecipient() {
        Integer messageId = send(provider("999997"), provider("999996"));

        assertThat(rows.findByMessage(messageId.longValue())).extracting(row -> row.getProviderNo() + "|" + row.getStatus())
                .containsExactlyInAnyOrder("999997|new", "999996|new");
    }

    @Test
    void shouldStoreNothing_whenTheSecondRecipientFails() {
        MsgProviderData fails = mock(MsgProviderData.class);
        when(fails.getFirstName()).thenReturn("FAKE");
        when(fails.getId()).thenThrow(new IllegalStateException("FAKE failure"));
        Integer rowsBefore = database.queryForObject("SELECT COUNT(*) FROM messagelisttbl", Integer.class);

        assertThatThrownBy(() -> send(provider("999997"), fails)).isInstanceOf(IllegalStateException.class);

        assertThat(database.queryForObject("SELECT COUNT(*) FROM messagetbl WHERE thesubject = ?", Integer.class, SUBJECT)).isZero();
        assertThat(database.queryForObject("SELECT COUNT(*) FROM messagelisttbl", Integer.class)).isEqualTo(rowsBefore);
    }
}
