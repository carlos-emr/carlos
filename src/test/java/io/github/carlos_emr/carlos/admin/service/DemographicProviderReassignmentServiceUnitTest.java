/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.admin.service;

import io.github.carlos_emr.carlos.admin.service.DemographicProviderReassignmentService.Position;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.*;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit") @Tag("security")
class DemographicProviderReassignmentServiceUnitTest {
    DemographicManager demographics; ProviderManager2 providers; SecurityInfoManager security;
    UserAdminTargetValidator targetValidator;
    LoggedInInfo user; DemographicProviderReassignmentService service;Provider old;
    @BeforeEach void prepare() {
        demographics=mock(DemographicManager.class);providers=mock(ProviderManager2.class);
        security=mock(SecurityInfoManager.class);targetValidator=mock(UserAdminTargetValidator.class);
        user=mock(LoggedInInfo.class);old=new Provider();
        service=new DemographicProviderReassignmentService(demographics,providers,security,targetValidator);
        when(security.hasPrivilege(user,"_admin.misc","w",null)).thenReturn(true);
        when(providers.getProvider(user,"999998")).thenReturn(old);
        when(providers.getProvider(user,"999997")).thenReturn(new Provider());
    }
    void allowPatient(int id) {
        when(security.hasPrivilege(user,"_demographic","u",String.valueOf(id))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user,id)).thenReturn(true);
    }
    @Test
    void shouldKeepNativePhoneColumns_whenAWholePatientIsCopiedForReassignment() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setProviderNo("999998");
        org.springframework.test.util.ReflectionTestUtils.setField(patient, "phone", "(604) 555-0100");
        org.springframework.test.util.ReflectionTestUtils.setField(patient, "phone2", null);
        allowPatient(101);
        when(demographics.getDemographicsNameRangeByProvider(user, old, "^[A-Z]")).thenReturn(List.of(patient));
        service.reassign(user, Position.MRP, "999998", "999997", "A", "Z");
        var changed = org.mockito.ArgumentCaptor.forClass(Demographic.class);
        verify(demographics).updateDemographic(eq(user), changed.capture());
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(changed.getValue(), "phone")).isEqualTo("(604) 555-0100");
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(changed.getValue(), "phone2")).isNull();
    }

    @Test void shouldRefuseReadOnlyAdmin_beforeSelectingPatients() {
        when(security.hasPrivilege(user,"_admin.misc","w",null)).thenReturn(false);
        assertThatThrownBy(()->service.reassign(user,Position.MRP,"999998","999997","A","Z")).isInstanceOf(SecurityException.class);
        verifyNoInteractions(demographics,providers);
    }
    @Test void shouldRefuseWholeBatchBeforeChanges_whenAnyPatientIsLocked() {
        Demographic first=new Demographic();first.setDemographicNo(101);first.setProviderNo("999998");
        Demographic locked=new Demographic();locked.setDemographicNo(102);locked.setProviderNo("999998");
        when(demographics.getDemographicsNameRangeByProvider(user,old,"^[A-Z]")).thenReturn(List.of(first,locked));allowPatient(101);
        assertThatThrownBy(()->service.reassign(user,Position.MRP,"999998","999997","A","Z")).isInstanceOf(SecurityException.class);
        assertThat(first.getProviderNo()).isEqualTo("999998");assertThat(locked.getProviderNo()).isEqualTo("999998");
        verify(demographics,never()).updateDemographic(any(),any());
    }
    @ParameterizedTest @EnumSource(value=Position.class,names="MRP",mode=EnumSource.Mode.EXCLUDE)
    void shouldReassignAuthorizedExtensions(Position position) {
        allowPatient(101);var extension=new DemographicExt();extension.setDemographicNo(101);extension.setValue("999998");
        when(demographics.getDemographicNumbersByResidentNumberAndDemographicLastNameRegex(user,"999998","^[A-Z]")).thenReturn(List.of(101));
        when(demographics.getDemographicNumbersByNurseNumberAndDemographicLastNameRegex(user,"999998","^[A-Z]")).thenReturn(List.of(101));
        when(demographics.getDemographicNumbersByMidwifeNumberAndDemographicLastNameRegex(user,"999998","^[A-Z]")).thenReturn(List.of(101));
        when(demographics.getMultipleResidentForDemographicNumbersByProviderNumber(user,List.of(101),"999998")).thenReturn(List.of(extension));
        when(demographics.getMultipleNurseForDemographicNumbersByProviderNumber(user,List.of(101),"999998")).thenReturn(List.of(extension));
        when(demographics.getMultipleMidwifeForDemographicNumbersByProviderNumber(user,List.of(101),"999998")).thenReturn(List.of(extension));
        assertThat(service.reassign(user,position,"999998","999997","a","z")).isEqualTo(1);
        assertThat(extension.getValue()).isEqualTo("999998");
        verify(demographics).updateExtension(eq(user),argThat(saved -> saved != extension && saved.getValue().equals("999997")));
    }
    @Test void shouldReassignAuthorizedMrp() {
        allowPatient(101);Demographic patient=new Demographic();patient.setDemographicNo(101);
        when(demographics.getDemographicsNameRangeByProvider(user,old,"^[A-Z]")).thenReturn(List.of(patient));
        assertThat(service.reassign(user,Position.MRP,"999998","999997","A","Z")).isEqualTo(1);
        verify(demographics).updateDemographic(eq(user),argThat(saved -> saved != patient && saved.getProviderNo().equals("999997")));
    }
    @Test void shouldPreserveTheRevision_whenTheMrpIsUnchanged() {
        allowPatient(101);
        Date previousUpdate = Date.from(Instant.parse("2023-01-01T00:00:00Z"));
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setProviderNo("999998");
        patient.setLastUpdateDate(previousUpdate);
        when(demographics.getDemographicsNameRangeByProvider(user, old, "^[A-Z]")).thenReturn(List.of(patient));

        assertThat(service.reassign(user, Position.MRP, "999998", "999998", "A", "Z")).isEqualTo(1);

        verify(demographics).updateDemographic(eq(user), argThat(saved -> saved != patient
                && "999998".equals(saved.getProviderNo()) && previousUpdate.equals(saved.getLastUpdateDate())));
    }
    @Test void shouldRejectReversedRange_beforeQueries() {
        assertThatThrownBy(()->service.reassign(user,Position.MRP,"999998","999997","Z","A")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(demographics);
    }
    @ParameterizedTest
    @ValueSource(strings = {"İ", "ı", "ß", "é", "K"})
    void shouldRejectUnicodeRangeEndpoints_beforeCaseMappingOrQueries(String endpoint) {
        assertThatThrownBy(() -> service.reassign(user, Position.MRP, "999998", "999997", endpoint, "Z"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.reassign(user, Position.MRP, "999998", "999997", "A", endpoint))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(demographics, providers);
    }
    @Test void shouldAllowNoProviderReplacement_whenClearingMrp() {
        allowPatient(101);Demographic patient=new Demographic();patient.setDemographicNo(101);patient.setProviderNo("999998");
        when(demographics.getDemographicsNameRangeByProvider(user,old,"^[A-Z]")).thenReturn(List.of(patient));
        assertThat(service.reassign(user,Position.MRP,"999998","","A","Z")).isEqualTo(1);
        assertThat(patient.getProviderNo()).isEqualTo("999998");
        verify(demographics).updateDemographic(eq(user),argThat(saved -> saved != patient && saved.getProviderNo().isEmpty()));
    }
    @Test void shouldAllowNoProviderReplacement_whenClearingResident() {
        allowPatient(101);var extension=new DemographicExt();extension.setDemographicNo(101);extension.setValue("999998");
        when(demographics.getDemographicNumbersByResidentNumberAndDemographicLastNameRegex(user,"999998","^[A-Z]")).thenReturn(List.of(101));
        when(demographics.getMultipleResidentForDemographicNumbersByProviderNumber(user,List.of(101),"999998")).thenReturn(List.of(extension));
        assertThat(service.reassign(user,Position.RESIDENT,"999998","","A","Z")).isEqualTo(1);
        assertThat(extension.getValue()).isEqualTo("999998");
        verify(demographics).updateExtension(eq(user),argThat(saved -> saved != extension && saved.getValue().isEmpty()));
    }
    @Test void shouldRejectCrossSiteOldProvider_whenActorIsSiteScoped() {
        when(targetValidator.isSiteScoped(user)).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999998")).thenReturn(false);
        assertThatThrownBy(()->service.reassign(user,Position.MRP,"999998","999997","A","Z"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(demographics);
    }
    @Test void shouldRejectCrossSiteNewProvider_whenActorIsSiteScoped() {
        when(targetValidator.isSiteScoped(user)).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999998")).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999997")).thenReturn(false);
        assertThatThrownBy(()->service.reassign(user,Position.MRP,"999998","999997","A","Z"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        verifyNoInteractions(demographics);
    }
    @Test void shouldAllowSameSiteProviders_whenActorIsSiteScoped() {
        when(targetValidator.isSiteScoped(user)).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999998")).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999997")).thenReturn(true);
        allowPatient(101);Demographic patient=new Demographic();patient.setDemographicNo(101);
        when(demographics.getDemographicsNameRangeByProvider(user,old,"^[A-Z]")).thenReturn(List.of(patient));
        assertThat(service.reassign(user,Position.MRP,"999998","999997","A","Z")).isEqualTo(1);
    }
    @Test void shouldAllowEmptyReplacementOnMrpAndRejectBlankOldProviderOnNonMrp_whenActorIsSiteScoped() {
        when(targetValidator.isSiteScoped(user)).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999998")).thenReturn(true);
        when(targetValidator.sharesActiveSiteWith(user,"999997")).thenReturn(true);
        allowPatient(101);Demographic patient=new Demographic();patient.setDemographicNo(101);
        when(demographics.getDemographicsNameRangeByProvider(user,old,"^[A-Z]")).thenReturn(List.of(patient));
        assertThat(service.reassign(user,Position.MRP,"999998","","A","Z")).isEqualTo(1);
        assertThat(service.reassign(user,Position.MRP,"","999997","A","Z")).isZero();
        assertThat(service.reassign(user,Position.RESIDENT,"999998","999997","A","Z")).isZero();
        assertThatThrownBy(()->service.reassign(user,Position.RESIDENT,"","999997","A","Z"))
                .isInstanceOf(SecurityException.class)
                .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
    }
}
