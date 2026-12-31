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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.dao.GstControlDao;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.BatchRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.Reason;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs the batch submission through real transactional proxies and the real transaction manager. The caller must get
 * the refusal itself, which names the rows, and never an {@code UnexpectedRollbackException}: that is what comes out
 * when a service inside the batch marks the shared transaction and the batch tries to commit.
 */
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BatchBillingSubmissionTransactionIntegrationTest extends CarlosTestBase {
    @Autowired private PlatformTransactionManager transactions;

    @SuppressWarnings("unchecked")
    private <T> T proxy(T target) {
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }

    @Test
    void shouldNameTheRow_whenItsPatientRecordIsGone() {
        DemographicDao demographics = mock(DemographicDao.class); // getDemographicById(43) -> null
        BillingOnHeaderCreationService headers = proxy(new BillingOnHeaderCreationService(
                mock(BillingONCHeader1Dao.class), mock(ProviderDao.class), demographics,
                mock(BillingServiceDao.class), mock(GstControlDao.class), mock(BillingPercLimitDao.class)));
        BatchBillingDAO batch = mock(BatchBillingDAO.class);
        when(batch.findForUpdate(43, "K005A")).thenReturn(List.of(new BatchBilling()));
        BatchBillingSubmissionService service = proxy(
                new BatchBillingSubmissionService(headers, batch, mock(BillingONItemDao.class)));

        assertThatThrownBy(() -> service.submitAll(List.of(new BatchBillingRow("K005A", "401", 43, "999999")),
                "clinic-a", new Date(), "999998"))
                .isInstanceOfSatisfying(BatchRefusedException.class, refused -> {
                    assertThat(refused.reason()).isEqualTo(Reason.PATIENT_NOT_FOUND);
                    assertThat(refused.rowNumbers()).containsExactly(1);
                });
        verify(batch, never()).merge(any());
    }

    @Test
    void shouldNameTheRow_whenItsEntryIsGone() {
        BillingOnHeaderCreationService headers = proxy(new BillingOnHeaderCreationService(
                mock(BillingONCHeader1Dao.class), mock(ProviderDao.class), mock(DemographicDao.class),
                mock(BillingServiceDao.class), mock(GstControlDao.class), mock(BillingPercLimitDao.class)));
        BatchBillingDAO batch = mock(BatchBillingDAO.class);
        when(batch.findForUpdate(43, "K005A")).thenReturn(List.of());
        BatchBillingSubmissionService service = proxy(
                new BatchBillingSubmissionService(headers, batch, mock(BillingONItemDao.class)));

        assertThatThrownBy(() -> service.submitAll(List.of(new BatchBillingRow("K005A", "401", 43, "999999")),
                "clinic-a", new Date(), "999998"))
                .isInstanceOfSatisfying(BatchRefusedException.class, refused -> {
                    assertThat(refused.reason()).isEqualTo(Reason.REMOVED);
                    assertThat(refused.rowNumbers()).containsExactly(1);
                });
        verify(batch, never()).merge(any());
    }

    @Test
    void shouldNameTheRow_whenCreatingItsBillFails() {
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getDemographicById(43)).thenReturn(new Demographic());
        // The mocked DAOs cannot build a bill, so createBill throws inside the proxied header service.
        BillingOnHeaderCreationService headers = proxy(new BillingOnHeaderCreationService(
                mock(BillingONCHeader1Dao.class), mock(ProviderDao.class), demographics,
                mock(BillingServiceDao.class), mock(GstControlDao.class), mock(BillingPercLimitDao.class)));
        BatchBillingDAO batch = mock(BatchBillingDAO.class);
        when(batch.findForUpdate(43, "K005A")).thenReturn(List.of(new BatchBilling()));
        BatchBillingSubmissionService service = proxy(
                new BatchBillingSubmissionService(headers, batch, mock(BillingONItemDao.class)));

        assertThatThrownBy(() -> service.submitAll(List.of(new BatchBillingRow("K005A", "401", 43, "999999")),
                "clinic-a", new Date(), "999998"))
                .isInstanceOfSatisfying(BatchRefusedException.class, refused -> {
                    assertThat(refused.reason()).isEqualTo(Reason.NOT_BILLED);
                    assertThat(refused.rowNumbers()).containsExactly(1);
                });
        verify(batch, never()).merge(any());
    }
}
