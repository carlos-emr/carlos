/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlBillingType;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Behavior-pinning tests for {@link BillingFormConfigurationService} — the
 * atomic boundary covering 7 multi-write Manage Billing Form / Location
 * flows. The {@code @Transactional} rollback semantics themselves are
 * Spring-AOP-driven and can't be exercised without the proxy; what we DO
 * verify here:
 * <ul>
 *   <li>happy path: each method delegates to the right DAO with the right argument(s)</li>
 *   <li>mid-loop failure: an exception in step N propagates AND short-circuits steps N+1..</li>
 * </ul>
 *
 * <p>The propagation tests pin the contract that a future "swallow and
 * continue" change would re-introduce the partial-write bug.
 */
@DisplayName("BillingFormConfigurationService")
@Tag("unit")
@Tag("billing")
class BillingFormConfigurationServiceUnitTest extends CarlosUnitTestBase {

    @Mock private CtlBillingServiceDao serviceDao;
    @Mock private CtlDiagCodeDao diagDao;
    @Mock private CtlBillingTypeDao typeDao;
    @Mock private CtlBillingServicePremiumDao premiumDao;
    @Mock private ClinicLocationDao locationDao;

    private BillingFormConfigurationService svc;
    private AutoCloseable mockitoCloseable;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        svc = new BillingFormConfigurationService(serviceDao, diagDao, typeDao, premiumDao, locationDao);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    // ---- deleteServiceTypeAndCascade ------------------------------------

    @Test
    void shouldRemoveServicesDiagCodesAndType_whenDeleteServiceTypeAndCascade() {
        CtlBillingService svc1 = serviceWithId(11);
        CtlBillingService svc2 = serviceWithId(12);
        CtlDiagCode dx1 = diagWithId(21);
        when(serviceDao.findByServiceType("ABC")).thenReturn(List.of(svc1, svc2));
        when(diagDao.findByServiceType("ABC")).thenReturn(List.of(dx1));

        svc.deleteServiceTypeAndCascade("ABC");

        InOrder order = inOrder(serviceDao, diagDao, typeDao);
        order.verify(serviceDao).remove(11);
        order.verify(serviceDao).remove(12);
        order.verify(diagDao).remove(21);
        order.verify(typeDao).remove("ABC");
    }

    @Test
    void shouldPropagateAndStopBeforeBillingTypeRemove_whenDiagCodeRemoveThrows() {
        CtlBillingService svc1 = serviceWithId(11);
        CtlDiagCode dx1 = diagWithId(21);
        when(serviceDao.findByServiceType("ABC")).thenReturn(List.of(svc1));
        when(diagDao.findByServiceType("ABC")).thenReturn(List.of(dx1));
        doThrow(new RuntimeException("boom")).when(diagDao).remove(21);

        assertThatThrownBy(() -> svc.deleteServiceTypeAndCascade("ABC"))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("boom");

        verify(serviceDao).remove(11);                  // first phase ran
        verify(typeDao, never()).remove(eq("ABC"));     // third phase never reached
    }

    // ---- replaceServiceCodes --------------------------------------------

    @Test
    void shouldDeleteExistingThenPersistReplacements_whenReplaceServiceCodes() {
        CtlBillingService old = serviceWithId(99);
        when(serviceDao.findByServiceType("ABC")).thenReturn(List.of(old));
        CtlBillingService rep1 = new CtlBillingService();
        CtlBillingService rep2 = new CtlBillingService();

        svc.replaceServiceCodes("ABC", List.of(rep1, rep2));

        InOrder order = inOrder(serviceDao);
        order.verify(serviceDao).remove(99);
        order.verify(serviceDao).persist(same(rep1));
        order.verify(serviceDao).persist(same(rep2));
    }

    @Test
    void shouldPropagate_whenServicePersistThrowsMidLoop() {
        when(serviceDao.findByServiceType("ABC")).thenReturn(List.of());
        CtlBillingService rep1 = new CtlBillingService();
        CtlBillingService rep2 = new CtlBillingService();
        doThrow(new RuntimeException("fail2")).when(serviceDao).persist(same(rep2));

        assertThatThrownBy(() -> svc.replaceServiceCodes("ABC", List.of(rep1, rep2)))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("fail2");

        verify(serviceDao).persist(same(rep1)); // first persist ran before the throw
    }

