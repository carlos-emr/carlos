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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONDiskName;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao.ClaimDiskLink;
import io.github.carlos_emr.carlos.commn.model.BillingItemsNotLoadedException;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.RaDetail;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.DateRange;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link BillingONCHeader1Dao} query methods.
 *
 * <p>Validates JPQL/HQL queries and native SQL for Ontario billing header data.
 * Covers invoice lookups, date range queries, billing count aggregation, and
 * cross-entity joins with {@link BillingONItem}. Critical for Hibernate 6
 * migration due to native SQL usage and aggregate return types.</p>
 *
 * <p>Methods requiring {@code BillingONPayment}, {@code RaDetail},
 * {@code BillingService}, or {@code GstControl} entities are documented
 * but not tested here due to test infrastructure limitations.</p>
 *
 * @since 2026-03-04
 * @see BillingONCHeader1Dao
 * @see BillingONCHeader1DaoImpl
 */
@DisplayName("BillingONCHeader1Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("billing")
@Transactional
public class BillingONCHeader1DaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingONCHeader1Dao billingONCHeader1Dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";
    private static final int DEMO_NO = 100;
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yyyy-MM-dd");

    private Date today;
    private Date yesterday;
    private Date lastWeek;
    private Date nextWeek;

    @BeforeEach
    void setUp() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        today = cal.getTime();

        cal.add(Calendar.DAY_OF_MONTH, -1);
        yesterday = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, -7);
        lastWeek = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 7);
        nextWeek = cal.getTime();
    }

    private BillingONCHeader1 createHeader(int demoNo, String providerNo, String status, Date billingDate) {
        BillingONCHeader1 h = new BillingONCHeader1();
        h.setHeaderId(0);
        h.setDemographicNo(demoNo);
        h.setProviderNo(providerNo);
        h.setStatus(status);
        h.setBillingDate(billingDate);
        h.setBillingTime(billingDate);
        h.setPayProgram("HCP");
        h.setVisitType("00");
        h.setTotal(new BigDecimal("50.00"));
        h.setPaid(new BigDecimal("0.00"));
        h.setApptProviderNo(providerNo);
        h.setCreator("testuser");
        h.setAppointmentNo(0);
        h.setFaciltyNum("0001");
        return h;
    }

    private BillingONCHeader1 createAndPersist(int demoNo, String providerNo, String status, Date billingDate) {
        BillingONCHeader1 h = createHeader(demoNo, providerNo, status, billingDate);
        entityManager.persist(h);
        entityManager.flush();
        return h;
    }

    private BillingONItem createItem(Integer ch1Id, String serviceCode, String dx, Date serviceDate) {
        BillingONItem item = new BillingONItem();
        item.setCh1Id(ch1Id);
        item.setServiceCode(serviceCode);
        item.setFee("50.00");
        item.setServiceCount("1");
        item.setServiceDate(serviceDate);
        item.setDx(dx);
        item.setDx1("");
        item.setDx2("");
        item.setStatus("O");
        return item;
    }

    private BillingONItem createAndPersistItem(Integer ch1Id, String serviceCode, String dx, Date serviceDate) {
        BillingONItem item = createItem(ch1Id, serviceCode, dx, serviceDate);
        entityManager.persist(item);
        entityManager.flush();
        return item;
    }

    @Test
    void shouldFindOnlyOriginalClaimsRefiledOnAnotherDisk_whenProviderOrEligibilityChanged() {
        int originalDisk = 67100;
        BillingONHeader anotherOriginalMember = new BillingONHeader();
        anotherOriginalMember.setDiskId(originalDisk);
        entityManager.persist(anotherOriginalMember);
        BillingONDiskName laterDisk = new BillingONDiskName();
        laterDisk.setOhipFilename("HZ999999.002");
        laterDisk.setTimestamp(today);
        entityManager.persist(laterDisk);
        BillingONHeader laterBatch = new BillingONHeader();
        laterBatch.setDiskId(laterDisk.getId());
        entityManager.persist(laterBatch);
        BillingONHeader danglingBatch = new BillingONHeader();
        danglingBatch.setDiskId(67101);
        entityManager.persist(danglingBatch);
        BillingONHeader disklessBatch = new BillingONHeader();
        disklessBatch.setDiskId(0);
        entityManager.persist(disklessBatch);

        BillingONCHeader1 sameDisk = createAndPersist(DEMO_NO, "999002", "B", today);
        sameDisk.setHeaderId(anotherOriginalMember.getId());
        BillingONCHeader1 settled = createAndPersist(DEMO_NO, "999003", "S", today);
        settled.setHeaderId(laterBatch.getId());
        BillingONCHeader1 future = createAndPersist(DEMO_NO, PROVIDER_NO, "B", nextWeek);
        future.setHeaderId(laterBatch.getId());
        BillingONCHeader1 unrelated = createAndPersist(DEMO_NO, "999003", "S", today);
        unrelated.setHeaderId(laterBatch.getId());
        BillingONCHeader1 legacyZero = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        BillingONCHeader1 diskless = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        diskless.setHeaderId(disklessBatch.getId());
        BillingONCHeader1 dangling = createAndPersist(DEMO_NO, "999003", "S", today);
        dangling.setHeaderId(danglingBatch.getId());
        entityManager.flush();

        assertThat(billingONCHeader1Dao.findClaimLinksOutsideDisk(List.of(sameDisk.getId(), settled.getId(),
                future.getId(), legacyZero.getId(), diskless.getId(), dangling.getId()), originalDisk))
                .containsExactly(new ClaimDiskLink(settled.getId(), true), new ClaimDiskLink(future.getId(), true),
                        new ClaimDiskLink(dangling.getId(), false));
        assertThat(billingONCHeader1Dao.findClaimLinksOutsideDisk(List.of(), originalDisk)).isEmpty();
    }

    @Test
    @DisplayName("should return only the bills of the visit location when findByMagic is given one")
    void shouldReturnOnlyBillsOfTheLocation_whenFindByMagicGivenVisitLocation() {
        BillingONCHeader1 first = createHeader(DEMO_NO, PROVIDER_NO, "B", today);
        first.setFaciltyNum("1234");
        entityManager.persist(first);
        BillingONCHeader1 second = createHeader(DEMO_NO, PROVIDER_NO, "B", today);
        second.setFaciltyNum("5678");
        entityManager.persist(second);
        entityManager.flush();
        for (BillingONCHeader1 h : List.of(first, second)) {
            BillingONPayment payment = new BillingONPayment();
            payment.setBillingNo(h.getId());
            payment.setPaymentDate(today);
            payment.setCreator("testuser");
            payment.setPaymentTypeId(1);
            entityManager.persist(payment);
        }
        entityManager.flush();

        List<BillingONCHeader1> found = billingONCHeader1Dao.findByMagic(List.of("HCP"), "B", PROVIDER_NO,
                today, today, null, "1234", null, null);

        assertThat(found).extracting(BillingONCHeader1::getFaciltyNum).containsExactly("1234");
    }

    private void persistPayment(Integer billingNo, Date paymentDate) {
        BillingONPayment payment = new BillingONPayment();
        payment.setBillingNo(billingNo);
        payment.setPaymentDate(paymentDate);
        payment.setCreator("testuser");
        payment.setPaymentTypeId(1);
        entityManager.persist(payment);
    }

    private void persistRaDetail(Integer billingNo, String serviceCode, String claimNo) {
        RaDetail rd = new RaDetail();
        rd.setRaHeaderNo(1);
        rd.setProviderOhipNo("FAKE-OHIP");
        rd.setBillingNo(billingNo);
        rd.setServiceCode(serviceCode);
        rd.setServiceCount("1");
        rd.setHin("0000000000");
        rd.setAmountClaim("5000");
        rd.setAmountPay("5000");
        rd.setServiceDate("20260304");
        rd.setErrorCode("");
        rd.setBillType("");
        rd.setClaimNo(claimNo);
        entityManager.persist(rd);
    }

    @Test
    @Tag("query")
    void shouldListRecoverableLinesOnlyInDeletedBillReport_whenAnotherLineWasRemovedSeparately() {
        BillingONCHeader1 bill = createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
        BillingONItem kept = createAndPersistItem(bill.getId(), "A007A", "250", today);
        kept.deleteWithBill();
        createAndPersistItem(bill.getId(), "A007A", "250", today).markDeleted();
        BillingONItem incomplete = createAndPersistItem(bill.getId(), "A007A", "250", today);
        incomplete.setStatus(null);
        incomplete.setServiceCount(null);
        entityManager.flush();
        entityManager.clear();

        List<Object[]> deleted = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "D", PROVIDER_NO,
                today, today, DEMO_NO, List.of("A007A"), null, null, null, null, null);
        assertThat(deleted).extracting(row -> ((BillingONItem) row[1]).getId()).containsExactly(kept.getId());
        assertThat(billingONCHeader1Dao.findByMagic2(List.of("HCP"), null, PROVIDER_NO,
                today, today, DEMO_NO, List.of("A007A"), null, null, null, null, null)).isEmpty();
    }

    @Test
    @Tag("query")
    void shouldReturnEachItemOnce_whenSeveralPaymentsAndRaRowsMatch() {
        BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        BillingONItem item = createAndPersistItem(h.getId(), "A007A", "250", today);
        persistPayment(h.getId(), today);
        persistPayment(h.getId(), today);
        for (int i = 0; i < 3; i++) {
            persistRaDetail(h.getId(), "A007A", "FAKE-C1");
        }
        entityManager.flush();
        entityManager.clear();

        List<Object[]> any = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, null, null, null, null, today, today, "%");
        assertThat(any).extracting(row -> ((BillingONItem) row[1]).getId()).containsExactly(item.getId());

        List<Object[]> same = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, null, null, null, null, today, today, "FAKE-C1");
        assertThat(same).hasSize(1);

        List<Object[]> other = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, null, null, null, null, today, today, "FAKE-C2");
        assertThat(other).isEmpty();

        List<Object[]> outside = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, null, null, null, null, lastWeek, yesterday, null);
        assertThat(outside).isEmpty();
    }

    @Test
    @Tag("query")
    void shouldReturnEachHeaderOnce_whenBillHasSeveralPayments() {
        BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        persistPayment(h.getId(), today);
        persistPayment(h.getId(), today);
        entityManager.flush();
        entityManager.clear();

        List<BillingONCHeader1> found = billingONCHeader1Dao.findByMagic(List.of("HCP"), "B", PROVIDER_NO,
                today, today, null, null, today, today);
        assertThat(found).extracting(BillingONCHeader1::getId).containsExactly(h.getId());

        List<BillingONCHeader1> outside = billingONCHeader1Dao.findByMagic(List.of("HCP"), "B", PROVIDER_NO,
                today, today, null, null, lastWeek, yesterday);
        assertThat(outside).isEmpty();
    }

    @Test
    @Tag("query")
    void shouldIncludeUnpaidItems_whenServiceAndPaymentFiltersAreAbsent() {
        BillingONCHeader1 first = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        BillingONItem firstItem = createAndPersistItem(first.getId(), "A007A", "250", today);
        BillingONCHeader1 second = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
        BillingONItem secondItem = createAndPersistItem(second.getId(), "K030A", "493", today);
        // An unrelated provider's item must still be excluded.
        BillingONCHeader1 other = createAndPersist(DEMO_NO, "999002", "B", today);
        createAndPersistItem(other.getId(), "A007A", "250", today);
        entityManager.clear();

        List<Object[]> allItems = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, null, null, null, null, null, null);
        assertThat(allItems).extracting(row -> ((BillingONItem) row[1]).getId())
                .containsExactlyInAnyOrder(firstItem.getId(), secondItem.getId());
        assertThat(allItems).allSatisfy(row ->
                assertThat(((BillingONCHeader1) row[0]).getPaid()).isEqualByComparingTo(BigDecimal.ZERO));

        List<Object[]> filtered = billingONCHeader1Dao.findByMagic2(List.of("HCP"), "B", PROVIDER_NO,
                today, today, DEMO_NO, List.of("K030A"), null, null, null, null, null);
        assertThat(filtered).extracting(row -> ((BillingONItem) row[1]).getId())
                .containsExactly(secondItem.getId());
    }

    // ========================================================================
    // getBillCheader1ByDemographicNo
    // ========================================================================

    @Nested
    @DisplayName("getBillCheader1ByDemographicNo")
    @Tag("read")
    class GetBillCheader1ByDemographicNo {

        @Test
        @DisplayName("should return billing headers for demographic")
        void shouldReturnHeaders_forDemographic() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getBillCheader1ByDemographicNo(DEMO_NO);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should exclude deleted billing headers")
        void shouldExcludeDeleted_forDemographic() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "D", yesterday);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getBillCheader1ByDemographicNo(DEMO_NO);

            // Then
            assertThat(result).allSatisfy(h ->
                    assertThat(h.getStatus()).isNotEqualTo("D"));
        }

        @Test
        @DisplayName("should return empty list for demographic with no billings")
        void shouldReturnEmpty_whenNoBillings() {
            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getBillCheader1ByDemographicNo(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getNumberOfDemographicsWithInvoicesForProvider (native SQL)
    // ========================================================================

    @Nested
    @DisplayName("getNumberOfDemographicsWithInvoicesForProvider")
    @Tag("aggregate")
    class GetNumberOfDemographicsWithInvoicesForProvider {

        @Test
        @DisplayName("should return distinct count of demographics with invoices")
        void shouldReturnDistinctCount_forProvider() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", today);
            createAndPersist(DEMO_NO + 1, PROVIDER_NO, "O", today);

            // When
            int result = billingONCHeader1Dao.getNumberOfDemographicsWithInvoicesForProvider(
                    PROVIDER_NO, yesterday, nextWeek, true);

            // Then
            assertThat(result).isGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should return non-distinct count when distinct is false")
        void shouldReturnNonDistinctCount_whenDistinctFalse() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", today);

            // When
            int result = billingONCHeader1Dao.getNumberOfDemographicsWithInvoicesForProvider(
                    PROVIDER_NO, yesterday, nextWeek, false);

            // Then
            assertThat(result).isGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // billedBetweenTheseDays
    // ========================================================================

    @Nested
    @DisplayName("billedBetweenTheseDays")
    @Tag("read")
    class BilledBetweenTheseDays {

        @Test
        @DisplayName("should return true when billed in date range")
        void shouldReturnTrue_whenBilledInRange() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            boolean result = billingONCHeader1Dao.billedBetweenTheseDays("A001", DEMO_NO, yesterday, nextWeek);

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @DisplayName("should return false when not billed in date range")
        void shouldReturnFalse_whenNotBilledInRange() {
            // When
            boolean result = billingONCHeader1Dao.billedBetweenTheseDays("A001", 99999, yesterday, nextWeek);

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @DisplayName("should exclude deleted headers from billing check")
        void shouldExcludeDeleted_fromBillingCheck() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            boolean result = billingONCHeader1Dao.billedBetweenTheseDays("A001", DEMO_NO, yesterday, nextWeek);

            // Then
            assertThat(result).isFalse();
        }
    }

    // ========================================================================
    // getDaysSinceBilled
    // ========================================================================

    @Nested
    @DisplayName("getDaysSinceBilled")
    @Tag("read")
    class GetDaysSinceBilled {

        @Test
        @DisplayName("should return -1 when never billed")
        void shouldReturnNegativeOne_whenNeverBilled() {
            // When
            int result = billingONCHeader1Dao.getDaysSinceBilled("A001", 99999);

            // Then
            assertThat(result).isEqualTo(-1);
        }

        @Test
        @DisplayName("should return non-negative when billed")
        void shouldReturnNonNegative_whenBilled() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            int result = billingONCHeader1Dao.getDaysSinceBilled("A001", DEMO_NO);

            // Then
            assertThat(result).isGreaterThanOrEqualTo(0);
        }
    }

    // ========================================================================
    // getDaysSincePaid
    // ========================================================================

    @Nested
    @DisplayName("getDaysSincePaid")
    @Tag("read")
    class GetDaysSincePaid {

        @Test
        @DisplayName("should return -1 when never paid")
        void shouldReturnNegativeOne_whenNeverPaid() {
            // When
            int result = billingONCHeader1Dao.getDaysSincePaid("A001", 99999);

            // Then
            assertThat(result).isEqualTo(-1);
        }

        @Test
        @DisplayName("should return non-negative when paid")
        void shouldReturnNonNegative_whenPaid() {
            // Given - status 'S' = settled/paid
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "S", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            int result = billingONCHeader1Dao.getDaysSincePaid("A001", DEMO_NO);

            // Then
            assertThat(result).isGreaterThanOrEqualTo(0);
        }
    }

    // ========================================================================
    // getInvoices
    // ========================================================================

    @Nested
    @DisplayName("getInvoices")
    @Tag("read")
    class GetInvoices {

        @Test
        @DisplayName("should return invoices for demographic with limit")
        void shouldReturnInvoices_withLimit() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", lastWeek);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getInvoices(DEMO_NO, 2);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return all invoices for demographic without limit")
        void shouldReturnAllInvoices_withoutLimit() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getInvoices(DEMO_NO);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should exclude deleted invoices")
        void shouldExcludeDeleted_fromInvoices() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getInvoices(DEMO_NO);

            // Then
            assertThat(result).allSatisfy(h ->
                    assertThat(h.getStatus()).isNotEqualTo("D"));
        }
    }

    @Test
    void shouldMatchBothInvoiceRolesAndKeepActiveLinesInIdOrder_forSelectedChartOnly() {
        var biller = new Provider("TB7861", "Billing", "doctor", "F", "GP", "Pat");
        var author = new Provider("TC7861", "Creator", "doctor", "M", "GP", "Sam");
        entityManager.persist(biller);
        entityManager.persist(author);
        // Both the test schema and Ontario MariaDB match these aliases by collation.
        var selected = createAndPersist(DEMO_NO, "tb7861", "O", today);
        selected.setCreator("tc7861");
        var unresolved = createAndPersist(DEMO_NO, "absent", "O", today);
        unresolved.setCreator(null);
        var other = createAndPersist(DEMO_NO + 1, PROVIDER_NO, "O", today);
        var deleted = createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
        var first = createAndPersistItem(selected.getId(), "Z123A", "123", today);
        createAndPersistItem(selected.getId(), "D123A", "123", today).setStatus("D");
        var reversal = createAndPersistItem(selected.getId(), "A001A", "123", today);
        reversal.setFee("-50.00");
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            assertThat(billingONCHeader1Dao.getTimelineInvoices(DEMO_NO, List.of())).isEmpty();
            var rows = billingONCHeader1Dao.getTimelineInvoices(DEMO_NO,
                    List.of(selected.getId(), unresolved.getId(), other.getId(), deleted.getId()));
            assertThat(rows).extracting(row -> row.header().getId()).containsExactlyInAnyOrder(selected.getId(), unresolved.getId());
            assertThat(rows).filteredOn(row -> row.header().getId().equals(selected.getId())).singleElement().satisfies(row -> {
                assertThat(row.biller().getProviderNo()).isEqualTo(biller.getProviderNo());
                assertThat(row.creator().getProviderNo()).isEqualTo(author.getProviderNo());
            });
            assertThat(rows).filteredOn(row -> row.header().getId().equals(unresolved.getId())).singleElement().satisfies(row -> {
                assertThat(row.biller()).isNull();
                assertThat(row.creator()).isNull();
            });
            assertThat(billingONCHeader1Dao.findActiveItemsByInvoiceNos(List.of(selected.getId())))
                    .extracting(BillingONItem::getId).containsExactly(first.getId(), reversal.getId());
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(2);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    // ========================================================================
    // getInvoicesByIds
    // ========================================================================

    @Nested
    @DisplayName("getInvoicesByIds")
    @Tag("read")
    class GetInvoicesByIds {

        @Test
        @DisplayName("should return invoices by IDs")
        void shouldReturnInvoices_byIds() {
            // Given
            BillingONCHeader1 h1 = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            BillingONCHeader1 h2 = createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getInvoicesByIds(
                    Arrays.asList(h1.getId(), h2.getId()));

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return empty list for empty ID list")
        void shouldReturnEmpty_forEmptyIds() {
            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getInvoicesByIds(
                    Arrays.asList());

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getInvoicesMeta
    // ========================================================================

    @Nested
    @DisplayName("getInvoicesMeta")
    @Tag("read")
    class GetInvoicesMeta {

        @Test
        @DisplayName("should return invoice metadata as maps")
        void shouldReturnMetadata_asMaps() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<Map<String, Object>> result = billingONCHeader1Dao.getInvoicesMeta(DEMO_NO);

            // Then
            assertThat(result).isNotEmpty();
            Map<String, Object> meta = result.get(0);
            assertThat(meta).containsKey("id");
            assertThat(meta).containsKey("billingDate");
            assertThat(meta).containsKey("billing_time");
            assertThat(meta).containsKey("provider_no");
        }
    }

    // ========================================================================
    // findBillingONItemByServiceCode
    // ========================================================================

    @Nested
    @DisplayName("findBillingONItemByServiceCode")
    @Tag("read")
    class FindBillingONItemByServiceCode {

        @Test
        @DisplayName("should return item by service code")
        void shouldReturnItem_byServiceCode() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            BillingONItem result = billingONCHeader1Dao.findBillingONItemByServiceCode(h, "A001");

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getServiceCode()).isEqualTo("A001");
        }

        @Test
        @DisplayName("should return null when service code not found")
        void shouldReturnNull_whenServiceCodeNotFound() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            BillingONItem result = billingONCHeader1Dao.findBillingONItemByServiceCode(h, "ZZZZ");

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // getLastOHIPBillingDateForServiceCode
    // ========================================================================

    @Nested
    @DisplayName("getLastOHIPBillingDateForServiceCode")
    @Tag("read")
    class GetLastOHIPBillingDateForServiceCode {

        @Test
        @DisplayName("should return last OHIP billing header for service code")
        void shouldReturnLastBilling_forServiceCode() {
            // Given - HCP pay program, status 'O' (open) matches query
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            BillingONCHeader1 result = billingONCHeader1Dao.getLastOHIPBillingDateForServiceCode(DEMO_NO, "A001");

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(h.getId());
            assertThat(result.getDemographicNo()).isEqualTo(DEMO_NO);
            assertThat(result.getPayProgram()).isEqualTo("HCP");
        }

        @Test
        @DisplayName("should return null when no matching billing exists")
        void shouldReturnNull_whenNoMatchingBilling() {
            // When
            BillingONCHeader1 result = billingONCHeader1Dao.getLastOHIPBillingDateForServiceCode(99999, "ZZZZ");

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // findByAppointmentNo
    // ========================================================================

    @Nested
    @DisplayName("findByAppointmentNo")
    @Tag("read")
    class FindByAppointmentNo {

        @Test
        @DisplayName("should return billings for appointment number")
        void shouldReturnBillings_forAppointmentNo() {
            // Given
            BillingONCHeader1 h = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            h.setAppointmentNo(5001);
            entityManager.persist(h);
            entityManager.flush();

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByAppointmentNo(5001);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0).getAppointmentNo()).isEqualTo(5001);
        }

        @Test
        @DisplayName("should return empty list for non-existent appointment")
        void shouldReturnEmpty_forNonExistentAppointment() {
            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByAppointmentNo(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // countBillingVisitsByProvider (aggregate - Object[] return)
    // ========================================================================

    @Nested
    @DisplayName("countBillingVisitsByProvider")
    @Tag("aggregate")
    class CountBillingVisitsByProvider {

        @Test
        @DisplayName("should return visit counts grouped by visit type")
        void shouldReturnCounts_groupedByVisitType() {
            // Given
            BillingONCHeader1 h = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            h.setAppointmentNo(1);
            entityManager.persist(h);
            entityManager.flush();

            // When
            List<Object[]> result = billingONCHeader1Dao.countBillingVisitsByProvider(
                    PROVIDER_NO, yesterday, nextWeek);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(String.class);
            assertThat(row[1]).isInstanceOf(Long.class);
        }

        @Test
        @DisplayName("should return empty list when no matching billings")
        void shouldReturnEmpty_whenNoMatchingBillings() {
            // When
            List<Object[]> result = billingONCHeader1Dao.countBillingVisitsByProvider(
                    "NONE", yesterday, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // countBillingVisitsByCreator (aggregate - Object[] return)
    // ========================================================================

    @Nested
    @DisplayName("countBillingVisitsByCreator")
    @Tag("aggregate")
    class CountBillingVisitsByCreator {

        @Test
        @DisplayName("should return visit counts grouped by visit type for creator")
        void shouldReturnCounts_groupedByVisitTypeForCreator() {
            // Given
            BillingONCHeader1 h = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            h.setAppointmentNo(1);
            h.setCreator(PROVIDER_NO);
            entityManager.persist(h);
            entityManager.flush();

            // When
            List<Object[]> result = billingONCHeader1Dao.countBillingVisitsByCreator(
                    PROVIDER_NO, yesterday, nextWeek);

            // Then
            assertThat(result).hasSize(1);
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isEqualTo("00");
            assertThat(((Number) row[1]).longValue()).isEqualTo(1L);
        }
    }

    // ========================================================================
    // count_larrykain_clinic (Long return type)
    // ========================================================================

    @Nested
    @DisplayName("count_larrykain_clinic")
    @Tag("aggregate")
    class CountLarrykainClinic {

        @Test
        @DisplayName("should return count of clinic visit billings")
        void shouldReturnCount_ofClinicVisitBillings() {
            // Given - visitType '00' = clinic
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<Long> result = billingONCHeader1Dao.count_larrykain_clinic(
                    "0001", yesterday, nextWeek);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0)).isInstanceOf(Long.class);
        }
    }

    // ========================================================================
    // count_larrykain_hospital
    // ========================================================================

    @Nested
    @DisplayName("count_larrykain_hospital")
    @Tag("aggregate")
    class CountLarrykainHospital {

        @Test
        @DisplayName("should return count of hospital visit billings")
        void shouldReturnCount_ofHospitalVisitBillings() {
            // Given - visitType != '00' for hospital
            BillingONCHeader1 h = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            h.setVisitType("01");
            h.setFaciltyNum("F001");
            entityManager.persist(h);
            entityManager.flush();

            // When
            List<Long> result = billingONCHeader1Dao.count_larrykain_hospital(
                    "F001", "F002", "F003", "F004", yesterday, nextWeek);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0)).isInstanceOf(Long.class);
        }
    }

    // ========================================================================
    // count_larrykain_other
    // ========================================================================

    @Nested
    @DisplayName("count_larrykain_other")
    @Tag("aggregate")
    class CountLarrykainOther {

        @Test
        @DisplayName("should return count of other visit billings")
        void shouldReturnCount_ofOtherVisitBillings() {
            // Given - visitType != '00', facility not matching any of the 5
            BillingONCHeader1 h = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            h.setVisitType("02");
            h.setFaciltyNum("XXXX");
            entityManager.persist(h);
            entityManager.flush();

            // When
            List<Long> result = billingONCHeader1Dao.count_larrykain_other(
                    "F001", "F002", "F003", "F004", "F005", yesterday, nextWeek);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0)).isInstanceOf(Long.class);
        }

        @Test
        @DisplayName("should count claim with null facility when counting other visits")
        void shouldCountClaimWithNullFacility_whenCountingOtherVisits() {
            BillingONCHeader1 noFacility = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            noFacility.setVisitType("02");
            noFacility.setFaciltyNum(null);
            entityManager.persist(noFacility);
            BillingONCHeader1 listedFacility = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            listedFacility.setVisitType("02");
            listedFacility.setFaciltyNum("F001");
            entityManager.persist(listedFacility);
            entityManager.flush();

            List<Long> result = billingONCHeader1Dao.count_larrykain_other(
                    "F001", "F002", "F003", "F004", "F005", yesterday, nextWeek);

            assertThat(result.get(0)).isEqualTo(1L);
        }
    }

    // ========================================================================
    // findBillingsByManyThings
    // ========================================================================

    @Nested
    @DisplayName("findBillingsByManyThings")
    @Tag("search")
    class FindBillingsByManyThings {

        @Test
        @DisplayName("should find billings by status only")
        void shouldFindBillings_byStatusOnly() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findBillingsByManyThings(
                    "O", null, null, null, null);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            assertThat(result).allSatisfy(h ->
                    assertThat(h.getStatus()).isEqualTo("O"));
        }

        @Test
        @DisplayName("should filter by provider and date range")
        void shouldFilter_byProviderAndDateRange() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findBillingsByManyThings(
                    "O", PROVIDER_NO, yesterday, nextWeek, null);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            assertThat(result).allSatisfy(h -> {
                assertThat(h.getStatus()).isEqualTo("O");
                assertThat(h.getProviderNo()).isEqualTo(PROVIDER_NO);
            });
        }

        @Test
        @DisplayName("should filter by demographic number")
        void shouldFilter_byDemographicNo() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findBillingsByManyThings(
                    "O", null, null, null, DEMO_NO);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            assertThat(result).allSatisfy(h -> {
                assertThat(h.getStatus()).isEqualTo("O");
                assertThat(h.getDemographicNo()).isEqualTo(DEMO_NO);
            });
        }
    }

    // ========================================================================
    // findByProviderStatusAndDateRange
    // ========================================================================

    @Nested
    @DisplayName("findByProviderStatusAndDateRange")
    @Tag("search")
    class FindByProviderStatusAndDateRange {

        @Test
        void shouldIncludeBothBounds_whenSelectingClaimsForExport() {
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", lastWeek);
            BillingONCHeader1 start = createAndPersist(DEMO_NO, PROVIDER_NO, "O", yesterday);
            BillingONCHeader1 middle = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            BillingONCHeader1 end = createAndPersist(DEMO_NO, PROVIDER_NO, "O", nextWeek);
            Calendar after = Calendar.getInstance();
            after.setTime(nextWeek);
            after.add(Calendar.DAY_OF_MONTH, 1);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", after.getTime());

            assertThat(billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, List.of("O"), new DateRange(yesterday, nextWeek)))
                    .extracting(BillingONCHeader1::getId)
                    .containsExactly(start.getId(), middle.getId(), end.getId());
        }

        @ParameterizedTest
        @ValueSource(strings = {"HCP", "WCB", "RMB"})
        void shouldIncludeSingleLeapDay_withoutChangingProviderStatusOrPayProgramFilters(String payProgram) throws Exception {
            Date leapDay = DATE_FMT.parse("2004-02-29");
            BillingONCHeader1 included = createAndPersist(DEMO_NO, PROVIDER_NO, "O", leapDay);
            included.setPayProgram(payProgram);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", DATE_FMT.parse("2004-02-28"));
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", DATE_FMT.parse("2004-03-01"));
            createAndPersist(DEMO_NO, "999002", "O", leapDay);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", leapDay);
            BillingONCHeader1 privateClaim = createAndPersist(DEMO_NO, PROVIDER_NO, "O", leapDay);
            privateClaim.setPayProgram("PAT");
            entityManager.flush();
            entityManager.clear();

            assertThat(billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, List.of("O"), new DateRange(leapDay, leapDay)))
                    .extracting(BillingONCHeader1::getId).containsExactly(included.getId());
        }

        @Test
        void shouldKeepPresentBoundInclusive_whenOtherBoundIsUnbounded() {
            BillingONCHeader1 before = createAndPersist(DEMO_NO, PROVIDER_NO, "O", yesterday);
            BillingONCHeader1 boundary = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            BillingONCHeader1 after = createAndPersist(DEMO_NO, PROVIDER_NO, "O", nextWeek);

            assertThat(billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, List.of("O"), new DateRange(null, today)))
                    .extracting(BillingONCHeader1::getId).containsExactly(before.getId(), boundary.getId());
            assertThat(billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, List.of("O"), new DateRange(today, null)))
                    .extracting(BillingONCHeader1::getId).containsExactly(boundary.getId(), after.getId());
            assertThat(billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, List.of("O"), new DateRange(null, null)))
                    .extracting(BillingONCHeader1::getId).containsExactly(before.getId(), boundary.getId(), after.getId());
        }

        @Test
        @DisplayName("should find billings by provider, status, and date range")
        void shouldFindBillings_byProviderStatusAndDateRange() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            DateRange range = new DateRange(yesterday, nextWeek);
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, Arrays.asList("O", "S"), range);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getProviderNo()).isEqualTo(PROVIDER_NO);
            assertThat(result.get(0).getStatus()).isIn("O", "S");
        }

        @Test
        @DisplayName("should return empty when status doesn't match")
        void shouldReturnEmpty_whenStatusDoesntMatch() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            DateRange range = new DateRange(yesterday, nextWeek);
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByProviderStatusAndDateRange(
                    PROVIDER_NO, Arrays.asList("X"), range);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemoNo (paginated)
    // ========================================================================

    @Nested
    @DisplayName("findByDemoNo")
    @Tag("read")
    class FindByDemoNo {

        @Test
        @DisplayName("should return paginated billings for demographic")
        void shouldReturnPaginated_forDemographic() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", lastWeek);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByDemoNo(DEMO_NO, 0, 2);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should exclude deleted billings")
        void shouldExcludeDeleted_fromPaginated() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByDemoNo(DEMO_NO, 0, 10);

            // Then
            assertThat(result).allSatisfy(h ->
                    assertThat(h.getStatus()).isNotEqualTo("D"));
        }
    }

    // ========================================================================
    // findByDemoNoAndDates (paginated with DateRange)
    // ========================================================================

    @Nested
    @DisplayName("findByDemoNoAndDates")
    @Tag("search")
    class FindByDemoNoAndDates {

        @Test
        @DisplayName("should return billings within date range")
        void shouldReturnBillings_withinDateRange() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            DateRange range = new DateRange(yesterday, nextWeek);
            List<BillingONCHeader1> result = billingONCHeader1Dao.findByDemoNoAndDates(
                    DEMO_NO, range, 0, 10);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(DEMO_NO);
        }
    }

    // ========================================================================
    // getBillingItemByDxCode
    // ========================================================================

    @Nested
    @DisplayName("getBillingItemByDxCode")
    @Tag("read")
    class GetBillingItemByDxCode {

        @Test
        @DisplayName("should return billing headers with matching dx code")
        void shouldReturnHeaders_withMatchingDxCode() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "250", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getBillingItemByDxCode(DEMO_NO, "250");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(h.getId());
            assertThat(result.get(0).getDemographicNo()).isEqualTo(DEMO_NO);
        }

        @Test
        @DisplayName("should return empty when dx code not found")
        void shouldReturnEmpty_whenDxCodeNotFound() {
            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.getBillingItemByDxCode(99999, "ZZZ");

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findDemographicsAndBillingsByDxAndServiceDates
    // ========================================================================

    /** The patient half of the continuity report: a deleted bill or bill line is no diagnosis. */
    @Test
    void shouldFindThePatientsOfLiveBillLinesOnly_byDxAndServiceDates() {
        billDx("O", "D", "311");
        billDx("D", "O", "311");
        int live = billDx("O", "O", "311");
        int withoutStatus = billDx(null, null, "311");
        billDx("O", "O", "250");

        assertThat(billingONCHeader1Dao.findDemographicsAndBillingsByDxAndServiceDates(List.of("311"), yesterday, nextWeek))
                .extracting(row -> ((Demographic) row[0]).getDemographicNo()).containsExactly(live, withoutStatus);
    }

    /** A new patient with one bill of one line; returns the patient's number. */
    private int billDx(String billStatus, String lineStatus, String dx) {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Patient");
        patient.setPatientStatus("AC");
        patient.setSex("F");
        patient.setPrefName("");
        hibernateTemplate.save(patient);
        hibernateTemplate.flush();
        BillingONCHeader1 bill = createAndPersist(patient.getDemographicNo(), PROVIDER_NO, billStatus, today);
        BillingONItem line = createItem(bill.getId(), "A001A", dx, today);
        line.setStatus(lineStatus);
        entityManager.persist(line);
        entityManager.flush();
        return patient.getDemographicNo();
    }

    // ========================================================================
    // findBillingsByDemoNoCh1HeaderServiceCodeAndDate
    // ========================================================================

    @Nested
    @DisplayName("findBillingsByDemoNoCh1HeaderServiceCodeAndDate")
    @Tag("search")
    class FindBillingsByDemoNoCh1HeaderServiceCodeAndDate {

        @Test
        @DisplayName("should find billings by demo, service codes, and date range")
        void shouldFindBillings_byDemoServiceCodesAndDateRange() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A001", "001", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao
                    .findBillingsByDemoNoCh1HeaderServiceCodeAndDate(
                            DEMO_NO, Arrays.asList("A001"), yesterday, nextWeek);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(h.getId());
            assertThat(result.get(0).getDemographicNo()).isEqualTo(DEMO_NO);
        }
    }

    // ========================================================================
    // findAllByPayProgram (paginated)
    // ========================================================================

    @Nested
    @DisplayName("findAllByPayProgram")
    @Tag("read")
    class FindAllByPayProgram {

        @Test
        @DisplayName("should return billings by pay program with pagination")
        void shouldReturnBillings_byPayProgramWithPagination() {
            // Given
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);

            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findAllByPayProgram("HCP", 0, 10);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).allSatisfy(h ->
                    assertThat(h.getPayProgram()).isEqualTo("HCP"));
        }

        @Test
        @DisplayName("should return empty for non-existent pay program")
        void shouldReturnEmpty_forNonExistentPayProgram() {
            // When
            List<BillingONCHeader1> result = billingONCHeader1Dao.findAllByPayProgram("ZZZ", 0, 10);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // createBills (list persist)
    // ========================================================================

    @Nested
    @DisplayName("createBills (list)")
    @Tag("create")
    class CreateBillsList {

        @Test
        @DisplayName("should persist list of billing headers")
        void shouldPersistList_ofBillingHeaders() {
            // Given
            BillingONCHeader1 h1 = createHeader(DEMO_NO, PROVIDER_NO, "O", today);
            BillingONCHeader1 h2 = createHeader(DEMO_NO + 1, PROVIDER_NO, "O", today);

            // When
            billingONCHeader1Dao.createBills(Arrays.asList(h1, h2));
            entityManager.flush();

            // Then
            assertThat(h1.getId()).isPositive();
            assertThat(h2.getId()).isNotNull();
        }
    }

    // ========================================================================
    // findWithItems / findByDemoNoWithItems — JOIN FETCH companions added when
    // BillingONCHeader1.billingItems was flipped from EAGER to LAZY.
    // ========================================================================

    @Nested
    @DisplayName("findWithItems")
    @Tag("read")
    class FindWithItems {

        @Test
        @DisplayName("should return null when invoice does not exist")
        void shouldReturnNull_whenInvoiceMissing() {
            assertThat(billingONCHeader1Dao.findWithItems(999_999_999)).isNull();
        }

        @Test
        @DisplayName("should return null when id is null")
        void shouldReturnNull_whenIdIsNull() {
            assertThat(billingONCHeader1Dao.findWithItems(null)).isNull();
        }

        @Test
        @DisplayName("should populate billingItems collection in one query")
        void shouldPopulateItems_inOneQuery() {
            // Given
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A007", "789", today);
            createAndPersistItem(h.getId(), "A008", "789", today);
            entityManager.flush();
            entityManager.clear(); // detach so a subsequent .find would lazy-init

            // When
            BillingONCHeader1 loaded = billingONCHeader1Dao.findWithItems(h.getId());

            // Then
            assertThat(loaded).isNotNull();
            assertThat(loaded.getBillingItems()).hasSize(2);
            assertThat(loaded.getBillingItems())
                    .extracting(BillingONItem::getServiceCode)
                    .containsExactlyInAnyOrder("A007", "A008");
        }

        @Test
        @DisplayName("should return header with empty items when none exist")
        void shouldReturnHeader_whenNoItems() {
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            entityManager.flush();
            entityManager.clear();

            BillingONCHeader1 loaded = billingONCHeader1Dao.findWithItems(h.getId());

            assertThat(loaded).isNotNull();
            assertThat(loaded.getBillingItems()).isEmpty();
        }

        @Test
        @DisplayName("recomputeTotalFromItems should throw BillingItemsNotLoadedException on uninitialized LAZY proxy")
        void shouldThrowBillingItemsNotLoadedException_whenLazyProxyUninitialized() {
            // Given — header persisted with items, then re-loaded via plain
            // find() (no JOIN FETCH) and detached. The billingItems collection
            // is now a Hibernate PersistentBag in unloaded state. Accessing
            // it outside an open session would throw LazyInitializationException
            // historically; recomputeTotalFromItems explicitly distinguishes
            // this case from "no items" by guarding with Hibernate.isInitialized
            // and throwing a typed BillingItemsNotLoadedException.
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A007", "10.00", today);
            entityManager.flush();
            entityManager.clear();

            // Plain find() — does NOT eagerly fetch billingItems.
            BillingONCHeader1 reloaded = billingONCHeader1Dao.find(h.getId());
            entityManager.detach(reloaded);

            // When/Then — recomputeTotalFromItems must throw the typed exception
            // rather than silently returning Optional.of(ZERO). The headerId
            // round-trips through the exception so callers can recover via
            // findWithItems(e.headerId()).
            int expectedHeaderId = reloaded.getId();
            assertThatThrownBy(reloaded::recomputeTotalFromItems)
                    .isInstanceOf(BillingItemsNotLoadedException.class)
                    .hasMessageContaining("LAZY proxy")
                    .extracting(e -> ((BillingItemsNotLoadedException) e).headerId())
                    .isEqualTo(expectedHeaderId);
        }

        @Test
        @DisplayName("getBillingItems should also throw BillingItemsNotLoadedException on uninitialized LAZY proxy")
        void shouldThrowBillingItemsNotLoadedException_fromGetterWhenLazyProxyUninitialized() {
            // The getter has its own Hibernate.isInitialized guard distinct
            // from recomputeTotalFromItems'. A regression that drops
            // either guard would otherwise produce a raw
            // LazyInitializationException from inside the unmodifiableList
            // wrapper, which the calling JSP cannot turn into a sensible
            // operator-facing message.
            BillingONCHeader1 h = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h.getId(), "A007", "10.00", today);
            entityManager.flush();
            entityManager.clear();

            BillingONCHeader1 reloaded = billingONCHeader1Dao.find(h.getId());
            entityManager.detach(reloaded);

            int expectedHeaderId = reloaded.getId();
            assertThatThrownBy(reloaded::getBillingItems)
                    .isInstanceOf(BillingItemsNotLoadedException.class)
                    .hasMessageContaining("LAZY proxy")
                    .extracting(e -> ((BillingItemsNotLoadedException) e).headerId())
                    .isEqualTo(expectedHeaderId);
        }
    }

    @Nested
    @DisplayName("findByDemoNoWithItems")
    @Tag("read")
    class FindByDemoNoWithItems {

        @Test
        @DisplayName("should return matching headers each with items populated")
        void shouldReturnHeaders_withItems() {
            // Given — two non-deleted headers for the demo, each with items
            BillingONCHeader1 h1 = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(h1.getId(), "A001", "789", today);
            BillingONCHeader1 h2 = createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);
            createAndPersistItem(h2.getId(), "A002", "789", yesterday);
            createAndPersistItem(h2.getId(), "A003", "789", yesterday);
            entityManager.flush();
            entityManager.clear();

            // When
            List<BillingONCHeader1> result =
                    billingONCHeader1Dao.findByDemoNoWithItems(DEMO_NO, 0, 50);

            // Then — DISTINCT keeps the parent count correct despite the
            // one-row-per-child cartesian product from LEFT JOIN FETCH.
            assertThat(result).hasSize(2);
            int totalItems = result.stream().mapToInt(h -> h.getBillingItems().size()).sum();
            assertThat(totalItems).isEqualTo(3);
        }

        @Test
        @DisplayName("should exclude deleted headers")
        void shouldExcludeDeletedHeaders_forActiveRows() {
            createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
            entityManager.flush();
            entityManager.clear();

            List<BillingONCHeader1> result =
                    billingONCHeader1Dao.findByDemoNoWithItems(DEMO_NO, 0, 50);

            assertThat(result).isEmpty();
        }
    }

    /**
     * The Ontario Billing Report Center's Billed, Unsettled and OB lists read Ontario claims (#5061);
     * they used to read the retired billing table and never listed one.
     */
    @Nested
    @DisplayName("Report Center claim lists (#5061)")
    @Tag("query")
    class ReportCenterClaimLists {

        private static final String OTHER_PROVIDER = "999002";

        @Test
        void shouldListOpenClaimsNewestFirst_forTheProviderAndRange() {
            BillingONCHeader1 older = createAndPersist(DEMO_NO, PROVIDER_NO, "O", yesterday);
            BillingONCHeader1 newer = createAndPersist(DEMO_NO, PROVIDER_NO, "P", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", nextWeek);
            createAndPersist(DEMO_NO, OTHER_PROVIDER, "O", today);
            createAndPersist(0, PROVIDER_NO, "O", today);

            List<BillingONCHeader1> result = billingONCHeader1Dao.findReportCenterOpenClaims(PROVIDER_NO, lastWeek, today);

            assertThat(result).extracting(BillingONCHeader1::getId).containsExactly(newer.getId(), older.getId());
        }

        @Test
        void shouldListOnlySubmittedClaims_forTheUnsettledList() {
            BillingONCHeader1 submitted = createAndPersist(DEMO_NO, PROVIDER_NO, "B", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "S", today);
            createAndPersist(DEMO_NO, OTHER_PROVIDER, "B", today);
            createAndPersist(DEMO_NO, PROVIDER_NO, "B", nextWeek);

            List<BillingONCHeader1> result = billingONCHeader1Dao.findReportCenterSubmittedClaims(PROVIDER_NO, lastWeek, today);

            assertThat(result).extracting(BillingONCHeader1::getId).containsExactly(submitted.getId());
        }

        @Test
        void shouldListEachClaimOnce_whenALiveItemHasOneOfTheCodes() {
            BillingONCHeader1 obstetric = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(obstetric.getId(), "P006A", "650", today);
            createAndPersistItem(obstetric.getId(), "P011A", "650", today);
            createAndPersistItem(obstetric.getId(), "A007A", "650", today);
            BillingONCHeader1 settled = createAndPersist(DEMO_NO, PROVIDER_NO, "S", yesterday);
            createAndPersistItem(settled.getId(), "P006A", "650", yesterday);
            BillingONCHeader1 otherCode = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(otherCode.getId(), "A007A", "250", today);
            BillingONCHeader1 deletedItem = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            BillingONItem removed = createAndPersistItem(deletedItem.getId(), "P006A", "650", today);
            removed.setStatus("D");
            entityManager.flush();
            BillingONCHeader1 deletedClaim = createAndPersist(DEMO_NO, PROVIDER_NO, "D", today);
            createAndPersistItem(deletedClaim.getId(), "P006A", "650", today);

            List<BillingONCHeader1> result = billingONCHeader1Dao.findReportCenterClaimsWithServiceCodes(
                    PROVIDER_NO, lastWeek, today, List.of("P006A", "P011A"));

            assertThat(result).extracting(BillingONCHeader1::getId).containsExactly(obstetric.getId(), settled.getId());
        }

        @Test
        void shouldFindNothing_whenNoServiceCodesAreGiven() {
            BillingONCHeader1 obstetric = createAndPersist(DEMO_NO, PROVIDER_NO, "O", today);
            createAndPersistItem(obstetric.getId(), "P006A", "650", today);

            assertThat(billingONCHeader1Dao.findReportCenterClaimsWithServiceCodes(PROVIDER_NO, lastWeek, today, List.of()))
                    .isEmpty();
        }
    }
}
