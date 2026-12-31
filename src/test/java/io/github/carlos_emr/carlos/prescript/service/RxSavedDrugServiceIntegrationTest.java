/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final RxManager rxManager = mock(RxManager.class);
    private int drugId;

    @BeforeEach
    void prescribe() {
        drugId = prescribe(1);
    }

    private int prescribe(int position) {
        return new TransactionTemplate(transactions).execute(status -> {
            Drug drug = new Drug();
            drug.setDemographicId(PATIENT);
            drug.setProviderNo("999998");
            drug.setBrandName("FAKE long-term drug");
            drug.setSpecial("1 tab daily");
            drug.setRxDate(new Date());
            drug.setWrittenDate(new Date());
            drug.setCreateDate(new Date());
            drug.setArchived(false);
            drug.setPosition(position);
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

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldChangeOnlyTheChoice_whenADrugIsHiddenInTheChart(boolean hide) {
        Date before = drugs.find(drugId).getLastUpdateDate();
        new TransactionTemplate(transactions).executeWithoutResult(status -> entityManager
                .createQuery("update Drug set hideFromCpp = :hide, lastUpdateDate = :old where id = :id")
                .setParameter("hide", !hide).setParameter("old", new Date(1000)).setParameter("id", drugId).executeUpdate());

        service().hideFromChart(PATIENT, drugId, hide);

        Drug stored = drugs.find(drugId);
        assertThat(stored.getHideFromCpp()).isEqualTo(hide);
        assertThat(stored.getSpecial()).isEqualTo("1 tab daily");
        // An outside system that asks for what has changed since a time has to find the drug.
        assertThat(stored.getLastUpdateDate()).isAfterOrEqualTo(before);
        assertThat(stored.getRowVersion()).as("a card that prescribes it again stays valid").isZero();
    }

    @Test
    void shouldHideNothing_ofAnotherPatient() {
        RxSavedDrugService service = service();

        assertThatThrownBy(() -> service.hideFromChart(PATIENT + 1, drugId, true))
                .isInstanceOf(RxSourceVersionValidator.Conflict.class);

        assertThat(drugs.find(drugId).getHideFromCpp()).isNotEqualTo(Boolean.TRUE);
    }

    @Test
    void shouldExchangeThePlaces_ofTwoDrugs() {
        int second = prescribe(2);

        service().swapPositions(PATIENT, second, drugId);

        assertThat(List.of(drugs.find(drugId).getPosition(), drugs.find(second).getPosition())).containsExactly(2, 1);
    }

    /** Somebody else moves the second drug after it was read. */
    @Test
    void shouldMoveNeitherDrug_whenTheSecondHasLeftItsPlace() {
        int second = prescribe(2);
        DrugDao racing = mock(DrugDao.class, AdditionalAnswers.delegatesTo(drugs));
        doAnswer(read -> {
            List<Drug> pair = drugs.findSelectedForPatient(read.getArgument(0), read.getArgument(1));
            pair.forEach(entityManager::detach);
            pair.stream().filter(drug -> drug.getId() == second).forEach(drug -> drug.setPosition(5));
            return pair;
        }).when(racing).findSelectedForPatient(anyInt(), any());
        RxSavedDrugService service = service(racing);

        assertThatThrownBy(() -> service.swapPositions(PATIENT, drugId, second))
                .isInstanceOf(RxSourceVersionValidator.Conflict.class);

        verify(racing).movePosition(drugId, PATIENT, 1, 5);
        assertThat(List.of(drugs.find(drugId).getPosition(), drugs.find(second).getPosition())).containsExactly(1, 2);
    }

    private List<Integer> drugIds() {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .createQuery("select d.id from Drug d where d.demographicId = :patient order by d.id", Integer.class)
                .setParameter("patient", PATIENT).getResultList());
    }

    private RxSavedDrugService service() {
        return service(drugs);
    }

    private RxSavedDrugService service(DrugDao drugDao) {
        ProxyFactory factory = new ProxyFactory(
                new RxSavedDrugService(rxManager, mock(RxSourceVersionValidator.class), drugDao,
                        mock(CaseManagementManager.class), mock(CaseManagementNoteLinkDAO.class), mock(SecRoleDao.class)));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (RxSavedDrugService) factory.getProxy();
    }
}
