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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import java.util.ArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Providers, patients and appointments as the billing pages of Ontario read them. */
@DisplayName("BillingOnLookupService")
@Tag("unit")
@Tag("billing")
class BillingOnLookupServiceUnitTest {

    private ProviderDao providerDao;
    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao appointmentArchiveDao;
    private BillingOnLookupService service;
    private DemographicManager demographics;

    @BeforeEach
    void setUp() {
        providerDao = mock(ProviderDao.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        appointmentArchiveDao = mock(AppointmentArchiveDao.class);
        demographics = mock(DemographicManager.class);
        service = new BillingOnLookupService(
                appointmentDao,
                mock(ProfessionalSpecialistDao.class),
                mock(ClinicLocationDao.class),
                providerDao,
                mock(BillingPaymentTypeDao.class),
                demographics,
                mock(BillingONFilenameDao.class),
                mock(ProviderSiteDao.class),
                appointmentArchiveDao);
    }

    // ---- billing group number normalization (issue #4277) ----------------

    private static io.github.carlos_emr.carlos.commn.model.Provider billableProvider(String providerNo, String storedGroup) {
        var p = new io.github.carlos_emr.carlos.commn.model.Provider();
        p.setProviderNo(providerNo);
        p.setLastName("Fixture");
        p.setFirstName("Group");
        p.setOhipNo("0" + providerNo + "0");
        p.setStatus("1");
        p.setComments("<xml_p_billinggroup_no>" + storedGroup + "</xml_p_billinggroup_no>"
                + "<xml_p_specialty_code>00</xml_p_specialty_code>");
        return p;
    }

    @Test
    void shouldZeroPadShortNumericGroup_whenReadingProviderObject() {
        when(providerDao.getProvider("1234")).thenReturn(billableProvider("1234", "123"));

        assertThat(service.getProviderObj("1234").getBillingGroupNo()).isEqualTo("0123");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "4711"})
    void shouldFindNoProvider_whenNobodyHasTheNumber(String providerNo) {
        assertThat(service.getProviderObj(providerNo)).isNull();
    }

    @Test
    void shouldFindNoProvider_whenTheProviderIsInactive() {
        var retired = billableProvider("1234", "123");
        retired.setStatus("0");
        when(providerDao.getProvider("1234")).thenReturn(retired);

        assertThat(service.getProviderObj("1234")).isNull();
    }

    @Test
    void shouldClassifyProvidersByNormalizedGroup_whenListingSoloAndGroupProviders() {
        when(providerDao.getBillableProviders()).thenReturn(List.of(
                billableProvider("1001", "123"),
                billableProvider("1002", "000"),
                billableProvider("1003", ""),
                billableProvider("1004", " 12a4 ")));

        assertThat(service.getCurGrpProvider())
                .extracting(dto -> dto.getProviderNo() + "=" + dto.getBillingGroupNo())
                .containsExactly("1001=0123", "1004=12A4");
        assertThat(service.getCurSoloProvider())
                .extracting(dto -> dto.getProviderNo() + "=" + dto.getBillingGroupNo())
                .containsExactly("1002=0000", "1003=0000");
    }

    @Test
    void shouldNormalizeGroup_inProviderDropdownEntries() {
        when(providerDao.getBillableProviders()).thenReturn(List.of(billableProvider("1001", "123")));

        assertThat(service.getCurProviderStr())
                .extracting(io.github.carlos_emr.carlos.billings.ca.on.dto.ProviderDropdownEntry::billingGroupNo)
                .containsExactly("0123");
    }

    @Test
    void shouldKeepUnnormalizableGroup_forDownstreamRejection() {
        // The lookup does not guess: a five-digit value stays ill-formed so the
        // generation flow can name the provider instead of billing under "".
        when(providerDao.getProvider("1234")).thenReturn(billableProvider("1234", "12345"));

        assertThat(service.getProviderObj("1234").getBillingGroupNo()).isEqualTo("12345");
    }

    @Test
    void shouldArchiveReplacedStatus_beforeApplyingBilledStatus() {
        Appointment appt = new Appointment();
        appt.setId(77);
        appt.setStatus("t");
        when(appointmentDao.find(Integer.valueOf(77))).thenReturn(appt);
        List<String> archivedStatuses = new ArrayList<>();
        when(appointmentArchiveDao.archiveAppointment(any(Appointment.class))).thenAnswer(invocation -> {
            archivedStatuses.add(((Appointment) invocation.getArgument(0)).getStatus());
            return null;
        });

        boolean updated = service.updateApptStatus("77", "B", "999998");

        assertThat(updated).isTrue();
        assertThat(archivedStatuses).containsExactly("t");
        assertThat(appt.getStatus()).isEqualTo("B");
        verify(appointmentDao).merge(appt);
    }

    @Test
    void shouldNotArchive_whenAppointmentNotFound() {
        when(appointmentDao.find(Integer.valueOf(78))).thenReturn(null);

        boolean updated = service.updateApptStatus("78", "B", "999998");

        assertThat(updated).isFalse();
        org.mockito.Mockito.verifyNoInteractions(appointmentArchiveDao);
    }

    @Test
    void shouldLockTheAppointmentRow_whenLockingAnAppointment() {
        service.lockAppointment("77");

        verify(appointmentDao).findForUpdate(Integer.valueOf(77));
    }

    @Test
    void shouldLeaveOneSpace_whenTheSexFieldIsMissing() {
        assertThat(BillingOnLookupService.billingSex(null)).isEqualTo(" ");
        for (String unknown : new String[]{"", " ", "X", "O", "U", "F?", "M?"}) {
            assertThat(BillingOnLookupService.billingSex(unknown)).as(unknown).isEqualTo(" ");
        }
        assertThat(BillingOnLookupService.billingSex("F")).isEqualTo("2");
        assertThat(BillingOnLookupService.billingSex("M")).isEqualTo("1");
        assertThat(BillingOnLookupService.billingSex("m")).isEqualTo("1");
        assertThat(BillingOnLookupService.billingSex(" F ")).isEqualTo("2");
        assertThat(BillingOnLookupService.billingSex("  f ")).isEqualTo("2");
        assertThat(BillingOnLookupService.billingSex(" m ")).isEqualTo("1");
    }

    @Test
    void shouldKeepFieldPositions_whenTheChartHasNoRecordedSex() {
        LoggedInInfo login = mock(LoggedInInfo.class);
        Demographic patient = mock(Demographic.class);
        when(demographics.getDemographic(login, "123")).thenReturn(patient);
        when(patient.getProviderNo()).thenReturn("1234");
        assertThat(service.getPatientCurBillingDemo(login, "123").subList(6, 9))
                .containsExactly(" ", "", "1234");
        assertThat(service.getPatientCurBillingDemographic(login, "123").subList(6, 9))
                .containsExactly(" ", "", "1234");
        assertThat(service.getPatientCurBillingDemo(login, "456")).isNull();
    }
}
