/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Outside the transaction of the test, so that the service commits or rolls back itself. */
@DisplayName("A saved drug in the database")
@Tag("integration")
@Tag("prescription")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RxSavedDrugServiceIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 990_081;

    @Autowired
    private DrugDao drugs;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "testPersistenceUnit")
    private EntityManager entityManager;

    private final RxManager rxManager = mock(RxManager.class);
    private int drugId;

    @BeforeEach
    void prescribe() {
        drugId = new TransactionTemplate(transactions).execute(status -> {
            Drug drug = new Drug();
            drug.setDemographicId(PATIENT);
            drug.setProviderNo("999998");
            drug.setBrandName("FAKE long-term drug");
            drug.setSpecial("1 tab daily");
            drug.setRxDate(new Date());
            drug.setWrittenDate(new Date());
            drug.setCreateDate(new Date());
            drug.setArchived(false);
            entityManager.persist(drug);
            return drug.getId();
        });
    }

    @AfterEach
    void removeDrugs() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager
                .createQuery("delete from Drug where demographicId = :patient").setParameter("patient", PATIENT).executeUpdate());
    }

    @Test
    void shouldKeepOnlyTheOriginal_whenItCannotBeArchived() {
        when(rxManager.archiveDrug(any(), anyInt(), anyInt(), anyString(), any())).thenAnswer(archive -> {
            assertThat(drugIds()).as("the copy is written first").hasSize(2);
            return false;
        });

        assertThatThrownBy(() -> service().changeLongTerm(mock(LoggedInInfo.class), PATIENT, drugId, null, true))
                .isInstanceOf(RxSavedDrugService.NotSavedException.class);

        assertThat(drugIds()).containsExactly(drugId);
    }

    @Test
    void shouldKeepOnlyTheOriginal_whenSomebodyElseHasChangedIt() {
        when(rxManager.archiveDrug(any(), anyInt(), anyInt(), anyString(), any()))
                .thenThrow(new RxSourceVersionValidator.Conflict());

        assertThatThrownBy(() -> service().changeLongTerm(mock(LoggedInInfo.class), PATIENT, drugId, null, true))
                .isInstanceOf(RxSourceVersionValidator.Conflict.class);

        assertThat(drugIds()).containsExactly(drugId);
    }

    private List<Integer> drugIds() {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .createQuery("select d.id from Drug d where d.demographicId = :patient order by d.id", Integer.class)
                .setParameter("patient", PATIENT).getResultList());
    }

    private RxSavedDrugService service() {
        ProxyFactory factory = new ProxyFactory(
                new RxSavedDrugService(rxManager, mock(RxSourceVersionValidator.class), drugs));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (RxSavedDrugService) factory.getProxy();
    }
}
