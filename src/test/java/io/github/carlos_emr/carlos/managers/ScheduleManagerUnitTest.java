/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.appointment.search.filters.ExistingAppointmentFilter;
import io.github.carlos_emr.carlos.appointment.search.filters.SufficientContiguousTimeFilter;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Security;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link ScheduleManagerImpl} business logic.
 *
 * <p>Tests cover appointment CRUD operations, schedule template resolution,
 * holiday detection, security privilege enforcement, patient access,
 * double-booking detection, and edge cases.</p>
 *
 * <p><b>Key Patterns Demonstrated:</b></p>
 * <ul>
 *   <li>Manager-DAO interaction verification</li>
 *   <li>Security privilege enforcement</li>
 *   <li>Double-booking conflict detection</li>
 *   <li>Day work schedule template resolution</li>
 * </ul>
 *
 * @since 2026-02-09
 * @see ScheduleManagerImpl
 * @see ScheduleUnitTestBase
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Schedule Manager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("schedule")
public class ScheduleManagerUnitTest extends ScheduleUnitTestBase {

    @org.junit.jupiter.api.Test
    void shouldKeepTheAppointmentInsertAndSynchronousAuditInOneTransaction() throws Exception {
        var method = ScheduleManagerImpl.class.getMethod("addAppointment",
                io.github.carlos_emr.carlos.utility.LoggedInInfo.class, Security.class, Appointment.class);
        var transactions = new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource();
        var contract = transactions.getTransactionAttribute(method, ScheduleManagerImpl.class);
        org.junit.jupiter.api.Assertions.assertNotNull(contract);
        org.junit.jupiter.api.Assertions.assertTrue(contract.rollbackOn(new IllegalStateException("audit failed")));
    }

    @Mock
    private io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao mockProviderDao;

    @Mock
    private OscarAppointmentDao mockOscarAppointmentDao;

    @Mock
    private AppointmentArchiveDao mockAppointmentArchiveDao;

    @Mock
    private ScheduleHolidayDao mockScheduleHolidayDao;

    @Mock
    private ScheduleDateDao mockScheduleDateDao;

    @Mock
    private ScheduleTemplateDao mockScheduleTemplateDao;

    @Mock
    private ScheduleTemplateCodeDao mockScheduleTemplateCodeDao;

    @Mock
    private AppointmentTypeDao mockAppointmentTypeDao;

    @Mock
    private AppointmentStatusDao mockAppointmentStatusDao;


    @Mock
    private AppointmentManager mockAppointmentManager;

    private ScheduleManagerImpl scheduleManager;

    @Nested
    class Availability {
        private static final String PROVIDER = "999001";
        private static final LocalDate DAY = LocalDate.of(2026, 8, 1);
        private final java.sql.Date date = java.sql.Date.valueOf(DAY);
        private final ProviderDao providers = mock(ProviderDao.class);
        private final Provider provider = new Provider();
        private final ScheduleDate schedule = new ScheduleDate();
        private final ScheduleTemplate template = new ScheduleTemplate();

        @BeforeEach
        void availableDay() {
            injectDependency(scheduleManager, "providerDao", providers);
            provider.setStatus("1");
            when(providers.getProvider(PROVIDER)).thenReturn(provider);
            schedule.setAvailable('1');
            schedule.setHour("morning");
            when(mockScheduleDateDao.findByProviderNoAndDate(PROVIDER, date)).thenReturn(schedule);
            template.setTimecode("_".repeat(18) + "A" + "_".repeat(29));
            when(mockScheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(
                    ScheduleTemplatePrimaryKey.DODGY_FAKE_PROVIDER_NO_USED_TO_HOLD_PUBLIC_TEMPLATES, "morning")))
                    .thenReturn(template);
        }

        private boolean available(String start, String end) {
            return scheduleManager.isProviderAvailable(PROVIDER, DAY, LocalTime.parse(start), LocalTime.parse(end));
        }

