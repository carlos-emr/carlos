/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.dashboard.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.OscarMsgType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The message that tells a provider of a change on the dashboard. A provider who is no longer active cannot receive it
 * (#6934), so the service answers whether it was written, and the dashboard logs who was reached and not who was asked.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("dashboard")
class DrilldownPatientsServiceUnitTest {

    private final MessagingManager messages = mock(MessagingManager.class);
    private final ProviderManager providers = mock(ProviderManager.class);
    private final Provider system = new Provider("-1");
    private final DrilldownPatientsService service = new DrilldownPatientsService(mock(DemographicDao.class),
            mock(DemographicExtDao.class), mock(TicklerManager.class), messages, providers);

    @BeforeEach
    void storeTheSystemUser() {
        when(providers.getProvider("-1")).thenReturn(system);
    }

    @Test
    @DisplayName("should answer true when the message was written for the provider")
    void shouldAnswerTrue_whenTheMessageWasWritten() {
        when(messages.sendSystemMessage(any(), any())).thenReturn(57);

        assertThat(service.sendMessage("999105", "FAKE subject", "FAKE body")).isTrue();
    }

    @Test
    @DisplayName("should answer false when the provider is not active and nothing was sent")
    void shouldAnswerFalse_whenNothingWasSent() {
        when(messages.sendSystemMessage(any(), any())).thenReturn(null);

        assertThat(service.sendMessage("999105", "FAKE subject", "FAKE body")).isFalse();
    }

    @Test
    @DisplayName("should send from the system to the one provider, linking no patient")
    void shouldSendFromTheSystemToTheOneProvider_withNoLinkedPatient() {
        when(messages.sendSystemMessage(any(), any())).thenReturn(57);

        service.sendMessage("999105", "FAKE subject", "FAKE body");

        ArgumentCaptor<LoggedInInfo> sender = ArgumentCaptor.forClass(LoggedInInfo.class);
        ArgumentCaptor<MessengerSystemMessage> message = ArgumentCaptor.forClass(MessengerSystemMessage.class);
        verify(messages).sendSystemMessage(sender.capture(), message.capture());
        assertThat(sender.getValue().getLoggedInProvider()).isSameAs(system);
        assertThat(message.getValue().getRecipients()).containsExactly("999105");
        assertThat(message.getValue().getSentByNo()).isEqualTo("-1");
        assertThat(message.getValue().getSentBy()).isEqualTo("System");
        assertThat(message.getValue().getSubject()).isEqualTo("FAKE subject");
        assertThat(message.getValue().getMessage()).isEqualTo("FAKE body");
        assertThat(message.getValue().getType()).isEqualTo(OscarMsgType.GENERAL_TYPE);
        assertThat(message.getValue().getAttachedDemographicNo()).isNull();
    }
}
