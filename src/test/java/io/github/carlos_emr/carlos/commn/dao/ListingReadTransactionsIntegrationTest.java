/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.daos.security.SecuserroleDaoImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Tag("dao")
class ListingReadTransactionsIntegrationTest extends CarlosTestBase {
    @Autowired private PlatformTransactionManager transactions;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldOnlyJoinExistingTransactions_forTheSixListingReads() throws NoSuchMethodException {
        var attributes = new AnnotationTransactionAttributeSource();
        var reads = List.of(
                SecObjPrivilegeDaoImpl.class.getMethod("findByObjectNames", Collection.class),
                SecuserroleDaoImpl.class.getMethod("findActiveByProviderNo", Object.class),
                PatientLabRoutingDaoImpl.class.getMethod("findByLabNoAndLabType", int.class, String.class),
                PropertyDaoImpl.class.getMethod("checkByName", String.class),
                AppointmentStatusDaoImpl.class.getMethod("findAll"),
                AppointmentStatusDaoImpl.class.getMethod("findActive"));
        for (var read : reads) {
            var definition = attributes.getTransactionAttribute(read, read.getDeclaringClass());
            assertThat(definition).as(read.getName()).isNotNull();
            var call = new TransactionTemplate(transactions, definition);
            call.executeWithoutResult(status -> {
                assertThat(status.isNewTransaction()).isFalse();
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            });
            new TransactionTemplate(transactions).executeWithoutResult(outer ->
                    call.executeWithoutResult(status -> {
                        assertThat(status.isNewTransaction()).isFalse();
                        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                    }));
        }
    }
}
