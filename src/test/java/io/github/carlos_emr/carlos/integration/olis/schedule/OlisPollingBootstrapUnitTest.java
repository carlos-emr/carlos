/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.context.ApplicationContext;

/**
 * Starting the OLIS polling together with CARLOS. The switch of the HL7 connection is on for these tests only.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Start of the OLIS polling")
class OlisPollingBootstrapUnitTest {

    private final OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
    private final ApplicationContext context = mock(ApplicationContext.class);
    private final OlisPollingBootstrap bootstrap = new OlisPollingBootstrap(availability);

    @BeforeEach
    void switchTheConnectionOn() {
        when(availability.isAvailable()).thenReturn(true);
        when(availability.isHl7TransportOffered()).thenReturn(true);
        bootstrap.setApplicationContext(context);
    }

    @Test
    void shouldLetCarlosStart_whenThePollingCannotBeSetUp() {
        when(context.getBean(any(String.class), any(Class.class)))
                .thenThrow(new BeanCreationException("olisPollingScheduler", "FAKE wrong ONE ID setting"));

        try (LogCapture log = LogCapture.forLogger(OlisPollingBootstrap.class)) {
            assertThatCode(bootstrap::start).doesNotThrowAnyException();

            assertThat(bootstrap.isRunning()).isFalse();
            assertThat(log.messages()).singleElement().asString().contains("OLIS").contains("restarted");
        }
        assertThatCode(bootstrap::stop).doesNotThrowAnyException();
    }

    @Test
    void shouldStartAndStopThePolling_whenItCanBeSetUp() {
        OlisPollingScheduler scheduler = mock(OlisPollingScheduler.class);
        when(context.getBean(OlisPollingBootstrap.SCHEDULER_BEAN_NAME, OlisPollingScheduler.class))
                .thenReturn(scheduler);

        bootstrap.start();
        assertThat(bootstrap.isRunning()).isTrue();
        verify(scheduler).start();

        bootstrap.stop();
        assertThat(bootstrap.isRunning()).isFalse();
        verify(scheduler).stop();
    }
}
