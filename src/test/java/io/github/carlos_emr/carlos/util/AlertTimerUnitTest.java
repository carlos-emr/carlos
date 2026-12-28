/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.CDMReminderHlp;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** One poll of the BC chronic-disease reminders. */
@Tag("unit")
@DisplayName("BC chronic-disease reminder poll")
class AlertTimerUnitTest extends CarlosUnitTestBase {

    private final ProviderDao providers = mock(ProviderDao.class);
    private final CDMReminderHlp reminders = mock(CDMReminderHlp.class);

    private Runnable poll() {
        registerMock(ProviderDao.class, providers);
        AlertTimer timer = mock(AlertTimer.class);
        timer.hlp = reminders;
        timer.alertCodes = new String[] {"250"};
        return timer.new ReminderClass();
    }

    @Test
    @DisplayName("a poll that cannot read the system provider does not end the timer")
    void shouldNotThrow_whenTheProviderLookupFails() {
        Runnable poll = poll();
        when(providers.getProvider("-1")).thenThrow(new IllegalStateException("FAKE database is away"));

        // java.util.Timer cancels itself for good when a task throws.
        assertThatCode(poll::run).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("a poll runs the configured codes as the system provider")
    void shouldRunTheConfiguredCodes_asTheSystemProvider() throws Exception {
        Runnable poll = poll();
        Provider system = new Provider();
        system.setProviderNo("-1");
        when(providers.getProvider("-1")).thenReturn(system);

        poll.run();

        ArgumentCaptor<LoggedInInfo> login = ArgumentCaptor.forClass(LoggedInInfo.class);
        verify(reminders).manageCDMTicklers(login.capture(), eq("-1"), any(String[].class));
        assertThat(login.getValue().getLoggedInProviderNo()).isEqualTo("-1");
    }
}
