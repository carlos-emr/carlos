/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimUnbillService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The BC unbill against a real database, with real commits: the lock queries, the writes the
 * commit makes from the locked rows, the locks held until then, and a refusal that writes
 * nothing (#6880).
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("billing")
@DisplayName("BC claim unbill service (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BcClaimUnbillServiceIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "999998";

    @Autowired private BillingDao billingDao;
    @Autowired @Qualifier("billingmasterDAO") private BillingmasterDAO masters;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private BcClaimUnbillService service;
    /** Reads outside any transaction, so on a connection of its own: it sees committed rows only. */
    private JdbcTemplate observer;
    private final List<Integer> invoices = new ArrayList<>();
    private final List<Integer> lines = new ArrayList<>();
    private Integer appointmentNo;

    @BeforeEach
    void createService() {
        // Built by Spring, so the @Transactional proxy and the qualified DAO are the real ones.
        service = applicationContext.getAutowireCapableBeanFactory().createBean(BcClaimUnbillService.class);
        observer = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void removeCommittedFixtures() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            for (Integer line : lines) {
                entityManager.createQuery("delete from Billingmaster b where b.billingmasterNo = :id")
                        .setParameter("id", line).executeUpdate();
            }
            for (Integer invoice : invoices) {
                entityManager.createQuery("delete from Billing b where b.id = :id")
                        .setParameter("id", invoice).executeUpdate();
            }
            if (appointmentNo != null) {
                entityManager.createQuery("delete from AppointmentArchive a where a.appointmentNo = :id")
                        .setParameter("id", appointmentNo).executeUpdate();
                entityManager.createQuery("delete from Appointment a where a.id = :id")
                        .setParameter("id", appointmentNo).executeUpdate();
            }
        });
    }

    @Test
    void shouldCommitTheDeletedInvoiceAndLines_whenNothingWasSent() {
        int invoice = invoice("O", 0);
        int open = line(invoice, "O");
        int rejected = line(invoice, "R");

        assertThat(service.unbillInvoice(invoice)).isEqualTo(Outcome.DELETED);

        assertThat(committedInvoiceStatus(invoice)).isEqualTo("D");
        assertThat(committedLineStatus(open)).isEqualTo("D");
        assertThat(committedLineStatus(rejected)).isEqualTo("D");
    }

    @Test
    void shouldCommitNothing_whenALineWasPaidWithAnExplanation() {
        int invoice = invoice("B", 0);
        int open = line(invoice, "O");
        int paid = line(invoice, "E");

        assertThat(service.unbillInvoice(invoice)).isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

        assertThat(committedInvoiceStatus(invoice)).isEqualTo("B");
        assertThat(committedLineStatus(open)).isEqualTo("O");
        assertThat(committedLineStatus(paid)).isEqualTo("E");
    }

    @Test
    void shouldHoldTheInvoiceAndLineLocks_untilTheUnbillCommits() {
        int invoice = invoice("O", 0);
        int line = line(invoice, "O");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(service.unbillInvoice(invoice)).isEqualTo(Outcome.DELETED);
            // A Teleplan submission or a remittance on another connection must wait for this one.
            assertThat(otherConnectionCanLock("billing", "billing_no", invoice)).isFalse();
            assertThat(otherConnectionCanLock("billingmaster", "billingmaster_no", line)).isFalse();
        });

        assertThat(otherConnectionCanLock("billing", "billing_no", invoice)).isTrue();
        assertThat(committedLineStatus(line)).isEqualTo("D");
    }

    @Test
    void shouldHoldTheAppointmentInvoiceAndLineLocks_untilTheAppointmentUnbillCommits() {
        appointmentNo = appointment("B");
        int invoice = invoice("O", appointmentNo);
        int line = line(invoice, "O");

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(service.unbillAppointment(appointmentNo, "B", PROVIDER)).isEqualTo(Outcome.DELETED);
            // A bill saved for the appointment, a submission or a remittance must wait for this one.
            assertThat(otherConnectionCanLock("appointment", "appointment_no", appointmentNo)).isFalse();
            assertThat(otherConnectionCanLock("billing", "billing_no", invoice)).isFalse();
            assertThat(otherConnectionCanLock("billingmaster", "billingmaster_no", line)).isFalse();
        });

        assertThat(otherConnectionCanLock("appointment", "appointment_no", appointmentNo)).isTrue();
        assertThat(otherConnectionCanLock("billingmaster", "billingmaster_no", line)).isTrue();
        assertThat(committedInvoiceStatus(invoice)).isEqualTo("D");
        assertThat(committedLineStatus(line)).isEqualTo("D");
    }

    @Test
    void shouldLeaveBillsWithoutAnAppointment_whenTheNumbersAreNotPositive() {
        // Bills made without an appointment are stored with appointment number 0, and a line can
        // be left with invoice number 0.
        int invoice = invoice("O", 0);
        int line = line(invoice, "O");
        int orphan = line(0, "O");

        assertThat(service.unbillAppointment(0, "B", PROVIDER)).isEqualTo(Outcome.NOT_FOUND);
        assertThat(service.unbillAppointment(-1, "B", PROVIDER)).isEqualTo(Outcome.NOT_FOUND);
        assertThat(service.unbillInvoice(0)).isEqualTo(Outcome.NOT_FOUND);

        assertThat(committedInvoiceStatus(invoice)).isEqualTo("O");
        assertThat(committedLineStatus(line)).isEqualTo("O");
        assertThat(committedLineStatus(orphan)).isEqualTo("O");
    }

    @Test
    void shouldCommitEveryInvoiceAndReopenTheAppointment_whenNothingWasSent() {
        appointmentNo = appointment("BS");
        int open = invoice("O", appointmentNo);
        int openLine = line(open, "O");
        int deleted = invoice("D", appointmentNo);
        int deletedLine = line(deleted, "D");

        assertThat(service.unbillAppointment(appointmentNo, "B", PROVIDER)).isEqualTo(Outcome.DELETED);

        assertThat(committedInvoiceStatus(open)).isEqualTo("D");
        assertThat(committedInvoiceStatus(deleted)).isEqualTo("D");
        assertThat(committedLineStatus(openLine)).isEqualTo("D");
        assertThat(committedLineStatus(deletedLine)).isEqualTo("D");
        // Reopened from the stored "BS", not the posted "B".
        assertThat(observer.queryForObject("select status from appointment where appointment_no=?",
                String.class, appointmentNo)).isEqualTo("PS");
        assertThat(observer.queryForObject("select lastUpdateUser from appointment where appointment_no=?",
                String.class, appointmentNo)).isEqualTo(PROVIDER);
        assertThat(observer.queryForObject("select status from appointmentArchive where appointment_no=?",
                String.class, appointmentNo)).isEqualTo("BS");
    }

    @Test
    void shouldLeaveTheAppointmentBilled_whenALineIsHeldByMsp() {
        appointmentNo = appointment("B");
        int invoice = invoice("O", appointmentNo);
        int held = line(invoice, "Z");

        assertThat(service.unbillAppointment(appointmentNo, "B", PROVIDER))
                .isEqualTo(Outcome.REFUSED_SUBMITTED_OR_SETTLED);

        assertThat(committedInvoiceStatus(invoice)).isEqualTo("O");
        assertThat(committedLineStatus(held)).isEqualTo("Z");
        assertThat(observer.queryForObject("select status from appointment where appointment_no=?",
                String.class, appointmentNo)).isEqualTo("B");
        assertThat(observer.queryForObject("select count(*) from appointmentArchive where appointment_no=?",
                Integer.class, appointmentNo)).isZero();
    }

    @Test
    void shouldRequireTheCallersTransaction_forTheLockQueries() {
        int invoice = invoice("O", 0);
        line(invoice, "O");

        // A lock taken in a transaction of its own would be released before the caller's write.
        assertThatThrownBy(() -> masters.lockClaimLines(invoice))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> billingDao.findForUpdateByAppointmentNo(0))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    private int invoice(String status, int appointment) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Billing bill = new Billing();
            bill.setStatus(status);
            bill.setProviderNo(PROVIDER);
            bill.setAppointmentNo(appointment);
            entityManager.persist(bill);
            invoices.add(bill.getId());
            return bill.getId();
        });
    }

    private int line(int invoice, String status) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Billingmaster master = new Billingmaster();
            master.setBillingNo(invoice);
            master.setBillingstatus(status);
            entityManager.persist(master);
            lines.add(master.getBillingmasterNo());
            return master.getBillingmasterNo();
        });
    }

    private int appointment(String status) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Appointment visit = new Appointment();
            visit.setDemographicNo(985561);
            visit.setProviderNo(PROVIDER);
            visit.setAppointmentDate(new Date());
            visit.setStartTime(new Date());
            visit.setEndTime(new Date());
            visit.setName("FAKE, UNBILL");
            visit.setStatus(status);
            visit.setLastUpdateUser("previous");
            entityManager.persist(visit);
            return visit.getId();
        });
    }

    private String committedInvoiceStatus(int invoice) {
        return observer.queryForObject("select status from billing where billing_no=?", String.class, invoice);
    }

    private String committedLineStatus(int line) {
        return observer.queryForObject("select billingstatus from billingmaster where billingmaster_no=?",
                String.class, line);
    }

    private boolean otherConnectionCanLock(String table, String key, int id) {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(
                     "select " + key + " from " + table + " where " + key + "=? for update skip locked")) {
            connection.setAutoCommit(false);
            statement.setInt(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next();
            } finally {
                connection.rollback();
            }
        } catch (java.sql.SQLException failure) {
            throw new AssertionError(failure);
        }
    }
}
