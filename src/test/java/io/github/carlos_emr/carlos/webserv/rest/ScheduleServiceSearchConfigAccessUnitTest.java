/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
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
        allowScheduleAdmin(object, "w");
        AppointmentSearch target = configuration(7, "202");
        AppointmentSearch previous = configuration(8, "202");
        previous.setActive(true);
        when(appointmentSearchDao.find((Object) 7)).thenReturn(target);
        when(appointmentSearchDao.findByUUID("FAKE-uuid", true)).thenReturn(List.of(previous, target));

        AppointmentSearchTo1 newConfig = new AppointmentSearchTo1();
        newConfig.setProviderNo("202");
        assertThat(service.addSearchConfig(newConfig)).isSameAs(newConfig);
        assertThat(service.enableSearchConfig(7).getId()).isEqualTo(7);
        assertThat(target.isActive()).isTrue();
        assertThat(previous.isActive()).isFalse();

        assertThat(service.disableSearchConfig(7).getId()).isEqualTo(7);
        assertThat(target.isActive()).isFalse();

        SearchConfigTo1 replacement = new SearchConfigTo1();
        replacement.setTitle("FAKE-replacement");
        try (Response response = service.saveSearchConfig(7, replacement)) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(((AppointmentSearchTo1) response.getEntity()).getProviderNo()).isEqualTo("202");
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

    @Test
    void shouldRefuseAllReads_whenCallerLacksScheduleRights() {
        assertThatThrownBy(service::getSearchConfig).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.getSearchConfig(7)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.getSearchConfigByProvider("101")).isInstanceOf(ForbiddenException.class);

        verifyNoInteractions(appointmentSearchDao);
    }

    @Test
    void shouldRefuseForeignAndMissingConfigurations_whenCallerIsNotScheduleAdmin() {
        allowAppointmentRead();
        when(appointmentSearchDao.find((Object) 7)).thenReturn(configuration(7, "202"));
        when(appointmentSearchDao.find((Object) 8)).thenReturn(null);

        assertThatThrownBy(() -> service.getSearchConfig(7)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.getSearchConfig(8)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.getSearchConfigByProvider("202")).isInstanceOf(ForbiddenException.class);
        verify(appointmentSearchDao, never()).findForProvider(any());
    }

    @Test
    void shouldVerifyStoredOwnership_whenLookingUpByProvider() {
        allowAppointmentRead();
        when(appointmentSearchDao.findForProvider("101")).thenReturn(configuration(7, "202"));

        assertThatThrownBy(() -> service.getSearchConfigByProvider("101")).isInstanceOf(ForbiddenException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void shouldRejectBlankProviderIdentity_whenCheckingOwnership(String providerNo) {
        actor.getLoggedInProvider().setProviderNo(providerNo);
        allowAppointmentRead();
        when(appointmentSearchDao.find((Object) 7)).thenReturn(configuration(7, providerNo));

        assertThatThrownBy(() -> service.getSearchConfig(7)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void shouldRejectMissingProviderIdentity_whenCheckingOwnership() {
        actor.setLoggedInProvider(null);
        allowAppointmentRead();
        when(appointmentSearchDao.find((Object) 7)).thenReturn(configuration(7, null));

        assertThatThrownBy(() -> service.getSearchConfig(7)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void shouldReturnOnlyOwnConfigurations_whenCallerHasAppointmentRead() {
        allowAppointmentRead();
        AppointmentSearch own = storedConfiguration(7, "101");
        AppointmentSearch other = configuration(8, "202");
        when(appointmentSearchDao.find((Object) 7)).thenReturn(own);
        when(appointmentSearchDao.findForProvider("101")).thenReturn(own);
        when(appointmentSearchDao.findAll()).thenReturn(List.of(other, own));

        assertThat(service.getSearchConfig(7).getTitle()).isEqualTo("FAKE-configuration");
        assertThat(service.getSearchConfigByProvider("101").getId()).isEqualTo(7);
        assertThat(service.getSearchConfig()).extracting(AppointmentSearchTo1::getId).containsExactly(7);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.schedule", "_admin"})
    void shouldReadAllConfigurations_whenCallerHasScheduleAdminRead(String object) {
        allowScheduleAdmin(object, "r");
        AppointmentSearch other = storedConfiguration(7, "202");
        when(appointmentSearchDao.find((Object) 7)).thenReturn(other);
        when(appointmentSearchDao.find((Object) 9)).thenReturn(null);
        when(appointmentSearchDao.findForProvider("202")).thenReturn(other);
        when(appointmentSearchDao.findAll()).thenReturn(List.of(other, configuration(8, "101")));

        assertThat(service.getSearchConfig(7).getTitle()).isEqualTo("FAKE-configuration");
        assertThat(service.getSearchConfig(9)).isNull();
        assertThat(service.getSearchConfigByProvider("202").getId()).isEqualTo(7);
        assertThat(service.getSearchConfig()).extracting(AppointmentSearchTo1::getId).containsExactly(7, 8);
    }

    private void allowScheduleAdmin(String object, String right) {
        when(securityInfoManager.hasPrivilege(eq(actor), anyString(), eq(right), isNull()))
                .thenAnswer(call -> object.equals(call.getArgument(1, String.class)));
    }

    private void allowAppointmentRead() {
        when(securityInfoManager.hasPrivilegeReadOnly(actor, "_appointment", "r", null)).thenReturn(true);
    }

    private static AppointmentSearch storedConfiguration(int id, String providerNo) {
        AppointmentSearch search = configuration(id, providerNo);
        search.setFileContents("<clinic><title>FAKE-configuration</title></clinic>".getBytes(StandardCharsets.UTF_8));
        return search;
    }

    private static AppointmentSearch configuration(int id, String providerNo) {
        AppointmentSearch search = new AppointmentSearch();
        ReflectionTestUtils.setField(search, "id", id);
        search.setProviderNo(providerNo);
        search.setUuid("FAKE-uuid");
        return search;
    }
}
