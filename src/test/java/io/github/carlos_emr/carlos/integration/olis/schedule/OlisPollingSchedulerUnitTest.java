/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.schedule;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** When the first OLIS poll comes after the server started. */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS polling scheduler")
class OlisPollingSchedulerUnitTest {

    @ParameterizedTest(name = "interval {0} min: first poll after {1} min")
    @CsvSource({"5,5", "30,30", "1440,30"})
    void shouldPollWithinTheSetInterval_afterEveryStart(int interval, long firstPoll) {
        OlisFeatureAvailability offered = mock(OlisFeatureAvailability.class);
        when(offered.isAvailable()).thenReturn(true);
        when(offered.isHl7TransportOffered()).thenReturn(true);
        OlisConfig config = new OlisConfig();
        config.setPollIntervalMinutes(interval);
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));
        ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
        OlisPollingScheduler scheduler = new OlisPollingScheduler(
                offered, mock(OlisPollingOrchestrator.class), configDao) {
            @Override
            ScheduledExecutorService newExecutor() {
                return executor;
            }
        };

        scheduler.start();
        scheduler.stop();

        verify(executor).schedule(any(Runnable.class), eq(TimeUnit.MINUTES.toMillis(firstPoll)),
                eq(TimeUnit.MILLISECONDS));
    }
}
