/* Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test.support;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** Gives a service that a test has built the transactions it declares, as Spring does with its proxy. */
public final class ServiceTransactions {

    private ServiceTransactions() {
    }

    /**
     * @param transactions the real ones of a database, or a manager that only counts how they end
     */
    public static <T> T withTransactions(T service, PlatformTransactionManager transactions) {
        ProxyFactory factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        @SuppressWarnings("unchecked") // The proxy is a subclass of the service.
        T proxy = (T) factory.getProxy();
        return proxy;
    }
}
