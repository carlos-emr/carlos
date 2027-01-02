/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.mockito.Mockito.mock;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Adjust Bill and Bill Status over the DAOs that a test has registered, with the transactions that Spring gives them.
 *
 * @since 2026-12-31
 */
public final class AdjustBillPages {

    private AdjustBillPages() {
    }

    public static PageServletFixture with(SecurityInfoManager rights, DemographicManager patients, PlatformTransactionManager transactions) {
        return PageServletFixture.with(rights, AdjustBillController.class, () -> new AdjustBillController(
                transactional(newController(AdjustBillLoader.class, rights), transactions),
                transactional(newController(AdjustBillService.class, rights, patients), transactions),
                mock(BillStatusViewModelAssembler.class)));
    }

    /** The bean as Spring hands it out, so that each public method is one transaction. */
    @SuppressWarnings("unchecked")
    static <T> T transactional(T bean, PlatformTransactionManager transactions) {
        var proxy = new ProxyFactory(bean);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }
}
