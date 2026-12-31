/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceSpecialistsDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;
import io.github.carlos_emr.carlos.commn.model.ServiceSpecialistsPK;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.ConsultationManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/** A change of the consultation directory is stored whole or not at all. The FAKE service has the specialist 9000. */
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConsultationDirectoryPersisterIntegrationTest extends CarlosTestBase {

    @Autowired
    private ConsultationDirectoryPersister directory;
    @Autowired
    private ConsultationServiceDao services;
    @Autowired
    private ServiceSpecialistsDao assignments;
    @Autowired
    private InstitutionDao institutions;
    @Autowired
    private PropertyDao properties;
    @Autowired
    private PlatformTransactionManager transactions;

    private final ExecutorService administrators = Executors.newFixedThreadPool(2);
    private int service;

    @BeforeEach
    void storeAService() {
        ConsultationServices stored = new ConsultationServices();
        stored.setServiceDesc("FAKE Cardiology");
        stored.setActive(ConsultationServiceDao.ACTIVE);
        directory.add(stored, null);
        service = stored.getId();
        assertThat(directory.assign(service, List.of(9000))).isTrue();
    }

    @AfterEach
    void removeTheService() {
        administrators.shutdownNow();
        directory.assign(service, List.of());
        new TransactionTemplate(transactions).executeWithoutResult(status -> services.remove(service));
    }

    private List<Integer> specialists() {
        return assignments.findByServiceId(service).stream().map(assignment -> assignment.getId().getSpecId()).toList();
    }

    @Test
    void shouldHaveExactlyTheNewSpecialists_afterTheChange() {
        directory.assign(service, List.of(9002, 9000, 9002));
        assertThat(specialists()).containsExactlyInAnyOrder(9000, 9002);

        directory.assign(service, List.of(9001));
        assertThat(specialists()).containsExactly(9001);
    }

    @Test
    void shouldKeepTheSpecialists_whenOneOfTheNewOnesCannotBeStored() {
        assertThatThrownBy(() -> directory.assign(service, Arrays.asList(9001, null))).isInstanceOf(RuntimeException.class);

        assertThat(specialists()).containsExactly(9000);
    }

    /** The second administrator starts while the first has added 9001 and has not committed it yet. */
    @Test
    void shouldHaveTheSpecialistsOfTheLastChange_whenTwoOverlap() throws Exception {
        CountDownLatch added = new CountDownLatch(1);
        CountDownLatch secondIsDone = new CountDownLatch(1);
        Future<?> first = administrators.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            services.findForUpdate(service);
            ServiceSpecialists assignment = new ServiceSpecialists();
            assignment.setId(new ServiceSpecialistsPK(service, 9001));
            assignments.persist(assignment);
            added.countDown();
            waitFor(secondIsDone, 500);
        }));
        assertThat(added.await(20, TimeUnit.SECONDS)).isTrue();
        Future<?> second = administrators.submit(() -> {
            directory.assign(service, List.of(9002));
            secondIsDone.countDown();
        });
        first.get(20, TimeUnit.SECONDS);
        second.get(20, TimeUnit.SECONDS);

        assertThat(specialists()).containsExactly(9002);
    }

    private static void waitFor(CountDownLatch event, long milliseconds) {
        try {
            event.await(milliseconds, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void shouldTakeTheServiceOutOfUse_andKeepItsSpecialists() {
        directory.withdrawServices(List.of(service, Integer.MAX_VALUE));

        assertThat(services.find(service).getActive()).isEqualTo(ConsultationServiceDao.INACTIVE);
        assertThat(specialists()).containsExactly(9000);
    }

    @Test
    void shouldKeepTheInstitution_whenItsDeletionCannotBeLogged() {
        Institution institution = new Institution();
        institution.setName("FAKE Institution");
        directory.add(institution, null);
        try {
            assertThatThrownBy(() -> directory.deleteInstitutions(null, List.of(institution.getId())))
                    .isInstanceOf(NullPointerException.class);

            assertThat(institutions.find(institution.getId())).isNotNull();
        } finally {
            new TransactionTemplate(transactions).executeWithoutResult(status -> institutions.remove(institution.getId()));
        }
    }

    @Test
    void shouldKeepTheSwitches_whenTheReferringDoctorCannotBeStored() {
        ConsultationServiceDao failing = mock(ConsultationServiceDao.class);
        doThrow(new IllegalStateException("FAKE")).when(failing).merge(any());
        ConsultationManagerImpl consultations = new ConsultationManagerImpl();
        ReflectionTestUtils.setField(consultations, "propertyDao", properties);
        ReflectionTestUtils.setField(consultations, "serviceDao", failing);
        ProxyFactory proxy = new ProxyFactory(consultations);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        int before = properties.findByName(ConsultationManager.CON_REQUEST_ENABLED).size();

        assertThatThrownBy(() -> ((ConsultationManager) proxy.getProxy()).enableConsultRequestResponse(true, true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(properties.findByName(ConsultationManager.CON_REQUEST_ENABLED)).hasSize(before);
    }
}
