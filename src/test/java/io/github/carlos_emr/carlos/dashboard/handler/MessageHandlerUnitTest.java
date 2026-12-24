/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.model.OscarMsgType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The Bulk Patient Dashboard's notice to one provider. A provider who is no longer active cannot
 * receive it (#6934), so the handler answers whether the notice was written, and the dashboard
 * logs what reached whom rather than that it asked.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("dashboard")
class MessageHandlerUnitTest extends CarlosUnitTestBase {

    private MessagingManager messaging;
    private Provider systemUser;
    private final MessageHandler handler = new MessageHandler();

    @BeforeEach
    void registerMessaging() {
        messaging = createAndRegisterMock(MessagingManager.class);
        ProviderManager providers = createAndRegisterMock(ProviderManager.class);
        systemUser = mock(Provider.class);
        when(providers.getProvider("-1")).thenReturn(systemUser);
    }

    @Test
    @DisplayName("should answer true when the notice was written for the provider")
    void shouldAnswerTrue_whenTheNoticeWasWritten() {
        when(messaging.sendSystemMessage(any(), any())).thenReturn(57);

        assertThat(handler.notifyProvider("FAKE subject", "FAKE body", "999105")).isTrue();
    }

    @Test
    @DisplayName("should answer false when the provider is not an active provider and nothing was sent")
    void shouldAnswerFalse_whenNothingWasSent() {
        when(messaging.sendSystemMessage(any(), any())).thenReturn(null);

        assertThat(handler.notifyProvider("FAKE subject", "FAKE body", "999105", List.of(101))).isFalse();
    }

    @Test
    @DisplayName("should send from the system user to the one provider, linking no patient")
    void shouldSendFromTheSystemUserToTheOneProvider_withNoLinkedPatient() {
        when(messaging.sendSystemMessage(any(), any())).thenReturn(57);

        handler.notifyProvider("FAKE subject", "FAKE body", "999105");

        ArgumentCaptor<LoggedInInfo> sender = ArgumentCaptor.forClass(LoggedInInfo.class);
        ArgumentCaptor<MessengerSystemMessage> message = ArgumentCaptor.forClass(MessengerSystemMessage.class);
        verify(messaging).sendSystemMessage(sender.capture(), message.capture());
        assertThat(sender.getValue().getLoggedInProvider()).isSameAs(systemUser);
        assertThat(message.getValue().getRecipients()).containsExactly("999105");
        assertThat(message.getValue().getSentByNo()).isEqualTo("-1");
        assertThat(message.getValue().getSentBy()).isEqualTo("System");
        assertThat(message.getValue().getSubject()).isEqualTo("FAKE subject");
        assertThat(message.getValue().getMessage()).isEqualTo("FAKE body");
        assertThat(message.getValue().getType()).isEqualTo(OscarMsgType.GENERAL_TYPE);
        assertThat(message.getValue().getAttachedDemographicNo()).isNull();
    }

    @Test
    @DisplayName("should link the given patients to the notice")
    void shouldLinkTheGivenPatients_toTheNotice() {
        when(messaging.sendSystemMessage(any(), any())).thenReturn(57);

        handler.notifyProvider("FAKE subject", "FAKE body", "999105", List.of(101, 102));

        ArgumentCaptor<MessengerSystemMessage> message = ArgumentCaptor.forClass(MessengerSystemMessage.class);
        verify(messaging).sendSystemMessage(any(), message.capture());
        assertThat(message.getValue().getAttachedDemographicNo()).containsExactly(101, 102);
    }
}
