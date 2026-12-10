/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.dao.GstControlDao;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs the batch submission through real transactional proxies and the real transaction manager. A row
 * failure must come back as data: a {@code BillingValidationException} thrown through the header service's
 * proxy would mark the shared transaction rollback-only and the commit would fail with
 * {@code UnexpectedRollbackException}.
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
    void shouldReturnRowFailures_whenPatientRecordIsMissingUnderRealTransaction() {
        DemographicDao demographics = mock(DemographicDao.class); // getDemographicById(43) -> null
        BillingOnHeaderCreationService headers = proxy(new BillingOnHeaderCreationService(
                mock(BillingONCHeader1Dao.class), mock(ProviderDao.class), demographics,
                mock(BillingServiceDao.class), mock(GstControlDao.class), mock(BillingPercLimitDao.class)));
        BatchBillingDAO batch = mock(BatchBillingDAO.class);
        when(batch.findForUpdate(43, "K005A")).thenReturn(List.of(new BatchBilling()));
        BatchBillingSubmissionService service = proxy(
                new BatchBillingSubmissionService(headers, batch, mock(BillingONItemDao.class)));

        BatchBillingSubmissionService.SubmitResult result = service.submitAll(
                List.of(new BatchBillingSubmissionService.Row("K005A", "401", 43, "999999")),
                "clinic-a", new Date(), "999998");

        assertThat(result.submittedCount()).isZero();
        assertThat(result.failures()).extracting(BatchBillingSubmissionService.RowFailure::rowIndex)
                .containsExactly(0);
        verify(batch, never()).merge(any());
    }
}