    // ---- replaceDiagCodes -----------------------------------------------

    @Test
    void shouldDeleteExistingThenPersistReplacements_whenReplaceDiagCodes() {
        CtlDiagCode old = diagWithId(7);
        when(diagDao.findByServiceType("ABC")).thenReturn(List.of(old));
        CtlDiagCode rep = new CtlDiagCode();

        svc.replaceDiagCodes("ABC", List.of(rep));

        InOrder order = inOrder(diagDao);
        order.verify(diagDao).remove(7);
        order.verify(diagDao).persist(same(rep));
    }

    // ---- addPremiumServiceCodes -----------------------------------------

    @Test
    void shouldPersistEachPremium_whenAddPremiumServiceCodes() {
        CtlBillingServicePremium p1 = new CtlBillingServicePremium();
        CtlBillingServicePremium p2 = new CtlBillingServicePremium();

        svc.addPremiumServiceCodes(List.of(p1, p2));

        verify(premiumDao).persist(same(p1));
        verify(premiumDao).persist(same(p2));
    }

    // ---- removePremiumServiceCodes --------------------------------------

    @Test
    void shouldRemoveAllPremiumRowsAcrossCodes_whenRemovePremiumServiceCodes() {
        CtlBillingServicePremium hit1 = premiumWithId(31);
        CtlBillingServicePremium hit2 = premiumWithId(32);
        when(premiumDao.findByServiceCode("X007A")).thenReturn(List.of(hit1));
        when(premiumDao.findByServiceCode("Y008B")).thenReturn(List.of(hit2));

        svc.removePremiumServiceCodes(List.of("X007A", "Y008B"));

        verify(premiumDao).remove(31);
        verify(premiumDao).remove(32);
    }

    @Test
    void shouldPropagate_whenSecondCodeRemoveThrows() {
        CtlBillingServicePremium hit1 = premiumWithId(31);
        CtlBillingServicePremium hit2 = premiumWithId(32);
        when(premiumDao.findByServiceCode("X007A")).thenReturn(List.of(hit1));
        when(premiumDao.findByServiceCode("Y008B")).thenReturn(List.of(hit2));
        doThrow(new RuntimeException("fail32")).when(premiumDao).remove(32);

        assertThatThrownBy(() -> svc.removePremiumServiceCodes(List.of("X007A", "Y008B")))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("fail32");

        verify(premiumDao).remove(31);
    }

    // ---- add -------------------------------------------------------------

    @Test
    void shouldAddACodeForEachGroup_withOneDiagnosisAndTheTypeOfBill() {
        assertThat(svc.add("Z01", "Name", List.of("One", "Two", "Three"), "PAT")).isTrue();

        ArgumentCaptor<CtlBillingService> codes = ArgumentCaptor.captor();
        ArgumentCaptor<CtlDiagCode> diagnosis = ArgumentCaptor.captor();
        ArgumentCaptor<CtlBillingType> type = ArgumentCaptor.captor();
        verify(serviceDao, times(3)).persist(codes.capture());
        verify(diagDao).persist(diagnosis.capture());
        verify(typeDao).persist(type.capture());
        assertThat(codes.getAllValues())
                .extracting(CtlBillingService::getServiceType, CtlBillingService::getServiceTypeName,
                        CtlBillingService::getServiceGroup, CtlBillingService::getServiceGroupName,
                        CtlBillingService::getServiceCode, CtlBillingService::getServiceOrder, CtlBillingService::getStatus)
                .containsExactly(tuple("Z01", "Name", "Group1", "One", "A007A", 1, "A"),
                        tuple("Z01", "Name", "Group2", "Two", "A007A", 1, "A"),
                        tuple("Z01", "Name", "Group3", "Three", "A007A", 1, "A"));
        assertThat(diagnosis.getValue())
                .extracting(CtlDiagCode::getServiceType, CtlDiagCode::getDiagnosticCode, CtlDiagCode::getStatus)
                .containsExactly("Z01", "000", "A");
        assertThat(type.getValue()).extracting(CtlBillingType::getId, CtlBillingType::getBillType).containsExactly("Z01", "PAT");
    }

