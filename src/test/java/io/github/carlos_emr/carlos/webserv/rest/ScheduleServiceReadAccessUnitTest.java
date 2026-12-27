/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies that schedule reads authorize the caller before querying appointment data.
 *
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("rest")
@Tag("security")
class ScheduleServiceReadAccessUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private AppointmentManager appointmentManager;
    @Mock private ScheduleManager scheduleManager;

    private final LoggedInInfo actor = new LoggedInInfo();
    private ScheduleService service;

    @BeforeEach
    void setUp() {
        service = new ScheduleService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return actor;
            }
        };
        injectDependency(service, "securityInfoManager", securityInfoManager);
        injectDependency(service, "appointmentManager", appointmentManager);
        injectDependency(service, "scheduleManager", scheduleManager);
    }

    static Stream<Arguments> readRoutes() {
        return Stream.of(
                Arguments.of("availability", (Consumer<ScheduleService>) s ->
                        s.checkProviderAvailability("2026-08-01", "101", "09:00", "09:30")),
                Arguments.of("statuses", (Consumer<ScheduleService>) ScheduleService::getAppointmentStatuses),
                Arguments.of("types", (Consumer<ScheduleService>) ScheduleService::getAppointmentTypes),
                Arguments.of("codes", (Consumer<ScheduleService>) ScheduleService::getScheduleTemplateCodes),
                Arguments.of("reasons", (Consumer<ScheduleService>) ScheduleService::getAppointmentReasons),
                Arguments.of("monthly", (Consumer<ScheduleService>) s -> s.fetchMonthlyData(2026, 7, "101")),
                Arguments.of("days", (Consumer<ScheduleService>) s ->
                        s.listAppointmentsByPeriodProvider("2026-08-01", "2026-08-31", "101")),
                Arguments.of("provider appointments", (Consumer<ScheduleService>) s ->
                        s.listProviderApptsForPeriod("101", "2026-08-01", "2026-08-31")),
                Arguments.of("counts", (Consumer<ScheduleService>) s -> s.listProviderAppointmentCounts(null, null)),
                Arguments.of("appointment", (Consumer<ScheduleService>) s -> s.getAppointment(null)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readRoutes")
    void shouldRefuseRoute_whenCallerLacksAppointmentRead(String route, Consumer<ScheduleService> call) {
        assertThatThrownBy(() -> call.accept(service)).isInstanceOf(RestForbiddenException.class);

        verifyNoInteractions(scheduleManager, appointmentManager);
    }

    @Test
    void shouldReturnCodes_whenCallerHasAppointmentRead() {
        when(securityInfoManager.hasPrivilegeReadOnly(actor, "_appointment", "r", null)).thenReturn(true);

        assertThat(service.getScheduleTemplateCodes()).isEmpty();
        verify(scheduleManager).getScheduleTemplateCodes();
    }
}