        @Test
        void shouldRefuseAvailability_whenAnExtensionCannotCheckTheSchedule() {
            var extension = mock(ScheduleManager.class, CALLS_REAL_METHODS);
            assertThatThrownBy(() -> extension.isProviderAvailable(PROVIDER, DAY, LocalTime.of(9, 0),
                    LocalTime.of(9, 30))).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> extension.getOccupiedMinutes(PROVIDER, date))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> extension.bookIfUnoccupied(mockLoggedInInfo, new Security(), new Appointment(), '1'))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        void shouldCheckEveryTouchedSlot_whenLocalTemplateOverridesPublicHours() {
            assertThat(available("09:00", "09:30")).isTrue();
            assertThat(available("09:01", "09:29")).isTrue();
            assertThat(available("09:01", "09:31")).isFalse();
            assertThat(available("08:59", "09:30")).isFalse();
            assertThat(available("09:00", "09:00")).isFalse();
            ScheduleTemplate local = new ScheduleTemplate();
            local.setTimecode("_".repeat(48));
            when(mockScheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(PROVIDER, "morning"))).thenReturn(local);
            assertThat(available("09:00", "09:30")).isFalse();
        }

        @Test
        void shouldRefuseAvailability_whenProviderIsInactiveOffOrOnHoliday() {
            assertThat(scheduleManager.isProviderAvailable("999002", DAY, LocalTime.of(9, 0),
                    LocalTime.of(9, 30))).isFalse();
            provider.setStatus("0");
            assertThat(available("09:00", "09:30")).isFalse();
            provider.setStatus("1");
            schedule.setAvailable('0');
            assertThat(available("09:00", "09:30")).isFalse();
            schedule.setAvailable('Y');
            when(mockScheduleHolidayDao.find(date)).thenReturn(new ScheduleHoliday());
            assertThat(available("09:00", "09:30")).isFalse();
            verifyNoInteractions(mockOscarAppointmentDao);
        }

        @Test
        void shouldCheckForBookings_whenTheDayIsOpen() {
            schedule.setAvailable('Y');
            when(mockOscarAppointmentDao.hasBooking(PROVIDER, date, java.sql.Time.valueOf("09:00:00"),
                    java.sql.Time.valueOf("09:30:00"))).thenReturn(true);
            assertThat(available("09:00", "09:30")).isFalse();
            assertThat(available("09:00", "09:20")).isTrue();
        }

        @Test
        void shouldRefuseAvailability_whenTheScheduleIsMissingOrInvalid() {
            for (String code : Arrays.asList(null, "", "A".repeat(7), " ".repeat(48))) {
                template.setTimecode(code);
                assertThat(available("09:00", "09:30")).isFalse();
            }
            schedule.setHour("unknown");
            assertThat(available("09:00", "09:30")).isFalse();
            schedule.setHour(null);
            assertThat(available("09:00", "09:30")).isFalse();
            schedule.setHour(" ");
            assertThat(available("09:00", "09:30")).isFalse();
            when(mockScheduleDateDao.findByProviderNoAndDate(PROVIDER, date)).thenReturn(null);
            assertThat(available("09:00", "09:30")).isFalse();
            verifyNoInteractions(mockOscarAppointmentDao);
        }
    }

    /**
     * Initializes the test environment before each test method.
     *
     * <p>Registers all mock DAOs and managers with SpringUtils, stubs the security
     * manager to grant all privileges by default, creates a fresh
     * {@link ScheduleManagerImpl} instance, and injects the full set of mock
     * dependencies (appointment, schedule, template, holiday, and status DAOs plus
     * SecurityInfoManager, AppointmentManager) via
     * reflection.</p>
     */
    @BeforeEach
    void setUp() {
        lenient().when(mockSecurityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("r"), anyString())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(),eq(TEST_DEMO_NO))).thenReturn(true);
        // Register mocks for SpringUtils
        registerMock(OscarAppointmentDao.class, mockOscarAppointmentDao);
        registerMock(AppointmentArchiveDao.class, mockAppointmentArchiveDao);
        registerMock(ScheduleHolidayDao.class, mockScheduleHolidayDao);
        registerMock(ScheduleDateDao.class, mockScheduleDateDao);
        registerMock(ScheduleTemplateDao.class, mockScheduleTemplateDao);
        registerMock(ScheduleTemplateCodeDao.class, mockScheduleTemplateCodeDao);
        registerMock(AppointmentTypeDao.class, mockAppointmentTypeDao);
        registerMock(AppointmentStatusDao.class, mockAppointmentStatusDao);
        registerMock(AppointmentManager.class, mockAppointmentManager);

        // Security manager grants all privileges by default
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any()))
            .thenReturn(true);

        // Create manager and inject dependencies
        scheduleManager = new ScheduleManagerImpl();
        injectDependency(scheduleManager, "oscarAppointmentDao", mockOscarAppointmentDao);
        injectDependency(scheduleManager, "providerDao", mockProviderDao);
        injectDependency(scheduleManager, "appointmentArchiveDao", mockAppointmentArchiveDao);
        injectDependency(scheduleManager, "scheduleHolidayDao", mockScheduleHolidayDao);
        injectDependency(scheduleManager, "scheduleDateDao", mockScheduleDateDao);
        injectDependency(scheduleManager, "scheduleTemplateDao", mockScheduleTemplateDao);
        injectDependency(scheduleManager, "scheduleTemplateCodeDao", mockScheduleTemplateCodeDao);
        injectDependency(scheduleManager, "appointmentTypeDao", mockAppointmentTypeDao);
        injectDependency(scheduleManager, "appointmentStatusDao", mockAppointmentStatusDao);
        injectDependency(scheduleManager, "securityInfoManager", mockSecurityInfoManager);
        injectDependency(scheduleManager, "appointmentManager", mockAppointmentManager);
    }

    // -----------------------------------------------------------------------
    // getDayAppointments
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getDayAppointments} covering
     * the Date and Calendar overloads, empty results, and audit logging.
     */
    /**
     * Tests for {@link ScheduleManagerImpl#getScheduledDays}: the days on which providers have an active
     * schedule row, for all of them in one query (booking dialog's provider list, #6427).
     */
    @Nested
    @DisplayName("getScheduledDays")
    @Tag("read")
    @Tag("query")
    class GetScheduledDays {

        private ScheduleDate row(String provider, java.sql.Date day) {
            ScheduleDate scheduleDate = new ScheduleDate();
            scheduleDate.setProviderNo(provider);
            scheduleDate.setDate(day);
            scheduleDate.setStatus('A');
            return scheduleDate;
        }

        @Test
        @DisplayName("should group the days by provider with one query for every provider asked about")
        void shouldGroupDaysByProvider_withOneQueryForAllProviders() {
            when(mockScheduleDateDao.search_scheduledate_teamp(any(Date.class), any(Date.class), eq('A'), anyList()))
                .thenReturn(Arrays.asList(
                    row("101", java.sql.Date.valueOf("2026-10-19")),
                    row("101", java.sql.Date.valueOf("2026-10-21")),
                    row("102", java.sql.Date.valueOf("2026-10-19"))));

            var days = scheduleManager.getScheduledDays(Arrays.asList("101", "102", "103"),
                java.time.LocalDate.of(2026, 10, 19), java.time.LocalDate.of(2026, 12, 19));

            assertThat(days).isPresent();
            assertThat(days.get().get("101")).containsExactlyInAnyOrder(
                java.time.LocalDate.of(2026, 10, 19), java.time.LocalDate.of(2026, 10, 21));
            assertThat(days.get().get("102")).containsExactly(java.time.LocalDate.of(2026, 10, 19));
            // A provider with no schedule has no entry at all.
            assertThat(days.get()).doesNotContainKey("103");
            verify(mockScheduleDateDao, times(1)).search_scheduledate_teamp(any(Date.class), any(Date.class),
                eq('A'), eq(Arrays.asList("101", "102", "103")));
        }

        @Test
        @DisplayName("should ask nothing when there is no provider or the window is backwards")
        void shouldAskNothing_whenNoProviderOrABackwardsWindow() {
            assertThat(scheduleManager.getScheduledDays(Collections.emptyList(),
                java.time.LocalDate.of(2026, 10, 19), java.time.LocalDate.of(2026, 10, 20))).contains(java.util.Map.of());
            assertThat(scheduleManager.getScheduledDays(Arrays.asList("101"),
                java.time.LocalDate.of(2026, 10, 20), java.time.LocalDate.of(2026, 10, 19))).contains(java.util.Map.of());
            verifyNoInteractions(mockScheduleDateDao);
        }
    }

    @Nested
    @DisplayName("getDayAppointments")
    @Tag("read")
    @Tag("query")
    class GetDayAppointments {

        @Test
        @DisplayName("should return appointments for provider and date")
        void shouldReturnAppointments_whenProviderAndDateProvided() {
            // Given
            Date today = new Date();
            Appointment appt1 = createTestAppointment(1, TEST_PROVIDER, today);
            Appointment appt2 = createTestAppointment(2, TEST_PROVIDER, today);
            List<Appointment> expected = Arrays.asList(appt1, appt2);

            when(mockOscarAppointmentDao.findByProviderAndDayandNotStatus(
                eq(TEST_PROVIDER), eq(today), eq(AppointmentStatus.APPOINTMENT_STATUS_CANCELLED)))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getDayAppointments(mockLoggedInInfo, TEST_PROVIDER, today);

            // Then
            assertThat(result).hasSize(2);
            assertThat(result).containsExactly(appt1, appt2);
            verify(mockOscarAppointmentDao).findByProviderAndDayandNotStatus(
                TEST_PROVIDER, today, AppointmentStatus.APPOINTMENT_STATUS_CANCELLED);
        }

        @Test
        @DisplayName("should return empty list when no appointments exist")
        void shouldReturnEmptyList_whenNoAppointmentsExist() {
            // Given
            Date today = new Date();
            when(mockOscarAppointmentDao.findByProviderAndDayandNotStatus(
                anyString(), any(Date.class), anyString()))
                .thenReturn(Collections.emptyList());

            // When
            List<Appointment> result = scheduleManager.getDayAppointments(mockLoggedInInfo, TEST_PROVIDER, today);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should delegate Calendar overload to Date overload")
        void shouldDelegateCalendarOverload_toDateOverload() {
            // Given
            Calendar cal = Calendar.getInstance();
            Date expectedDate = cal.getTime();
            List<Appointment> expected = Collections.singletonList(createTestAppointment(1, TEST_PROVIDER, expectedDate));

            when(mockOscarAppointmentDao.findByProviderAndDayandNotStatus(
                eq(TEST_PROVIDER), any(Date.class), eq(AppointmentStatus.APPOINTMENT_STATUS_CANCELLED)))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getDayAppointments(mockLoggedInInfo, TEST_PROVIDER, cal);

            // Then
            assertThat(result).hasSize(1);
            verify(mockOscarAppointmentDao).findByProviderAndDayandNotStatus(
                eq(TEST_PROVIDER), any(Date.class), eq(AppointmentStatus.APPOINTMENT_STATUS_CANCELLED));
        }
    }

    // -----------------------------------------------------------------------
    // getAppointment
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointment} covering
     * successful lookup, null results, and audit logging behavior.
     */
    @Nested
    @DisplayName("getAppointment")
    @Tag("read")
    class GetAppointment {

        @Test
        @DisplayName("should return appointment when valid ID provided")
        void shouldReturnAppointment_whenValidIdProvided() {
            // Given
            Integer appointmentId = 42;
            Appointment expected = createTestAppointment(appointmentId, TEST_PROVIDER, new Date());
            when(mockOscarAppointmentDao.find(appointmentId)).thenReturn(expected);

            // When
            Appointment result = scheduleManager.getAppointment(mockLoggedInInfo, appointmentId);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(appointmentId);
            verify(mockOscarAppointmentDao).find(appointmentId);
        }

        @Test
        @DisplayName("should return null when appointment not found")
        void shouldReturnNull_whenAppointmentNotFound() {
            // Given
            Integer nonExistentId = 999;
            when(mockOscarAppointmentDao.find(nonExistentId)).thenReturn(null);

            // When
            Appointment result = scheduleManager.getAppointment(mockLoggedInInfo, nonExistentId);

            // Then
            assertThat(result).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // addAppointment
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#addAppointment} covering
     * security credential assignment and persistence.
     */
    @Nested
    @DisplayName("addAppointment")
    @Tag("create")
    class AddAppointment {

        @Test
        void shouldIdentifyTheCreatedAppointment_withoutRecordingClinicalText() {
            Appointment appointment = createTestAppointment(null, TEST_PROVIDER, new Date());
            appointment.setDemographicNo(42);
            appointment.setName("PRIVATE_APPOINTMENT_NAME");
            appointment.setNotes("PRIVATE_APPOINTMENT_NOTE");
            Security security = new Security();
            security.setId(100);
            security.setUserName("FAKE_USER");
            doAnswer(call -> { appointment.setId(71); return null; }).when(mockOscarAppointmentDao).persist(appointment);
            scheduleManager.addAppointment(mockLoggedInInfo, security, appointment);
            var data = org.mockito.ArgumentCaptor.forClass(String.class);
            logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                    eq(mockLoggedInInfo), eq("AppointmentManager.addAppointment"), data.capture()));
            assertThat(data.getValue()).contains("appointmentId=71", "demographicNo=42", "providerNo=" + TEST_PROVIDER)
                    .doesNotContain("PRIVATE_APPOINTMENT");
        }

        @Test
        @DisplayName("should persist appointment with security credentials")
        void shouldPersistAppointment_withSecurityCredentials() {
            // Given
            Appointment appointment = createTestAppointment(null, TEST_PROVIDER, new Date());
            Security security = new Security();
            security.setId(100);
            security.setUserName("testuser");

            // When
            scheduleManager.addAppointment(mockLoggedInInfo, security, appointment);

            // Then
            assertThat(appointment.getCreatorSecurityId()).isEqualTo(100);
            assertThat(appointment.getCreator()).isEqualTo("testuser");
            verify(mockOscarAppointmentDao).persist(appointment);
        }

        @Test
        @DisplayName("should set creator fields from Security object")
        void shouldSetCreatorFields_fromSecurityObject() {
            // Given
            Appointment appointment = new Appointment();
            appointment.setProviderNo(TEST_PROVIDER);

            Security security = new Security();
            security.setId(55);
            security.setUserName("drsmith");

            // When
            scheduleManager.addAppointment(mockLoggedInInfo, security, appointment);

            // Then
            assertThat(appointment.getCreatorSecurityId()).isEqualTo(55);
            assertThat(appointment.getCreator()).isEqualTo("drsmith");
        }
    }


    @Test
    @Tag("update")
    void shouldRejectVersionedEdit_whenWritePrivilegeIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull()))
                .thenReturn(false);
        assertThatThrownBy(() -> scheduleManager.updateAppointment(mockLoggedInInfo, 77, "123", row -> {
            throw new AssertionError("Unauthorized edit callback ran");
        })).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockOscarAppointmentDao, mockAppointmentArchiveDao);
    }

    @Test
    @Tag("update")
    void shouldRejectStaleVersion_beforeArchivingOrApplyingChanges() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        assertThatThrownBy(() -> scheduleManager.updateAppointment(mockLoggedInInfo, 77, "1000", row -> {
            throw new AssertionError("Stale edit callback ran");
        })).isInstanceOf(AppointmentUpdateException.class);
        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockOscarAppointmentDao, never()).merge(any());
        verify(mockOscarAppointmentDao, never()).flush();
    }

    @Test
    @Tag("update")
    void shouldRejectEditsForTheStoredPatient_whenChartAccessIsDenied() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, TEST_DEMO_NO))
                .thenReturn(false);

        assertThatThrownBy(() -> scheduleManager.updateAppointment(mockLoggedInInfo, 77, null, row -> {
            throw new AssertionError("Unauthorized edit callback ran");
        })).isInstanceOf(jakarta.ws.rs.ForbiddenException.class)
                .hasMessage("Patient record access denied");

        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockOscarAppointmentDao, never()).merge(any());
    }

    @Test
    @Tag("update")
    void shouldAuditTheEditUnderTheAppointmentAndItsPatient_whenAnUpdateIsSaved() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setDemographicNo(TEST_DEMO_NO);
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        scheduleManager.updateAppointment(mockLoggedInInfo, 77, null, row -> row.setReason("changed"));

        // The overload that carries the client address and the patient: REST clients and the classic
        // Edit Appointment form both save through this method, and an audit row without them cannot
        // be found from the patient's audit trail. The action name and data stay as they were.
        logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo, "AppointmentManager.updateAppointment",
                LogConst.CON_APPT, "77", String.valueOf(TEST_DEMO_NO), "appointmentId=77"));
    }

    @Test
    @Tag("update")
    void shouldNameTheNewStatusInTheEditAudit_whenTheEditChangesIt() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setDemographicNo(TEST_DEMO_NO);
        current.setStatus("t");
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        scheduleManager.updateAppointment(mockLoggedInInfo, 77, null, row -> row.setStatus("C"));

        // The status only: the reason, notes and name never reach the audit row.
        logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo, "AppointmentManager.updateAppointment",
                LogConst.CON_APPT, "77", String.valueOf(TEST_DEMO_NO), "appointmentId=77; status=C"));
    }

    @Test
    @Tag("update")
    void shouldAuditTheEditWithoutAPatient_whenTheSlotNamesNone() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setDemographicNo(0);
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        scheduleManager.updateAppointment(mockLoggedInInfo, 77, null, row -> row.setReason("changed"));

        logActionMock.verify(() -> LogAction.addLogSynchronous(mockLoggedInInfo, "AppointmentManager.updateAppointment",
                LogConst.CON_APPT, "77", (String) null, "appointmentId=77"));
    }

    // -----------------------------------------------------------------------
    // removeAppointment (classic Edit Appointment form: Delete and Cut)
    // -----------------------------------------------------------------------

    @Test
    @Tag("delete")
    void shouldRejectStaleRemoval_beforeArchivingOrRemoving() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        assertThatThrownBy(() -> scheduleManager.removeAppointment(mockLoggedInInfo, 77, "1000"))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.STALE_VERSION));

        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockOscarAppointmentDao, never()).remove(any(Appointment.class));
    }

    @Test
    @Tag("delete")
    void shouldArchiveThenRemoveLockedRow_whenVersionIsCurrent() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        current.setLastUpdateUser(null);
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        Appointment removed = scheduleManager.removeAppointment(mockLoggedInInfo, 77, "2000");

        assertThat(removed).isSameAs(current);
        // The archive row names who removed an appointment nobody had edited before.
        assertThat(current.getLastUpdateUser()).isEqualTo(mockLoggedInInfo.getLoggedInProviderNo());
        var inOrder = inOrder(mockOscarAppointmentDao, mockAppointmentArchiveDao);
        inOrder.verify(mockOscarAppointmentDao).findForUpdate(77);
        inOrder.verify(mockAppointmentArchiveDao).archiveAppointment(current);
        inOrder.verify(mockOscarAppointmentDao).remove(current);
    }

    @Test
    @Tag("delete")
    void shouldRemoveUnconditionally_whenNoVersionIsSupplied() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        scheduleManager.removeAppointment(mockLoggedInInfo, 77, " ");

        verify(mockAppointmentArchiveDao).archiveAppointment(current);
        verify(mockOscarAppointmentDao).remove(current);
    }

    @Test
    @Tag("delete")
    void shouldReportNotFound_whenRemovedRowNoLongerExists() {
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(null);

        assertThatThrownBy(() -> scheduleManager.removeAppointment(mockLoggedInInfo, 77, "2000"))
                .isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                        assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.NOT_FOUND));
        verifyNoInteractions(mockAppointmentArchiveDao);
    }

    @Test
    @Tag("delete")
    void shouldRejectRemoval_whenDeletePrivilegeIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_appointment"), eq("d"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> scheduleManager.removeAppointment(mockLoggedInInfo, 77, "2000"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
        verifyNoInteractions(mockOscarAppointmentDao, mockAppointmentArchiveDao);
    }

    @Test
    void shouldPrepareClipboardFromLockedSource_beforeArchivingAndRemoving() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        @SuppressWarnings("unchecked")
        java.util.function.Consumer<Appointment> prepare = mock(java.util.function.Consumer.class);

        scheduleManager.removeAppointment(mockLoggedInInfo, 77, "2000", prepare);

        var ordered = inOrder(mockOscarAppointmentDao, prepare, mockAppointmentArchiveDao);
        ordered.verify(mockOscarAppointmentDao).findForUpdate(77);
        ordered.verify(prepare).accept(current);
        ordered.verify(mockAppointmentArchiveDao).archiveAppointment(current);
        ordered.verify(mockOscarAppointmentDao).remove(current);
    }

    @Test
    void shouldKeepBookingAndArchiveUnchanged_whenClipboardPreparationFails() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);

        assertThatThrownBy(() -> scheduleManager.removeAppointment(mockLoggedInInfo, 77, "2000", source -> {
            throw new io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException();
        })).isInstanceOf(io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException.class);

        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockOscarAppointmentDao, never()).remove(any(Appointment.class));
    }

    // -----------------------------------------------------------------------
    // getAppointmentsForPatient
    // -----------------------------------------------------------------------

    @Test
    void shouldRefuseAppointmentReadBeforeLookup_whenIdentityOrReadAccessIsMissing() {
        assertThatThrownBy(() -> scheduleManager.getAppointmentUpdatedPage(null, new Date(0), 0, 1))
                .isInstanceOf(SecurityException.class);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_appointment", "r", null)).thenReturn(false);
        assertThatThrownBy(() -> scheduleManager.getAppointmentUpdatedPage(mockLoggedInInfo, new Date(0), 0, 1))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockOscarAppointmentDao, mockAppointmentArchiveDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAvoidQueriesAndAudits_whenALegacySyncRequestsZeroRows() {
        assertThat(scheduleManager.getAppointmentUpdatedAfterDate(mockLoggedInInfo, null, 0)).isEmpty();
        assertThat(scheduleManager.getAppointmentArchiveUpdatedAfterDate(mockLoggedInInfo, null, 0)).isEmpty();
        assertThat(scheduleManager.getAppointmentsByProgramProviderDemographicDate(
                mockLoggedInInfo, 5, TEST_PROVIDER, TEST_DEMO_NO, null, 0)).isEmpty();
        verifyNoInteractions(mockOscarAppointmentDao, mockAppointmentArchiveDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectAMissingFilteredSyncTimestamp_beforeQueryingOrAuditing() {
        assertThatThrownBy(() -> scheduleManager.getAppointmentsByProgramProviderDemographicDate(
                mockLoggedInInfo, 5, TEST_PROVIDER, TEST_DEMO_NO, null, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Schedule update timestamp is required");
        verifyNoInteractions(mockOscarAppointmentDao, mockAppointmentArchiveDao);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldReportADisappearedEdit_beforeArchivingOrAuditing() {
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(null);
        assertThatThrownBy(() -> scheduleManager.updateAppointment(mockLoggedInInfo, 77, "2000", row -> {
            throw new AssertionError("Missing-row edit callback ran");
        })).isInstanceOfSatisfying(AppointmentUpdateException.class, refused ->
                assertThat(refused.getReason()).isEqualTo(AppointmentUpdateException.Reason.NOT_FOUND));
        verifyNoInteractions(mockAppointmentArchiveDao);
        verify(mockOscarAppointmentDao, never()).merge(any());
        logActionMock.verifyNoInteractions();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", " "})
    void shouldPreserveLegacyEdits_whenTheVersionIsBlank(String version) {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setUpdateDateTime(new Date(2000));
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        assertThat(scheduleManager.updateAppointment(mockLoggedInInfo, 77, version,
                row -> row.setReason("legacy edit"))).isSameAs(current);
        assertThat(current.getReason()).isEqualTo("legacy edit");
        verify(mockAppointmentArchiveDao).archiveAppointment(current);
        verify(mockOscarAppointmentDao).merge(current);
    }

    @Test
    void shouldPreserveLegacyRemovalAndItsEditor_whenNoVersionIsSent() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setLastUpdateUser("prior-editor");
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        assertThat(scheduleManager.removeAppointment(mockLoggedInInfo, 77, null)).isSameAs(current);
        assertThat(current.getLastUpdateUser()).isEqualTo("prior-editor");
        verify(mockAppointmentArchiveDao).archiveAppointment(current);
        verify(mockOscarAppointmentDao).remove(current);
    }

    @Test
    void shouldIdentifyTheRemovingEditor_whenThePreviousEditorIsEmpty() {
        Appointment current = createTestAppointment(77, TEST_PROVIDER, new Date());
        current.setLastUpdateUser("");
        when(mockOscarAppointmentDao.findForUpdate(77)).thenReturn(current);
        scheduleManager.removeAppointment(mockLoggedInInfo, 77, null);
        assertThat(current.getLastUpdateUser()).isEqualTo(mockLoggedInInfo.getLoggedInProviderNo());
        verify(mockAppointmentArchiveDao).archiveAppointment(current);
    }


    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentsForPatient}
     * covering pagination and empty result sets.
     */
    @Nested
    @DisplayName("getAppointmentsForPatient")
    @Tag("read")
    class GetAppointmentsForPatient {

        @Test
        @DisplayName("should return paginated appointments for demographic")
        void shouldReturnPaginatedAppointments_whenDemographicIdProvided() {
            // Given
            Integer demographicId = TEST_DEMO_NO;
            Appointment appt = createTestAppointment(10, TEST_PROVIDER, new Date());
            List<Appointment> expected = Collections.singletonList(appt);

            when(mockOscarAppointmentDao.findByDemographicId(demographicId, 0, 10))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getAppointmentsForPatient(
                mockLoggedInInfo, demographicId, 0, 10);

            // Then
            assertThat(result).hasSize(1);
            verify(mockOscarAppointmentDao).findByDemographicId(demographicId, 0, 10);
        }

        @Test
        @DisplayName("should return empty list when patient has no appointments")
        void shouldReturnEmptyList_whenPatientHasNoAppointments() {
            // Given
            when(mockOscarAppointmentDao.findByDemographicId(anyInt(), anyInt(), anyInt()))
                .thenReturn(Collections.emptyList());

            // When
            List<Appointment> result = scheduleManager.getAppointmentsForPatient(
                mockLoggedInInfo, TEST_DEMO_NO, 0, 20);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // -----------------------------------------------------------------------
    // getAppointmentsByProgramProviderDemographicDate
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentsByProgramProviderDemographicDate}
     * covering the multi-criteria query delegation.
     */
    @Nested
    @DisplayName("getAppointmentsByProgramProviderDemographicDate")
    @Tag("read")
    @Tag("query")
    class GetAppointmentsByProgramProviderDemographicDate {

        @Test
        @DisplayName("should delegate to DAO with correct parameters")
        void shouldDelegateToDao_withCorrectParameters() {
            // Given
            Integer programId = 5;
            Integer demographicId = TEST_DEMO_NO;
            Calendar afterDate = Calendar.getInstance();
            afterDate.add(Calendar.DAY_OF_MONTH, -7);
            int itemsToReturn = 50;

            List<Appointment> expected = Arrays.asList(
                createTestAppointment(1, TEST_PROVIDER, new Date()),
                createTestAppointment(2, TEST_PROVIDER, new Date()));

            grantSyncAppointmentRead();
            when(mockOscarAppointmentDao.findByProgramProviderDemographicDateAndId(
                eq(programId), eq(TEST_PROVIDER), eq(demographicId), any(Date.class), eq(Integer.MAX_VALUE), eq(itemsToReturn+1)))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getAppointmentsByProgramProviderDemographicDate(
                mockLoggedInInfo, programId, TEST_PROVIDER, demographicId, afterDate, itemsToReturn);

            // Then
            assertThat(result).hasSize(2);
            verify(mockOscarAppointmentDao).findByProgramProviderDemographicDateAndId(
                programId, TEST_PROVIDER, demographicId, afterDate.getTime(), Integer.MAX_VALUE, itemsToReturn+1);
        }
    }

    // -----------------------------------------------------------------------
    // getAppointmentsForDateRangeAndProvider
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentsForDateRangeAndProvider}
     * covering date range queries.
     */
    @Nested
    @DisplayName("getAppointmentsForDateRangeAndProvider")
    @Tag("read")
    @Tag("query")
    class GetAppointmentsForDateRangeAndProvider {

        @Test
        @DisplayName("should return appointments within date range for provider")
        void shouldReturnAppointments_withinDateRangeForProvider() {
            // Given
            Date startTime = createTime(8, 0);
            Date endTime = createTime(17, 0);
            List<Appointment> expected = Collections.singletonList(
                createTestAppointment(1, TEST_PROVIDER, new Date()));

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(startTime, endTime, TEST_PROVIDER))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getAppointmentsForDateRangeAndProvider(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER);

            // Then
            assertThat(result).hasSize(1);
            verify(mockOscarAppointmentDao).findByDateRangeAndProvider(startTime, endTime, TEST_PROVIDER);
        }
    }

    // -----------------------------------------------------------------------
    @Nested
    @DisplayName("Provider availability and SOAP bookings")
    class ClinicTimeAndBookings {
        private final LocalDate day = LocalDate.of(2026, 8, 12);
        private final Date date = java.sql.Date.valueOf(day);
        private final ScheduleDate schedule = createTestScheduleDate();
        private final String codes = "_".repeat(36) + "11" + "_".repeat(58);
        private final ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, codes);
        private final ScheduleTemplatePrimaryKey key = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);

        @BeforeEach
        void setUpAvailableDay() {
            var provider = new io.github.carlos_emr.carlos.commn.model.Provider(TEST_PROVIDER);
            provider.setStatus("1");
            when(mockProviderDao.getProvider(TEST_PROVIDER)).thenReturn(provider);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date)).thenReturn(schedule);
            when(mockScheduleTemplateDao.find(key)).thenReturn(template);
        }

        @Test
        void shouldCheckAllOccupiedMinutes_whenOfferingMasterRecordVisits() {
            var visit = new Appointment();
            visit.setAppointmentDate(date);
            visit.setStartTime(java.sql.Time.valueOf("10:04:00"));
            visit.setEndTime(java.sql.Time.valueOf("10:10:00"));
            when(mockOscarAppointmentDao.findDayForAvailability(TEST_PROVIDER, date)).thenReturn(List.of(visit));
            template.setTimecode("_".repeat(39) + "11" + "_".repeat(55));
            for (String status : List.of("C", "CS", "CV", "N", "D")) {
                visit.setStatus(status);
                assertThat(quickVisits("20")).as(status).containsExactly(
                        new QuickBookingService.Offer("09:45", "10:04", "1", 20));
            }
            for (String status : Arrays.asList("d", "DX", "c", "n", "B", null)) {
                visit.setStatus(status);
                assertThat(quickVisits("20")).as(status).isEmpty();
                assertThat(quickVisits("19")).as(status).containsExactly(
                        new QuickBookingService.Offer("09:45", "10:03", "1", 19));
            }
            template.setTimecode("_".repeat(39) + "1" + "_".repeat(56));
            assertThat(quickVisits("19")).isEmpty();
        }

        @Test
        void shouldIncludeTheLastFullSlot_whenQuickBookingHasExactlyEnoughRoom() {
            template.setTimecode("_".repeat(95) + "1");
            assertThat(quickVisits("15")).containsExactly(new QuickBookingService.Offer("23:45", "23:59", "1", 15));
            assertThat(quickVisits("16")).isEmpty();
            for (String length : List.of("", "invalid", "-1", "0", "2147483647")) {
                assertThat(quickVisits(length)).isEmpty();
            }
            for (String grid : Arrays.asList(null, "", " ", "invalid", "_".repeat(96))) {
                template.setTimecode(grid);
                assertThat(quickVisits("15")).isEmpty();
            }
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date)).thenReturn(null);
            assertThat(quickVisits("15")).isEmpty();
        }

        private List<QuickBookingService.Offer> quickVisits(String length) {
            return QuickBookingService.offers(scheduleManager, TEST_PROVIDER, day, Map.of("1", length));
        }

        private boolean available() {
            return scheduleManager.isProviderAvailable(TEST_PROVIDER, day, LocalTime.of(9, 0), LocalTime.of(9, 30));
        }

        @Test
        void shouldRequireEverySlot_whenIntervalCrossesAClosedSlot() {
            assertThat(available()).isTrue();
            assertThat(scheduleManager.isProviderAvailable(TEST_PROVIDER, day,
                    LocalTime.of(9, 14), LocalTime.of(9, 31))).isFalse();
            template.setTimecode("_".repeat(36) + "1_" + "_".repeat(58));
            assertThat(available()).isFalse();
            template.setTimecode("invalid");
            assertThat(available()).isFalse();
            template.setTimecode("");
            assertThat(available()).isFalse();
            template.setTimecode(null);
            assertThat(available()).isFalse();
        }

        @Test
        void shouldResolvePublicTemplateAndLegacyAvailabilityFlag_whenPersonalTemplateIsMissing() {
            schedule.setAvailable('Y');
            when(mockScheduleTemplateDao.find(key)).thenReturn(null);
            assertThat(available()).isFalse();
            when(mockScheduleTemplateDao.find(new ScheduleTemplatePrimaryKey("Public", TEST_TEMPLATE_NAME)))
                    .thenReturn(template);
            assertThat(available()).isTrue();
        }

        @Test
        void shouldRefuseAvailability_whenProviderIsInactiveOrDayIsClosed() {
            schedule.setAvailable('0');
            assertThat(available()).isFalse();
            schedule.setAvailable('1');
            when(mockScheduleHolidayDao.find(date)).thenReturn(createTestScheduleHoliday(date, "Holiday"));
            assertThat(available()).isFalse();
            when(mockScheduleHolidayDao.find(date)).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date)).thenReturn(null);
            assertThat(available()).isFalse();
            when(mockProviderDao.getProvider(TEST_PROVIDER)).thenReturn(null);
            assertThat(available()).isFalse();
            verifyNoInteractions(mockOscarAppointmentDao);
        }

        @Test
        void shouldKeepWallClockSlotsAndExcludeMissingTimes_whenClocksChange() {
            var original = java.util.TimeZone.getDefault();
            try {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
                LocalDate spring = LocalDate.of(2026, 3, 8);
                for (LocalDate change : List.of(spring, LocalDate.of(2026, 11, 1))) {
                    var midnight = java.util.GregorianCalendar.from(change.atStartOfDay(java.time.ZoneId.systemDefault()));
                    when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, midnight.getTime())).thenReturn(schedule);
                    template.setTimecode(" ".repeat(36) + "11" + "_".repeat(58));
                    var slots = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, midnight).getTimeSlots();
                    assertThat(slots).hasSize(2);
                    assertThat(slots.firstKey().get(Calendar.HOUR_OF_DAY)).isEqualTo(9);
                    assertThat(scheduleManager.isProviderAvailable(TEST_PROVIDER, change,
                            LocalTime.of(9, 0), LocalTime.of(9, 30))).isTrue();
                }
                template.setTimecode("A".repeat(96));
                var zone = java.time.ZoneId.systemDefault();
                var springMidnight = java.util.GregorianCalendar.from(spring.atStartOfDay(zone));
                assertThat(scheduleManager.getDayWorkSchedule(TEST_PROVIDER, springMidnight).getTimeSlots())
                        .hasSize(92).allSatisfy((start, code) -> assertThat(start.get(Calendar.HOUR_OF_DAY)).isNotEqualTo(2));
                var fall = LocalDate.of(2026, 11, 1);
                var midnight = java.util.GregorianCalendar.from(fall.atStartOfDay(zone));
                var slots = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, midnight).getTimeSlots();
                var repeated = fall.atTime(1, 45).atZone(zone);
                assertThat(slots).hasSize(96)
                        .containsKey(java.util.GregorianCalendar.from(repeated.withLaterOffsetAtOverlap()))
                        .doesNotContainKey(java.util.GregorianCalendar.from(repeated.withEarlierOffsetAtOverlap()));
                assertThat(scheduleManager.isProviderAvailable(TEST_PROVIDER, spring,
                        LocalTime.of(1, 30), LocalTime.of(2, 0))).isTrue();
                assertThat(scheduleManager.isProviderAvailable(TEST_PROVIDER, spring,
                        LocalTime.of(2, 15), LocalTime.of(2, 45))).isFalse();
                assertThat(scheduleManager.isProviderAvailable(TEST_PROVIDER, spring,
                        LocalTime.of(1, 45), LocalTime.of(3, 15))).isFalse();
            } finally {
                java.util.TimeZone.setDefault(original);
            }
        }

        @Test
        void shouldAllowContiguousSlots_whenTheClinicTimeZoneHasNoTransitions() {
            var original = java.util.TimeZone.getDefault();
            try {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
                when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, java.sql.Date.valueOf(day)))
                        .thenReturn(schedule);
                assertThat(available()).isTrue();
            } finally {
                java.util.TimeZone.setDefault(original);
            }
        }

        @Test
        void shouldExcludeOnlyVisitsThatCrossTheSpringGap_whenCheckingContiguousSlots() {
            var zone = java.time.ZoneId.of("America/Toronto");
            var config = mock(SearchConfig.class);
            when(config.getAppointmentDuration(TEST_PROVIDER, TEST_PROVIDER, 1L, 'A')).thenReturn(30);
            var work = new DayWorkSchedule();
            work.setTimeSlotDurationMin(15);
            var filter = new SufficientContiguousTimeFilter();
            for (int dayOfMonth : List.of(7, 8)) {
                var first = LocalDate.of(2026, 3, dayOfMonth).atTime(1, 30).atZone(zone);
                List<TimeSlot> slots = new ArrayList<>();
                for (int offset : List.of(0, 15, 30, 45)) {
                    slots.add(new TimeSlot(TEST_PROVIDER, null, java.util.GregorianCalendar.from(first.plusMinutes(offset)), 'A'));
                }
                var offers = filter.filterAvailableTimeSlots(config, TEST_PROVIDER, TEST_PROVIDER, 1L, work,
                        slots, slots.getFirst().getAvailableApptTime(), Map.of());

                if (dayOfMonth == 8) {
                    // 01:30 ends at the transition. 01:45 would span the missing hour. 03:00 is free.
                    assertThat(offers).containsExactly(slots.get(0), slots.get(2));
                } else {
                    assertThat(offers).containsExactlyElementsOf(slots.subList(0, 3));
                }
            }
        }

        @Test
        void shouldRejectMissingOrDiscontinuousGridSlots_whenCheckingVisitLength() {
            var zone = java.time.ZoneId.of("America/Toronto");
            var config = mock(SearchConfig.class);
            when(config.getAppointmentDuration(TEST_PROVIDER, TEST_PROVIDER, 1L, 'A')).thenReturn(30);
            var filter = new SufficientContiguousTimeFilter();
            var grid = new DayWorkSchedule();
            grid.setTimeSlotDurationMin(15);
            var dayStart = LocalDate.of(2026, 11, 1).atStartOfDay(zone);
            var midnight = new TimeSlot(TEST_PROVIDER, null, java.util.GregorianCalendar.from(dayStart), 'A');
            var afterBreak = new TimeSlot(TEST_PROVIDER, null, java.util.GregorianCalendar.from(dayStart.plusMinutes(30)), 'A');
            var earlier = new TimeSlot(TEST_PROVIDER, null, java.util.GregorianCalendar.from(dayStart.plusMinutes(105)), 'A');
            var candidates = List.of(midnight, afterBreak, earlier);
            assertThat(filter.filterAvailableTimeSlots(config, TEST_PROVIDER, TEST_PROVIDER, 1L, null,
                    candidates, midnight.getAvailableApptTime(), Map.of())).isEmpty();
            assertThat(filter.filterAvailableTimeSlots(config, TEST_PROVIDER, TEST_PROVIDER, 1L, grid,
                    candidates, midnight.getAvailableApptTime(), Map.of())).isEmpty();
        }

        @Test
        void shouldStopBeforeWriting_whenTheBookingProviderCannotBeLocked() {
            Appointment request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(false);
            assertThatThrownBy(() -> scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, '1'))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown booking provider");
            verify(mockOscarAppointmentDao, never()).persist(any());
        }

        @Test
        void shouldRefuseTheOfferedSlot_whenTheScheduleWasClosedBeforeBooking() {
            Appointment request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            assertThat(available()).isTrue();
            template.setTimecode("_".repeat(96));
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);

            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, '1')).isFalse();
            var order = inOrder(mockScheduleDateDao, mockScheduleTemplateDao);
            order.verify(mockScheduleDateDao).lockProviderForScheduleChange(TEST_PROVIDER);
            order.verify(mockScheduleTemplateDao).find(key);
            template.setTimecode(codes.replace('1', 'B'));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, '1')).isFalse();
            verify(mockOscarAppointmentDao, never()).persist(any());
        }

        @Test
        void shouldRecheckTheClinicOrProviderCutoff_whenWaitingForTheBookingLock() {
            var request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            var slot = new TimeSlot(TEST_PROVIDER, null, new java.util.GregorianCalendar(2026, 7, 12, 9, 0), '1');
            var clinic = mock(SearchConfig.class);
            var provider = mock(io.github.carlos_emr.carlos.appointment.search.Provider.class);
            var work = new DayWorkSchedule();
            work.getTimeSlots().put(slot.getAvailableApptTime(), slot.getCode());
            var searchFilter = new io.github.carlos_emr.carlos.appointment.search.filters.FutureApptFilter();
            var future = new FilterDefinition();
            future.setFilterClassName("FutureAppt");
            future.getParams().put("buffer", "60");
            when(clinic.getFilter()).thenReturn(List.of(future));
            var override = new FilterDefinition();
            override.setFilterClassName("OpenAccess");
            override.setParams(Map.of("codes", "1", "nowDate", "2026-08-10 09:00:00"));
            when(provider.getFilter()).thenReturn(List.of(override));
            assertThat(FilterDefinition.allowsConfirmation(clinic, provider, slot)).isFalse();

            for (boolean useOverride : List.of(false, true)) {
                when(provider.getFilter()).thenReturn(useOverride ? List.of(future) : List.of());
                when(clinic.getFilter()).thenReturn(useOverride ? List.of() : List.of(future));
                for (String confirmation : List.of("08:00:00", "08:01:00", "09:05:00")) {
                    future.getParams().put("nowDate", "2026-08-12 07:00:00");
                    assertThat(searchFilter.filterAvailableTimeSlots(clinic, TEST_PROVIDER, TEST_PROVIDER, 1L,
                            work, List.of(slot), slot.getAvailableApptTime(), future.getParams())).containsExactly(slot);
                    assertThat(FilterDefinition.allowsConfirmation(clinic, provider, slot)).isTrue();
                    org.mockito.Mockito.doAnswer(call -> {
                        future.getParams().put("nowDate", "2026-08-12 " + confirmation);
                        return true;
                    }).when(mockScheduleDateDao).lockProviderForScheduleChange(TEST_PROVIDER);
                    assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, '1',
                            Set.of('1'), () -> FilterDefinition.allowsConfirmation(clinic, provider, slot))).isFalse();
                    assertThat(searchFilter.filterAvailableTimeSlots(clinic, TEST_PROVIDER, TEST_PROVIDER, 1L,
                            work, List.of(slot), slot.getAvailableApptTime(), future.getParams())).isEmpty();
                }
            }
            verify(mockOscarAppointmentDao, never()).persist(any());
        }

        @Test
        void shouldApplyTheSameOpenAccessWindow_whenSearchingAndConfirming() {
            var slot = new TimeSlot(TEST_PROVIDER, null, new java.util.GregorianCalendar(2026, 7, 12, 9, 0), 'o');
            var clinic = mock(SearchConfig.class);
            var provider = mock(io.github.carlos_emr.carlos.appointment.search.Provider.class);
            var work = new DayWorkSchedule();
            var open = new FilterDefinition();
            open.setFilterClassName("OpenAccess");
            when(provider.getFilter()).thenReturn(List.of(open));
            var search = new io.github.carlos_emr.carlos.appointment.search.filters.OpenAccessFilter();
            var start = slot.getAvailableApptTime();
            open.setParams(Map.of("nowDate", "2026-08-11 09:00:00"));
            // No matching schedule code means this filter alone does not restrict the start.
            assertThat(search.filterAvailableTimeSlots(clinic, TEST_PROVIDER, TEST_PROVIDER, 1L,
                    work, List.of(slot), start, open.getParams())).containsExactly(slot);
            work.getTimeSlots().put(start, 'o');
            assertThat(search.filterAvailableTimeSlots(clinic, TEST_PROVIDER, TEST_PROVIDER, 1L,
                    work, List.of(slot), start, open.getParams())).isEmpty();
            assertThat(FilterDefinition.allowsConfirmation(clinic, provider, slot)).isFalse();
            open.setParams(Map.of("nowDate", "2026-08-11 09:01:00"));
            assertThat(search.filterAvailableTimeSlots(clinic, TEST_PROVIDER, TEST_PROVIDER, 1L,
                    work, List.of(slot), start, open.getParams())).containsExactly(slot);
            assertThat(FilterDefinition.allowsConfirmation(clinic, provider, slot)).isTrue();
            open.setParams(Map.of("nowDate", "2026-08-10 09:00:00", "codes", "B"));
            assertThat(FilterDefinition.allowsConfirmation(clinic, provider, slot)).isTrue();
        }

        @Test
        void shouldCheckEachSlotAgainstTheAppointmentType_whenOnlyTheSecondCodeChanges() {
            var request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);
            template.setTimecode(codes.replace("11", "1B"));

            // Both slots are working hours, but the original single-code offer no longer fits.
            assertThat(available()).isTrue();
            var security = new Security();
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            Set<Character> both = Set.of('1', 'B');
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, 'B', both)).isFalse();
            verify(mockOscarAppointmentDao, never()).persist(any());

            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1', both)).isTrue();
            verify(mockOscarAppointmentDao).persist(request);
        }

        @Test
        void shouldBlockTheEntireSearchDay_whenProviderIsInactiveOrMissing() {
            var inactive = new io.github.carlos_emr.carlos.commn.model.Provider(TEST_PROVIDER);
            inactive.setStatus("0");
            when(mockProviderDao.getProvider(TEST_PROVIDER)).thenReturn(inactive).thenReturn(null);

            assertThat(scheduleManager.getOccupiedMinutes(TEST_PROVIDER, date).nextClearBit(0))
                    .as("inactive provider").isEqualTo(24 * 60);
            assertThat(scheduleManager.getOccupiedMinutes(TEST_PROVIDER, date).nextClearBit(0))
                    .as("missing provider").isEqualTo(24 * 60);
            verify(mockOscarAppointmentDao, never()).findDayForAvailability(TEST_PROVIDER, date);
        }

        @Test
        void shouldReleaseOnlyCancelledAndAbsentVisits_whenSearchingForAppointments() {
            registerMock(ScheduleManager.class, scheduleManager);
            var filter = new ExistingAppointmentFilter();
            Calendar midnight = Calendar.getInstance();
            midnight.setTime(date);
            Calendar start = (Calendar) midnight.clone();
            start.set(Calendar.HOUR_OF_DAY, 9);
            var slot = new TimeSlot(TEST_PROVIDER, null, start, '1');
            var booked = new Appointment();
            booked.setAppointmentDate(date);
            booked.setStartTime(java.sql.Time.valueOf("08:45:00"));
            booked.setEndTime(java.sql.Time.valueOf("09:00:00"));
            when(mockOscarAppointmentDao.findDayForAvailability(TEST_PROVIDER, date)).thenReturn(List.of(booked));

            for (String status : List.of("C", "CS", "CV", "N", "NS", "NV", "D")) {
                booked.setStatus(status);
                assertThat(filter.filterAvailableTimeSlots(null, TEST_PROVIDER, TEST_PROVIDER, 1L, null,
                        List.of(slot), midnight, Map.of())).as(status).containsExactly(slot);
            }
            for (String status : Arrays.asList("t", "B", "c", "n", "", null)) {
                booked.setStatus(status);
                assertThat(filter.filterAvailableTimeSlots(null, TEST_PROVIDER, TEST_PROVIDER, 1L, null,
                        List.of(slot), midnight, Map.of())).as("status %s", status).isEmpty();
            }
            booked.setEndTime(java.sql.Time.valueOf("08:59:00"));
            assertThat(filter.filterAvailableTimeSlots(null, TEST_PROVIDER, TEST_PROVIDER, 1L, null,
                    List.of(slot), midnight, Map.of())).containsExactly(slot);
            // The search manager audits the signed-in caller. This filter has no caller context.
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldOnlyBlockTheOvernightMinutesOnEachDay_whenSearchingAndBooking() {
            var tomorrow = java.sql.Date.valueOf(day.plusDays(1));
            var overnight = new Appointment();
            overnight.setAppointmentDate(date);
            overnight.setStartTime(java.sql.Time.valueOf("23:30:00"));
            overnight.setEndTime(java.sql.Time.valueOf("00:29:00"));
            when(mockOscarAppointmentDao.findDayForAvailability(TEST_PROVIDER, date)).thenReturn(List.of(overnight));
            when(mockOscarAppointmentDao.findDayForAvailability(TEST_PROVIDER, tomorrow)).thenReturn(List.of(overnight));
            var first = scheduleManager.getOccupiedMinutes(TEST_PROVIDER, date);
            var second = scheduleManager.getOccupiedMinutes(TEST_PROVIDER, tomorrow);
            assertThat(first.cardinality()).isEqualTo(30);
            assertThat(first.nextSetBit(0)).isEqualTo(23 * 60 + 30);
            assertThat(second.cardinality()).isEqualTo(30);
            assertThat(second.nextClearBit(0)).isEqualTo(30);
            overnight.setStatus("CV");
            assertThat(scheduleManager.getOccupiedMinutes(TEST_PROVIDER, tomorrow).isEmpty()).isTrue();

            overnight.setStatus("t");
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);
            when(mockOscarAppointmentDao.findDayForBooking(TEST_PROVIDER, date)).thenReturn(List.of(overnight));
            var request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, '1')).isTrue();
        }

        @Test
        void shouldHideSlots_whenOccupancyCannotBeEstablished() {
            registerMock(ScheduleManager.class, scheduleManager);
            var filter = new ExistingAppointmentFilter();
            Calendar midnight = Calendar.getInstance();
            midnight.setTime(date);
            var slot = new TimeSlot(TEST_PROVIDER, null, midnight, '1');
            var malformed = new Appointment();
            malformed.setStartTime(java.sql.Time.valueOf("09:15:00"));
            malformed.setEndTime(java.sql.Time.valueOf("09:00:00"));
            when(mockOscarAppointmentDao.findDayForAvailability(TEST_PROVIDER, date))
                    .thenReturn(List.of(malformed)).thenThrow(new IllegalStateException("Unavailable"));

            assertThat(scheduleManager.getOccupiedMinutes(TEST_PROVIDER, date).cardinality()).isEqualTo(24 * 60);
            assertThat(filter.filterAvailableTimeSlots(null, TEST_PROVIDER, TEST_PROVIDER, 1L, null,
                    List.of(slot), midnight, Map.of())).isEmpty();
        }

        @Test
        void shouldAcceptTheLastMinuteOnlyOnTheOfferedGrid_whenBookingNearMidnight() {
            Appointment request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("23:45:00"));
            template.setTimecode("_".repeat(95) + "X");
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);
            request.setEndTime(java.sql.Time.valueOf("00:14:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, 'X')).isFalse();
            request.setEndTime(java.sql.Time.valueOf("23:59:00"));
            request.setStartTime(java.sql.Time.valueOf("23:50:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, 'X')).isFalse();
            verify(mockOscarAppointmentDao, never()).persist(any());
            request.setStartTime(java.sql.Time.valueOf("23:45:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, new Security(), request, 'X')).isTrue();
            verify(mockOscarAppointmentDao).persist(request);
        }

            @Test
        void shouldSerializeSoapBookings_whenCheckingTheLastMinuteBeforeInsert() {
            var security = new Security();
            security.setSecurityNo(42);
            Appointment request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            Appointment other = new Appointment();
            other.setStartTime(java.sql.Time.valueOf("09:29:00"));
            other.setEndTime(java.sql.Time.valueOf("09:44:00"));
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);
            when(mockOscarAppointmentDao.findDayForBooking(TEST_PROVIDER, date)).thenReturn(List.of(other));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            verify(mockOscarAppointmentDao, never()).persist(any());
            other.setStartTime(java.sql.Time.valueOf("09:30:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isTrue();
            var calls = inOrder(mockScheduleDateDao, mockOscarAppointmentDao);
            calls.verify(mockScheduleDateDao).lockProviderForScheduleChange(TEST_PROVIDER);
            calls.verify(mockOscarAppointmentDao).findDayForBooking(TEST_PROVIDER, date);
            calls.verify(mockScheduleDateDao).lockProviderForScheduleChange(TEST_PROVIDER);
            calls.verify(mockOscarAppointmentDao).findDayForBooking(TEST_PROVIDER, date);
            calls.verify(mockOscarAppointmentDao).persist(request);
        }

        @Test
        void shouldRespectInclusiveStoredEndsAndIgnoreCancellations_whenCheckingSoapOverlap() {
            var security = new Security();
            Appointment request = new Appointment();
            request.setProviderNo(TEST_PROVIDER);
            request.setAppointmentDate(date);
            request.setStartTime(java.sql.Time.valueOf("09:00:00"));
            request.setEndTime(java.sql.Time.valueOf("09:29:00"));
            when(mockScheduleDateDao.lockProviderForScheduleChange(TEST_PROVIDER)).thenReturn(true);
            Appointment booked = new Appointment();
            booked.setStatus("t");
            booked.setStartTime(java.sql.Time.valueOf("08:45:00"));
            booked.setEndTime(java.sql.Time.valueOf("08:59:00"));
            when(mockOscarAppointmentDao.findDayForBooking(TEST_PROVIDER, date)).thenReturn(List.of(booked));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isTrue();
            booked.setEndTime(java.sql.Time.valueOf("09:00:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            booked.setStartTime(java.sql.Time.valueOf("09:29:00"));
            booked.setEndTime(java.sql.Time.valueOf("09:44:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            booked.setStartTime(java.sql.Time.valueOf("09:30:00"));
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isTrue();
            booked.setStartTime(java.sql.Time.valueOf("09:05:00"));
            for (String status : List.of("C", "CS", "CV", "N", "NS", "NV", "D")) {
                booked.setStatus(status);
                assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).as(status).isTrue();
            }
            for (String status : List.of("", "tV", "HS", "B", "d", "DX")) {
                booked.setStatus(status);
                assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).as(status).isFalse();
            }
            booked.setStatus(null);
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            booked.setEndTime(null);
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
            booked.setStartTime(null);
            assertThat(scheduleManager.bookIfUnoccupied(mockLoggedInInfo, security, request, '1')).isFalse();
        }
    }

    // getScheduleTemplateCodes
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getScheduleTemplateCodes}
     * covering template code retrieval.
     */
    @Nested
    @DisplayName("getScheduleTemplateCodes")
    @Tag("read")
    class GetScheduleTemplateCodes {

        @Test
        @DisplayName("should return all schedule template codes")
        void shouldReturnAllScheduleTemplateCodes() {
            // Given
            ScheduleTemplateCode code1 = createTestScheduleTemplateCode('A', "Available", "#00FF00");
            ScheduleTemplateCode code2 = createTestScheduleTemplateCode('B', "Blocked", "#FF0000");
            List<ScheduleTemplateCode> expected = Arrays.asList(code1, code2);

            when(mockScheduleTemplateCodeDao.findAll()).thenReturn(expected);

            // When
            List<ScheduleTemplateCode> result = scheduleManager.getScheduleTemplateCodes();

            // Then
            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isSameAs(code1);
            assertThat(result.get(1)).isSameAs(code2);
            verify(mockScheduleTemplateCodeDao).findAll();
        }

        @Test
        @DisplayName("should return empty list when no template codes exist")
        void shouldReturnEmptyList_whenNoTemplateCodesExist() {
            // Given
            when(mockScheduleTemplateCodeDao.findAll()).thenReturn(Collections.emptyList());

            // When
            List<ScheduleTemplateCode> result = scheduleManager.getScheduleTemplateCodes();

            // Then
            assertThat(result).isEmpty();
        }
    }

    // -----------------------------------------------------------------------
    // getAppointmentTypes
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentTypes}
     * covering appointment type retrieval.
     */
    @Nested
    @DisplayName("getAppointmentTypes")
    @Tag("read")
    class GetAppointmentTypes {

        @Test
        @DisplayName("should return all appointment types")
        void shouldReturnAllAppointmentTypes() {
            // Given
            AppointmentType type1 = new AppointmentType();
            AppointmentType type2 = new AppointmentType();
            List<AppointmentType> expected = Arrays.asList(type1, type2);

            when(mockAppointmentTypeDao.listAll()).thenReturn(expected);

            // When
            List<AppointmentType> result = scheduleManager.getAppointmentTypes();

            // Then
            assertThat(result).hasSize(2);
            verify(mockAppointmentTypeDao).listAll();
        }
    }

    // -----------------------------------------------------------------------
    // getAppointmentStatuses
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentStatuses}
     * covering the hard-coded limit of 100 statuses.
     */
    @Nested
    @DisplayName("getAppointmentStatuses")
    @Tag("read")
    class GetAppointmentStatuses {

        @Test
        @DisplayName("should return appointment statuses with limit of 100")
        void shouldReturnAppointmentStatuses_withLimitOf100() {
            // Given
            List<AppointmentStatus> expected = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                expected.add(new AppointmentStatus());
            }
            when(mockAppointmentStatusDao.findAll(0, 100)).thenReturn(expected);

            // When
            List<AppointmentStatus> result = scheduleManager.getAppointmentStatuses(mockLoggedInInfo);

            // Then
            assertThat(result).hasSize(5);
            verify(mockAppointmentStatusDao).findAll(0, 100);
        }

        @Test
        @DisplayName("should handle reaching hard-coded limit of 100")
        void shouldHandleReachingHardCodedLimit() {
            // Given - exactly 100 statuses triggers the logger.error path
            List<AppointmentStatus> hundredStatuses = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                hundredStatuses.add(new AppointmentStatus());
            }
            when(mockAppointmentStatusDao.findAll(0, 100)).thenReturn(hundredStatuses);

            // When
            List<AppointmentStatus> result = scheduleManager.getAppointmentStatuses(mockLoggedInInfo);

            // Then - method still returns results even at the limit
            assertThat(result).hasSize(100);
        }
    }

    // -----------------------------------------------------------------------
    // getAppointmentUpdatedAfterDate
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentUpdatedAfterDate}
     * covering consent filtering when privilege is missing.
     */
    @Nested
    @DisplayName("getAppointmentUpdatedAfterDate")
    @Tag("read")
    @Tag("query")
    class GetAppointmentUpdatedAfterDate {

        @Test
        @DisplayName("should preserve chart restrictions when the caller may bypass consent")
        void shouldFilterByChartAccess_forCurrentAppointmentSync() {
            // Given
            Date afterDate = new Date(0);
            Appointment readable = createTestAppointment(1, TEST_PROVIDER, new Date());
            Appointment restricted = createTestAppointment(2, TEST_PROVIDER, new Date());
            restricted.setDemographicNo(TEST_DEMO_NO + 1);

            grantSyncAppointmentRead();
            when(mockSecurityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo,
                    "_appointment", "r", Integer.toString(TEST_DEMO_NO + 1))).thenReturn(true);
            when(mockOscarAppointmentDao.findByUpdateDateAndId(afterDate, Integer.MAX_VALUE, 11))
                .thenReturn(List.of(readable, restricted));

            // When
            List<Appointment> result = scheduleManager.getAppointmentUpdatedAfterDate(
                mockLoggedInInfo, afterDate, 10);

            // Then
            assertThat(result).containsExactly(readable);
        }

    }

    private void grantSyncAppointmentRead() {
        when(mockSecurityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_appointment", "r", null))
            .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilegeReadOnly(mockLoggedInInfo, "_appointment", "r", TEST_DEMO_NO.toString()))
            .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, TEST_DEMO_NO))
            .thenReturn(true);
    }

    // -----------------------------------------------------------------------
    // getAppointmentByDemographicIdUpdatedAfterDate
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentByDemographicIdUpdatedAfterDate}
     * covering patient-scoped appointment retrieval.
     */
    @Nested
    @DisplayName("getAppointmentByDemographicIdUpdatedAfterDate")
    @Tag("read")
    @Tag("query")
    class GetAppointmentByDemographicIdUpdatedAfterDate {

        @Test
        @DisplayName("should return appointments when the chart is readable")
        void shouldReturnAppointments_whenChartIsReadable() {
            // Given
            Date afterDate = new Date();

            List<Appointment> expected = Collections.singletonList(
                createTestAppointment(1, TEST_PROVIDER, new Date()));


            when(mockOscarAppointmentDao.findByDemographicIdUpdateDate(TEST_DEMO_NO, afterDate))
                .thenReturn(expected);

            // When
            List<Appointment> result = scheduleManager.getAppointmentByDemographicIdUpdatedAfterDate(
                mockLoggedInInfo, TEST_DEMO_NO, afterDate);

            // Then
            assertThat(result).hasSize(1);
            verify(mockOscarAppointmentDao).findByDemographicIdUpdateDate(TEST_DEMO_NO, afterDate);
        }

    }

    // -----------------------------------------------------------------------
    // getAppointmentArchiveUpdatedAfterDate
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAppointmentArchiveUpdatedAfterDate}
     * covering archive retrieval delegation.
     */
    @Nested
    @DisplayName("getAppointmentArchiveUpdatedAfterDate")
    @Tag("read")
    @Tag("query")
    class GetAppointmentArchiveUpdatedAfterDate {

        @Test
        @DisplayName("should return archives updated after specified date")
        void shouldReturnArchives_updatedAfterSpecifiedDate() {
            // Given
            Date afterDate = new Date(0);
            AppointmentArchive archive = new AppointmentArchive();
            org.springframework.test.util.ReflectionTestUtils.setField(archive,"id",1);
            archive.setUpdateDateTime(new Date(1000));
            List<AppointmentArchive> expected = Collections.singletonList(archive);

            grantSyncAppointmentRead();
            when(mockAppointmentArchiveDao.findByUpdateDateAndId(afterDate, Integer.MAX_VALUE, 26))
                .thenReturn(expected);

            // When
            List<AppointmentArchive> result = scheduleManager.getAppointmentArchiveUpdatedAfterDate(
                mockLoggedInInfo, afterDate, 25);

            // Then
            assertThat(result).hasSize(1);
            verify(mockAppointmentArchiveDao).findByUpdateDateAndId(afterDate, Integer.MAX_VALUE, 26);
        }
    }

    // -----------------------------------------------------------------------
    // getAllDemographicIdByProgramProvider
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getAllDemographicIdByProgramProvider}
     * covering demographic ID retrieval.
     */
    @Nested
    @DisplayName("getAllDemographicIdByProgramProvider")
    @Tag("read")
    @Tag("query")
    class GetAllDemographicIdByProgramProvider {

        @Test
        @DisplayName("should return demographic IDs for program and provider")
        void shouldReturnDemographicIds_forProgramAndProvider() {
            // Given
            Integer programId = 3;
            List<Integer> expected = Arrays.asList(100, 200, 300);

            when(mockOscarAppointmentDao.findAllDemographicIdByProgramProvider(programId, TEST_PROVIDER))
                .thenReturn(expected);

            // When
            List<Integer> result = scheduleManager.getAllDemographicIdByProgramProvider(
                mockLoggedInInfo, programId, TEST_PROVIDER);

            // Then
            assertThat(result).hasSize(3);
            assertThat(result).containsExactly(100, 200, 300);
        }
    }

    // -----------------------------------------------------------------------
    // listAppointmentsByPeriodProvider - Security
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#listAppointmentsByPeriodProvider}
     * covering security privilege enforcement and provider list parsing.
     */
    @Nested
    @DisplayName("listAppointmentsByPeriodProvider")
    @Tag("read")
    @Tag("security")
    class ListAppointmentsByPeriodProvider {

        @Test
        @DisplayName("should return appointment data when privileged")
        void shouldReturnAppointmentData_whenPrivileged() {
            // Given
            Date sDate = createTime(8, 0);
            Date eDate = createTime(17, 0);
            String providers = "1,2,3";

            List<Object[]> expected = new ArrayList<>();
            expected.add(new Object[]{"data1"});
            when(mockOscarAppointmentDao.listAppointmentsByPeriodProvider(
                eq(sDate), eq(eDate), anyList()))
                .thenReturn(expected);

            // When
            List<Object[]> result = scheduleManager.listAppointmentsByPeriodProvider(
                mockLoggedInInfo, sDate, eDate, providers);

            // Then
            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should throw RuntimeException when access denied")
        void shouldThrowRuntimeException_whenAccessDenied() {
            // Given
            when(mockSecurityInfoManager.hasPrivilege(
                eq(mockLoggedInInfo), eq("_appointment"), eq("r"), isNull()))
                .thenReturn(false);

            Date sDate = createTime(8, 0);
            Date eDate = createTime(17, 0);

            // When/Then
            assertThatThrownBy(() ->
                scheduleManager.listAppointmentsByPeriodProvider(
                    mockLoggedInInfo, sDate, eDate, "1,2"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Access Denied");
        }

        @Test
        @DisplayName("should parse comma-separated provider numbers as Strings")
        void shouldParseCommaSeparatedProviderNumbers_whenValidProvidersGiven() {
            // Given
            Date sDate = createTime(8, 0);
            Date eDate = createTime(17, 0);
            String providers = "100,00047,DR01";

            when(mockOscarAppointmentDao.listAppointmentsByPeriodProvider(
                any(Date.class), any(Date.class), anyList()))
                .thenReturn(Collections.emptyList());

            // When
            scheduleManager.listAppointmentsByPeriodProvider(
                mockLoggedInInfo, sDate, eDate, providers);

            // Then - verify provider IDs are preserved as Strings without numeric coercion
            verify(mockOscarAppointmentDao).listAppointmentsByPeriodProvider(
                eq(sDate), eq(eDate), eq(Arrays.asList("100", "00047", "DR01")));
        }

        @Test
        @DisplayName("should return empty list without querying DAO when providers list is empty commas")
        void shouldReturnEmptyList_whenProvidersContainsOnlyCommas() {
            Date sDate = createTime(8, 0);
            Date eDate = createTime(17, 0);

            List<Object[]> result = scheduleManager.listAppointmentsByPeriodProvider(
                mockLoggedInInfo, sDate, eDate, " , ");

            assertThat(result).isEmpty();
            verify(mockOscarAppointmentDao, never()).listAppointmentsByPeriodProvider(any(), any(), anyList());
        }
    }

    // -----------------------------------------------------------------------
    // listProviderAppointmentCounts - Security
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#listProviderAppointmentCounts}
     * covering security, date parsing, and error handling.
     */
    @Nested
    @DisplayName("listProviderAppointmentCounts")
    @Tag("read")
    @Tag("security")
    class ListProviderAppointmentCounts {

        @Test
        @DisplayName("should throw RuntimeException when access denied")
        void shouldThrowRuntimeException_whenAccessDenied() {
            // Given
            when(mockSecurityInfoManager.hasPrivilege(
                eq(mockLoggedInInfo), eq("_appointment"), eq("r"), isNull()))
                .thenReturn(false);

            // When/Then
            assertThatThrownBy(() ->
                scheduleManager.listProviderAppointmentCounts(
                    mockLoggedInInfo, "2026-01-01", "2026-01-31"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Access Denied");
        }

        @Test
        @DisplayName("should throw WebApplicationException on invalid date format")
        void shouldThrowWebApplicationException_whenInvalidDateFormat() {
            // Given - privilege is granted by default

            // When/Then
            assertThatThrownBy(() ->
                scheduleManager.listProviderAppointmentCounts(
                    mockLoggedInInfo, "not-a-date", "also-not-a-date"))
                .isInstanceOf(jakarta.ws.rs.WebApplicationException.class);
        }
    }

    // -----------------------------------------------------------------------
    // getDayWorkSchedule
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#getDayWorkSchedule} covering
     * holiday detection, template resolution, timeslot computation,
     * and fallback to public templates.
     */
    @Nested
    @DisplayName("getDayWorkSchedule")
    @Tag("read")
    @Tag("query")
    class GetDayWorkSchedule {

        @Test
        @DisplayName("should return null when no schedule date exists")
        void shouldReturnNull_whenNoScheduleDateExists() {
            // Given
            Calendar date = Calendar.getInstance();
            when(mockScheduleHolidayDao.find(any())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(null);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then
            assertThat(result).isNull();
        }

        @Test
        void shouldReturnNoWorkSlots_whenDayIsClosedOrTemplateHasNoValidGrid() {
            Calendar date = Calendar.getInstance();
            ScheduleDate schedule = createTestScheduleDate();
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime())).thenReturn(schedule);
            ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, "");
            when(mockScheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME)))
                    .thenReturn(template);
            assertThat(scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date).getTimeSlots()).isEmpty();
            template.setTimecode(null);
            assertThat(scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date).getTimeSlots()).isEmpty();
            template.setTimecode("AAA_");
            schedule.setAvailable('0');
            assertThat(scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date).getTimeSlots()).isEmpty();
        }

        @Test
        @DisplayName("should mark day as holiday when holiday exists")
        void shouldMarkDayAsHoliday_whenHolidayExists() {
            // Given
            Calendar date = Calendar.getInstance();
            ScheduleHoliday holiday = createTestScheduleHoliday(date.getTime(), "Christmas");
            ScheduleDate scheduleDate = createTestScheduleDate();

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(holiday);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            // Template found for provider
            ScheduleTemplatePrimaryKey pk = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);
            ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, "AA__");
            when(mockScheduleTemplateDao.find(pk)).thenReturn(template);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.isHoliday()).isTrue();
        }

        @Test
        @DisplayName("should mark day as non-holiday when no holiday exists")
        void shouldMarkDayAsNonHoliday_whenNoHolidayExists() {
            // Given
            Calendar date = Calendar.getInstance();
            ScheduleDate scheduleDate = createTestScheduleDate();

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            ScheduleTemplatePrimaryKey pk = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);
            ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, "AB__");
            when(mockScheduleTemplateDao.find(pk)).thenReturn(template);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.isHoliday()).isFalse();
        }

        @Test
        @DisplayName("should calculate time slot duration from timecode length")
        void shouldCalculateTimeSlotDuration_fromTimecodeLength() {
            // Given - timecode of 96 chars means 15-minute slots (1440/96)
            Calendar date = Calendar.getInstance();
            ScheduleDate scheduleDate = createTestScheduleDate();
            String timecodeOf96 = "A".repeat(96);

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            ScheduleTemplatePrimaryKey pk = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);
            ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, timecodeOf96);
            when(mockScheduleTemplateDao.find(pk)).thenReturn(template);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getTimeSlotDurationMin()).isEqualTo(15);
        }

        @Test
        @DisplayName("should skip underscore slots in timecode")
        void shouldSkipUnderscoreSlots_inTimecode() {
            // Given - "A_B_" has 4 slots, only A and B are active
            Calendar date = Calendar.getInstance();
            ScheduleDate scheduleDate = createTestScheduleDate();

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            ScheduleTemplatePrimaryKey pk = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);
            ScheduleTemplate template = createTestScheduleTemplate(TEST_PROVIDER, TEST_TEMPLATE_NAME, "A_B_");
            when(mockScheduleTemplateDao.find(pk)).thenReturn(template);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then - only non-underscore slots are in the map
            assertThat(result).isNotNull();
            assertThat(result.getTimeSlots()).hasSize(2);
            assertThat(result.getTimeSlots().values()).containsExactly('A', 'B');
        }

        @Test
        @DisplayName("should fall back to public template when provider template not found")
        void shouldFallBackToPublicTemplate_whenProviderTemplateNotFound() {
            // Given
            Calendar date = Calendar.getInstance();
            ScheduleDate scheduleDate = createTestScheduleDate();

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            // Provider-specific template not found
            ScheduleTemplatePrimaryKey providerPk = new ScheduleTemplatePrimaryKey(TEST_PROVIDER, TEST_TEMPLATE_NAME);
            when(mockScheduleTemplateDao.find(providerPk)).thenReturn(null);

            // Public template found
            ScheduleTemplatePrimaryKey publicPk = new ScheduleTemplatePrimaryKey(
                ScheduleTemplatePrimaryKey.DODGY_FAKE_PROVIDER_NO_USED_TO_HOLD_PUBLIC_TEMPLATES, TEST_TEMPLATE_NAME);
            ScheduleTemplate publicTemplate = createTestScheduleTemplate("Public", TEST_TEMPLATE_NAME, "AB");
            when(mockScheduleTemplateDao.find(publicPk)).thenReturn(publicTemplate);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getTimeSlots()).hasSize(2);
            // Verify both lookups occurred
            verify(mockScheduleTemplateDao).find(providerPk);
            verify(mockScheduleTemplateDao).find(publicPk);
        }

        @Test
        @DisplayName("should return schedule with no time slots when both templates are null")
        void shouldReturnScheduleWithNoTimeSlots_whenBothTemplatesNull() {
            // Given
            Calendar date = Calendar.getInstance();
            ScheduleDate scheduleDate = createTestScheduleDate();

            when(mockScheduleHolidayDao.find(date.getTime())).thenReturn(null);
            when(mockScheduleDateDao.findByProviderNoAndDate(TEST_PROVIDER, date.getTime()))
                .thenReturn(scheduleDate);

            // Both provider and public templates not found
            when(mockScheduleTemplateDao.find(any(ScheduleTemplatePrimaryKey.class))).thenReturn(null);

            // When
            DayWorkSchedule result = scheduleManager.getDayWorkSchedule(TEST_PROVIDER, date);

            // Then - returns a schedule object but with empty time slots
            assertThat(result).isNotNull();
            assertThat(result.getTimeSlots()).isEmpty();
            assertThat(result.getTimeSlotDurationMin()).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // removeIfDoubleBooked
    // -----------------------------------------------------------------------

    /**
     * Tests for {@link ScheduleManagerImpl#removeIfDoubleBooked} covering
     * conflict detection with overlapping, non-overlapping, and same-appointment cases.
     */
    @Nested
    @DisplayName("removeIfDoubleBooked")
    @Tag("delete")
    class RemoveIfDoubleBooked {

        @Test
        void shouldPropagateLookupFailures_whenConflictsCannotBeVerified() {
            var failure = new IllegalStateException("calendar unavailable");
            when(mockOscarAppointmentDao.findByDateRangeAndProvider(any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                    .thenThrow(failure);
            assertThatThrownBy(() -> scheduleManager.removeIfDoubleBooked(mockLoggedInInfo,
                    createCalendarTime(2026, 1, 15, 10, 0), createCalendarTime(2026, 1, 15, 10, 30),
                    TEST_PROVIDER, createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30)))
                    .isInstanceOf(IllegalStateException.class).hasCause(failure);
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }

        @Test
        @DisplayName("should not remove when no conflicts exist")
        void shouldNotRemove_whenNoConflictsExist() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // No existing appointments conflict
            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.emptyList());

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isFalse();
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }

        @Test
        @DisplayName("should not remove when only same appointment found")
        void shouldNotRemove_whenOnlySameAppointmentFound() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // The same appointment is returned
            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(myAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isFalse();
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }

        @Test
        @DisplayName("should remove when overlapping appointment exists (conflict case 1: starts during)")
        void shouldRemove_whenOverlappingAppointmentStartsDuring() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // An existing appointment that starts during my appointment
            Appointment conflictAppt = createAppointmentWithTimes(2, 2026, 1, 15, 10, 15, 10, 45);
            conflictAppt.setStatus("t");

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(conflictAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isTrue();
            verify(mockAppointmentManager).deleteAppointment(mockLoggedInInfo, 1);
        }

        @Test
        @DisplayName("should remove when overlapping appointment exists (conflict case 2: ends during)")
        void shouldRemove_whenOverlappingAppointmentEndsDuring() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // An existing appointment that ends during my appointment
            Appointment conflictAppt = createAppointmentWithTimes(2, 2026, 1, 15, 9, 45, 10, 15);
            conflictAppt.setStatus("t");

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(conflictAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isTrue();
            verify(mockAppointmentManager).deleteAppointment(mockLoggedInInfo, 1);
        }

        @Test
        @DisplayName("should remove when existing appointment fully contains my appointment (conflict case 3)")
        void shouldRemove_whenExistingAppointmentFullyContains() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // An existing appointment that fully contains my appointment
            Appointment conflictAppt = createAppointmentWithTimes(2, 2026, 1, 15, 9, 0, 11, 0);
            conflictAppt.setStatus("t");

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(conflictAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isTrue();
            verify(mockAppointmentManager).deleteAppointment(mockLoggedInInfo, 1);
        }

        @Test
        @DisplayName("should skip cancelled appointments during conflict check")
        void shouldSkipCancelledAppointments_duringConflictCheck() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("C"); // Cancelled status

            // An existing appointment that overlaps
            Appointment existingAppt = createAppointmentWithTimes(2, 2026, 1, 15, 10, 0, 10, 30);
            existingAppt.setStatus("t");

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(existingAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then - Cancelled appointment is skipped in conflict check
            assertThat(removed).isFalse();
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }

        @Test
        void shouldKeepTheNewBooking_whenTheExistingVisitIsAVerifiedNoShow() {
            Calendar start = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar end = createCalendarTime(2026, 1, 15, 10, 30);
            Appointment current = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            current.setStatus("t");
            Appointment absent = createAppointmentWithTimes(2, 2026, 1, 15, 10, 0, 10, 30);
            absent.setStatus("NV");
            when(mockOscarAppointmentDao.findByDateRangeAndProvider(any(), any(), eq(TEST_PROVIDER)))
                    .thenReturn(List.of(absent));

            assertThat(scheduleManager.removeIfDoubleBooked(mockLoggedInInfo, start, end, TEST_PROVIDER, current)).isFalse();
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }

        @Test
        @DisplayName("should not remove when adjacent appointments do not overlap")
        void shouldNotRemove_whenAdjacentAppointmentsDoNotOverlap() {
            // Given
            Calendar startTime = createCalendarTime(2026, 1, 15, 10, 0);
            Calendar endTime = createCalendarTime(2026, 1, 15, 10, 30);

            Appointment myAppt = createAppointmentWithTimes(1, 2026, 1, 15, 10, 0, 10, 30);
            myAppt.setStatus("t");

            // An existing appointment that ends exactly when mine starts (no overlap)
            Appointment adjacentAppt = createAppointmentWithTimes(2, 2026, 1, 15, 9, 30, 10, 0);
            adjacentAppt.setStatus("t");

            when(mockOscarAppointmentDao.findByDateRangeAndProvider(
                any(Date.class), any(Date.class), eq(TEST_PROVIDER)))
                .thenReturn(Collections.singletonList(adjacentAppt));

            // When
            boolean removed = scheduleManager.removeIfDoubleBooked(
                mockLoggedInInfo, startTime, endTime, TEST_PROVIDER, myAppt);

            // Then
            assertThat(removed).isFalse();
            verify(mockAppointmentManager, never()).deleteAppointment(any(), anyInt());
        }
    }

    // -----------------------------------------------------------------------
    // Helper methods
    // -----------------------------------------------------------------------

    /**
     * Creates a test Appointment with the given ID, provider, and date.
     *
     * @param id the appointment ID (may be null for new appointments)
     * @param providerNo the provider number
     * @param appointmentDate the appointment date
     * @return Appointment a configured test appointment
     */
    private Appointment createTestAppointment(Integer id, String providerNo, Date appointmentDate) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setProviderNo(providerNo);
        appointment.setAppointmentDate(appointmentDate);
        appointment.setStartTime(createTime(9, 0));
        appointment.setEndTime(createTime(9, 30));
        appointment.setName("Test Patient");
        appointment.setDemographicNo(TEST_DEMO_NO);
        appointment.setStatus("t");
        return appointment;
    }

    /**
     * Creates a Calendar for a specific date and time.
     *
     * @param year the year
     * @param month the month (1-based, will be converted to 0-based)
     * @param day the day of month
     * @param hour the hour of day (0-23)
     * @param minute the minute
     * @return Calendar a configured calendar instance
     */
    private Calendar createCalendarTime(int year, int month, int day, int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.set(year, month - 1, day, hour, minute, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal;
    }

    /**
     * Creates an Appointment with specific date and time fields set for
     * conflict detection testing. Sets appointmentDate, startTime, and endTime
     * so that getStartTimeAsFullDate() and getEndTimeAsFullDate() return the
     * correct combined date+time values.
     *
     * @param id the appointment ID
     * @param year the year
     * @param month the month (1-based)
     * @param day the day of month
     * @param startHour the start hour (0-23)
     * @param startMinute the start minute
     * @param endHour the end hour (0-23)
     * @param endMinute the end minute
     * @return Appointment with properly configured date and time fields
     */
    private Appointment createAppointmentWithTimes(int id, int year, int month, int day,
                                                    int startHour, int startMinute,
                                                    int endHour, int endMinute) {
        Calendar dateCal = Calendar.getInstance();
        dateCal.set(year, month - 1, day, 0, 0, 0);
        dateCal.set(Calendar.MILLISECOND, 0);

        Calendar startCal = Calendar.getInstance();
        startCal.set(year, month - 1, day, startHour, startMinute, 0);
        startCal.set(Calendar.MILLISECOND, 0);

        Calendar endCal = Calendar.getInstance();
        endCal.set(year, month - 1, day, endHour, endMinute, 0);
        endCal.set(Calendar.MILLISECOND, 0);

        Appointment appt = new Appointment();
        appt.setId(id);
        appt.setProviderNo(TEST_PROVIDER);
        appt.setAppointmentDate(dateCal.getTime());
        appt.setStartTime(startCal.getTime());
        appt.setEndTime(endCal.getTime());
        appt.setDemographicNo(TEST_DEMO_NO);
        appt.setName("Test Patient");
        return appt;
    }
}
