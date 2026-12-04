/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentSearchTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SearchConfigTo1;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Verifies the REST policy for reading and changing schedule search configurations.
 *
 * @since 2026-12-04
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("rest")
@Tag("security")
class ScheduleServiceSearchConfigAccessUnitTest extends CarlosUnitTestBase {

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private AppointmentSearchDao appointmentSearchDao;

    private final LoggedInInfo actor = new LoggedInInfo();
    private ScheduleService service;

    @BeforeEach
    void setUp() {
        Provider provider = new Provider();
        provider.setProviderNo("101");
        actor.setLoggedInProvider(provider);
        service = new ScheduleService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return actor;
            }
        };
        injectDependency(service, "securityInfoManager", securityInfoManager);
        injectDependency(service, "appointmentSearchDao", appointmentSearchDao);
    }

    @Test
    void shouldRefuseAllMutations_whenCallerHasOnlyAppointmentWrite() {
        lenient().when(securityInfoManager.hasPrivilege(actor, "_appointment", "w", null)).thenReturn(true);

        assertThatThrownBy(() -> service.saveSearchConfig(7, new SearchConfigTo1())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.addSearchConfig(new AppointmentSearchTo1())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.enableSearchConfig(7)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.disableSearchConfig(7)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(appointmentSearchDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.schedule", "_admin"})
    void shouldAllowAllMutations_whenCallerHasScheduleAdminWrite(String object) {
        when(securityInfoManager.hasPrivilege(actor, object, "w", null)).thenReturn(true);
        AppointmentSearch target = configuration(7, "202");
        AppointmentSearch previous = configuration(8, "202");
        previous.setActive(true);
        when(appointmentSearchDao.find(7)).thenReturn(target);
        when(appointmentSearchDao.findByUUID("FAKE-uuid", true)).thenReturn(List.of(previous, target));

        AppointmentSearchTo1 newConfig = new AppointmentSearchTo1();
        newConfig.setProviderNo("202");
        assertThat(service.addSearchConfig(newConfig)).isSameAs(newConfig);
        assertThat(service.enableSearchConfig(7).getId()).isEqualTo(7);
        assertThat(target.isActive()).isTrue();
        assertThat(previous.isActive()).isFalse();

        assertThat(service.disableSearchConfig(7).getId()).isEqualTo(7);
        assertThat(target.isActive()).isFalse();

        try (Response response = service.saveSearchConfig(7, new SearchConfigTo1())) {
            assertThat(response.getStatus()).isEqualTo(200);
        }
        verify(appointmentSearchDao).merge(previous);
    }

    @Test
    void shouldRejectMissingConfiguration_whenToggling() {
        when(securityInfoManager.hasPrivilege(actor, "_admin.schedule", "w", null)).thenReturn(true);

        assertThatThrownBy(() -> service.enableSearchConfig(7)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.disableSearchConfig(7)).isInstanceOf(NotFoundException.class);
        verify(appointmentSearchDao, never()).merge(any());
    }

    @Test
    void shouldRejectMissingPayload_whenAddingConfiguration() {
        when(securityInfoManager.hasPrivilege(actor, "_admin.schedule", "w", null)).thenReturn(true);

        assertThatThrownBy(() -> service.addSearchConfig(null)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(appointmentSearchDao);
    }

    private static AppointmentSearch configuration(int id, String providerNo) {
        AppointmentSearch search = new AppointmentSearch();
        search.setId(id);
        search.setProviderNo(providerNo);
        search.setUuid("FAKE-uuid");
        return search;
    }
}
