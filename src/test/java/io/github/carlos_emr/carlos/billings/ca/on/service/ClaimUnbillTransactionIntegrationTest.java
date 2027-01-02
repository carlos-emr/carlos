/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.Date;

import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The Ontario claim and its appointment change together or not at all, with real commits. */
@Tag("integration")
@Tag("billing")
@DisplayName("Taking an Ontario claim back (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ClaimUnbillTransactionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";

    @Autowired private BillingONCHeader1Dao claimHeaders;
    @Autowired private OscarAppointmentDao appointments;
    @Autowired private AppointmentArchiveDao archive;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private final BillingCorrectionRecordService claims = mock(BillingCorrectionRecordService.class);
    private JdbcTemplate committed;
    private int appointment;
    private int claimId;

    @BeforeEach
    void storeABilledAppointment() {
        committed = new JdbcTemplate(dataSource);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Appointment visit = new Appointment();
            visit.setDemographicNo(985562);
            visit.setProviderNo(PROVIDER);
            visit.setAppointmentDate(new Date());
            visit.setStartTime(new Date());
            visit.setEndTime(new Date());
            visit.setName("FAKE, UNBILL");
            visit.setStatus("BS");
            visit.setLastUpdateUser("previous");
            entityManager.persist(visit);
            appointment = visit.getId();

            BillingONCHeader1 claim = new BillingONCHeader1();
            claim.setHeaderId(0);
            claim.setDemographicNo(985562);
            claim.setProviderNo(PROVIDER);
            claim.setAppointmentNo(appointment);
            claim.setBillingDate(new Date());
            claim.setStatus("O");
            entityManager.persist(claim);
            claimId = claim.getId();
        });
    }

    private void stubClaimDeletion() {
        when(claims.unbillAppointmentClaims(appointment, PROVIDER)).thenAnswer(call -> {
            BillingONCHeader1 locked = claimHeaders.findForUpdate(claimId);
            locked.setStatus("D");
            claimHeaders.merge(locked);
            entityManager.flush();
            return UnbillOutcome.DELETED;
        });
    }

    @AfterEach
    void removeThem() {
        committed.update("delete from billing_on_cheader1 where id=?", claimId);
        committed.update("delete from appointmentArchive where appointment_no=?", appointment);
        committed.update("delete from appointment where appointment_no=?", appointment);
    }

    /** The service as Spring hands it out, with its transactions. */
    private ClaimUnbillService service(AppointmentArchiveDao appointmentArchive) {
        ProxyFactory factory = new ProxyFactory(new ClaimUnbillService(claims,
                appointments, appointmentArchive));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ClaimUnbillService) factory.getProxy();
    }

    private String statusOfTheClaim() {
        return committed.queryForObject("select status from billing_on_cheader1 where id=?", String.class, claimId);
    }

    private String statusOfTheAppointment() {
        return committed.queryForObject("select status from appointment where appointment_no=?", String.class, appointment);
    }

    @Test
    void shouldDeleteTheClaimAndReopenTheAppointment_whenItWasNotSent() {
        stubClaimDeletion();
        assertThat(service(archive).unbillAppointment(appointment, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

        assertThat(statusOfTheClaim()).isEqualTo("D");
        assertThat(statusOfTheAppointment()).isEqualTo("PS");
        assertThat(committed.queryForObject("select lastUpdateUser from appointment where appointment_no=?", String.class,
                appointment)).isEqualTo(PROVIDER);
        assertThat(committed.queryForObject("select status from appointmentArchive where appointment_no=?", String.class,
                appointment)).isEqualTo("BS");
    }

    @Test
    void shouldKeepTheClaim_whenTheAppointmentCannotBeReopened() {
        stubClaimDeletion();
        AppointmentArchiveDao failing = mock(AppointmentArchiveDao.class);
        doThrow(new IllegalStateException("FAKE failure")).when(failing).archiveAppointment(any());
        ClaimUnbillService service = service(failing);

        assertThatThrownBy(() -> service.unbillAppointment(appointment, "B", PROVIDER))
                .isInstanceOf(IllegalStateException.class);

        assertThat(statusOfTheClaim()).isEqualTo("O");
        assertThat(statusOfTheAppointment()).isEqualTo("BS");
        assertThat(committed.queryForObject("select count(*) from appointmentArchive where appointment_no=?",
                Integer.class, appointment)).isZero();
    }

    @Test
    void shouldLeaveTheAppointmentBilled_whenClaimUnbillIsRefused() {
        when(claims.unbillAppointmentClaims(appointment, PROVIDER)).thenReturn(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        assertThat(service(archive).unbillAppointment(appointment, "B", PROVIDER))
                .isEqualTo(UnbillOutcome.REFUSED_BILLED_OR_SETTLED);

        assertThat(statusOfTheClaim()).isEqualTo("O");
        assertThat(statusOfTheAppointment()).isEqualTo("BS");
        assertThat(committed.queryForObject("select count(*) from appointmentArchive where appointment_no=?",
                Integer.class, appointment)).isZero();
    }
}
