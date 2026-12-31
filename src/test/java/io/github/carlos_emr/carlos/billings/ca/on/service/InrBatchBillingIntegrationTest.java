/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.AdditionalAnswers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService.BillWriter;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/** Commits its rows, so that a rollback and two batches at the same time can be seen. */
@Tag("integration")
@Tag("billing")
@DisplayName("Billing INR rows in the database")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class InrBatchBillingIntegrationTest extends CarlosTestBase {

    // The column cannot be empty, so a row that was never billed has the day on which it was entered.
    private static final String ENTERED = "2026-01-01";

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private BillingInrDao inrRows;
    @Autowired
    private BillingDao bills;
    @Autowired
    private BillingDetailDao billLines;
    @Autowired
    private AutowireCapableBeanFactory beans;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final List<Integer> patients = new ArrayList<>();
    private final List<Integer> rows = new ArrayList<>();
    private BillWriter toBill;
    private BillWriter toClaim;

    @BeforeEach
    void setUp() {
        InrBillPersister billPersister = new InrBillPersister(bills, billLines);
        toBill = (row, day) -> billPersister.persist(row, day, "12", "REF1", "999998", "2026/4/26");
        InrClaimPersister claimPersister = new InrClaimPersister(beans.createBean(BillingOnClaimPersister.class));
        toClaim = (row, day) -> claimPersister.persist(row, day, "12", "REF1", "999998");
    }

    @AfterEach
    void removeRows() {
        inTransaction(() -> {
            for (Integer row : rows) {
                entities.createQuery("delete from ResourceStorage r where r.resourceType = 'ON_INR_BILLED_DATE_V1'"
                        + " and r.resourceName like :row").setParameter("row", "billinginr/" + row + "/%").executeUpdate();
            }
            for (String table : List.of(
                    "billing_on_item WHERE ch1_id IN (SELECT id FROM billing_on_cheader1 WHERE demographic_no IN (:patients))",
                    "billing_on_cheader1 WHERE demographic_no IN (:patients)",
                    "billingdetail WHERE billing_no IN (SELECT billing_no FROM billing WHERE demographic_no IN (:patients))",
                    "billing WHERE demographic_no IN (:patients)",
                    "billinginr WHERE demographic_no IN (:patients)",
                    "demographic WHERE demographic_no IN (:patients)")) {
                entities.createNativeQuery("DELETE FROM " + table).setParameter("patients", patients).executeUpdate();
            }
            return null;
        });
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactions).execute(status -> work.get());
    }

    private int storePatient() {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setPrefName("");
        patient.setLastName("InrBatch");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setProviderNo("");
        patient.setSex("U");
        patient.setHin("");
        patient.setVer("");
        patients.add(inTransaction(() -> {
            entities.persist(patient);
            entities.flush();
            return patient.getDemographicNo();
        }));
        return patients.getLast();
    }

    private int storeRow(int patientNo, String status, String lastBilled) {
        BillingInr row = new BillingInr();
        row.setDemographicNo(patientNo);
        row.setDemographicName("FAKE, InrBatch");
        row.setProviderNo("999998");
        row.setProviderOhipNo("000000");
        row.setProviderRmaNo("");
        row.setCreator("999998");
        row.setDiagnosticCode("427");
        row.setServiceCode("G271A");
        row.setServiceDesc("INR management");
        row.setBillingAmount("33.70");
        row.setBillingUnit("1");
        row.setStatus(status);
        row.setCreateDateTime(ConversionUtils.fromDateString(lastBilled));
        rows.add(inTransaction(() -> {
            entities.persist(row);
            entities.flush();
            return row.getId();
        }));
        return rows.getLast();
    }

    private String bill(BillWriter writer, String serviceDate, Integer... chosen) {
        return bill(inrRows, writer, serviceDate, chosen);
    }

    private String bill(BillingInrDao dao, BillWriter writer, String serviceDate, Integer... chosen) {
        return new InrBatchBillingService(dao, transactions)
                .bill(new TreeSet<>(List.of(chosen)), serviceDate, Locale.CANADA, InrRowFixture.claim(), writer);
    }

    private boolean isBilledOn(String day, int row) {
        return inTransaction(() -> inrRows.hasBilledDate(row, LocalDate.parse(day)));
    }

    private void assertStamp(int rowNo, String status, String day) {
        BillingInr row = inTransaction(() -> {
            entities.clear();
            return entities.find(BillingInr.class, rowNo);
        });
        assertThat(row.getStatus()).isEqualTo(status);
        assertThat(row.getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString(day));
    }

    private void assertBills(int expected) {
        assertThat(count("billing WHERE demographic_no IN (:patients)")).isEqualTo(expected);
        assertThat(count("billingdetail WHERE billing_no IN"
                + " (SELECT billing_no FROM billing WHERE demographic_no IN (:patients))")).isEqualTo(expected);
    }

    private void assertClaims(int expected) {
        assertThat(count("billing_on_cheader1 WHERE demographic_no IN (:patients)")).isEqualTo(expected);
        assertThat(count("billing_on_item WHERE ch1_id IN"
                + " (SELECT id FROM billing_on_cheader1 WHERE demographic_no IN (:patients))")).isEqualTo(expected);
    }

    private int count(String table) {
        return inTransaction(() -> ((Number) entities.createNativeQuery("SELECT COUNT(*) FROM " + table)
                .setParameter("patients", patients).getSingleResult()).intValue());
    }

    @Test
    void shouldBillEveryRowOnce_forOneDay() {
        int fresh = storeRow(storePatient(), "O", ENTERED);
        int lastMonth = storeRow(storePatient(), "A", "2026-03-26");

        assertThat(bill(toBill, "2026-04-26", fresh, lastMonth)).isNull();

        assertBills(2);
        assertStamp(fresh, "A", "2026-04-26");
        assertStamp(lastMonth, "A", "2026-04-26");
        assertThat(bill(toBill, "2026-04-26", fresh, lastMonth)).startsWith("2 of the 2 selected INR rows");
        assertBills(2);
    }

    @Test
    void shouldBillNone_whenOneIsBilledAlready() {
        int fresh = storeRow(storePatient(), "O", ENTERED);
        int billed = storeRow(storePatient(), "A", "2026-04-26");

        assertThat(bill(toBill, "2026-04-26", fresh, billed)).startsWith("1 of the 2 selected INR rows");

        assertBills(0);
        assertStamp(fresh, "O", ENTERED);
    }

    @ParameterizedTest(name = "first as a claim: {0}")
    @ValueSource(booleans = {true, false})
    void shouldRememberEveryBilledDay_afterLaterOnes(boolean claimFirst) {
        int row = storeRow(storePatient(), "A", "2026-09-07");
        BillWriter first = claimFirst ? toClaim : toBill;
        BillWriter second = claimFirst ? toBill : toClaim;

        assertThat(bill(first, "2026-10-7", row)).isNull();
        assertThat(bill(second, "2026-11-07", row)).isNull();

        assertThat(bill(second, "2026-10-07", row)).startsWith("1 of the 1 selected INR rows");
        assertThat(bill(first, "2026-9-7", row)).startsWith("1 of the 1 selected INR rows");
        assertBills(1);
        assertClaims(1);
        assertStamp(row, "A", "2026-11-07");
    }

    @Test
    void shouldBillTheOtherRow_whenAPatientHasTwo() {
        int patientNo = storePatient();
        int first = storeRow(patientNo, "O", ENTERED);
        int second = storeRow(patientNo, "O", ENTERED);
        bill(toClaim, "2026-10-07", first);

        assertThat(bill(toBill, "2026-10-07", second)).isNull();
        assertThat(bill(toBill, "2026-10-06", second)).as("an earlier day of the same month").isNull();

        assertClaims(1);
        assertBills(2);
        assertThat(isBilledOn("2026-10-06", first)).isFalse();
    }

    @ParameterizedTest(name = "as claims: {0}")
    @ValueSource(booleans = {true, false})
    void shouldLeaveNothingBehind_whenALaterBillFails(boolean claims) {
        int first = storeRow(storePatient(), "A", "2026-03-26");
        int second = storeRow(storePatient(), "O", ENTERED);
        BillWriter writer = claims ? toClaim : toBill;

        assertThatThrownBy(() -> bill((row, day) -> {
            writer.bill(row, day);
            if (row.billing().getId() == second) {
                throw new IllegalStateException("no space");
            }
        }, "2026-04-26", first, second)).hasMessage("no space");

        assertBills(0);
        assertClaims(0);
        assertThat(isBilledOn("2026-03-26", first)).isFalse();
        assertThat(isBilledOn("2026-04-26", first)).isFalse();
        assertStamp(first, "A", "2026-03-26");
        assertStamp(second, "O", ENTERED);
        assertThat(bill(writer, "2026-04-26", first, second)).as("a second attempt").isNull();
    }

    @Test
    void shouldWaitForTheOtherBatch_whenItHasTheSameRow() throws Exception {
        int row = storeRow(storePatient(), "A", "2026-10-07");
        CountDownLatch firstIsBilling = new CountDownLatch(1);
        CountDownLatch firstMayGoOn = new CountDownLatch(1);
        CountDownLatch secondWantsTheRow = new CountDownLatch(1);
        BillingInrDao watched = mock(BillingInrDao.class, AdditionalAnswers.delegatesTo(inrRows));
        doAnswer(call -> {
            secondWantsTheRow.countDown();
            return inrRows.findForUpdate(row);
        }).when(watched).findForUpdate(row);

        try (ExecutorService users = Executors.newFixedThreadPool(2)) {
            Future<String> first = users.submit(() -> bill((billed, day) -> {
                firstIsBilling.countDown();
                await(firstMayGoOn);
            }, "2026-11-07", row));
            try {
                await(firstIsBilling);
                Future<String> second = users.submit(() -> bill(watched, (billed, day) -> {
                    throw new AssertionError("billed a second time for the same day");
                }, "2026-10-07", row));
                await(secondWantsTheRow);
                assertThatThrownBy(() -> second.get(150, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);

                firstMayGoOn.countDown();

                assertThat(first.get(20, TimeUnit.SECONDS)).isNull();
                assertThat(second.get(20, TimeUnit.SECONDS)).startsWith("1 of the 1 selected INR rows");
            } finally {
                firstMayGoOn.countDown();
            }
        }
        assertThat(isBilledOn("2026-10-07", row)).isTrue();
        assertThat(isBilledOn("2026-11-07", row)).isTrue();
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).as("the other batch has come so far").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
