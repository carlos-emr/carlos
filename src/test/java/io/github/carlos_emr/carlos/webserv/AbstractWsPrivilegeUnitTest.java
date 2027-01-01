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

package io.github.carlos_emr.carlos.webserv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.managers.AppointmentSearchManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AppointmentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementTransfer;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Function;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("AbstractWs privilege enforcement")
@Tag("unit")
@Tag("webservice")
class AbstractWsPrivilegeUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldUseOnlyTheCurrentSoapRequest_forProviderAndDemographicAccess() {
        var service = new AbstractWs() { };
        var privileges = mock(SecurityInfoManager.class);
        ReflectionTestUtils.setField(service, "securityInfoManager", privileges);
        var caller = loggedInInfo("101");
        var request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoRequest(request, caller);
        when(privileges.hasPrivilege(caller, "_demographic", "r", "42")).thenReturn(true);

        SoapRequestContext.bind(new SoapRequestContext(request, new MockHttpServletResponse())).run(() -> {
            assertThat(service.getLoggedInProvider()).isSameAs(caller.getLoggedInProvider());
            assertThat(service.hasPrivilege("_demographic", "r", 42)).isTrue();
            service.requirePrivilege("_demographic", "r", "42");
        });

        var next = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(next.getSession(), caller);
        SoapRequestContext.bind(new SoapRequestContext(next, new MockHttpServletResponse())).run(() -> {
            assertThat(service.getLoggedInInfo()).isNull();
            assertThat(service.hasPrivilege("_demographic", "r", 42)).isFalse();
        });
        assertThatThrownBy(service::getLoggedInInfo).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("requirePrivilege throws when access is missing")
    void shouldThrowSecurityException_whenAccessIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(false);

        TestAbstractWs service = new TestAbstractWs(loggedInInfo, securityInfoManager);

        assertThatThrownBy(() -> service.enforce("_appointment", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
    }

    @Test
    @DisplayName("schedule service checks appointment privilege before loading data")
    void shouldCheckAppointmentPrivilege_beforeLoadingData() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ScheduleManager scheduleManager = mock(ScheduleManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(true);
        when(scheduleManager.getAppointmentTypes()).thenReturn(Collections.emptyList());

        TestScheduleWs service = new TestScheduleWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "scheduleManager", scheduleManager);

        service.getAppointmentTypes();

        var inOrder = inOrder(securityInfoManager, scheduleManager);
        inOrder.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appointment", "r", (String) null);
        inOrder.verify(scheduleManager).getAppointmentTypes();
    }

    @Test
    void shouldPassTheSoapReadTimestamp_asTheExpectedAppointmentVersion() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ScheduleManager schedule = mock(ScheduleManager.class);
        LoggedInInfo caller = loggedInInfo("101");
        when(security.hasPrivilege(caller, "_appointment", "w", (String) null)).thenReturn(true);
        TestScheduleWs service = new TestScheduleWs(caller, security);
        ReflectionTestUtils.setField(service, "scheduleManager", schedule);
        AppointmentTransfer update = new AppointmentTransfer();
        update.setId(77);
        Calendar readTime = Calendar.getInstance();
        readTime.setTimeInMillis(1234);
        update.setUpdateDateTime(readTime);

        service.updateAppointment(update);

