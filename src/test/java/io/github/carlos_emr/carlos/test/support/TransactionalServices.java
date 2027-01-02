/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.support;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** Gives a service that a test has built itself the transactions that its annotations ask for, as Spring does in CARLOS. */
public final class TransactionalServices {

    private TransactionalServices() {
    }

    /** @return the service as other classes get it: each call of a method with {@code @Transactional} is a transaction */
    @SuppressWarnings("unchecked") // The proxy is a subclass of the class of the service.
    public static <T> T around(T service, PlatformTransactionManager transactions) {
        ProxyFactory proxy = new ProxyFactory(service);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }
}
