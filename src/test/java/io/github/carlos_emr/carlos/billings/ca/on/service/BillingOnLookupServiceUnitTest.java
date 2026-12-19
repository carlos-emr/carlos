/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFavouriteDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONFavourite;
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
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for favourite-list mutation orchestration in {@link BillingOnLookupService}. */
@DisplayName("BillingOnLookupService")
@Tag("unit")
@Tag("billing")
class BillingOnLookupServiceUnitTest {

    private BillingONFavouriteDao favouriteDao;
    private ProviderDao providerDao;
    private OscarAppointmentDao appointmentDao;
    private AppointmentArchiveDao appointmentArchiveDao;
    private BillingOnLookupService service;
    private DemographicManager demographics;

    @BeforeEach
    void setUp() {
        favouriteDao = mock(BillingONFavouriteDao.class);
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
                favouriteDao,
                demographics,
                mock(BillingONFilenameDao.class),
                mock(ProviderSiteDao.class),
                appointmentArchiveDao);
    }

    @Test
    void shouldPersistFavouriteAndReturnMutationState_whenSavingAdd() {
        org.mockito.Mockito.doAnswer(invocation -> {
            BillingONFavourite favourite = invocation.getArgument(0);
            favourite.setId(42);
            return null;
        }).when(favouriteDao).persist(any(BillingONFavourite.class));

        BillingOnLookupService.FavouriteMutationRequest request =
                new BillingOnLookupService.FavouriteMutationRequest(
                        "Save",
                        "addMorning",
                        "Morning",
                        "999998",
                        Map.of("serviceCode0", "A001A",
                                "serviceUnit0", "2",
                                "serviceAt0", "1",
                                "dx", "123"));

        BillingOnLookupService.FavouriteMutationResult result = service.saveOrDeleteFavourite(request);

        assertThat(result.action()).isEqualTo("search");
        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgAdded");
        assertThat(result.messageName()).isEqualTo("Morning");
        assertThat(result.formFields()).containsEntry("name", "Morning");

        ArgumentCaptor<BillingONFavourite> captor = ArgumentCaptor.forClass(BillingONFavourite.class);
        verify(favouriteDao).persist(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Morning");
        assertThat(captor.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(captor.getValue().getServiceDx()).isEqualTo("A001A|2|1|123|");
        assertThat(captor.getValue().getDeleted()).isZero();
    }

    @Test
    void shouldSoftDeleteFavouriteAndReturnMutationState_whenDeleting() {
        BillingONFavourite favourite = new BillingONFavourite();
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(favourite));

        BillingOnLookupService.FavouriteMutationRequest request =
                new BillingOnLookupService.FavouriteMutationRequest(
                        "Search",
                        "Delete",
                        "Morning",
                        "999998",
                        Map.of());

        BillingOnLookupService.FavouriteMutationResult result = service.saveOrDeleteFavourite(request);

        assertThat(result.action()).isEqualTo("search");
        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgDeleted");
        assertThat(result.messageName()).isEqualTo("Morning");
        assertThat(result.formFields()).containsEntry("name", "Morning");
        assertThat(favourite.getDeleted()).isEqualTo(1);
        verify(favouriteDao).merge(favourite);
    }

    private static BillingONFavourite favouriteRow(String providerNo, int deleted) {
        BillingONFavourite row = new BillingONFavourite();
        row.setName("Morning");
        row.setProviderNo(providerNo);
        row.setDeleted(deleted);
        return row;
    }

    private BillingOnLookupService.FavouriteMutationResult deleteMorningAs999998() {
        return service.saveOrDeleteFavourite(new BillingOnLookupService.FavouriteMutationRequest(
                "Search", "Delete", "Morning", "999998", Map.of()));
    }

    private BillingOnLookupService.FavouriteMutationResult editMorningAs999998() {
        return service.saveOrDeleteFavourite(new BillingOnLookupService.FavouriteMutationRequest(
                "Save", "editMorning", "Morning", "999998",
                Map.of("serviceCode0", "A001A", "dx", "123")));
    }

    @Test
    void shouldSoftDeleteEveryCurrentRow_whenAnotherProviderDeletesSharedFavourite() {
        BillingONFavourite a = favouriteRow("100", 0);
        BillingONFavourite b = favouriteRow("200", 0);
        BillingONFavourite c = favouriteRow("300", 1);
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(a, b, c));

        BillingOnLookupService.FavouriteMutationResult result = deleteMorningAs999998();

        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgDeleted");
        assertThat(result.messageLevel()).isEqualTo("success");
        assertThat(a.getDeleted()).isEqualTo(1);
        assertThat(a.getProviderNo()).isEqualTo("999998");
        assertThat(b.getDeleted()).isEqualTo(1);
        assertThat(b.getProviderNo()).isEqualTo("999998");
        assertThat(c.getProviderNo()).isEqualTo("300");
        verify(favouriteDao).merge(a);
        verify(favouriteDao).merge(b);
        verify(favouriteDao, org.mockito.Mockito.never()).merge(c);
    }

    @Test
    void shouldDeleteFavourite_whenMigratedRowHasNullProviderNo() {
        BillingONFavourite migrated = favouriteRow(null, 0);
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(migrated));

        BillingOnLookupService.FavouriteMutationResult result = deleteMorningAs999998();

        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgDeleted");
        assertThat(migrated.getDeleted()).isEqualTo(1);
        assertThat(migrated.getProviderNo()).isEqualTo("999998");
    }

    @Test
    void shouldReportNotFound_whenDeletingNameWithNoCurrentRow() {
        BillingONFavourite c = favouriteRow("300", 1);
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(c));

        BillingOnLookupService.FavouriteMutationResult result = deleteMorningAs999998();

        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgNotFound");
        assertThat(result.messageName()).isEqualTo("Morning");
        assertThat(result.messageLevel()).isEqualTo("warning");
        assertThat(result.action()).isEqualTo("search");
        verify(favouriteDao, org.mockito.Mockito.never()).merge(any(BillingONFavourite.class));
    }

    @Test
    void shouldUpdateEveryCurrentRowAndRecordEditor_whenEditingSharedFavourite() {
        BillingONFavourite a = favouriteRow("100", 0);
        BillingONFavourite b = favouriteRow("200", 0);
        BillingONFavourite c = favouriteRow("300", 1);
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(a, b, c));

        BillingOnLookupService.FavouriteMutationResult result = editMorningAs999998();

        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgUpdated");
        assertThat(a.getServiceDx()).isEqualTo("A001A|1|1|123|");
        assertThat(a.getProviderNo()).isEqualTo("999998");
        assertThat(b.getServiceDx()).isEqualTo("A001A|1|1|123|");
        assertThat(b.getProviderNo()).isEqualTo("999998");
        assertThat(c.getServiceDx()).isNull();
        assertThat(c.getProviderNo()).isEqualTo("300");
        verify(favouriteDao, org.mockito.Mockito.never()).merge(c);
    }

    @Test
    void shouldReportNotFound_whenEditingNameWithNoCurrentRow() {
        BillingONFavourite c = favouriteRow("300", 1);
        when(favouriteDao.findByName("Morning")).thenReturn(List.of(c));

        BillingOnLookupService.FavouriteMutationResult result = editMorningAs999998();

        assertThat(result.messageKey()).isEqualTo("billing.billingOnFavourite.msgNotFound");
        assertThat(result.messageName()).isEqualTo("Morning");
        assertThat(result.messageLevel()).isEqualTo("warning");
        assertThat(result.action()).isEqualTo("search");
        verify(favouriteDao, org.mockito.Mockito.never()).merge(any(BillingONFavourite.class));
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