        verify(schedule).updateAppointment(eq(caller), eq(77), eq("1234"),
                eq(ScheduleManager.AppointmentUpdateAction.UPDATE), any());
    }

    @Test
    @DisplayName("schedule service stops before loading data when privilege is missing")
    void shouldStopLoadingData_whenPrivilegeIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ScheduleManager scheduleManager = mock(ScheduleManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(false);

        TestScheduleWs service = new TestScheduleWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "scheduleManager", scheduleManager);

        assertThatThrownBy(service::getAppointmentTypes)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");

        verifyNoInteractions(scheduleManager);
    }


    @Test
    @DisplayName("provider properties allow self reads with pref privilege")
    void shouldAllowSelfReads_withPrefPrivilege() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "r", null))
                .thenReturn(true);
        when(providerManager.getProviderProperties(loggedInInfo, "101", "faxnumber"))
                .thenReturn(List.of(new Property()));

        TestProviderWs service = new TestProviderWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "providerManager", providerManager);

        service.getProviderProperties("101", "faxnumber");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_pref", "r", (String) null);
        verify(providerManager).getProviderProperties(loggedInInfo, "101", "faxnumber");
    }

    @Test
    @DisplayName("provider properties require admin for cross-provider reads")
    void shouldRequireAdmin_forCrossProviderReads() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null))
                .thenReturn(false);

        TestProviderWs service = new TestProviderWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "providerManager", providerManager);

        assertThatThrownBy(() -> service.getProviderProperties("202", "faxnumber"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");

        verifyNoInteractions(providerManager);
    }

    @Test
    @DisplayName("provider properties deny unauthenticated requests without consulting the manager")
    void shouldDenyWithoutConsultingManager_whenSessionIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProviderManager2 providerManager = mock(ProviderManager2.class);

        TestProviderWs service = new TestProviderWs(null, securityInfoManager);
        ReflectionTestUtils.setField(service, "providerManager", providerManager);

        assertThatThrownBy(() -> service.getProviderProperties("202", "faxnumber"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");

        // A null LoggedInInfo is denied in requirePrivilege rather than passed down:
        // SecurityInfoManagerImpl would dereference it, swallow its own NPE and return false,
        // logging an "Error checking privileges" stack trace for a plain unauthenticated call.
        verifyNoInteractions(securityInfoManager);
        verifyNoInteractions(providerManager);
    }

    @Test
    @DisplayName("demographic reads reject absent patient IDs before checking scoped privileges")
    void shouldRejectRead_whenDemographicIdIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        assertThatThrownBy(() -> service.getDemographic(null))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(securityInfoManager);
        verifyNoInteractions(demographicManager);
    }

    @Test
    void shouldAvoidServiceFaults_forMissingOrEmptyDemographicReads() {
        var caller = loggedInInfo("101");
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(caller, "_demographic", "r", null)).thenReturn(true);
        when(policy.hasPrivilege(caller, "_demographic", "r", "42")).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(caller, 42)).thenReturn(true);
        var manager = mock(DemographicManager.class);
        var service = new TestDemographicWs(caller, policy);
        ReflectionTestUtils.setField(service, "demographicManager", manager);

        assertThat(service.getDemographics(null)).isEmpty();
        assertThat(service.getDemographics(new Integer[0])).isEmpty();
        verifyNoInteractions(manager);
        assertThat(service.getDemographic2(42)).isNull();
        verify(manager).getDemographic(caller, 42);

        when(manager.searchDemographicsByAttributes(caller, null, "Jane", null, null, null, null, null,
                null, null, null, 0, 10)).thenReturn(null);
        assertThat(service.searchDemographicsByAttributes(null, "Jane", null, null, null, null, null,
                null, null, null, 0, 10)).isEmpty();
    }

    @Test
    @DisplayName("demographic batch reads enforce per-patient privileges before loading data")
    void shouldRequirePerDemographicPrivilege_beforeBatchLoad() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 22)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "22")).thenReturn(true);
        when(demographicManager.getDemographics(loggedInInfo, List.of(11, 22))).thenReturn(Collections.emptyList());

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        service.getDemographics(new Integer[] {11, 22});

        var inOrder = inOrder(securityInfoManager, demographicManager);
        inOrder.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_demographic", "r", (String) null);
        inOrder.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_demographic", "r", "11");
        inOrder.verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 11);
        inOrder.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_demographic", "r", "22");
        inOrder.verify(securityInfoManager).isAllowedAccessToPatientRecord(loggedInInfo, 22);
        inOrder.verify(demographicManager).getDemographics(loggedInInfo, List.of(11, 22));
    }

    @Test
    @DisplayName("demographic search filters unreadable patients instead of throwing")
    void shouldFilterUnreadableDemographics_whenSearchReturnsMixedVisibility() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        io.github.carlos_emr.carlos.commn.model.Demographic readable = new io.github.carlos_emr.carlos.commn.model.Demographic();
        readable.setDemographicNo(11);
        io.github.carlos_emr.carlos.commn.model.Demographic unreadable = new io.github.carlos_emr.carlos.commn.model.Demographic();
        unreadable.setDemographicNo(22);
        when(demographicManager.searchDemographicByName(loggedInInfo, "smith", 0, 10))
                .thenReturn(List.of(readable, unreadable));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "22")).thenReturn(false);

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        var result = service.searchDemographicByName("smith", 0, 10);

        org.assertj.core.api.Assertions.assertThat(result).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(result[0].getDemographicNo()).isEqualTo(11);
        verify(securityInfoManager).hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "11");
        verify(securityInfoManager).hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "22");
    }

    @Test
    @DisplayName("measurement writes enforce demographic-scoped privileges")
    void shouldRequireDemographicScopedPrivilege_whenAddingMeasurement() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        MeasurementManager measurementManager = mock(MeasurementManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w", "33")).thenReturn(false);

        TestMeasurementWs service = new TestMeasurementWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "measurementManager", measurementManager);

        MeasurementTransfer transfer = new MeasurementTransfer();
        transfer.setDemographicId(33);

        assertThatThrownBy(() -> service.addMeasurement(transfer))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_measurement", "w", "33");
        verifyNoInteractions(measurementManager);
    }

    /**
     * Pins the archive endpoint to {@code _appointment r} and, by asserting no interaction with
     * {@code _appointment.UpdatedAfterDate}, pins that it is <em>not</em> gated on that flag.
     *
     * <p>That object is a consent-bypass marker in {@code ScheduleManagerImpl}, not an access gate,
     * and no migration grants it to any role - requiring it here denied every caller including
     * admin, taking Integrator archive sync down on stock installs.</p>
     */
    @Test
    @DisplayName("appointment archive sync requires appointment read privilege before loading data")
    void shouldRequireAppointmentReadPrivilege_beforeLoadingAppointmentArchives() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ScheduleManager scheduleManager = mock(ScheduleManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        Date after = new Date(1_700_000_000_000L);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null))
                .thenReturn(true);
        when(scheduleManager.getAppointmentArchiveUpdatedAfterDate(loggedInInfo, after, 25))
                .thenReturn(Collections.emptyList());

        TestScheduleWs service = new TestScheduleWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "scheduleManager", scheduleManager);

        service.getAppointmentArchivesUpdatedAfterDate(after, 25, false);

        var inOrder = inOrder(securityInfoManager, scheduleManager);
        inOrder.verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appointment", "r", (String) null);
        inOrder.verify(scheduleManager).getAppointmentArchiveUpdatedAfterDate(loggedInInfo, after, 25);
        verify(securityInfoManager, org.mockito.Mockito.never())
                .hasPrivilege(loggedInInfo, "_appointment.UpdatedAfterDate", "x", (String) null);
    }

    @Test
    @DisplayName("appointment archive sync stops before loading data when privilege is missing")
    void shouldStopLoadingArchives_whenAppointmentPrivilegeIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ScheduleManager scheduleManager = mock(ScheduleManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)).thenReturn(false);

        TestScheduleWs service = new TestScheduleWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "scheduleManager", scheduleManager);

        assertThatThrownBy(() -> service.getAppointmentArchivesUpdatedAfterDate(null, 25, false))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");

        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("prescription reads enforce demographic-scoped privileges before loading drugs")
    void shouldRequireDemographicScopedPrivilege_beforeLoadingPrescriptionDrugs() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        PrescriptionManager prescriptionManager = mock(PrescriptionManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        Prescription prescription = new Prescription();
        prescription.setDemographicId(55);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", (String) null)).thenReturn(true);
        when(prescriptionManager.getPrescription(loggedInInfo, 44)).thenReturn(prescription);
        when(securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_rx", "r", "55")).thenReturn(false);

        TestPrescriptionWs service = new TestPrescriptionWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "prescriptionManager", prescriptionManager);

        org.assertj.core.api.Assertions.assertThat(service.getPrescription(44)).isNull();
        org.assertj.core.api.Assertions.assertThat(service.getPrescription(45)).isNull();
        verify(securityInfoManager).hasPrivilegeOrThrow(loggedInInfo, "_rx", "r", "55");
        verify(prescriptionManager).getPrescription(loggedInInfo, 44);
        verify(prescriptionManager, org.mockito.Mockito.never())
                .getDrugsByScriptNo(loggedInInfo, 44, false);
    }


    @Test
    @DisplayName("demographic batch reads stop before loading when one patient is restricted")
    void shouldStopBatchLoad_whenOneDemographicIsRestricted() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "22")).thenReturn(false);

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        // Explicit-ID reads fail closed rather than silently filtering: the caller named these
        // patients, so a short result set would misrepresent the record rather than protect it.
        assertThatThrownBy(() -> service.getDemographics(new Integer[] {11, 22}))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(demographicManager);
    }

    @Test
    @DisplayName("demographic search stops before loading when demographic read is missing")
    void shouldStopSearch_whenDemographicReadIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", (String) null)).thenReturn(false);

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        // Without the coarse gate a caller holding no demographic rights would get an empty list
        // from the per-patient filter, indistinguishable from "no patients matched".
        assertThatThrownBy(() -> service.searchDemographicByName("smith", 0, 10))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verifyNoInteractions(demographicManager);
    }

    @Test
    @DisplayName("prescription reads stop before loading the record when rx read is missing")
    void shouldStopPrescriptionLoad_whenRxReadIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        PrescriptionManager prescriptionManager = mock(PrescriptionManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", (String) null)).thenReturn(false);

        TestPrescriptionWs service = new TestPrescriptionWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "prescriptionManager", prescriptionManager);

        // The entry check closes an enumeration oracle: before it, a missing prescription returned
        // null with no check at all while an existing one faulted, distinguishing the two.
        assertThatThrownBy(() -> service.getPrescription(44))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(prescriptionManager);
    }

    @Test
    @DisplayName("prescription reads deny missing records the same way as existing ones")
    void shouldDenyIdentically_whenPrescriptionDoesNotExist() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        PrescriptionManager prescriptionManager = mock(PrescriptionManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", (String) null)).thenReturn(false);

        TestPrescriptionWs service = new TestPrescriptionWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "prescriptionManager", prescriptionManager);

        // Same fault, same message as the existing-prescription case above, and the manager is
        // never reached either way - so the response cannot distinguish a real ID from a bogus one.
        assertThatThrownBy(() -> service.getPrescription(999))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        verifyNoInteractions(prescriptionManager);
    }

    private static class BookingOffer {
        final LoggedInInfo caller = loggedInInfo("101");
        final ScheduleManager schedule = mock(ScheduleManager.class);
        final SearchConfig config = mock(SearchConfig.class);
        final TestBookingWs service;
        final TimeSlot slot = new TimeSlot("222", "Clinic", new java.util.GregorianCalendar(2026, 7, 12, 9, 0), 'A');

        BookingOffer() throws Exception {
            var security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(caller, "_appointment", "w", (String) null)).thenReturn(true);
            when(security.hasPrivilege(caller, "_appointment", "w", "7")).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(caller, 7)).thenReturn(true);
            service = new TestBookingWs(caller, security);
            var search = mock(AppointmentSearchManager.class);
            var demographics = mock(DemographicManager.class);
            ReflectionTestUtils.setField(service, "scheduleManager", schedule);
            ReflectionTestUtils.setField(service, "appointmentSearchManager", search);
            ReflectionTestUtils.setField(service, "demographicManager", demographics);
            var patient = new Demographic();
            patient.setProviderNo("333");
            when(demographics.getDemographic(caller, 7)).thenReturn(patient);
            slot.setAppointmentType(1L);
            slot.setDemographicNo(7);
            slot.setDurationMinutes(30);
            when(search.withBookingConfig(eq("101"), any()))
                    .thenAnswer(call -> call.<Function<SearchConfig, Object>>getArgument(1).apply(config));
            when(config.decryptTimeSlot("slot")).thenReturn(slot);
        }

        void assertStale() {
            assertThat(service.bookAppointment("slot", "").getBookingError().getCode()).isEqualTo("DOUBLE_BOOKED");
            verifyNoInteractions(schedule);
        }
    }

    @ParameterizedTest
    @CsvSource({"30,true", "30,false", "0,false", "1441,false"})
    void shouldReportTheReservationOutcome_whenSoapBooksTheSelectedProvider(int duration, boolean reserved) throws Exception {
        var offer = new BookingOffer();
        when(offer.config.getAppointmentType(1L)).thenReturn(new io.github.carlos_emr.carlos.appointment.search.AppointmentType());
        var member = mock(io.github.carlos_emr.carlos.appointment.search.Provider.class);
        when(offer.config.getProvider("333", "222")).thenReturn(member);
        when(member.getAppointmentTypes()).thenReturn(Map.of("1", new Character[]{'A', 'B'}));
        when(offer.config.getAppointmentDuration("333", "222", 1L, 'A')).thenReturn(duration);

        if (duration != 30) {
            var result = offer.service.bookAppointment("slot", "notes");
            assertThat(result.getBookingError().getCode()).isEqualTo("ERROR");
            verifyNoInteractions(offer.schedule);
            return;
        }

        when(offer.schedule.bookIfUnoccupied(eq(offer.caller), any(), any(), eq('A'), eq(Set.of('A', 'B')), any()))
                .thenAnswer(call -> call.<java.util.function.BooleanSupplier>getArgument(5).getAsBoolean() && reserved);
        try (var labels = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.documentManager.EDocUtil.class)) {
            labels.when(() -> io.github.carlos_emr.carlos.documentManager.EDocUtil.getProviderName("222"))
                    .thenReturn("FAKE Provider");
            var result = offer.service.bookAppointment("slot", "notes");
            var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.Appointment.class);
            verify(offer.schedule).bookIfUnoccupied(eq(offer.caller), any(), saved.capture(), eq('A'), eq(Set.of('A', 'B')), any());
            assertThat(saved.getValue().getProviderNo()).isEqualTo("222");
            assertThat(saved.getValue().getEndTime()).isEqualTo(java.sql.Time.valueOf("09:29:00"));
            if (reserved) {
                assertThat(result.getBookingError()).isNull();
                assertThat(result.getProviderName()).isEqualTo("FAKE Provider");
                assertThat(result.getAppointmentEndTime().getTime())
                        .isEqualTo(new java.util.GregorianCalendar(2026, 7, 12, 9, 30).getTime());
            } else {
                assertThat(result.getBookingError().getCode()).isEqualTo("DOUBLE_BOOKED");
            }
        }
    }

    @Test
    void shouldRequireANewSearch_whenTheCurrentCareTeamChangesTheVisitDuration() throws Exception {
        var offer = new BookingOffer();
        var member = mock(io.github.carlos_emr.carlos.appointment.search.Provider.class);
        when(offer.config.getProvider("333", "222")).thenReturn(member);
        when(member.getAppointmentTypes()).thenReturn(Map.of("1", new Character[]{'A'}));
        when(offer.config.getAppointmentType(1L)).thenReturn(new io.github.carlos_emr.carlos.appointment.search.AppointmentType());
        when(offer.config.getAppointmentDuration("333", "222", 1L, 'A')).thenReturn(15, 45, 30);
        offer.assertStale();
        offer.assertStale();
        offer.slot.setDurationMinutes(null);
        offer.assertStale();
    }

    @Test
    void shouldRefuseStaleOffers_whenTeamOrAppointmentTypeEligibilityChanges() throws Exception {
        var offer = new BookingOffer();
        offer.assertStale(); // selected provider no longer on the team
        var member = mock(io.github.carlos_emr.carlos.appointment.search.Provider.class);
        when(offer.config.getProvider("333", "222")).thenReturn(member);
        when(member.getAppointmentTypes()).thenReturn(Map.of("2", new Character[]{'A'}));
        offer.assertStale(); // appointment type removed from this provider
        when(member.getAppointmentTypes()).thenReturn(Map.of("1", new Character[]{'B'}));
        offer.assertStale(); // original code no longer eligible
        when(member.getAppointmentTypes()).thenReturn(Map.of("1", new Character[]{'A'}));
        offer.assertStale(); // type no longer defined at the clinic
        offer.slot.setCode(null);
        offer.assertStale();
        offer.slot.setAppointmentType(null);
        offer.assertStale();
    }

    @Test
    void shouldReturnNoExternalTypes_whenBookingConfigIsUnavailable() {
        var security = mock(SecurityInfoManager.class);
        var caller = loggedInInfo("101");
        when(security.hasPrivilege(caller, "_appointment", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(caller, "_appointment", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(caller, 42)).thenReturn(true);
        var service = new TestBookingWs(caller, security);
        var searches = mock(io.github.carlos_emr.carlos.managers.AppointmentSearchManager.class);
        ReflectionTestUtils.setField(service, "appointmentSearchManager", searches);
        org.assertj.core.api.Assertions.assertThat(service.getExternalAppointmentTypes(42)).isNull();
        verify(searches).getProviderSearchConfig("101");
        org.mockito.Mockito.verifyNoMoreInteractions(searches);
    }

    @Test
    @DisplayName("booking stops before writing an appointment when appointment write is missing")
    void shouldStopBooking_whenAppointmentWriteIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ScheduleManager scheduleManager = mock(ScheduleManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)).thenReturn(false);

        TestBookingWs service = new TestBookingWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "scheduleManager", scheduleManager);

        assertThatThrownBy(() -> service.bookAppointment("slot", "notes"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");

        verifyNoInteractions(scheduleManager);
    }

    @Test
    @DisplayName("document reads stop before loading when edoc read is missing")
    void shouldStopDocumentLoad_whenEdocReadIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DocumentManager documentManager = mock(DocumentManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)).thenReturn(false);

        TestDocumentWs service = new TestDocumentWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "documentManager", documentManager);

        assertThatThrownBy(() -> service.getDocument(7))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");

        verifyNoInteractions(documentManager);
    }

    /**
     * The denial must escape as an exception, not be flattened into the method's
     * {@code success:0} JSON, which a sending lab system would read as a routine per-file
     * rejection and never retry.
     */
    @Test
    @DisplayName("lab upload rejects the call outright when lab write is missing")
    void shouldRejectUpload_whenLabWriteIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)).thenReturn(false);

        TestLabUploadWs service = new TestLabUploadWs(loggedInInfo, securityInfoManager);

        assertThatThrownBy(() -> service.uploadCLS("lab.hl7", "contents", "999998"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
    }

    /**
     * {@code _pmm.programList} and {@code _pmm.staffList} replaced {@code _pmm_management}, which
     * no migration grants to any role - gating on it made both endpoints unreachable for everyone,
     * admin included.
     */
    @Test
    @DisplayName("program list reads stop before loading when program list read is missing")
    void shouldStopProgramLoad_whenProgramListReadIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProgramManager2 programManager = mock(ProgramManager2.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pmm.programList", "r", null)).thenReturn(false);

        TestProgramWs service = new TestProgramWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "programManager", programManager);

        assertThatThrownBy(service::getAllPrograms)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pmm.programList)");

        verifyNoInteractions(programManager);
    }

    @Test
    @DisplayName("program provider reads stop before loading when staff list read is missing")
    void shouldStopProgramProviderLoad_whenStaffListReadIsMissing() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        ProgramManager2 programManager = mock(ProgramManager2.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_pmm.staffList", "r", null)).thenReturn(false);

        TestProgramWs service = new TestProgramWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "programManager", programManager);

        assertThatThrownBy(service::getAllProgramProviders)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pmm.staffList)");

        verifyNoInteractions(programManager);
    }

    /**
     * Everything else here overrides {@code getSecurityInfoManager()}, which leaves the real
     * injected field path untested. Verify both injection and fail-closed refusal when uninjected.
     */
    @Test
    @DisplayName("privilege checks use injected security manager and fail closed when uninjected")
    void shouldUseInjectedSecurityManager_andFailClosedWhenUninjected() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)).thenReturn(false);

        SpringWiredWs uninjected = new SpringWiredWs(loggedInInfo);
        assertThatThrownBy(() -> uninjected.enforce("_appointment", "r"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("SecurityInfoManager has not been injected");

        SpringWiredWs service = new SpringWiredWs(loggedInInfo);
        ReflectionTestUtils.setField(service, "securityInfoManager", securityInfoManager);

        assertThatThrownBy(() -> service.enforce("_appointment", "r"))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_appointment", "r", (String) null);
    }


    /**
     * Bulk exports were the residual gap after the first RBAC pass: the unscoped check passed, so a
     * caller holding general read plus a {@code _demographic$<id>} denial still received the
     * restricted patient's full record. Both bulk variants now filter per patient.
     */
    @Test
    @DisplayName("active demographic export filters patients the caller may not read")
    void shouldFilterUnreadablePatients_fromActiveDemographicExport() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        io.github.carlos_emr.carlos.commn.model.Demographic readable = new io.github.carlos_emr.carlos.commn.model.Demographic();
        readable.setDemographicNo(11);
        io.github.carlos_emr.carlos.commn.model.Demographic restricted = new io.github.carlos_emr.carlos.commn.model.Demographic();
        restricted.setDemographicNo(22);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "22")).thenReturn(false);
        when(demographicManager.getActiveDemographicAfter(eq(loggedInInfo), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(readable, restricted));

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        var result = service.getActiveDemographicsAfter(null, null);

        org.assertj.core.api.Assertions.assertThat(result).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(result[0].getDemographicNo()).isEqualTo(11);
    }

    @Test
    @DisplayName("active demographic export version 2 filters patients the caller may not read")
    void shouldFilterUnreadablePatients_fromActiveDemographicExportVersion2() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        io.github.carlos_emr.carlos.commn.model.Demographic readable = new io.github.carlos_emr.carlos.commn.model.Demographic();
        readable.setDemographicNo(11);
        io.github.carlos_emr.carlos.commn.model.Demographic restricted = new io.github.carlos_emr.carlos.commn.model.Demographic();
        restricted.setDemographicNo(22);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", "r", "22")).thenReturn(false);
        when(demographicManager.getActiveDemographicAfter(eq(loggedInInfo), org.mockito.ArgumentMatchers.any()))
                .thenReturn(List.of(readable, restricted));

        TestDemographicWs service = new TestDemographicWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "demographicManager", demographicManager);

        var result = service.getActiveDemographicsAfter2(null, null);

        org.assertj.core.api.Assertions.assertThat(result).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(result[0].getDemographicNo()).isEqualTo(11);
    }

    @Test
    @DisplayName("measurement reads enforce the loaded record's patient scope")
    void shouldEnforceLoadedRecordScope_whenReadingMeasurement() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        MeasurementManager measurementManager = mock(MeasurementManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        Measurement measurement = new Measurement();
        measurement.setDemographicId(77);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeOrThrow(loggedInInfo, "_measurement", "r", "77")).thenReturn(false);
        when(measurementManager.getMeasurement(loggedInInfo, 5)).thenReturn(measurement);

        TestMeasurementWs service = new TestMeasurementWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "measurementManager", measurementManager);

        // The patient is unknowable before the load, so the scoped check necessarily runs after it;
        // what matters is that the transfer is never built for a patient the caller cannot read.
        org.assertj.core.api.Assertions.assertThat(service.getMeasurement(5)).isNull();
        org.assertj.core.api.Assertions.assertThat(service.getMeasurement(6)).isNull();
    }

    @Test
    void shouldReportUnavailablePolicyForAnOtherwiseSuccessfulMeasurementLookup() {
        SecurityInfoManager policy = mock(SecurityInfoManager.class);
        MeasurementManager measurements = mock(MeasurementManager.class);
        LoggedInInfo caller = loggedInInfo("101");
        Measurement measurement = new Measurement();
        measurement.setDemographicId(77);
        when(policy.hasPrivilege(caller, "_measurement", "r", (String) null)).thenReturn(true);
        when(measurements.getMeasurement(caller, 5)).thenReturn(measurement);
        when(policy.hasPrivilegeOrThrow(caller, "_measurement", "r", "77"))
                .thenThrow(new IllegalStateException("policy unavailable"));
        var service = new TestMeasurementWs(caller, policy);
        ReflectionTestUtils.setField(service, "measurementManager", measurements);

        assertThatThrownBy(() -> service.getMeasurement(5))
                .isInstanceOf(jakarta.xml.ws.soap.SOAPFaultException.class)
                .hasMessage("Patient access could not be verified");
    }

    @Test
    @DisplayName("measurement sync filters patients the caller may not read")
    void shouldFilterUnreadablePatients_fromMeasurementSync() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        MeasurementManager measurementManager = mock(MeasurementManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        Measurement readable = new Measurement();
        readable.setDemographicId(11);
        Measurement restricted = new Measurement();
        restricted.setDemographicId(22);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_measurement", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_measurement", "r", "22")).thenReturn(false);
        when(measurementManager.getCreatedAfterDateForSync(eq(loggedInInfo), org.mockito.ArgumentMatchers.any(), eq(50), any()))
                .thenAnswer(call -> call.<Function<List<Measurement>, List<Measurement>>>getArgument(3).apply(List.of(readable, restricted)));

        TestMeasurementWs service = new TestMeasurementWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "measurementManager", measurementManager);

        service.setCdsLegacyProjectionService(mock(CdsLegacyProjectionService.class));

        var result = service.getMeasurementsCreatedAfterDate(null, 50);

        org.assertj.core.api.Assertions.assertThat(result).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(result[0].getDemographicId()).isEqualTo(11);
    }

    @Test
    @DisplayName("demographic-scoped measurement reads pass the patient to the privilege check")
    void shouldPassPatientScope_whenReadingMeasurementsForDemographic() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        MeasurementManager measurementManager = mock(MeasurementManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "r", "33")).thenReturn(false);

        TestMeasurementWs service = new TestMeasurementWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "measurementManager", measurementManager);

        assertThatThrownBy(() -> service.getMeasurementsByDemographicIdAfter(
                        new java.util.GregorianCalendar(2026, 0, 1), 33))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_measurement)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_measurement", "r", "33");
        verifyNoInteractions(measurementManager);
    }

    @Test
    @DisplayName("demographic-scoped document reads pass the patient to the privilege check")
    void shouldPassPatientScope_whenReadingDocumentsForDemographic() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        DocumentManager documentManager = mock(DocumentManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", "44")).thenReturn(false);

        TestDocumentWs service = new TestDocumentWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "documentManager", documentManager);

        assertThatThrownBy(() -> service.getDocumentsByDemographicIdAfter(
                        new java.util.GregorianCalendar(2026, 0, 1), 44))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");

        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", "r", "44");
        verifyNoInteractions(documentManager);
    }

    @Test
    @DisplayName("prescription sync filters patients the caller may not read")
    void shouldFilterUnreadablePatients_fromPrescriptionSync() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        PrescriptionManager prescriptionManager = mock(PrescriptionManager.class);
        LoggedInInfo loggedInInfo = loggedInInfo("101");
        Prescription readable = new Prescription();
        // script_no is DB-generated, so there is no setter; the fixture needs distinct ids for the
        // per-prescription assertions below.
        ReflectionTestUtils.setField(readable, "id", 1);
        readable.setDemographicId(11);
        Prescription restricted = new Prescription();
        ReflectionTestUtils.setField(restricted, "id", 2);
        restricted.setDemographicId(22);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", (String) null)).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 11)).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_rx", "r", "11")).thenReturn(true);
        when(securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_rx", "r", "22")).thenReturn(false);
        when(prescriptionManager.getPrescriptionUpdatedAfterDateForSync(eq(loggedInInfo), org.mockito.ArgumentMatchers.any(), eq(50), any()))
                .thenAnswer(call -> call.<Function<List<Prescription>, List<Prescription>>>getArgument(3).apply(List.of(readable, restricted)));

        // PrescriptionTransfer.getTransfers resolves its own manager through SpringUtils.
        registerMock(PrescriptionManager.class, prescriptionManager);

        TestPrescriptionWs service = new TestPrescriptionWs(loggedInInfo, securityInfoManager);
        ReflectionTestUtils.setField(service, "prescriptionManager", prescriptionManager);

        service.getPrescriptionUpdatedAfterDate(null, 50);

        // The restricted patient's prescription must never reach getTransfers, which loads drug
        // detail; the readable one must still get there, or the filter would be over-broad.
        verify(securityInfoManager).hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_rx", "r", "22");
        verify(prescriptionManager).getDrugsByScriptNo(loggedInInfo, 1, false);
        verify(prescriptionManager, org.mockito.Mockito.never()).getDrugsByScriptNo(loggedInInfo, 2, false);
    }

    private static LoggedInInfo loggedInInfo(String providerNo) {
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLocale(Locale.CANADA);
        return loggedInInfo;
    }

    private static class TestAbstractWs extends AbstractWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestAbstractWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        void enforce(String objectName, String privilege) {
            requirePrivilege(objectName, privilege);
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestProviderWs extends ProviderWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestProviderWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestDemographicWs extends DemographicWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestDemographicWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestScheduleWs extends ScheduleWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestScheduleWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestMeasurementWs extends MeasurementWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestMeasurementWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestPrescriptionWs extends PrescriptionWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestPrescriptionWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    /** Exercises the real injected field resolution rather than overriding it. */
    private static class SpringWiredWs extends AbstractWs {
        private final LoggedInInfo loggedInInfo;

        private SpringWiredWs(LoggedInInfo loggedInInfo) {
            this.loggedInInfo = loggedInInfo;
        }

        void enforce(String objectName, String privilege) {
            requirePrivilege(objectName, privilege);
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }
    }

    private static class TestBookingWs extends BookingWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestBookingWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestDocumentWs extends DocumentWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestDocumentWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestLabUploadWs extends LabUploadWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestLabUploadWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

    private static class TestProgramWs extends ProgramWs {
        private final LoggedInInfo loggedInInfo;
        private final SecurityInfoManager securityInfoManager;

        private TestProgramWs(LoggedInInfo loggedInInfo, SecurityInfoManager securityInfoManager) {
            this.loggedInInfo = loggedInInfo;
            this.securityInfoManager = securityInfoManager;
        }

        @Override
        protected LoggedInInfo getLoggedInInfo() {
            return loggedInInfo;
        }

        @Override
        protected SecurityInfoManager getSecurityInfoManager() {
            return securityInfoManager;
        }
    }

}
