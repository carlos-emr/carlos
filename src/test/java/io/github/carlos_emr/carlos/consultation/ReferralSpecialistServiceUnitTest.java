/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.consultation;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
@Tag("fast")
class ReferralSpecialistServiceUnitTest {
    @Mock private ProfessionalSpecialistDao professionalSpecialistDao;
    @Mock private ConsultationServiceDao consultationServiceDao;
    @Mock private ServiceSpecialistsDao serviceSpecialistsDao;
    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private LoggedInInfo loggedInInfo;
    @InjectMocks private ReferralSpecialistService manager;

    private ProfessionalSpecialist specialist() {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setSpecialtyType("7");
        return specialist;
    }

    private void authorize() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, null)).thenReturn(true);
    }

    private void activeService() {
        ConsultationServices service = new ConsultationServices();
        service.setActive(ConsultationServiceDao.ACTIVE);
        when(consultationServiceDao.find(Integer.valueOf(7))).thenReturn(service);
    }

    @Test
    void shouldKeepTheUnchangedNativePhone_whenMergingASpecialist() {
        authorize();
        var row = new ProfessionalSpecialist(123);
        ReflectionTestUtils.setField(row, "phoneNumber", "604 555 0100");
        manager.saveProfessionalSpecialist(loggedInInfo, row);
        verify(professionalSpecialistDao).merge(row);
        assertThat(ReflectionTestUtils.getField(row, "phoneNumber")).isEqualTo("604 555 0100");
    }

    @Test
    void shouldPersistServiceAssignment_whenCreatingSpecialistWithSpecialty() {
        authorize();
        activeService();
        ProfessionalSpecialist specialist = specialist();
        doAnswer(invocation -> {
            ReflectionTestUtils.setField(specialist, "id", 123);
            return null;
        }).when(professionalSpecialistDao).persist(specialist);
        manager.saveProfessionalSpecialist(loggedInInfo, specialist);
        ArgumentCaptor<ServiceSpecialists> assignment = ArgumentCaptor.forClass(ServiceSpecialists.class);
        verify(serviceSpecialistsDao).persist(assignment.capture());
        assertThat(assignment.getValue().getId()).isEqualTo(new ServiceSpecialistsPK(7, 123));
        verify(professionalSpecialistDao, never()).merge(any());
    }

    @Test
    void shouldKeepExistingAssignments_whenUpdatingSpecialist() {
        authorize();
        activeService();
        ProfessionalSpecialist specialist = specialist();
        ReflectionTestUtils.setField(specialist, "id", 123);
        when(serviceSpecialistsDao.find(new ServiceSpecialistsPK(7, 123))).thenReturn(new ServiceSpecialists());
        manager.saveProfessionalSpecialist(loggedInInfo, specialist);
        verify(professionalSpecialistDao).merge(specialist);
        verify(serviceSpecialistsDao).find(new ServiceSpecialistsPK(7, 123));
        verifyNoMoreInteractions(serviceSpecialistsDao);
    }

    @Test
    void shouldRejectSaveBeforeWriting_whenServiceIsInactive() {
        authorize();
        ConsultationServices service = new ConsultationServices();
        service.setActive(ConsultationServiceDao.INACTIVE);
        when(consultationServiceDao.find(Integer.valueOf(7))).thenReturn(service);
        assertThatThrownBy(() -> manager.saveProfessionalSpecialist(loggedInInfo, specialist()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(professionalSpecialistDao, serviceSpecialistsDao);
    }

    @Test
    void shouldRejectSaveBeforeWriting_whenServiceDoesNotExist() {
        authorize();
        assertThatThrownBy(() -> manager.saveProfessionalSpecialist(loggedInInfo, specialist()))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(professionalSpecialistDao, serviceSpecialistsDao);
    }

    @Test
    void shouldRejectSaveBeforeLookup_whenUserCannotWriteConsultations() {
        assertThatThrownBy(() -> manager.saveProfessionalSpecialist(loggedInInfo, specialist()))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(professionalSpecialistDao, consultationServiceDao, serviceSpecialistsDao);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "   "})
    void shouldAllowUnassignedSpecialist_whenNoSpecialtySelected(String specialty) {
        authorize();
        ProfessionalSpecialist specialist = specialist();
        specialist.setSpecialtyType(specialty);
        manager.saveProfessionalSpecialist(loggedInInfo, specialist);
        verify(professionalSpecialistDao).persist(specialist);
        verifyNoInteractions(consultationServiceDao, serviceSpecialistsDao);
    }

    @Test
    void shouldDenyBothLookups_whenConsultationReadIsMissing() {
        assertThatThrownBy(() -> manager.find(loggedInInfo, 7))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_con)");
        assertThatThrownBy(() -> manager.search(loggedInInfo, "FAKE"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_con)");
        verifyNoInteractions(professionalSpecialistDao);
    }

    @Test
    void shouldKeepTheDirectoryOrderAndKeyword_whenReadingSpecialists() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)).thenReturn(true);
        var first = new ProfessionalSpecialist(17);
        var rows = java.util.List.of(first, new ProfessionalSpecialist(12));
        when(professionalSpecialistDao.find(17)).thenReturn(first);
        when(professionalSpecialistDao.search(" FAKE ")).thenReturn(rows);

        assertThat(manager.find(loggedInInfo, 17)).isSameAs(first);
        assertThat(manager.search(loggedInInfo, " FAKE ")).containsExactlyElementsOf(rows);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"-1", "+7", "7.1", "x", "1234567890"})
    void shouldRejectInvalidSpecialties_beforeAnyDatabaseAccess(String specialty) {
        authorize();
        var row = specialist();
        row.setSpecialtyType(specialty);
        assertThatThrownBy(() -> manager.saveProfessionalSpecialist(loggedInInfo, row))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Invalid consultation specialty");
        verifyNoInteractions(professionalSpecialistDao, consultationServiceDao, serviceSpecialistsDao);
    }
}
