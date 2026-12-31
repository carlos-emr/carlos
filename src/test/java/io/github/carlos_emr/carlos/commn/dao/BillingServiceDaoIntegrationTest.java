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

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleChange;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleSelectedChange;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.web.ServiceCodeForm;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link BillingServiceDao} covering SLI code checks,
 * billing code lookups, search operations, edit operations, pricing,
 * and font style queries.
 *
 * <p>Migrated from legacy {@code BillingServiceDaoTest} (JUnit 4 / DaoTestFixtures)
 * with all 41 test scenarios preserved and strengthened assertions.</p>
 *
 * @since 2026-03-07
 * @see BillingServiceDao
 */
@DisplayName("BillingServiceDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("billing")
@Transactional
public class BillingServiceDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingServiceDao dao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final DateFormat dfm = new SimpleDateFormat("yyyyMMdd");

    private enum FirstDatedWrite { MANUAL, FORCE_IMPORT, SELECTED_IMPORT }

    @ParameterizedTest
    @EnumSource(FirstDatedWrite.class)
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a Schedule Apply waits for a concurrent Ontario dated fee write")
    void shouldPreserveOneFeeAndItsId_whenScheduleApplyWritersOverlap(FirstDatedWrite firstWrite) throws Exception {
        String code = "W998A";
        String date = "2092-06-15";
        String scheduleDate = "20920615";
        String scheduleEnd = "99999999";
        String firstDescription = "FAKE first dated fee";
        String secondDescription = "FAKE second dated fee";
        BigDecimal firstPrice = new BigDecimal("21.25");
        BigDecimal secondPrice = new BigDecimal("33.75");
        Date serviceDate = BillingDates.serviceDate(date);
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        boolean createdAnchor = Boolean.TRUE.equals(transactions.execute(status -> {
            assertThat(dao.findByServiceCodeAndDate(code, serviceDate)).isEmpty();
            if (entityManager.find(SecObjectName.class, "_admin.billing") != null) {
                return false;
            }
            SecObjectName anchor = new SecObjectName();
            anchor.setId("_admin.billing");
            entityManager.persist(anchor);
            return true;
        }));

        CountDownLatch firstRowWritten = new CountDownLatch(1);
        CountDownLatch firstMayCommit = new CountDownLatch(1);
        CountDownLatch contenderArrived = new CountDownLatch(1);
        CountDownLatch contenderReadFees = new CountDownLatch(1);
        AtomicBoolean contenderRequestedLock = new AtomicBoolean();
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(() -> transactions.execute(status -> {
                var importer = transactionalProxy(new FeeScheduleImportService(dao), FeeScheduleImportService.class);
                switch (firstWrite) {
                    case MANUAL -> {
                        var limits = new BillingPercLimitDao();
                        ReflectionTestUtils.setField(limits, "entityManager", entityManager);
                        var manual = transactionalProxy(new ServiceCodePersister(dao, limits), ServiceCodePersister.class);
                        assertThat(manual.addEntry(new ServiceCodeForm(code, code, null, firstDescription,
                                firstPrice.toPlainString(), "", date, "9999-12-31", false, "-1", null, null)).alert())
                                .isEqualTo("success");
                    }
                    case FORCE_IMPORT -> assertThat(importer.applyAll(List.of(new FeeScheduleChange(
                            code, null, firstPrice, null, "", scheduleDate, scheduleEnd, firstDescription, 1, true)))
                            .changes()).hasSize(1);
                    case SELECTED_IMPORT -> assertThat(importer.applySelected(List.of(new FeeScheduleSelectedChange(
                            code, firstPrice, scheduleDate, scheduleEnd, firstDescription))).changes()).hasSize(1);
                }
                var rows = dao.findByServiceCodeAndDate(code, serviceDate);
                assertThat(rows).hasSize(1);
                firstRowWritten.countDown();
                awaitFeeWriter(firstMayCommit);
                return rows.getFirst().getId();
            }));
            awaitFeeWriter(firstRowWritten);
            var second = workers.submit(() -> {
                // Observe the lock attempt before the DAO call. Without the lock, wait for the
                // contender to finish reading empty history before committing the first row.
                BillingServiceDao contenderDao = (BillingServiceDao) Proxy.newProxyInstance(
                        BillingServiceDao.class.getClassLoader(), new Class<?>[]{BillingServiceDao.class},
                        (proxy, method, args) -> {
                            if ("lockForDatedFeeWrite".equals(method.getName())) {
                                contenderRequestedLock.set(true);
                                contenderArrived.countDown();
                            }
                            try {
                                Object result = method.invoke(dao, args);
                                if ("findByServiceCode".equals(method.getName())) {
                                    contenderReadFees.countDown();
                                    contenderArrived.countDown();
                                }
                                return result;
                            } catch (InvocationTargetException e) {
                                throw e.getCause();
                            }
                        });
                var importer = transactionalProxy(new FeeScheduleImportService(contenderDao), FeeScheduleImportService.class);
                if (firstWrite == FirstDatedWrite.SELECTED_IMPORT) {
                    return importer.applyAll(List.of(new FeeScheduleChange(
                            code, firstPrice, secondPrice, secondPrice.subtract(firstPrice), "",
                            scheduleDate, scheduleEnd, secondDescription, 1, false)));
                }
                return importer.applySelected(List.of(new FeeScheduleSelectedChange(
                        code, secondPrice, scheduleDate, scheduleEnd, secondDescription)));
            });
            awaitFeeWriter(contenderArrived);
            if (contenderRequestedLock.get()) {
                assertThat(contenderReadFees.await(300, TimeUnit.MILLISECONDS))
                        .as("the contender cannot read fee versions while the first writer holds the lock")
                        .isFalse();
            }
            firstMayCommit.countDown();
            int firstId = first.get(15, TimeUnit.SECONDS);
            assertThat(second.get(15, TimeUnit.SECONDS).changes()).hasSize(1);
            assertThat(dao.findByServiceCodeAndDate(code, serviceDate)).singleElement().satisfies(row -> {
                assertThat(row.getId()).isEqualTo(firstId);
                assertThat(row.getRegion()).isEqualTo("ON");
                assertThat(row.getValue()).isEqualTo(secondPrice.toPlainString());
                assertThat(row.getDescription()).isEqualTo(firstDescription);
            });
        } finally {
            firstMayCommit.countDown();
            workers.shutdown();
            assertThat(workers.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
            transactions.executeWithoutResult(status -> {
                entityManager.createQuery("delete from BillingService where serviceCode = :code "
                                + "and billingserviceDate = :date and region = 'ON' and description in :descriptions")
                        .setParameter("code", code).setParameter("date", serviceDate)
                        .setParameter("descriptions", List.of(firstDescription, secondDescription)).executeUpdate();
                if (createdAnchor) {
                    entityManager.remove(entityManager.find(SecObjectName.class, "_admin.billing"));
                }
            });
        }
    }

    private <T> T transactionalProxy(T target, Class<T> type) {
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return type.cast(proxy.getProxy());
    }

    private static void awaitFeeWriter(CountDownLatch reached) {
        try {
            assertThat(reached.await(15, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while coordinating fee transactions", e);
        }
    }

    /**
     * Creates a BillingService with code and date.
     */
    private BillingService createBillingService(String code, String date) throws Exception {
        BillingService bs = new BillingService();
        EntityDataGenerator.generateTestDataForModelClass(bs);
        bs.setServiceCode(code);
        bs.setBillingserviceDate(new Date(dfm.parse(date).getTime()));
        return bs;
    }

    /**
     * Creates a BillingService with code, region, and date.
     */
    private BillingService createBillingServiceWithRegion(String code, String region, String date) throws Exception {
        BillingService bs = new BillingService();
        EntityDataGenerator.generateTestDataForModelClass(bs);
        bs.setServiceCode(code);
        bs.setRegion(region);
        bs.setBillingserviceDate(new Date(dfm.parse(date).getTime()));
        return bs;
    }

    /**
     * Creates a BillingService with code, region, date, and description.
     */
    private BillingService createBillingServiceWithDesc(String code, String region, String date, String description) throws Exception {
        BillingService bs = new BillingService();
        EntityDataGenerator.generateTestDataForModelClass(bs);
        bs.setServiceCode(code);
        bs.setRegion(region);
        bs.setBillingserviceDate(new Date(dfm.parse(date).getTime()));
        bs.setDescription(description);
        return bs;
    }

    @Nested
    @DisplayName("getBillingCodeAttr")
    class GetBillingCodeAttr {

        @Test
        @Tag("read")
        @DisplayName("should return result without error for any service code")
        void shouldReturnResult_forAnyServiceCode() throws Exception {
            List<BillingService> result = dao.getBillingCodeAttr("A001A");
            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("codeRequiresSLI")
    class CodeRequiresSLI {

        @Test
        @Tag("query")
        @DisplayName("should return true when service code matches and SLI flag is true")
        void shouldReturnTrue_whenServiceCodeMatchesAndSliFlagTrue() throws Exception {
            BillingService bs = new BillingService();
            EntityDataGenerator.generateTestDataForModelClass(bs);
            bs.setServiceCode("service001");
            bs.setSliFlag(true);
            dao.persist(bs);

            assertThat(dao.codeRequiresSLI("service001")).isTrue();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when service code does not match and SLI flag is true")
        void shouldReturnFalse_whenServiceCodeMismatchAndSliFlagTrue() throws Exception {
            BillingService bs = new BillingService();
            EntityDataGenerator.generateTestDataForModelClass(bs);
            bs.setServiceCode("service002");
            bs.setSliFlag(true);
            dao.persist(bs);

            assertThat(dao.codeRequiresSLI("service001")).isFalse();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when service code matches and SLI flag is false")
        void shouldReturnFalse_whenServiceCodeMatchesAndSliFlagFalse() throws Exception {
            BillingService bs = new BillingService();
            EntityDataGenerator.generateTestDataForModelClass(bs);
            bs.setServiceCode("service001");
            bs.setSliFlag(false);
            dao.persist(bs);

            assertThat(dao.codeRequiresSLI("service001")).isFalse();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when service code does not match and SLI flag is false")
        void shouldReturnFalse_whenServiceCodeMismatchAndSliFlagFalse() throws Exception {
            BillingService bs = new BillingService();
            EntityDataGenerator.generateTestDataForModelClass(bs);
            bs.setServiceCode("service002");
            bs.setSliFlag(false);
            dao.persist(bs);

            assertThat(dao.codeRequiresSLI("service001")).isFalse();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when table is empty")
        void shouldReturnFalse_whenTableIsEmpty() throws Exception {
            assertThat(dao.codeRequiresSLI("service001")).isFalse();
        }
    }

    @Nested
    @DisplayName("findBillingCodesByCode(code, region)")
    class FindBillingCodesByCodeRegion {

        @Test
        @Tag("query")
        @DisplayName("should return matching codes filtered by code and region, ordered by date")
        void shouldReturnMatchingCodes_filteredByCodeAndRegionOrderedByDate() throws Exception {
            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20080101");
            BillingService bs2 = createBillingServiceWithRegion("service001", "BC", "20010101");
            BillingService bs3 = createBillingServiceWithRegion("service002", "ON", "20010101");
            BillingService bs4 = createBillingServiceWithRegion("service002", "BC", "20010101");
            BillingService bs5 = createBillingServiceWithRegion("service001", "ON", "20120101");
            BillingService bs6 = createBillingServiceWithRegion("service001", "ON", "20100101");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);
            dao.persist(bs6);

            List<BillingService> result = dao.findBillingCodesByCode("service001", "ON");

            assertThat(result).hasSize(3);
            assertThat(result).containsExactly(bs1, bs6, bs5);
        }
    }

    @Nested
    @DisplayName("findByServiceCode")
    class FindByServiceCode {

        @Test
        @Tag("query")
        @DisplayName("should return matching codes ordered by date descending")
        void shouldReturnMatchingCodes_orderedByDateDescending() throws Exception {
            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20080101");
            BillingService bs2 = createBillingServiceWithRegion("service001", "ON", "20120101");
            BillingService bs3 = createBillingServiceWithRegion("service001", "ON", "20100101");
            BillingService bs4 = createBillingServiceWithRegion("service002", "ON", "20100101");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);

            List<BillingService> result = dao.findByServiceCode("service001");

            assertThat(result).hasSize(3);
            assertThat(result).containsExactly(bs2, bs3, bs1);
        }
    }

    @Nested
    @DisplayName("findBillingCodesByCode(code, region, order)")
    class FindBillingCodesByCodeRegionOrder {

        @Test
        @Tag("query")
        @DisplayName("should return newest matching record when order is 1")
        void shouldReturnNewestRecord_whenOrderIsOne() throws Exception {
            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20090101");
            BillingService bs2 = createBillingServiceWithRegion("service001", "ON", "20100101");
            BillingService bs3 = createBillingServiceWithRegion("service001", "BC", "20090101");
            BillingService bs4 = createBillingServiceWithRegion("service002", "ON", "20090101");
            BillingService bs5 = createBillingServiceWithRegion("service001", "ON", "20090102");
            BillingService bs6 = createBillingServiceWithRegion("service001", "ON", "20090102");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);
            dao.persist(bs6);

            List<BillingService> result = dao.findBillingCodesByCode("service001", "ON", 1);

            assertThat(result).hasSize(1);
            assertThat(result).containsExactly(bs2);
        }
    }

    @Nested
    @DisplayName("findBillingCodesByCode(code, region, date, order)")
    class FindBillingCodesByCodeRegionDateOrder {

        @Test
        @Tag("query")
        @DisplayName("should return matching codes within date range when using order")
        void shouldReturnMatchingCodes_withinDateRangeWhenUsingOrder() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20090101");
            BillingService bs2 = createBillingServiceWithRegion("service001", "ON", "20100101");
            BillingService bs3 = createBillingServiceWithRegion("service001", "BC", "20090101");
            BillingService bs4 = createBillingServiceWithRegion("service002", "ON", "20090101");
            BillingService bs5 = createBillingServiceWithRegion("service001", "ON", "20090102");
            BillingService bs6 = createBillingServiceWithRegion("service001", "ON", "20090102");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);
            dao.persist(bs6);

            List<BillingService> result = dao.findBillingCodesByCode("service001", "ON", date, 1);

            assertThat(result).hasSize(2);
            assertThat(result).containsExactly(bs5, bs6);
        }

        @Test
        @Tag("query")
        @DisplayName("should return matching codes without ordering when order value is high")
        void shouldReturnMatchingCodes_withoutOrderingWhenOrderValueHigh() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20090101");
            BillingService bs2 = createBillingServiceWithRegion("service001", "ON", "20090101");

            dao.persist(bs1);
            dao.persist(bs2);

            List<BillingService> result = dao.findBillingCodesByCode("service001", "ON", date, 11);

            assertThat(result).hasSize(2);
            assertThat(result).containsExactly(bs1, bs2);
        }
    }

    @Nested
    @DisplayName("searchDescBillingCode")
    class SearchDescBillingCode {

        @Test
        @Tag("query")
        @DisplayName("should return description of newest valid billing service")
        void shouldReturnDescription_ofNewestValidBillingService() throws Exception {
            createAndPersistBillingServiceWithDesc("service001", "ON", "20090101", "Service 1 description.");
            createAndPersistBillingServiceWithDesc("service001", "ON", "20090101", "-----");
            createAndPersistBillingServiceWithDesc("service001", "ON", "20090101", "");
            createAndPersistBillingServiceWithDesc("service001", "ON", "20090101", "----");
            createAndPersistBillingServiceWithDesc("service001", "BC", "20090101", "Valid description.");
            createAndPersistBillingServiceWithDesc("service002", "ON", "20090101", "Valid description.");
            createAndPersistBillingServiceWithDesc("service001", "ON", "20100101", "Service 7 description.");
            createAndPersistBillingServiceWithDesc("service001", "ON", "20110101", "Service 8 description.");

            String result = dao.searchDescBillingCode("service001", "ON");

            assertThat(result).isEqualTo("Service 8 description.");
        }

        @Test
        @Tag("query")
        @DisplayName("should return default dashes when no matching records")
        void shouldReturnDefaultDashes_whenNoMatchingRecords() throws Exception {
            String result = dao.searchDescBillingCode("service001", "ON");

            assertThat(result).isEqualTo("----");
        }

        private void createAndPersistBillingServiceWithDesc(String code, String region, String date, String desc) throws Exception {
            BillingService bs = createBillingServiceWithDesc(code, region, date, desc);
            dao.persist(bs);
        }
    }

    @Nested
    @DisplayName("search(str, region, date)")
    class Search {

        @Test
        @Tag("search")
        @DisplayName("should return matching services by code or description within date range")
        void shouldReturnMatchingServices_byCodeOrDescriptionWithinDateRange() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService bs1 = createBillingServiceWithDesc("service001", "ON", "20090101", "Service 1 description.");
            BillingService bs2 = createBillingServiceWithDesc("some service", "ON", "20090101", "service001");
            BillingService bs3 = createBillingServiceWithDesc("service001", "ON", "20100101", "service001");
            BillingService bs4 = createBillingServiceWithDesc("service001", "BC", "20090101", "service001");
            BillingService bs5 = createBillingServiceWithDesc("service001", "BC", "20090101", "service001   ");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);

            List<BillingService> result = dao.search("service001", "ON", date);

            assertThat(result).hasSize(2);
            assertThat(result).containsExactly(bs1, bs2);
        }

        @Test
        @Tag("search")
        @DisplayName("should return empty list when no matching records exist")
        void shouldReturnEmptyList_whenNoMatchingRecords() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            List<BillingService> result = dao.search("service001", "ON", date);

            assertThat(result).isEmpty();
        }

        @Test
        @Tag("search")
        @DisplayName("should return non-null list even with no results")
        void shouldReturnNonNullList_whenNoResults() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            List<BillingService> result = dao.search("service001", "ON", date);

            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("searchBillingCode(query, region)")
    class SearchBillingCodeQueryRegion {

        @Test
        @Tag("search")
        @DisplayName("should return latest matching billing code by query and region")
        void shouldReturnLatestMatchingCode_byQueryAndRegion() throws Exception {
            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20070101");
            BillingService bs2 = createBillingServiceWithRegion("service0012345", "ON", "20080101");
            BillingService bs3 = createBillingServiceWithRegion("service001 test", "ON", "20090101");
            BillingService bs4 = createBillingServiceWithRegion("service001", "ON", "20100101");
            BillingService bs5 = createBillingServiceWithRegion("service001", "BC", "20090101");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);

            BillingService result = dao.searchBillingCode("service001", "ON");

            assertThat(result).isEqualTo(bs4);
        }
    }

    @Nested
    @DisplayName("searchBillingCode(query, region, date)")
    class SearchBillingCodeQueryRegionDate {

        @Test
        @Tag("search")
        @DisplayName("should return latest matching billing code within date range")
        void shouldReturnLatestMatchingCode_withinDateRange() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService bs1 = createBillingServiceWithRegion("service001", "ON", "20070101");
            BillingService bs2 = createBillingServiceWithRegion("service0012345", "ON", "20080101");
            BillingService bs3 = createBillingServiceWithRegion("service001 test", "ON", "20090101");
            BillingService bs4 = createBillingServiceWithRegion("service001", "ON", "20100101");
            BillingService bs5 = createBillingServiceWithRegion("service001", "BC", "20090101");

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);
            dao.persist(bs4);
            dao.persist(bs5);

            BillingService result = dao.searchBillingCode("service001", "ON", date);

            assertThat(result).isEqualTo(bs3);
        }

        @Test
        @Tag("search")
        @DisplayName("should return null when no matching records within date range")
        void shouldReturnNull_whenNoMatchingRecords() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService result = dao.searchBillingCode("service001", "ON", date);

            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("searchPrivateBillingCode")
    class SearchPrivateBillingCode {

        @Test
        @Tag("search")
        @DisplayName("should return null when no private billing codes exist")
        void shouldReturnNull_whenNoPrivateBillingCodesExist() throws Exception {
            Date date = new Date(dfm.parse("20091231").getTime());

            BillingService result = dao.searchPrivateBillingCode("_protected01", date);

            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("editBillingCodeDesc")
    class EditBillingCodeDesc {

        @Test
        @Tag("update")
        @DisplayName("should update description and value for billing code")
        void shouldUpdateDescriptionAndValue_forBillingCode() throws Exception {
            BillingService bs = createBillingService("Some service", "20091231");
            dao.persist(bs);
            hibernateTemplate.flush();

            boolean pass = dao.editBillingCodeDesc("New description", "value1", bs.getId());

            assertThat(pass).isTrue();

            BillingService updated = dao.find(bs.getId());
            assertThat(updated.getDescription()).isEqualTo("New description");
            assertThat(updated.getValue()).isEqualTo("value1");
        }
    }

    @Nested
    @DisplayName("editBillingCode")
    class EditBillingCode {

        @Test
        @Tag("update")
        @DisplayName("should update value for billing code")
        void shouldUpdateValue_forBillingCode() throws Exception {
            BillingService bs = createBillingService("Some service", "20090101");
            dao.persist(bs);
            hibernateTemplate.flush();

            boolean pass = dao.editBillingCode("value1", bs.getId());

            assertThat(pass).isTrue();

            BillingService updated = dao.find(bs.getId());
            assertThat(updated.getValue()).isEqualTo("value1");
        }
    }

    @Nested
    @DisplayName("getLatestServiceDate")
    class GetLatestServiceDate {

        @Test
        @Tag("query")
        @DisplayName("should return latest service date before the given end date")
        void shouldReturnLatestServiceDate_beforeGivenEndDate() throws Exception {
            Date endDate = new Date(dfm.parse("20091231").getTime());

            BillingService bs1 = createBillingService("service001", "20080101");
            BillingService bs2 = createBillingService("service001", "20090101");
            BillingService bs3 = createBillingService("service001", "20100101");

            dao.persist(bs3);
            dao.persist(bs2);
            dao.persist(bs1);

            Date result = dao.getLatestServiceDate(endDate, "service001");

            assertThat(result).isEqualTo(bs2.getBillingserviceDate());
        }
    }

    @Nested
    @DisplayName("getUnitPrice")
    class GetUnitPrice {

        @Test
        @Tag("query")
        @DisplayName("should return value and GST flag for matching service within date range")
        void shouldReturnValueAndGstFlag_forMatchingServiceWithinDateRange() throws Exception {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");

            BillingService bs1 = createBillingService("service001", "00000000");
            bs1.setBillingserviceDate(sdf.parse("2008-01-01"));
            bs1.setValue("value1");
            bs1.setGstFlag(true);

            BillingService bs2 = createBillingService("service001", "00000000");
            bs2.setBillingserviceDate(sdf.parse("2009-01-01"));
            bs2.setValue("value2");
            bs2.setGstFlag(true);

            BillingService bs3 = createBillingService("service001", "00000000");
            bs3.setBillingserviceDate(sdf.parse("2010-01-01"));
            bs3.setValue("value3");
            bs3.setGstFlag(true);

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);

            Object[] result = dao.getUnitPrice("service001", sdf.parse("2009-12-31"));

            assertThat(result).isNotNull();
            assertThat(result).hasSize(2);
            assertThat(result[0]).isEqualTo("value2");
            assertThat(result[1]).isEqualTo(true);
        }

        @Test
        @Tag("query")
        @DisplayName("should return null when no matching service exists")
        void shouldReturnNull_whenNoMatchingServiceExists() throws Exception {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");

            Object[] result = dao.getUnitPrice("service001", sdf.parse("2009-12-31"));

            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("getUnitPercentage")
    class GetUnitPercentage {

        @Test
        @Tag("query")
        @DisplayName("should return percentage for matching service within date range")
        void shouldReturnPercentage_forMatchingServiceWithinDateRange() throws Exception {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");

            BillingService bs1 = createBillingService("service001", "20080101");
            bs1.setPercentage("20");
            BillingService bs2 = createBillingService("service001", "20090101");
            bs2.setPercentage("40");
            BillingService bs3 = createBillingService("service001", "20100101");
            bs3.setPercentage("60");

            dao.persist(bs3);
            dao.persist(bs2);
            dao.persist(bs1);

            String result = dao.getUnitPercentage("service001", sdf.parse("2009-12-31"));

            assertThat(result).isEqualTo("40");
        }

        @Test
        @Tag("query")
        @DisplayName("should return null when no matching service for percentage")
        void shouldReturnNull_whenNoMatchingServiceForPercentage() throws Exception {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");

            Object[] result = dao.getUnitPrice("service001", sdf.parse("2009-12-31"));

            assertThat(result).isNull();
        }
    }

    @Nested
    @DisplayName("findBillingCodesByFontStyle")
    class FindBillingCodesByFontStyle {

        @Test
        @Tag("query")
        @DisplayName("should return billing codes matching display style")
        void shouldReturnBillingCodes_matchingDisplayStyle() throws Exception {
            int displayStyle = 1111;

            BillingService bs1 = createBillingService("service001", "20080101");
            bs1.setDisplayStyle(displayStyle);

            BillingService bs2 = createBillingService("service001", "20090101");
            bs2.setDisplayStyle(1112);

            BillingService bs3 = createBillingService("service001", "20100101");
            bs3.setDisplayStyle(displayStyle);

            dao.persist(bs1);
            dao.persist(bs2);
            dao.persist(bs3);

            List<BillingService> result = dao.findBillingCodesByFontStyle(displayStyle);

            assertThat(result).hasSize(2);
            assertThat(result).containsExactly(bs1, bs3);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no matching display style")
        void shouldReturnEmpty_whenNoMatchingDisplayStyle() throws Exception {
            List<BillingService> result = dao.findBillingCodesByFontStyle(1111);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByRegionGroupAndType")
    class FindByRegionGroupAndType {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any region, group, and type")
        void shouldReturnNonNull_forAnyRegionGroupAndType() throws Exception {
            List<BillingService> result = dao.findByRegionGroupAndType("REG", "GRP", "TYP");

            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("findByServiceCodeOrDescription")
    class FindByServiceCodeOrDescription {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any service code")
        void shouldReturnNonNull_forAnyServiceCode() throws Exception {
            List<BillingService> result = dao.findByServiceCodeOrDescription("VOTGVNO");

            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("findMostRecentByServiceCode")
    class FindMostRecentByServiceCode {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any service code")
        void shouldReturnNonNull_forAnyServiceCode() throws Exception {
            List<BillingService> result = dao.findMostRecentByServiceCode("VOTGVNO");

            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("findByServiceCodeAndDate")
    class FindByServiceCodeAndDate {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any service code and date")
        void shouldReturnNonNull_forAnyServiceCodeAndDate() throws Exception {
            List<BillingService> result = dao.findByServiceCodeAndDate("PRSHA", new Date());

            assertThat(result).isNotNull();
        }

        @Test
        @Tag("query")
        @DisplayName("should find the row with a future effective date, and only that row")
        void shouldFindTheRow_byServiceCodeAndAFutureDate() throws Exception {
            // The fee schedule import (#7154 D3) looks a future-dated row up this way, so a
            // re-uploaded future file updates that row instead of adding a second one.
            BillingService future = createBillingService("A765A", "20270401");
            BillingService current = createBillingService("A765A", "20260401");
            dao.persist(future);
            dao.persist(current);
            // BillingServiceDao is a JPA DAO, so its writes are flushed through the EntityManager.
            entityManager.flush();

            List<BillingService> result =
                    dao.findByServiceCodeAndDate("A765A", new Date(dfm.parse("20270401").getTime()));

            assertThat(result).extracting(BillingService::getId).containsExactly(future.getId());
        }
    }

    @Nested
    @DisplayName("findGst")
    class FindGst {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any code and date")
        void shouldReturnNonNull_forAnyCodeAndDate() throws Exception {
            List<BillingService> result = dao.findGst("CODE", new Date());

            assertThat(result).isNotNull();
        }
    }

    @Nested
    @DisplayName("findByServiceCodeAndLatestDate")
    class FindByServiceCodeAndLatestDate {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any service code and date")
        void shouldReturnNonNull_forAnyServiceCodeAndDate() throws Exception {
            assertThat(dao.findByServiceCodeAndLatestDate("CDO", new Date())).isNotNull();
        }
    }

    @Nested
    @DisplayName("findBillingCodesByCodeAndTerminationDate")
    class FindBillingCodesByCodeAndTerminationDate {

        @Test
        @Tag("query")
        @DisplayName("should return non-null result for any code and termination date")
        void shouldReturnNonNull_forAnyCodeAndTerminationDate() throws Exception {
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("CDE", new Date())).isNotNull();
        }

        @Test
        @Tag("query")
        @DisplayName("should find an underscore private code by its literal value")
        void shouldFindUnderscoreCode_byLiteralValue() throws Exception {
            BillingService bs = createBillingService("_OMA_A003", "20260101");
            bs.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(bs);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_A003", new Date()))
                    .containsExactly("_OMA_A003");
            // A LIKE-style escaped value is not the stored code under an equality match.
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("\\_OMA\\_A003", new Date()))
                    .isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should not treat underscore as a single-character wildcard")
        void shouldNotMatchOtherCodes_whenCodeContainsUnderscore() throws Exception {
            BillingService bs = createBillingService("XOMAXA003", "20260101");
            bs.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(bs);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_A003", new Date())).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should reject a code used before its first effective date")
        void shouldReturnEmpty_whenServiceDateIsBeforeEffectiveDate() throws Exception {
            // _OMA_F09 takes effect 2026-03-01 (the 2026 OMA uninsured fee rows).
            BillingService bs = createBillingService("_OMA_F09", "20260301");
            bs.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(bs);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F09", day("20260201"))).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should accept a code used on or after its effective date")
        void shouldReturnCode_whenServiceDateIsOnOrAfterEffectiveDate() throws Exception {
            BillingService bs = createBillingService("_OMA_F09", "20260301");
            bs.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(bs);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F09", day("20260301")))
                    .containsExactly("_OMA_F09");
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F09", day("20260415")))
                    .containsExactly("_OMA_F09");
        }

        @Test
        @Tag("query")
        @DisplayName("should still reject a code whose row in effect has terminated")
        void shouldReturnEmpty_whenRowInEffectHasTerminated() throws Exception {
            BillingService bs = createBillingService("A007A", "20200101");
            bs.setTerminationDate(new Date(dfm.parse("20251231").getTime()));
            dao.persist(bs);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("A007A", day("20250601")))
                    .containsExactly("A007A");
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("A007A", day("20260201"))).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should judge termination on the row in effect, not on any row for the code")
        void shouldUseRowInEffect_whenCodeHasSeveralRows() throws Exception {
            // An older row that has terminated must not keep the code valid ...
            BillingService old = createBillingService("A007A", "20200101");
            old.setTerminationDate(new Date(dfm.parse("20221231").getTime()));
            dao.persist(old);
            // ... and a newer, still-open row is what counts once it is in effect.
            BillingService current = createBillingService("A007A", "20230101");
            current.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(current);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("A007A", day("20260201")))
                    .containsExactly("A007A");
            // Between the old row's termination and the new row's effective date nothing applies.
            BillingService gapOld = createBillingService("B007A", "20200101");
            gapOld.setTerminationDate(new Date(dfm.parse("20221231").getTime()));
            dao.persist(gapOld);
            BillingService gapNew = createBillingService("B007A", "20240101");
            gapNew.setTerminationDate(new Date(dfm.parse("99991231").getTime()));
            dao.persist(gapNew);
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("B007A", day("20230601"))).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should reject the newest duplicate fee when it has terminated")
        void shouldRejectNewestDuplicate_whenOlderDuplicateIsActive() throws Exception {
            BillingService older = createBillingService("_OMA_F10", "20260301");
            older.setTerminationDate(day("99991231"));
            dao.persist(older);
            BillingService newer = createBillingService("_OMA_F10", "20260301");
            newer.setTerminationDate(day("20260401"));
            dao.persist(newer);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F10", day("20260315")))
                    .containsExactly("_OMA_F10");
            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F10", day("20260401")))
                    .isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should accept the newest duplicate fee when the older duplicate has terminated")
        void shouldAcceptNewestDuplicate_whenOlderDuplicateHasTerminated() throws Exception {
            BillingService older = createBillingService("_OMA_F10", "20260301");
            older.setTerminationDate(day("20260401"));
            dao.persist(older);
            BillingService newer = createBillingService("_OMA_F10", "20260301");
            newer.setTerminationDate(day("99991231"));
            dao.persist(newer);

            assertThat(dao.findBillingCodesByCodeAndTerminationDate("_OMA_F10", day("20260401")))
                    .containsExactly("_OMA_F10");
        }

        private Date day(String yyyymmdd) throws Exception {
            return new Date(dfm.parse(yyyymmdd).getTime());
        }
    }

    /**
     * Issue #5307: fee rows no longer carry the EAGER percentage-limit collection, whose
     * {@code mappedBy} joined {@code billingperclimit.service_code} to the row's numeric id.
     * These tests keep limit rows in the table for real codes, which that join could not
     * read: H2 refused to compare the code with the id, and MariaDB matched nothing. The
     * {@code Y53..X} codes appear in no seeded fee schedule, so the Flyway schema run sees
     * only these rows.
     */
    @Nested
    @DisplayName("fetch plan (issue #5307)")
    class FetchPlan {

        @Test
        @Tag("read")
        @DisplayName("should read a list of fee rows in one statement")
        void shouldReadListOfFeeRows_inOneStatement() throws Exception {
            List<String> codes = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                BillingService row = createBillingServiceWithRegion("Y53" + (10 + i) + "X", "ON", "20200101");
                dao.persist(row);
                codes.add(row.getServiceCode());
                persistLimit(row.getServiceCode(), "20190101", "1.00", "9.00");
            }
            entityManager.flush();
            entityManager.clear();

            List<BillingService> rows = countingStatements(() -> dao.findByServiceCodes(codes), 1);

            assertThat(rows).hasSize(20).extracting(BillingService::getServiceCode).containsExactlyInAnyOrderElementsOf(codes);
        }

        @Test
        @Tag("read")
        @DisplayName("should read a fee row by id and by code when its code has percentage limits")
        void shouldReadFeeRow_whenItsCodeHasPercentageLimits() throws Exception {
            BillingService row = createBillingServiceWithRegion("Y5340X", "ON", "20200101");
            row.setPercentage("0.50");
            dao.persist(row);
            persistLimit("Y5340X", "20190101", "1.00", "9.00");
            entityManager.flush();
            entityManager.clear();

            BillingService byId = countingStatements(() -> dao.find(row.getId()), 1);
            entityManager.clear();
            BillingService byCode = dao.searchBillingCode("Y5340X", "ON", day("20210101"));

            assertThat(byId.getServiceCode()).isEqualTo("Y5340X");
            assertThat(byCode.getId()).isEqualTo(row.getId());
            assertThat(byCode.getPercentage()).isEqualTo("0.50");
        }

        @Test
        @Tag("read")
        @DisplayName("should serialize a detached fee row the way the BC edit-code response does")
        void shouldSerializeDetachedFeeRow_likeTheBcEditCodeResponse() throws Exception {
            BillingService row = createBillingServiceWithRegion("Y5341X", "BC", "20200101");
            row.setValue("12.34");
            dao.persist(row);
            persistLimit("Y5341X", "20190101", "1.00", "9.00");
            entityManager.flush();
            entityManager.clear();
            BillingService found = dao.find(row.getId());
            entityManager.clear();

            // BillingEditCodeController serializes the row it loaded, outside any transaction.
            JsonNode json = new ObjectMapper().valueToTree(found);

            assertThat(json.get("value").asText()).isEqualTo("12.34");
            assertThat(json.has("billingserviceDate")).isTrue();
            assertThat(json.has("terminationDate")).isTrue();
            assertThat(json.has("billingPercLimit")).isFalse();
        }

        private void persistLimit(String code, String effective, String min, String max) throws Exception {
            BillingPercLimit limit = new BillingPercLimit();
            limit.setService_code(code);
            limit.setEffective_date(day(effective));
            limit.setMin(min);
            limit.setMax(max);
            entityManager.persist(limit);
        }

        private Date day(String yyyymmdd) throws Exception {
            return new Date(dfm.parse(yyyymmdd).getTime());
        }
    }

    /** Runs the read with Hibernate statistics on and asserts how many JDBC statements it prepared. */
    private <T> T countingStatements(Supplier<T> read, long expectedStatements) {
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            T result = read.get();
            assertThat(statistics.getPrepareStatementCount()).as("JDBC statements prepared").isEqualTo(expectedStatements);
            assertThat(statistics.getCollectionLoadCount()).as("collections loaded").isZero();
            return result;
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
    }
}
