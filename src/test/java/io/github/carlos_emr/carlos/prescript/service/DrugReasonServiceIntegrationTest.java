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
package io.github.carlos_emr.carlos.prescript.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** Outside the transaction of the test, so that the service commits or rolls back itself. */
@DisplayName("The reasons for a drug in the database")
@Tag("integration")
@Tag("prescription")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DrugReasonServiceIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 990_083;

    @Autowired
    private DrugDao drugs;
    @Autowired
    private DrugReasonDao reasons;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "testPersistenceUnit")
    private EntityManager entityManager;

    private int drugId;

    @BeforeEach
    void prescribe() {
        drugId = new TransactionTemplate(transactions).execute(status -> {
            Drug drug = new Drug();
            drug.setDemographicId(PATIENT);
            drug.setProviderNo("999998");
            drug.setBrandName("FAKE drug with a reason");
            drug.setRxDate(new Date());
            drug.setWrittenDate(new Date());
            drug.setCreateDate(new Date());
            drug.setArchived(false);
            entityManager.persist(drug);
            return drug.getId();
        });
    }

    @AfterEach
    void remove() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createQuery("delete from DrugReason where demographicNo = :patient").setParameter("patient", PATIENT).executeUpdate();
            entityManager.createQuery("delete from Drug where demographicId = :patient").setParameter("patient", PATIENT).executeUpdate();
        });
    }

    @Test
    void shouldStoreAReasonOnce_forEachActiveCode() {
        DrugReasonService service = service(reasons);

        Optional<Integer> first = service.add(reason("250"));

        assertThat(first).isPresent();
        assertThat(service.add(reason("250"))).isEmpty();
        assertThat(service.add(reason("401"))).isPresent();
        assertThat(stored()).extracting(DrugReason::getCode).containsExactly("250", "401");
        assertThat(service.find(first.get())).map(DrugReason::getComments).contains("FAKE comment");
    }

    @Test
    void shouldKeepTheFirstExplanation_whenAReasonIsArchivedTwice() {
        DrugReasonService service = service(reasons);
        int reason = service.add(reason("250")).orElseThrow();

        assertThat(service.archive(reason, "entered in error")).isTrue();
        assertThat(service.archive(reason, "another word")).isFalse();
        assertThat(service.archive(reason + 1000, "no such reason")).isFalse();

        assertThat(stored()).singleElement().satisfies(archived -> {
            assertThat(archived.getArchivedFlag()).isTrue();
            assertThat(archived.getArchivedReason()).isEqualTo("entered in error");
            assertThat(archived.getComments()).isEqualTo("FAKE comment");
        });
        assertThat(service.add(reason("250"))).as("an archived code can be filed again").isPresent();
    }

    @Test
    void shouldStoreNothing_whenTheTransactionFails() {
        DrugReasonDao failing = passedOn(reasons);
        doAnswer(call -> {
            reasons.persist(call.getArgument(0));
            throw new IllegalStateException("FAKE failure after the insert");
        }).when(failing).persist(any(DrugReason.class));
        DrugReasonService service = service(failing);
        DrugReason reason = reason("250");

        assertThatThrownBy(() -> service.add(reason)).isInstanceOf(IllegalStateException.class);

        assertThat(stored()).isEmpty();
    }

    /** The second request of a double click waits for the first one and finds its reason. */
    @Test
    void shouldStoreOneReason_whenTwoRequestsArriveTogether() throws Exception {
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        DrugReasonDao slow = passedOn(reasons);
        doAnswer(call -> {
            reasons.persist(call.getArgument(0));
            inserted.countDown();
            assertThat(secondStarted.await(20, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(slow).persist(any(DrugReason.class));
        DrugReasonService first = service(slow);
        DrugReasonService second = service(reasons);
        try (ExecutorService requests = Executors.newFixedThreadPool(2)) {
            Future<Optional<Integer>> firstAnswer = requests.submit(() -> first.add(reason("250")));
            assertThat(inserted.await(20, TimeUnit.SECONDS)).isTrue();
            Future<Optional<Integer>> secondAnswer = requests.submit(() -> {
                secondStarted.countDown();
                return second.add(reason("250"));
            });

            assertThat(firstAnswer.get(30, TimeUnit.SECONDS)).isPresent();
            assertThat(secondAnswer.get(30, TimeUnit.SECONDS)).isEmpty();
        }
        assertThat(stored()).hasSize(1);
    }

    private DrugReason reason(String code) {
        DrugReason reason = new DrugReason();
        reason.setDrugId(drugId);
        reason.setDemographicNo(PATIENT);
        reason.setProviderNo("999998");
        reason.setCodingSystem("icd9");
        reason.setCode(code);
        reason.setComments("FAKE comment");
        reason.setPrimaryReasonFlag(true);
        reason.setArchivedFlag(false);
        reason.setDateCoded(new Date());
        return reason;
    }

    private List<DrugReason> stored() {
        return entityManager.createQuery("from DrugReason where demographicNo = :patient order by id", DrugReason.class)
                .setParameter("patient", PATIENT).getResultList();
    }

    private static DrugReasonDao passedOn(DrugReasonDao dao) {
        return mock(DrugReasonDao.class, AdditionalAnswers.delegatesTo(dao));
    }

    private DrugReasonService service(DrugReasonDao dao) {
        ProxyFactory proxy = new ProxyFactory(new DrugReasonService(drugs, dao, mock(Icd9Dao.class)));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (DrugReasonService) proxy.getProxy();
    }
}
