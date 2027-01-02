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
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.model.Billing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for {@link BillingmasterDAO}.
 * <p>Migrated from legacy JUnit 4 BillingmasterDAOTest with full method coverage.</p>
 *
 * @since 2026-03-07
 */
@DisplayName("BillingmasterDAO Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("billing-bc")
@Transactional
@Isolated("Installs and removes the H2 TO_DAYS dialect adapter")
public class BillingmasterDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingmasterDAO dao;

    @Autowired
    @Qualifier("dataSource")
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Integer fixtureBillingId;
    private Integer fixtureMasterId;
    private final List<Integer> committedBillingIds = new ArrayList<>();
    private final List<Integer> committedMasterIds = new ArrayList<>();

    /**
     * Test-only adapter for MariaDB TO_DAYS ordering. The query compares day ordinals, never their
     * absolute epoch. It reads the forms MariaDB reads: digits, or parts with a separator, and years
     * of two digits from 1970 to 2069. Vendor behavior remains covered by the BC database checks.
     */
    public static Long toDays(String value) {
        if (value == null) return null;
        String parts = value.replaceFirst("^([0-9]{4}|[0-9]{2})([0-9]{2})([0-9]{2})$", "$1-$2-$3");
        var date = java.util.regex.Pattern.compile("([0-9]{4}|[0-9]{2})[-/.]([0-9]{1,2})[-/.]([0-9]{1,2})").matcher(parts);
        if (!date.matches()) return null;
        int year = Integer.parseInt(date.group(1));
        if (date.group(1).length() == 2) year += year < 70 ? 2000 : 1900;
        try {
            return java.time.LocalDate.of(year, Integer.parseInt(date.group(2)), Integer.parseInt(date.group(3))).toEpochDay();
        } catch (java.time.DateTimeException invalidDate) {
            // TO_DAYS returns NULL for invalid legacy values, so unrelated generated
            // fixture rows must not turn a date-filter query into an error.
            return null;
        }
    }

    @BeforeEach
    void createDateDialectAdapter() throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            if ("H2".equals(connection.getMetaData().getDatabaseProductName())) {
                statement.execute("CREATE ALIAS IF NOT EXISTS TO_DAYS FOR "
                        + "'io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingmasterDaoIntegrationTest.toDays'");
            }
        }
    }

    @AfterEach
    void removeDateDialectAdapterAndCommittedFixtures() throws Exception {
        // Most of this DAO's reads and updates run in their own (REQUIRES_NEW) transaction, so the
        // fixtures they read are committed (see committed()) and removed here, row by row.
        try (var connection = dataSource.getConnection()) {
            deleteRows(connection, "DELETE FROM billingmaster WHERE billingmaster_no=?", committedMasterIds);
            deleteRows(connection, "DELETE FROM billing WHERE billing_no=?", committedBillingIds);
            if ("H2".equals(connection.getMetaData().getDatabaseProductName())) {
                try (var statement = connection.createStatement()) {
                    statement.execute("DROP ALIAS IF EXISTS TO_DAYS");
                }
            }
        }
    }

    private static void deleteRows(java.sql.Connection connection, String sql, List<Integer> ids) throws Exception {
        try (var statement = connection.prepareStatement(sql)) {
            for (Integer id : ids) {
                statement.setInt(1, id);
                statement.executeUpdate();
            }
        }
    }

    /**
     * Saves fixtures in a transaction of their own that commits before the test goes on, as the
     * DAO's own-transaction reads need. The saves themselves never commit alone (issue #7115).
     */
    private void committed(Billing... billings) {
        committed(billings, new Billingmaster[0]);
    }

    private void committed(Billingmaster... masters) {
        committed(new Billing[0], masters);
    }

    private void committed(Billing[] billings, Billingmaster[] masters) {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            for (Billing billing : billings) {
                dao.save(billing);
            }
            for (Billingmaster master : masters) {
                dao.save(master);
            }
        });
        for (Billing billing : billings) {
            committedBillingIds.add(billing.getId());
        }
        for (Billingmaster master : masters) {
            committedMasterIds.add(master.getBillingmasterNo());
        }
    }

    private int rowCount(String sql, int id) throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    @Test
    @Tag("create")
    @DisplayName("should refuse to save an invoice header or claim line outside a transaction")
    void shouldRefuseToSave_whenNoTransactionIsActive() {
        TransactionTemplate outside = new TransactionTemplate(transactionManager);
        outside.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);

        // Issue #7115: a save that committed alone left half a bill behind when a later line failed.
        assertThatThrownBy(() -> outside.executeWithoutResult(status -> dao.save(new Billing())))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> outside.executeWithoutResult(status -> dao.save(new Billingmaster())))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> outside.executeWithoutResult(status -> dao.lockWcbCorrection(40)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @Tag("create")
    @DisplayName("should store neither the header nor the claim line when the caller's transaction rolls back")
    void shouldStoreNothing_whenTheCallersTransactionRollsBack() throws Exception {
        Billing billing = new Billing();
        billing.setProviderNo("9164056");
        Billingmaster master = new Billingmaster();
        master.setBillingstatus("O");
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        transaction.executeWithoutResult(status -> {
            dao.save(billing);
            master.setBillingNo(billing.getId());
            dao.save(master);
            status.setRollbackOnly();
        });

        assertThat(billing.getId()).isNotNull();
        assertThat(master.getBillingmasterNo()).isPositive();
        assertThat(rowCount("SELECT COUNT(*) FROM billing WHERE billing_no=?", billing.getId())).isZero();
        assertThat(rowCount("SELECT COUNT(*) FROM billingmaster WHERE billingmaster_no=?",
                master.getBillingmasterNo())).isZero();
    }

    @Test
    void shouldRollBackBothClaimStatusAndUnits_whenTheWcbFormCannotBeSaved() throws Exception {
        Billingmaster master = new Billingmaster();
        master.setBillingNo(9556077);
        master.setBillingstatus("O");
        master.setBillingUnit("1");
        committed(master);

        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            Billingmaster locked = dao.lockForRemittance(master.getBillingmasterNo());
            locked.setBillingstatus("S");
            locked.setBillingUnit("2");
            status.flush();
            status.setRollbackOnly();
        });

        assertThat(rowCount("SELECT COUNT(*) FROM billingmaster WHERE billingmaster_no=?"
                + " AND billingstatus='O' AND billing_unit='1'", master.getBillingmasterNo())).isOne();
    }

    @Test
    @Tag("create")
    @DisplayName("should save and update billing unit for billing number")
    void shouldSaveAndUpdateBillingUnit_whenValidBillingProvided() throws Exception {
        Billingmaster master = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(master);
        master.setBillingNo(99999);
        committed(master);

        int count = dao.updateBillingUnitForBillingNumber("NIHRENASEIBE", 99999);
        assertThat(count).isEqualTo(1);
    }

    @Test
    @Tag("update")
    @DisplayName("should update billing unit for existing billing number")
    void shouldUpdateBillingUnit_whenBillingNumberExists() throws Exception {
        Billingmaster b = new Billingmaster();
        b.setBillingUnit("AS");
        b.setBillingNo(999);
        committed(b);

        int i = dao.updateBillingUnitForBillingNumber("BU", 999);
        assertThat(i).isEqualTo(1);
    }

    @Test
    @Tag("update")
    @DisplayName("should mark list of billings as billed")
    void shouldMarkListAsBilled_whenBillingNumbersProvided() throws Exception {
        Billingmaster b = new Billingmaster();
        b.setBillingUnit("AS");
        b.setBillingNo(999);
        committed(b);

        int i = dao.markListAsBilled(Arrays.asList(String.valueOf(b.getBillingmasterNo())));
        assertThat(i).isEqualTo(1);
    }

    @Test
    @Tag("read")
    @DisplayName("should return WCB by billing number")
    void shouldReturnWcb_whenBillingNoExists() throws Exception {
        WCB wcb = new WCB();
        EntityDataGenerator.generateTestDataForModelClass(wcb);
        wcb.setBilling_no(999);
        // provider_no column is INTEGER (from Wcb entity DDL) so must be numeric
        wcb.setProvider_no("123");
        dao.save(wcb);

        WCB found = dao.getWcbByBillingNo(999);
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(wcb.getId());
        assertThat(found.getBilling_no()).isEqualTo(999);
    }

    @Test
    @Tag("read")
    @DisplayName("should return null WCB when billing number does not exist")
    void shouldReturnNull_whenWcbBillingNoNotFound() throws Exception {
        WCB found = dao.getWcbByBillingNo(999999);
        assertThat(found).isNull();
    }

    @Test
    @Tag("read")
    @DisplayName("should return empty list for various field combinations with no matching data")
    void shouldReturnEmptyList_whenNoMatchingBillingMasterData() throws Exception {
        List<Object[]> results1 = dao.getBillingMasterByVariousFields("ST", null, null, null);
        assertThat(results1).isEmpty();

        List<Object[]> results2 = dao.getBillingMasterByVariousFields("ST", null, null, "2012-01-01");
        assertThat(results2).isEmpty();

        List<Object[]> results3 = dao.getBillingMasterByVariousFields("ST", null, "2011-01-01", "2012-01-01");
        assertThat(results3).isEmpty();

        List<Object[]> results4 = dao.getBillingMasterByVariousFields("ST", "01", null, null);
        assertThat(results4).isEmpty();

        List<Object[]> results5 = dao.getBillingMasterByVariousFields("ST", "01", "2011-01-01", "2012-01-01");
        assertThat(results5).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should filter persisted billing rows by provider, status and exclusive service dates")
    void shouldFilterPersistedBilling_whenProviderStatusAndDateRangeChange() {
        // Values the installed BC schema can hold: billingmaster.billingstatus is CHAR(1) and
        // billing.provider_no VARCHAR(6). MariaDB's packaged non-strict mode truncates a longer
        // value on insert, so the filter would no longer find the row it was given.
        String status = "R";
        String providerNo = "916405";
        Billing billing = new Billing();
        billing.setProviderNo(providerNo);
        committed(billing);
        fixtureBillingId = billing.getId();
        Billingmaster master = new Billingmaster();
        master.setBillingNo(billing.getId());
        master.setBillingstatus(status);
        master.setServiceDate("20260304");
        committed(master);
        fixtureMasterId = master.getBillingmasterNo();

        List<Object[]> results = dao.getBillingMasterByVariousFields(status, providerNo, "2026-03-03", "2026-03-05");
        assertThat(results).hasSize(1);
        assertThat(((Number) results.get(0)[0]).intValue()).isEqualTo(fixtureBillingId);
        assertThat(((Number) results.get(0)[18]).intValue()).isEqualTo(fixtureMasterId);
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, null, null)).hasSize(1);
        assertThat(dao.getBillingMasterByVariousFields(status, "916406", null, null)).isEmpty();
        assertThat(dao.getBillingMasterByVariousFields("S", providerNo, null, null)).isEmpty();
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, "2026-03-04", null)).isEmpty();
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, null, "2026-03-04")).isEmpty();

        Billingmaster invalid = new Billingmaster();
        invalid.setBillingNo(billing.getId());
        invalid.setBillingstatus(status);
        invalid.setServiceDate("20260230");
        committed(invalid);
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, null, null)).hasSize(2);
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, "2026-02-01", null))
                .extracting(row -> ((Number) row[18]).intValue()).containsExactly(fixtureMasterId);
        assertThat(dao.getBillingMasterByVariousFields(status, providerNo, null, "20260304")).isEmpty();
    }

    /** Adjust Bill once stored the date as it was typed, and those forms sort outside the compact dates. */
    @Test
    @Tag("read")
    @DisplayName("should find bills whose service date was stored as it was typed")
    void shouldFindTheBillOfThePeriod_whenItsServiceDateWasStoredAsTyped() {
        Billing billing = new Billing();
        billing.setProviderNo("916407");
        committed(billing);
        List<String> typed = List.of("20260105", "2026/1/5", "2026-1-5", "2026.1.5", "26/1/5", "260105");
        List<String> outside = List.of("20260228", "2026/2/8", "260228", "20251231", "2025/9/3", "251231", "20260230", "5/1/2026");
        committed(java.util.stream.Stream.concat(typed.stream(), outside.stream()).map(date -> {
            Billingmaster master = new Billingmaster();
            master.setBillingNo(billing.getId());
            master.setBillingstatus("R");
            master.setServiceDate(date);
            return master;
        }).toArray(Billingmaster[]::new));
        List<Integer> january = committedMasterIds.subList(0, typed.size());

        assertThat(dao.getBillingMasterByVariousFields("R", "916407", "2026-01-01", "2026-01-31"))
                .extracting(row -> ((Number) row[18]).intValue()).containsExactlyInAnyOrderElementsOf(january);
        assertThat(dao.getBillingMasterByVariousFields("R", "916407", "2026-01-01", "")).hasSize(typed.size() + 3);
        assertThat(dao.getBillingMasterByVariousFields("R", "916407", "", "2026-01-01")).hasSize(3);
        assertThat(dao.getBillingMasterByVariousFields("R", "916407", "2026-01-05", "2026-01-31")).isEmpty();
    }

    /** The column kept 2026/01/ of a typed 2026/01/15 and 2026/1/1 of 2026/1/15. The invoice has the whole date. */
    @Test
    @Tag("read")
    @DisplayName("should take the day from the invoice when the column cut the typed date")
    void shouldTakeTheDayFromTheInvoice_whenTheColumnCutTheTypedDate() {
        Billing billing = new Billing();
        billing.setProviderNo("916408");
        billing.setBillingDate(java.sql.Date.valueOf("2026-01-15"));
        committed(billing);
        committed(java.util.stream.Stream.of("2026/01/", "2026/1/1").map(date -> {
            Billingmaster master = new Billingmaster();
            master.setBillingNo(billing.getId());
            master.setBillingstatus("R");
            master.setServiceDate(date);
            return master;
        }).toArray(Billingmaster[]::new));

        assertThat(dao.getBillingMasterByVariousFields("R", "916408", "2026-01-14", "2026-01-16")).hasSize(2);
        assertThat(dao.getBillingMasterByVariousFields("R", "916408", "2025-12-31", "2026-01-15")).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return empty list for WCB report when no matching data")
    void shouldReturnEmptyList_whenNoWcbReportData() throws Exception {
        List<Object[]> results = dao.select_user_bill_report_wcb(1);
        assertThat(results).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return empty list for teleplan bill when no matching data")
    void shouldReturnEmptyList_whenNoTeleplanBillData() throws Exception {
        List<Billing> results = dao.search_teleplanbill(1);
        assertThat(results).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should return empty list when no billings match demo, code, and statuses")
    void shouldReturnEmptyList_whenNoBillingsMatchDemoCodeStatuses() throws Exception {
        List<Billingmaster> results = dao.findByDemoNoCodeAndStatuses(100, "10", Arrays.asList("A"));
        assertThat(results).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should find billings by demo number, code and statuses")
    void shouldReturnMatchingBillings_whenDemoNoCodeAndStatusesMatch() throws Exception {
        Billingmaster b1 = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(b1);
        b1.setDemographicNo(200);
        b1.setBillingCode("TESTCODE");
        b1.setBillingstatus("P");
        b1.setBillingNo(1001);

        Billingmaster b2 = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(b2);
        b2.setDemographicNo(200);
        b2.setBillingCode("TESTCODE");
        b2.setBillingstatus("A");
        b2.setBillingNo(1002);
        committed(b1, b2);

        // statuses is a NOT IN filter, so "A" excluded means b1 (status P) should be returned
        List<Billingmaster> results = dao.findByDemoNoCodeAndStatuses(200, "TESTCODE", Arrays.asList("A"));
        assertThat(results).hasSize(1);
        assertThat(results.get(0).getBillingmasterNo()).isEqualTo(b1.getBillingmasterNo());
    }

    @Test
    @Tag("read")
    @DisplayName("should return empty list when no billings match demo, code and year")
    void shouldReturnEmptyList_whenNoBillingsMatchDemoCodeYear() throws Exception {
        List<Billingmaster> results = dao.findByDemoNoCodeStatusesAndYear(100, new Date(), "CODE");
        assertThat(results).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should match serviceDate year prefix and exclude deleted or other-year rows")
    void shouldMatchServiceDateYearPrefixAndExcludeDeleted_whenSearchingByDemoCodeAndYear() throws Exception {
        Billingmaster inYear = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(inYear);
        inYear.setDemographicNo(201);
        inYear.setBillingCode("YR001");
        inYear.setBillingstatus("O");
        inYear.setServiceDate("20260304");
        inYear.setBillingNo(2001);

        Billingmaster deletedSameYear = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(deletedSameYear);
        deletedSameYear.setDemographicNo(201);
        deletedSameYear.setBillingCode("YR001");
        deletedSameYear.setBillingstatus("D");
        deletedSameYear.setServiceDate("20260304");
        deletedSameYear.setBillingNo(2002);

        Billingmaster priorYear = new Billingmaster();
        EntityDataGenerator.generateTestDataForModelClass(priorYear);
        priorYear.setDemographicNo(201);
        priorYear.setBillingCode("YR001");
        priorYear.setBillingstatus("O");
        priorYear.setServiceDate("20250304");
        priorYear.setBillingNo(2003);
        committed(inYear, deletedSameYear, priorYear);

        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(2026, java.util.Calendar.MARCH, 4, 0, 0, 0);
        List<Billingmaster> results = dao.findByDemoNoCodeStatusesAndYear(201, cal.getTime(), "YR001");
        assertThat(results)
                .extracting(Billingmaster::getBillingmasterNo)
                .containsExactly(inYear.getBillingmasterNo());
    }

    @Test
    @Tag("update")
    @DisplayName("should return zero when no billings match for update")
    void shouldReturnZero_whenNoBillingsMatchUpdateCriteria() throws Exception {
        int count = dao.updateBillingUnitForBillingNumber("XX", 999999);
        assertThat(count).isEqualTo(0);
    }

    @Test
    @Tag("update")
    @DisplayName("should return zero when marking empty list as billed")
    void shouldReturnZero_whenMarkingEmptyListAsBilled() throws Exception {
        int count = dao.markListAsBilled(Arrays.asList());
        assertThat(count).isEqualTo(0);
    }
}
