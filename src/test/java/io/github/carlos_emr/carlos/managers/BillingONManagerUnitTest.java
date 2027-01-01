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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import java.util.Locale;

import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BillingONManager")
@Tag("unit")
@Tag("billing")
class BillingONManagerUnitTest extends CarlosUnitTestBase {

    private BillingONCHeader1Dao billingONCHeader1Dao;
    private BillingONManager manager;

    @BeforeEach
    void setUpBillingManager() {
        billingONCHeader1Dao = mock(BillingONCHeader1Dao.class);
        manager = new BillingONManager();
        injectDependency(manager, "billingONCHeader1Dao", billingONCHeader1Dao);
    }

    @Test
    void shouldRecordPrintedComment_whenExistingCommentIsNull() {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setComment(null);
        when(billingONCHeader1Dao.find(any())).thenReturn(header);

        manager.addPrintedBillingComment(42, Locale.CANADA);

        assertThat(header.getComment()).isNotBlank();
        assertThat(header.getComment()).doesNotStartWith("\n");
        verify(billingONCHeader1Dao).merge(header);
    }

    /** The class whose folder the file is read from has changed once; without the file every value is missing. */
    @Test
    void shouldReadTheEmailProperties_fromTheRootOfTheClassPath() {
        assertThat(BillingONManager.emailProperties)
                .containsEntry("from_address", "billing_invoice@example.com")
                .containsEntry("billing_invoice_subject", "Invoice Enclosed")
                .containsEntry("clinic_open_hour", "8AM")
                .containsEntry("clinic_close_hour", "2PM");
    }

    @ParameterizedTest
    @CsvSource({"printed,false", "printed,true", "emailed,false", "emailed,true"})
    void shouldWrapCommentUpdateInTransaction_forPrintedAndEmailedEntries(String kind, boolean failing) {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        BillingONCHeader1 header = new BillingONCHeader1();
        when(billingONCHeader1Dao.find((Object) 42)).thenReturn(header);
        if (failing) {
            doThrow(new IllegalStateException("FAKE failure")).when(billingONCHeader1Dao).merge(header);
        }
        ProxyFactory factory = new ProxyFactory(manager);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        BillingONManager proxied = (BillingONManager) factory.getProxy();

        if (failing) {
            assertThatThrownBy(() -> addComment(proxied, kind))
                    .isInstanceOf(IllegalStateException.class);
            verify(transactions).rollback(status);
            verify(transactions, never()).commit(any());
        } else {
            addComment(proxied, kind);
            verify(transactions).commit(status);
        }
        verify(transactions).getTransaction(any());
    }

    private static void addComment(BillingONManager target, String kind) {
        if ("printed".equals(kind)) {
            target.addPrintedBillingComment(42, Locale.CANADA);
        } else {
            target.addEmailedBillingComment(42, Locale.CANADA);
        }
    }
}
