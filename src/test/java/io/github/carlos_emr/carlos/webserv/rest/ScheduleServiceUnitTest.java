/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.time.Duration;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NewAppointmentTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SearchConfigTo1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ScheduleService}.
 *
 * <p>Covers schedule validation, authorization, and error-handling paths.</p>
 *
 * @since 2026-04-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleService unit tests")
@Tag("unit")
@Tag("fast")
class ScheduleServiceUnitTest extends CarlosUnitTestBase {

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private AppointmentManager appointmentManager;

    @Mock
    private ScheduleManager scheduleManager;

    @Mock
    private AppointmentSearchDao appointmentSearchDao;

    @Mock
    private ProviderPreferenceDao providerPreferenceDao;

    private ScheduleService service;
    private LoggedInInfo loggedInInfo;
    /** Headers of the request being served; these tests call the resource without a CXF message. */
    private final java.util.Map<String, List<String>> requestHeaders = new java.util.HashMap<>();

    @BeforeEach
    void setUp() {
        loggedInInfo = new LoggedInInfo();
        service = new ScheduleService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }

            @Override
            protected List<String> getRequestHeader(String name) {
                return requestHeaders.get(name);
            }
        };

        injectDependency(service, "securityInfoManager", securityInfoManager);
        injectDependency(service, "appointmentManager", appointmentManager);
        injectDependency(service, "scheduleManager", scheduleManager);
        injectDependency(service, "appointmentSearchDao", appointmentSearchDao);
        injectDependency(service, "providerPreferenceDao", providerPreferenceDao);

        // Lenient: some tests exercise paths that short-circuit before the privilege check
        // (e.g. findUnknownFilter) or override the stub. Strict-by-default would fail those.
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("w"), any())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilegeReadOnly(any(), eq("_appointment"), eq("r"), any())).thenReturn(true);
        lenient().when(securityInfoManager.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), any())).thenReturn(true);
    }

    @Test
    void shouldRejectMissingAppointmentIds_beforeCallingManager() {
        assertThatThrownBy(() -> service.getAppointment(null)).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        assertThatThrownBy(() -> service.getAppointment(new AppointmentTo1()))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(appointmentManager);
    }

    @Test
    void shouldRequireAnAppointmentPayload_evenWithWriteAccess() {
        assertThatThrownBy(() -> service.addAppointment(null))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(appointmentManager);
    }

    /** The session surface writes these values as epoch milliseconds, so the date is part of the answer. */
    @Test
    void shouldAnswerWithMomentsOfVisit_whenVisitIsAdded() {
        NewAppointmentTo1 visit = newVisit();
        visit.setStartTime("23:50");
        visit.setDuration(20);

        AppointmentTo1 answer = service.addAppointment(visit).getAppointment();

        assertThat(answer.getStartTime()).isEqualTo(localMoment("2027-07-20T23:50"));
        assertThat(answer.getEndTime()).isEqualTo(localMoment("2027-07-21T00:09"));
    }

    @ParameterizedTest(name = "slots of {0} minutes")
    @CsvSource(nullValues = "none", value = {"20,20", "none,15", "0,15", "121,15"})
    void shouldBookOneSlotOfTheProvider_whenNoDurationIsSent(Integer everyMin, int booked) {
        ProviderPreference preference = new ProviderPreference();
        preference.setEveryMin(everyMin);
        when(providerPreferenceDao.find("999998")).thenReturn(preference);

        AppointmentTo1 answer = service.addAppointment(newVisit()).getAppointment();

        // The column holds a time without a date.
        assertThat(storedVisit().getEndTime()).hasHourOfDay(10).hasMinute(14 + booked);
        assertThat(answer.getEndTime()).isEqualTo(localMoment("2027-07-20T10:14").toInstant()
                .plus(Duration.ofMinutes(booked)));
    }

    @Test
    void shouldBookFifteenMinutes_whenTheProviderHasNoPreferences() {
        AppointmentTo1 answer = service.addAppointment(newVisit()).getAppointment();

        assertThat(answer.getEndTime()).isEqualTo(localMoment("2027-07-20T10:29"));
    }

    @Test
    void shouldRefuseANegativeDuration_beforeAnythingIsStored() {
        NewAppointmentTo1 visit = newVisit();
        visit.setDuration(-20);

        assertThatThrownBy(() -> service.addAppointment(visit))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(appointmentManager);
    }

    private Appointment storedVisit() {
        ArgumentCaptor<Appointment> stored = ArgumentCaptor.forClass(Appointment.class);
        verify(appointmentManager).addAppointment(eq(loggedInInfo), stored.capture());
        return stored.getValue();
    }

    /** A visit at 10:15 with provider 999998, whose sender said nothing of its length. */
    private NewAppointmentTo1 newVisit() {
        DemographicDao demographics = Mockito.mock(DemographicDao.class);
        ProviderDao providers = Mockito.mock(ProviderDao.class);
        registerMock(DemographicDao.class, demographics);
        registerMock(ProviderDao.class, providers);
        injectDependency(service, "demographicDao", demographics);
        injectDependency(service, "providerDao", providers);
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", "42")).thenReturn(true);
        lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 42)).thenReturn(true);
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        lenient().when(demographics.getDemographicById(42)).thenReturn(patient);
        Provider doctor = new Provider();
        doctor.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(doctor);
        NewAppointmentTo1 visit = new NewAppointmentTo1();
        visit.setDemographicNo(42);
        visit.setProviderNo("999998");
        visit.setAppointmentDate("2027-07-20");
        visit.setStartTime("10:15");
        return visit;
    }

    @Test
    void shouldAnswerWithSubmittedTimes_whenVisitIsUpdated() {
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));
        Appointment stored = new Appointment();
        when(scheduleManager.updateAppointment(any(), eq(17), any(), any())).thenAnswer(call -> {
            call.<java.util.function.Consumer<Appointment>>getArgument(3).accept(stored);
            return stored;
        });
        AppointmentTo1 visit = new AppointmentTo1();
        visit.setId(17);
        visit.setStartTime(localMoment("2027-07-20T13:30"));
        visit.setEndTime(localMoment("2027-07-20T13:44"));

        AppointmentTo1 answer = service.updateAppointment(visit).getAppointment();

        assertThat(answer.getStartTime()).isEqualTo(visit.getStartTime());
        assertThat(answer.getEndTime()).isEqualTo(visit.getEndTime());
        assertThat(stored.getStartTime()).isEqualTo(java.sql.Time.valueOf("13:30:00"));
        assertThat(stored.getEndTime()).isEqualTo(java.sql.Time.valueOf("13:44:00"));
    }

    private static Date localMoment(String local) {
        return Date.from(java.time.LocalDateTime.parse(local).atZone(java.time.ZoneId.systemDefault()).toInstant());
    }

    @Test
    void shouldRejectInvalidDeleteIds_beforeCallingManager() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "d", null)).thenReturn(true);
        AppointmentTo1 zeroId = new AppointmentTo1();
        zeroId.setId(0);

        assertThatThrownBy(() -> service.deleteAppointment(null)).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        assertThatThrownBy(() -> service.deleteAppointment(new AppointmentTo1()))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        assertThatThrownBy(() -> service.deleteAppointment(zeroId)).isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(appointmentManager);
    }

    @Test
    void shouldRefuseAppointmentHistory_whenTheCallerLacksModuleAccess() {
        assertThatThrownBy(() -> service.findExistAppointments(123))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException.class);
        verifyNoInteractions(appointmentManager, scheduleManager);
    }

    @Test
    void shouldReturnNotFound_whenAppointmentDoesNotExist() {
        AppointmentTo1 request = new AppointmentTo1();
        request.setId(123);
        assertThatThrownBy(() -> service.getAppointment(request))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException.class);
    }

    @Test
    void shouldReturnNotFound_whenSearchConfigurationDoesNotExist() {
        assertThat(service.saveSearchConfig(123, new SearchConfigTo1()).getStatusCode().value()).isEqualTo(404);
        verify(appointmentSearchDao, never()).persist(any());
    }

    @Test
    void shouldRejectImpossibleDay_beforeQueryingAppointments() {
        assertThatThrownBy(() -> service.getAppointmentsForDay("1", "2026-02-30"))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("should preserve the manager's HTTP response when appointment count dates are invalid")
    void shouldPreserveHttpResponse_whenAppointmentCountDatesAreInvalid() {
        RestHttpException badRequest = new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .header("X-Validation", "date-format").body("Path parameter has the wrong format"));
        when(scheduleManager.listProviderAppointmentCounts(loggedInInfo, "not-a-date", "2026-11-30"))
                .thenThrow(badRequest);

        // Use a separate logger so parallel endpoint tests cannot pollute this capture.
        service.logger = LogManager.getLogger(getClass().getName() + ".invalidAppointmentCountDates");
        try (LogCapture logs = LogCapture.forLogger(service.logger.getName())) {
            assertThatThrownBy(() -> service.listProviderAppointmentCounts("not-a-date", "2026-11-30"))
                    .isSameAs(badRequest);
            assertThat(logs.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.ERROR));
        }
    }

    @Test
    @DisplayName("should return bad request when search configuration id is null or zero")
    void shouldReturnBadRequest_whenSearchConfigurationIdIsNullOrZero() {
        ResponseEntity<?> nullIdResponse = service.saveSearchConfig(null, new SearchConfigTo1());
        ResponseEntity<?> zeroIdResponse = service.saveSearchConfig(0, new SearchConfigTo1());

        assertThat(nullIdResponse.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(nullIdResponse.getBody()).isEqualTo("Invalid search configuration id");
        assertThat(zeroIdResponse.getStatusCode().value()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(zeroIdResponse.getBody()).isEqualTo("Invalid search configuration id");
        // Two saveSearchConfig invocations above → hasPrivilege is checked twice
        verify(securityInfoManager, times(2)).hasPrivilege(eq(loggedInInfo), eq("_admin.schedule"), eq("w"), isNull());
        verify(appointmentSearchDao, never()).find(any());
    }

    @Test
    @DisplayName("should return internal server error when persist fails")
    void shouldReturnInternalServerError_whenPersistFails() {
        AppointmentSearch currentSearch = new AppointmentSearch();
        currentSearch.setProviderNo("101");
        currentSearch.setSearchName("Test");
        currentSearch.setSearchType("APPOINTMENT");
        currentSearch.setUuid("uuid-1");

        when(appointmentSearchDao.find((Object) 123)).thenReturn(currentSearch);
        doThrow(new RuntimeException("boom")).when(appointmentSearchDao).persist(any(AppointmentSearch.class));

        SearchConfigTo1 replacement = new SearchConfigTo1();
        replacement.setTitle("FAKE-replacement");
        ResponseEntity<?> response = service.saveSearchConfig(123, replacement);

        assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
        assertThat(response.getBody()).isEqualTo("Failed to save search configuration");
        verify(appointmentSearchDao).persist(any(AppointmentSearch.class));
    }

    @Test
    @DisplayName("should return missing filter sentinel when filter class name is null")
    void shouldReturnMissingFilterSentinel_whenFilterClassNameIsNull() {
        FilterDefinition filterDefinition = new FilterDefinition();
        filterDefinition.setFilterClassName(null);

        String unknownFilter = service.findUnknownFilter(List.of(filterDefinition));

        assertThat(unknownFilter).isEqualTo("<missing filterClassName>");
    }

    /** Authorization rejection tests for appointment mutator endpoints. */
    @Nested
    @DisplayName("appointment mutator authorization")
    @Tag("security")
    class AppointmentMutatorAuthorizationTest {

        @BeforeEach
        void denyPrivilege() {
            lenient().when(securityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("w"), any())).thenReturn(false);
            lenient().when(securityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("d"), any())).thenReturn(false);
        }

        /** Confirms the mutator gated on the {@code _appointment} write privilege before rejecting. */
        private void verifyWritePrivilegeChecked() {
            verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_appointment"), eq("w"), isNull());
        }

        /** Confirms the mutator gated on the {@code _appointment} delete privilege before rejecting. */
        private void verifyDeletePrivilegeChecked() {
            verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_appointment"), eq("d"), isNull());
        }

        @Test
        @DisplayName("should throw 403 and not persist when caller lacks write privilege on addAppointment")
        void shouldThrow403_whenCallerLacksWritePrivilegeOnAddAppointment() {
            assertThatThrownBy(() -> service.addAppointment(new NewAppointmentTo1()))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(ex -> assertThat(((RestHttpException) ex).getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN.value()));
            verifyNoInteractions(appointmentManager);
            verifyWritePrivilegeChecked();
        }

        @Test
        @DisplayName("should return 403 and not delete when caller lacks delete privilege on deleteAppointment")
        void shouldReturn403_whenCallerLacksDeletePrivilegeOnDeleteAppointment() {
            AppointmentTo1 apptTo = new AppointmentTo1();
            apptTo.setId(42);

            ResponseEntity<?> response = service.deleteAppointment(apptTo);

            assertThat(response.getStatusCode().value()).isEqualTo(HttpStatus.FORBIDDEN.value());
            verifyNoInteractions(appointmentManager);
            verifyDeletePrivilegeChecked();
        }

        @Test
        @DisplayName("should throw 403 and not update when caller lacks write privilege on updateAppointment")
        void shouldThrow403_whenCallerLacksWritePrivilegeOnUpdateAppointment() {
            assertThatThrownBy(() -> service.updateAppointment(new AppointmentTo1()))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(ex -> assertThat(((RestHttpException) ex).getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN.value()));
            verifyNoInteractions(scheduleManager);
            verifyWritePrivilegeChecked();
        }

        @Test
        @DisplayName("should throw 403 and not update when caller lacks write privilege on updateAppointmentStatus")
        void shouldThrow403_whenCallerLacksWritePrivilegeOnUpdateAppointmentStatus() {
            assertThatThrownBy(() -> service.updateAppointmentStatus(99, new AppointmentTo1()))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(ex -> assertThat(((RestHttpException) ex).getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN.value()));
            verifyNoInteractions(appointmentManager);
            verifyWritePrivilegeChecked();
        }

        @Test
        @DisplayName("should throw 403 and not update when caller lacks write privilege on updateAppointmentType")
        void shouldThrow403_whenCallerLacksWritePrivilegeOnUpdateAppointmentType() {
            assertThatThrownBy(() -> service.updateAppointmentType(99, new AppointmentTo1()))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(ex -> assertThat(((RestHttpException) ex).getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN.value()));
            verifyNoInteractions(appointmentManager);
            verifyWritePrivilegeChecked();
        }

        @Test
        @DisplayName("should throw 403 and not update when caller lacks write privilege on updateAppointmentUrgency")
        void shouldThrow403_whenCallerLacksWritePrivilegeOnUpdateAppointmentUrgency() {
            assertThatThrownBy(() -> service.updateAppointmentUrgency(99, new AppointmentTo1()))
                    .isInstanceOf(RestHttpException.class)
                    .satisfies(ex -> assertThat(((RestHttpException) ex).getStatus())
                            .isEqualTo(HttpStatus.FORBIDDEN.value()));
            verifyNoInteractions(appointmentManager);
            verifyWritePrivilegeChecked();
        }
    }

    @Test
    @DisplayName("should preserve audit fields and stamp the updating provider when updating an appointment")
    void shouldPreserveAuditFields_whenUpdatingAppointment() {
        // AppointmentConverter resolves these DAOs via SpringUtils in its field initializers.
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));

        Provider loggedInProvider = new Provider();
        loggedInProvider.setProviderNo("101");
        loggedInInfo.setLoggedInProvider(loggedInProvider);

        Date originalCreate = new Date(1_000_000_000_000L);
        Appointment existing = new Appointment();
        existing.setId(42);
        existing.setCreateDateTime(originalCreate);
        existing.setCreator("origCreator");
        existing.setCreatorSecurityId(7);
        existing.setReason("old reason");
        when(scheduleManager.updateAppointment(eq(loggedInInfo), eq(42), eq("original-version"), any()))
                .thenAnswer(call -> {
                    java.util.function.Consumer<Appointment> edit = call.getArgument(3);
                    edit.accept(existing);
                    existing.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
                    return existing;
                });

        AppointmentTo1 hostile = new AppointmentTo1();
        hostile.setId(42);
        hostile.setEditVersion("original-version");
        hostile.setReason("new reason");
        hostile.setCreator("hacker");
        hostile.setCreatorSecurityId(999);
        hostile.setLastUpdateUser("hacker");
        hostile.setCreateDateTime(new Date(0));

        service.updateAppointment(hostile);

        verify(scheduleManager).updateAppointment(eq(loggedInInfo), eq(42), eq("original-version"), any());
        verifyNoInteractions(appointmentManager);
        Appointment saved = existing;

        assertThat(saved.getReason()).isEqualTo("new reason");
        assertThat(saved.getCreateDateTime()).isEqualTo(originalCreate);
        assertThat(saved.getCreator()).isEqualTo("origCreator");
        assertThat(saved.getCreatorSecurityId()).isEqualTo(7);
        assertThat(saved.getLastUpdateUser()).isEqualTo("101");
    }

    @Test
    @DisplayName("should reject update with bad request when appointment id is missing")
    void shouldRejectUpdate_whenIdIsMissing() {
        AppointmentTo1 to = new AppointmentTo1();
        to.setId(null);

        assertThatThrownBy(() -> service.updateAppointment(to))
                .isInstanceOf(RestHttpException.class)
                .satisfies(e -> assertThat(((RestHttpException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST.value()));

        verifyNoInteractions(scheduleManager, appointmentManager);
    }

    @Test
    @DisplayName("should respond not found when the appointment to update does not exist")
    void shouldRespondNotFound_whenAppointmentMissing() {
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));
        when(scheduleManager.updateAppointment(any(), eq(404), eq("read-version"), any()))
                .thenThrow(new io.github.carlos_emr.carlos.managers.AppointmentUpdateException(
                        io.github.carlos_emr.carlos.managers.AppointmentUpdateException.Reason.NOT_FOUND));

        AppointmentTo1 to = new AppointmentTo1();
        to.setId(404);
        to.setEditVersion("read-version");

        assertThatThrownBy(() -> service.updateAppointment(to))
                .isInstanceOf(RestHttpException.class)
                .satisfies(e -> assertThat(((RestHttpException) e).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND.value()));

        verify(scheduleManager).updateAppointment(eq(loggedInInfo), eq(404), eq("read-version"), any());
        verifyNoInteractions(appointmentManager);
    }

    @Test
    void shouldReturnStableConflict_whenSharedServiceRejectsStaleVersion() {
        AppointmentTo1 to = new AppointmentTo1();
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));
        to.setId(42);
        to.setEditVersion("stale");
        when(scheduleManager.updateAppointment(any(), eq(42), eq("stale"), any()))
                .thenThrow(new io.github.carlos_emr.carlos.managers.AppointmentUpdateException(
                        io.github.carlos_emr.carlos.managers.AppointmentUpdateException.Reason.STALE_VERSION));
        assertThatThrownBy(() -> service.updateAppointment(to))
                .isInstanceOf(RestHttpException.class)
                .satisfies(e -> {
                    ResponseEntity<?> response = ((RestHttpException) e).getResponse();
                    assertThat(response.getStatusCode().value()).isEqualTo(409);
                    assertThat(((java.util.Map<?, ?>) response.getBody()).get("code"))
                            .isEqualTo("APPOINTMENT_STALE_VERSION");
                });
        verifyNoInteractions(appointmentManager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "unknown", "guarded,legacy-echo"})
    void shouldRejectUnknownWriteMode_beforeCallingTheUpdateManager(String mode) {
        requestHeaders.put(ScheduleService.APPOINTMENT_WRITE_MODE_HEADER, List.of(mode));
        var submitted = new AppointmentTo1();
        submitted.setEditVersion("read-token");
        assertThatThrownBy(() -> service.updateAppointmentUrgency(42, submitted))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(scheduleManager);
    }

    @Test
    void shouldRequireAToken_whenGuardedModeIsExplicit() {
        requestHeaders.put(ScheduleService.APPOINTMENT_WRITE_MODE_HEADER, List.of("guarded"));
        assertThatThrownBy(() -> service.updateAppointmentUrgency(42, new AppointmentTo1()))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(scheduleManager);
    }

    /** Two header lines, the same value twice included: the caller's intent is not one mode. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"guarded,legacy-echo", "guarded,guarded", "legacy-echo,legacy-echo"})
    void shouldRejectDuplicateWriteModes_withoutSilentlyDisablingProtection(String first, String second) {
        requestHeaders.put(ScheduleService.APPOINTMENT_WRITE_MODE_HEADER, List.of(first, second));
        var submitted = new AppointmentTo1();
        submitted.setEditVersion("read-token");
        assertThatThrownBy(() -> service.updateAppointmentUrgency(42, submitted))
                .isInstanceOf(io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException.class);
        verifyNoInteractions(scheduleManager);
    }

    /**
     * The header is read from CXF's current message. Without one, the resource must not carry on as
     * if the caller had sent no write mode: that would silently drop a requested guard.
     */
    @Test
    void shouldRefuseToGuessWriteMode_whenNoRestRequestIsBeingProcessed() {
        ScheduleService unproxiedOutsideCxf = new ScheduleService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return loggedInInfo;
            }
        };
        injectDependency(unproxiedOutsideCxf, "securityInfoManager", securityInfoManager);
        injectDependency(unproxiedOutsideCxf, "scheduleManager", scheduleManager);
        var submitted = new AppointmentTo1();
        submitted.setEditVersion("read-token");

        assertThatThrownBy(() -> unproxiedOutsideCxf.updateAppointmentUrgency(42, submitted))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(scheduleManager);
    }

    /** Pins the response token returned to an unchanged legacy client after a successful write. */
    @Test
    void shouldReturnUpdatedAppointment_whenEditVersionIsMissing() {
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));
        AppointmentTo1 to = new AppointmentTo1();
        to.setId(42);
        Appointment updated = new Appointment();
        updated.setId(42);
        updated.setUpdateDateTime(new Date(2000));
        when(scheduleManager.updateAppointment(any(), eq(42), isNull(), any()))
                .thenReturn(updated);
        assertThat(service.updateAppointment(to).getAppointment().getEditVersion()).isEqualTo("2000");
        verifyNoInteractions(appointmentManager);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Status", "Type", "Urgency"})
    void shouldApplyOnlyNamedField_whenVersionedPartialEditSucceeds(String field) {
        registerMock(DemographicDao.class, Mockito.mock(DemographicDao.class));
        registerMock(ProviderDao.class, Mockito.mock(ProviderDao.class));
        Appointment current = new Appointment();
        current.setId(42);
        current.setStatus("old-status");
        current.setType("old-type");
        current.setUrgency("old-urgency");
        current.setReason("preserved");
        current.setCreator("server-creator");
        current.setLastUpdateUser("server-updater");
        current.setUpdateDateTime(new Date(123000));
        when(scheduleManager.updateAppointment(eq(loggedInInfo), eq(42), eq("123000"),
                eq(io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction.valueOf(field.toUpperCase(java.util.Locale.ROOT))), any()))
                .thenAnswer(call -> {
                    java.util.function.Consumer<Appointment> edit = call.getArgument(4);
                    edit.accept(current);
                    return current;
                });
        AppointmentTo1 submitted = new AppointmentTo1();
        submitted.setId(999); // Path identity controls a partial edit.
        submitted.setEditVersion("123000");
        submitted.setStatus("new");
        submitted.setType("new");
        submitted.setUrgency("new");
        submitted.setReason("over-posted");
        submitted.setCreator("over-posted");
        submitted.setLastUpdateUser("over-posted");

        var response = switch (field) {
            case "Status" -> service.updateAppointmentStatus(42, submitted);
            case "Type" -> service.updateAppointmentType(42, submitted);
            case "Urgency" -> service.updateAppointmentUrgency(42, submitted);
            default -> throw new AssertionError(field);
        };

        assertThat(current.getId()).isEqualTo(42);
        assertThat(current.getStatus()).isEqualTo("Status".equals(field) ? "new" : "old-status");
        assertThat(current.getType()).isEqualTo("Type".equals(field) ? "new" : "old-type");
        assertThat(current.getUrgency()).isEqualTo("Urgency".equals(field) ? "new" : "old-urgency");
        assertThat(current.getReason()).isEqualTo("preserved");
        assertThat(current.getCreator()).isEqualTo("server-creator");
        assertThat(current.getLastUpdateUser()).isEqualTo("server-updater");
        assertThat(response.getAppointment().getEditVersion()).isEqualTo("123000");
        verifyNoInteractions(appointmentManager);
    }

    @Test
    @DisplayName("should reject updateUrgency with bad request when the request body is null")
    void shouldRejectUpdateUrgency_whenBodyIsNull() {
        assertThatThrownBy(() -> service.updateAppointmentUrgency(99, null))
                .isInstanceOf(RestHttpException.class)
                .satisfies(e -> assertThat(((RestHttpException) e).getStatus())
                        .isEqualTo(HttpStatus.BAD_REQUEST.value()));

        verifyNoInteractions(scheduleManager, appointmentManager);
    }
}
