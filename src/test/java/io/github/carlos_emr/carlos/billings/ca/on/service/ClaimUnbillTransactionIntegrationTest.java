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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The bill and its appointment change together or not at all, with real commits. */
@Tag("integration")
@Tag("billing")
@DisplayName("Taking an Ontario bill back (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ClaimUnbillTransactionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";

    @Autowired private BillingDao bills;
    @Autowired private OscarAppointmentDao appointments;
    @Autowired private AppointmentArchiveDao archive;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private final BillingCorrectionRecordService claims = mock(BillingCorrectionRecordService.class);
    private JdbcTemplate committed;
    private String configured;
    private int appointment;
    private int bill;

    @BeforeEach
    void storeABilledAppointment() {
        configured = CarlosProperties.getInstance().getProperty("isNewONbilling");
        CarlosProperties.getInstance().setProperty("isNewONbilling", "false");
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
            Billing billed = new Billing();
            billed.setStatus("O");
            billed.setProviderNo(PROVIDER);
            billed.setAppointmentNo(appointment);
            entityManager.persist(billed);
            bill = billed.getId();
        });
    }

    @AfterEach
    void removeThem() {
        if (configured == null) {
            CarlosProperties.getInstance().remove("isNewONbilling");
        } else {
            CarlosProperties.getInstance().setProperty("isNewONbilling", configured);
        }
        committed.update("delete from billing where billing_no=?", bill);
        committed.update("delete from appointmentArchive where appointment_no=?", appointment);
        committed.update("delete from appointment where appointment_no=?", appointment);
    }

    /** The service as Spring hands it out, with its transactions. */
    private ClaimUnbillService service(AppointmentArchiveDao appointmentArchive) {
        ProxyFactory factory = new ProxyFactory(new ClaimUnbillService(claims, bills,
                appointments, appointmentArchive));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (ClaimUnbillService) factory.getProxy();
    }

    private String statusOfTheBill() {
        return committed.queryForObject("select status from billing where billing_no=?", String.class, bill);
    }

    private String statusOfTheAppointment() {
        return committed.queryForObject("select status from appointment where appointment_no=?", String.class, appointment);
    }

    @Test
    void shouldDeleteTheBillAndReopenTheAppointment_whenItWasNotSent() {
        assertThat(service(archive).unbillAppointment(appointment, "B", PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

        assertThat(statusOfTheBill()).isEqualTo("D");
        assertThat(statusOfTheAppointment()).isEqualTo("PS");
        assertThat(committed.queryForObject("select lastUpdateUser from appointment where appointment_no=?", String.class,
                appointment)).isEqualTo(PROVIDER);
        assertThat(committed.queryForObject("select status from appointmentArchive where appointment_no=?", String.class,
                appointment)).isEqualTo("BS");
    }

    @Test
    void shouldKeepTheBill_whenTheAppointmentCannotBeReopened() {
        AppointmentArchiveDao failing = mock(AppointmentArchiveDao.class);
        doThrow(new IllegalStateException("FAKE failure")).when(failing).archiveAppointment(any());
        ClaimUnbillService service = service(failing);

        assertThatThrownBy(() -> service.unbillAppointment(appointment, "B", PROVIDER))
                .isInstanceOf(IllegalStateException.class);

        assertThat(statusOfTheBill()).isEqualTo("O");
        assertThat(statusOfTheAppointment()).isEqualTo("BS");
    }

    @Test
    @DisplayName("should leave the older bill of a patient, when the claim of another one with the same number is taken back")
    void shouldLeaveTheOlderBill_whenTheClaimWithItsNumberIsTakenBack() {
        when(claims.unbillClaimOfPatient(bill, 985_563, PROVIDER)).thenReturn(UnbillOutcome.DELETED);

        assertThat(service(archive).unbill(bill, 985_563, PROVIDER)).isEqualTo(UnbillOutcome.DELETED);

        assertThat(statusOfTheBill()).isEqualTo("O");
        assertThat(statusOfTheAppointment()).isEqualTo("BS");
    }
}