    @Test
    void shouldAddNoTypeOfBill_whenThereIsNone() {
        assertThat(svc.add("Z01", "Name", List.of("One", "Two", "Three"), "no")).isTrue();

        verifyNoInteractions(typeDao);
    }

    @Test
    void shouldAddNothing_whenTheIdIsTaken() {
        when(serviceDao.findByServiceTypeId("Z01")).thenReturn(List.of(new CtlBillingService()));

        assertThat(svc.add("Z01", "Name", List.of("One", "Two", "Three"), "PAT")).isFalse();

        verify(serviceDao, never()).persist(any());
        verifyNoInteractions(diagDao, typeDao);
    }

    // ---- saveLocations --------------------------------------------------

    @Test
    void shouldPersistEachLocation_whenSaveLocations() {
        ClinicLocation loc1 = new ClinicLocation();
        ClinicLocation loc2 = new ClinicLocation();

        svc.saveLocations(List.of(loc1, loc2));

        verify(locationDao).persist(same(loc1));
        verify(locationDao).persist(same(loc2));
    }

    @Test
    void shouldPropagate_whenLocationPersistThrowsMidLoop() {
        ClinicLocation loc1 = new ClinicLocation();
        ClinicLocation loc2 = new ClinicLocation();
        doThrow(new RuntimeException("loc-fail")).when(locationDao).persist(same(loc2));

        assertThatThrownBy(() -> svc.saveLocations(List.of(loc1, loc2)))
                .isInstanceOf(RuntimeException.class).hasMessageContaining("loc-fail");

        verify(locationDao).persist(same(loc1));
    }

    // ---- updateBillingTypeAssociation ----------------------------------

    @Test
    void shouldRemoveExistingType_whenBillTypeIsNo() {
        boolean updated = svc.updateBillingTypeAssociation("ABC", "no", "private");

        assertThat(updated).isTrue();
        verify(typeDao).remove("ABC");
        verify(typeDao, never()).persist(org.mockito.ArgumentMatchers.any(CtlBillingType.class));
    }

    @Test
    void shouldCreateType_whenOldBillTypeIsNo() {
        boolean updated = svc.updateBillingTypeAssociation("ABC", "private", "no");

        assertThat(updated).isTrue();
        org.mockito.ArgumentCaptor<CtlBillingType> captor =
                org.mockito.ArgumentCaptor.forClass(CtlBillingType.class);
        verify(typeDao).persist(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("ABC");
        assertThat(captor.getValue().getBillType()).isEqualTo("private");
    }

    @Test
    void shouldUpdateExistingType_whenTypeExists() {
        CtlBillingType existing = new CtlBillingType();
        existing.setId("ABC");
        existing.setBillType("old");
        when(typeDao.find("ABC")).thenReturn(existing);

        boolean updated = svc.updateBillingTypeAssociation("ABC", "new", "old");

        assertThat(updated).isTrue();
        assertThat(existing.getBillType()).isEqualTo("new");
        verify(typeDao).merge(same(existing));
    }

    @Test
    void shouldReturnFalse_whenExistingTypeMissing() {
        when(typeDao.find("ABC")).thenReturn(null);

        boolean updated = svc.updateBillingTypeAssociation("ABC", "new", "old");

        assertThat(updated).isFalse();
        verify(typeDao, never()).merge(org.mockito.ArgumentMatchers.any(CtlBillingType.class));
    }

    // ---- helpers --------------------------------------------------------

    private static CtlBillingService serviceWithId(int id) {
        CtlBillingService b = mock(CtlBillingService.class);
        when(b.getId()).thenReturn(id);
        return b;
    }

    private static CtlDiagCode diagWithId(int id) {
        CtlDiagCode d = mock(CtlDiagCode.class);
        when(d.getId()).thenReturn(id);
        return d;
    }

    private static CtlBillingServicePremium premiumWithId(int id) {
        CtlBillingServicePremium p = mock(CtlBillingServicePremium.class);
        when(p.getId()).thenReturn(id);
        return p;
    }
}
