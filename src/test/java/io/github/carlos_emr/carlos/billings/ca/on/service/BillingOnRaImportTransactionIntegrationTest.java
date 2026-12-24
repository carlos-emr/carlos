/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.RaHeader;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.apache.commons.codec.digest.DigestUtils;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Runs {@link BillingOnRaService#importRAFile} through a real transactional proxy, the real
 * transaction manager and the real RA DAOs on H2, so a refused renamed copy is shown to leave
 * nothing committed: the refusal is decided after every payment-date group of the file was
 * written, and only the class's {@code rollbackFor = Exception.class} takes those rows back.
 *
 * <p>The test itself runs outside a transaction so each import commits or rolls back on its own;
 * every row it can leave is removed after each test.</p>
 *
 * @since 2026-12-10
 */
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class BillingOnRaImportTransactionIntegrationTest extends CarlosTestBase {
    private static final String STORED_FILE = "PA9901.001";
    private static final String RENAMED_COPY = "PA9901.001-2";
    private static final List<String> FILES = List.of(STORED_FILE, RENAMED_COPY);
    private static final String CLAIM = "CLAIM990001";

    @Autowired private PlatformTransactionManager transactions;
    @Autowired private RaHeaderDao raHeaderDao;
    @Autowired private DataSource dataSource;
    @Autowired private RaDetailDao raDetailDao;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    @TempDir Path documentDir;
    private String previousDocumentDir;
    private BillingOnRaService service;

    @BeforeEach
    void setUp() throws SQLException {
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toAbsolutePath().toString());
        installH2NamedLockAliases();
        service = transactionalService(raHeaderDao);
        deleteRows();
    }

    private BillingOnRaService transactionalService(RaHeaderDao headers) {
        var factory = new ProxyFactory(new BillingOnRaService(raDetailDao, headers, mock(BillingONCHeader1Dao.class)));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (BillingOnRaService) factory.getProxy();
    }

    @AfterEach
    void tearDown() {
        deleteRows();
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

    @Test
    void shouldCommitNothingFromTheFirstGroup_whenALaterGroupIsARenamedCopy() throws Exception {
        storeImportedHeader("123.45");
        Files.write(documentDir.resolve(STORED_FILE), List.of(h1("20261115", "000012345"), h4("00000002"), h5()));
        Path file = documentDir.resolve(RENAMED_COPY);
        Files.write(file, List.of(
                h1("20261101", "000099999"), h4("00000001"), h5(),
                h1("20261115", "000012345"), h4("00000002"), h5()));

        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refusal -> assertThat(refusal.isConfirmedCopy()).isFalse());

        assertThat(headersOf(RENAMED_COPY)).isEmpty();
        assertThat(detailCount()).isZero();
        assertThat(headersOf(STORED_FILE)).extracting(RaHeader::getTotalAmount).containsExactly("123.45");
    }

    @Test
    void shouldKeepEachPaymentDatesCountsAndHash_whenRefreshingOneDescription() throws Exception {
        Path original = documentDir.resolve(STORED_FILE);
        List<String> lastGroup = List.of(h1("20261115", "000012345"), h4("00000002"), h5());
        List<String> groups = new java.util.ArrayList<>(List.of(h1("20261101", "000099999"), h4("00000001"), h5()));
        groups.addAll(lastGroup);
        Files.write(original, groups);
        service.importRAFile(original.toString());
        List<RaHeader> headers = headersOf(STORED_FILE);
        int firstHeaderId = headers.stream().filter(header -> "20261101".equals(header.getPaymentDate()))
                .findFirst().orElseThrow().getId();
        RaHeader lastHeader = headers.stream().filter(header -> "20261115".equals(header.getPaymentDate()))
                .findFirst().orElseThrow();
        String lastGroupHash = BillingOnRaService.sourceHashFragment(lastHeader.getContent());
        assertThat(lastGroupHash).isNotBlank();

        RaHeaderTotalsPersister persister = new RaHeaderTotalsPersister(raHeaderDao, null, new RaDescriptionFileParser());
        new TransactionTemplate(transactions).executeWithoutResult(status ->
                persister.refreshDescriptionHeaderAndPremiums(null, firstHeaderId, java.util.Locale.CANADA));
        assertThat(headersOf(STORED_FILE)).allSatisfy(header -> {
            assertThat(header.getRecords()).isEqualTo("1");
            assertThat(header.getClaims()).isEqualTo("1");
            if (lastHeader.getId().equals(header.getId())) {
                assertThat(header.getTotalAmount()).isEqualTo("123.45");
                assertThat(BillingOnRaService.sourceHashFragment(header.getContent())).isEqualTo(lastGroupHash);
            } else {
                assertThat(header.getTotalAmount()).isEqualTo("999.99");
            }
        });

        Path replay = documentDir.resolve(RENAMED_COPY);
        Files.write(replay, lastGroup);
        assertThatThrownBy(() -> service.importRAFile(replay.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class,
                        refusal -> assertThat(refusal.isConfirmedCopy()).isTrue());
        assertThat(headersOf(RENAMED_COPY)).isEmpty();
        assertThat(detailCount()).isEqualTo(2);
    }

    enum ArchivedAdjustment {
        TRANSACTION, BALANCE_FORWARD
    }

    @ParameterizedTest
    @EnumSource(ArchivedAdjustment.class)
    void shouldCommitDistinctAdvice_whenTheArchivedAdjustmentDiffers(ArchivedAdjustment kind) throws Exception {
        List<String> claim = List.of(h1("20261115", "000012345"), h4("00000001"), h5());
        String priorAdjustment = kind == ArchivedAdjustment.TRANSACTION ? h7("40") : h6("000000100");
        String distinctAdjustment = kind == ArchivedAdjustment.TRANSACTION ? h7("10") : h6("000000200");
        List<String> originalRecords = new java.util.ArrayList<>(claim);
        originalRecords.add(priorAdjustment);
        Path original = documentDir.resolve(STORED_FILE);
        Files.write(original, originalRecords);
        assertThat(service.importRAFile(original.toString())).isTrue();

        int originalId = headersOf(STORED_FILE).getFirst().getId();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            RaHeader header = raHeaderDao.find(originalId);
            String digest = BillingOnRaService.sourceHashFragment(header.getContent());
            assertThat(digest).isNotBlank();
            header.setContent(header.getContent().replace(digest, ""));
        });
        Files.delete(original);
        Path incoming = documentDir.resolve(RENAMED_COPY);
        Files.write(incoming, originalRecords);
        assertThatThrownBy(() -> service.importRAFile(incoming.toString()))
                .isInstanceOfSatisfying(RaAlreadyImportedException.class, refusal -> {
                    assertThat(refusal.getStoredFilename()).isEqualTo(STORED_FILE);
                    assertThat(refusal.isConfirmedCopy()).isFalse();
                });
        assertThat(headersOf(RENAMED_COPY)).isEmpty();
        assertThat(detailCount()).isOne();

        List<String> distinctRecords = new java.util.ArrayList<>(claim);
        distinctRecords.add(distinctAdjustment);
        Files.write(incoming, distinctRecords);
        assertThat(service.importRAFile(incoming.toString())).isTrue();

        assertThat(headersOf(RENAMED_COPY)).hasSize(1);
        assertThat(detailCount()).isEqualTo(2);
    }

    @Test
    void shouldCommitEveryGroup_whenTheOtherFileHoldsADifferentRemittanceAdvice() throws Exception {
        // The control for the test above: the same file, the same rows, but the stored RA's total
        // differs, so the import commits and its rows are visible to the queries used above.
        storeImportedHeader("999.99");
        Path file = documentDir.resolve(RENAMED_COPY);
        Files.write(file, List.of(
                h1("20261101", "000099999"), h4("00000001"), h5(),
                h1("20261115", "000012345"), h4("00000002"), h5()));

        assertThat(service.importRAFile(file.toString())).isTrue();

        assertThat(headersOf(RENAMED_COPY)).extracting(RaHeader::getPaymentDate, RaHeader::getRecords)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("20261101", "1"),
                        org.assertj.core.groups.Tuple.tuple("20261115", "1"));
        assertThat(detailCount()).isEqualTo(2);
    }

    @Test
    void shouldReuseTheCommittedEmptyHeader_whenTheSameZeroClaimFileIsImportedAgain() throws Exception {
        Path file = documentDir.resolve(STORED_FILE);
        Files.write(file, List.of(h1("20261115", "000012345"), h7()));

        service.importRAFile(file.toString());
        service.importRAFile(file.toString());

        assertThat(headersOf(STORED_FILE)).singleElement()
                .satisfies(header -> {
                    assertThat(header.getRecords()).isEqualTo("0");
                    assertThat(header.getClaims()).isEqualTo("0");
                    assertThat(header.getContent()).contains("PAYMENT");
                });
    }

    enum ConcurrentUploads {
        RENAMED_COPY, DISTINCT_ADVICE_ON_SAME_DATE, DISJOINT_DATES, SAME_NAME_ZERO_CLAIM,
        OVERLAPPING_DATES, TIMED_OUT_CONTENDER
    }

    @ParameterizedTest
    @EnumSource(ConcurrentUploads.class)
    void shouldIsolateImports_whenRequestsOverlap(ConcurrentUploads scenario) throws Exception {
        Path first = documentDir.resolve(STORED_FILE);
        Path second = scenario == ConcurrentUploads.SAME_NAME_ZERO_CLAIM ? first : documentDir.resolve(RENAMED_COPY);
        if (scenario == ConcurrentUploads.SAME_NAME_ZERO_CLAIM) {
            Files.write(first, List.of(h1("20261115", "000012345"), h7()));
        } else {
            Files.write(first, scenario == ConcurrentUploads.OVERLAPPING_DATES
                    ? List.of(h1("20261115", "000012345"), h4("00000001"), h5(),
                              h1("20261101", "000019999"), h4("00000002"), h5())
                    : List.of(h1("20261115", "000012345"), h4("00000001"), h5()));
            Files.write(second, switch (scenario) {
                case OVERLAPPING_DATES -> List.of(h1("20261101", "000019999"), h4("00000002"), h5(),
                                                  h1("20261120", "000005000"), h4("00000003"), h5());
                case DISTINCT_ADVICE_ON_SAME_DATE -> List.of(h1("20261115", "000012345"), h4("00000002"), h5());
                case DISJOINT_DATES -> List.of(h1("20261120", "000012345"), h4("00000002"), h5());
                default -> List.of(h1("20261115", "000012345"), h4("00000001"), h5());
            });
        }

        var firstCheckedForCopy = new CountDownLatch(1);
        var secondReachedLockOrCheckedForCopy = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var isContender = ThreadLocal.withInitial(() -> false);
        // Keep both real DAO transactions in flight. On the old code the second lookup runs
        // before the first commits, while on the fixed path it reaches the named lock first.
        RaHeaderDao intercepted = (RaHeaderDao) Proxy.newProxyInstance(RaHeaderDao.class.getClassLoader(),
                new Class<?>[] { RaHeaderDao.class }, (proxy, method, args) -> {
                    boolean contender = isContender.get();
                    if (contender && method.getName().equals("lockImportPaymentDates")) {
                        secondReachedLockOrCheckedForCopy.countDown();
                    }
                    Object result;
                    try {
                        result = method.invoke(raHeaderDao, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                    if (method.getName().equals("findCurrentByPaymentDate")) {
                        if (contender) {
                            secondReachedLockOrCheckedForCopy.countDown();
                        } else {
                            firstCheckedForCopy.countDown();
                            await(releaseFirst);
                        }
                    }
                    return result;
                });

        BillingOnRaService concurrentService = transactionalService(intercepted);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var owner = pool.submit(() -> concurrentService.importRAFile(first.toString()));
            try {
                await(firstCheckedForCopy);
                var contender = pool.submit(() -> {
                    isContender.set(true);
                    try {
                        concurrentService.importRAFile(second.toString());
                        return "imported";
                    } catch (RaAlreadyImportedException refusal) {
                        return refusal.getStoredFilename();
                    } catch (RaImportLockException refusal) {
                        if (refusal.isBusy()) {
                            return "busy";
                        }
                        throw refusal;
                    } finally {
                        isContender.remove();
                    }
                });
                await(secondReachedLockOrCheckedForCopy);
                if (scenario == ConcurrentUploads.DISJOINT_DATES) {
                    assertThat(contender.get(3, TimeUnit.SECONDS)).isEqualTo("imported");
                }
                if (scenario == ConcurrentUploads.TIMED_OUT_CONTENDER) {
                    assertThat(contender.get(7, TimeUnit.SECONDS)).isEqualTo("busy");
                }
                releaseFirst.countDown();
                assertThat(owner.get(10, TimeUnit.SECONDS)).isTrue();
                assertThat(contender.get(10, TimeUnit.SECONDS)).isEqualTo(switch (scenario) {
                    case RENAMED_COPY, OVERLAPPING_DATES -> STORED_FILE;
                    case TIMED_OUT_CONTENDER -> "busy";
                    default -> "imported";
                });
            } finally {
                releaseFirst.countDown();
            }
        }

        assertThat(headersOf(STORED_FILE)).hasSize(scenario == ConcurrentUploads.OVERLAPPING_DATES ? 2 : 1);
        assertThat(headersOf(RENAMED_COPY)).hasSize(switch (scenario) {
            case DISTINCT_ADVICE_ON_SAME_DATE, DISJOINT_DATES -> 1;
            default -> 0;
        });
        assertThat(detailCount()).isEqualTo(switch (scenario) {
            case SAME_NAME_ZERO_CLAIM -> 0;
            case RENAMED_COPY, TIMED_OUT_CONTENDER -> 1;
            default -> 2;
        });
    }

    @Test
    void shouldRollBackBothHeaderAndDetails_whenTheLockIsLostBeforeCommit() throws Exception {
        Path file = documentDir.resolve(STORED_FILE);
        Files.write(file, List.of(h1("20261115", "000012345"), h4("00000001"), h5()));

        RaHeaderDao intercepted = (RaHeaderDao) Proxy.newProxyInstance(RaHeaderDao.class.getClassLoader(),
                new Class<?>[] { RaHeaderDao.class }, (proxy, method, args) -> {
                    Object result;
                    try {
                        result = method.invoke(raHeaderDao, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                    if (method.getName().equals("findCurrentByPaymentDate")) {
                        entityManager.unwrap(Session.class).doWork(connection -> {
                            String database = DigestUtils.sha256Hex(connection.getCatalog().toLowerCase(Locale.ROOT)).substring(0, 32);
                            try (var statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                                statement.setString(1, "carlos:ra:" + database + ":20261115");
                                try (var rows = statement.executeQuery()) {
                                    assertThat(rows.next()).isTrue();
                                    assertThat(rows.getInt(1)).isEqualTo(1);
                                }
                            }
                        });
                    }
                    return result;
                });

        assertThatThrownBy(() -> transactionalService(intercepted).importRAFile(file.toString()))
                .isInstanceOf(RaImportLockException.class)
                .hasMessageContaining("lost its lock");
        assertThat(headersOf(STORED_FILE)).isEmpty();
        assertThat(detailCount()).isZero();
        assertThat(service.importRAFile(file.toString())).isTrue();
        assertThat(headersOf(STORED_FILE)).hasSize(1);
        assertThat(detailCount()).isEqualTo(1);
    }

    private static void await(CountDownLatch signal) throws InterruptedException {
        assertThat(signal.await(10, TimeUnit.SECONDS)).as("concurrent import reached its controlled checkpoint").isTrue();
    }

    /** H2 has no named-lock functions. The MariaDB test lane uses the server's real functions. */
    private void installH2NamedLockAliases() throws SQLException {
        try (var connection = dataSource.getConnection()) {
            if (!connection.getMetaData().getDatabaseProductName().equals("H2")) {
                return;
            }
            String aliases = NamedLockAliases.class.getName();
            try (var statement = connection.createStatement()) {
                statement.execute("CREATE ALIAS IF NOT EXISTS GET_LOCK FOR '" + aliases + ".getLock'");
                statement.execute("CREATE ALIAS IF NOT EXISTS IS_USED_LOCK FOR '" + aliases + ".isUsedLock'");
                statement.execute("CREATE ALIAS IF NOT EXISTS RELEASE_LOCK FOR '" + aliases + ".releaseLock'");
                statement.execute("CREATE ALIAS IF NOT EXISTS CONNECTION_ID FOR '" + aliases + ".connectionId'");
            }
        }
    }

    public static final class NamedLockAliases {
        private static final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();
        private static final Map<String, Integer> owners = new ConcurrentHashMap<>();

        public static Integer getLock(Connection connection, String name, int seconds) throws Exception {
            int session = connectionId(connection);
            if (!locks.computeIfAbsent(name, key -> new ReentrantLock()).tryLock(seconds, TimeUnit.SECONDS)) {
                return 0;
            }
            owners.put(name, session);
            return 1;
        }

        public static Integer isUsedLock(String name) {
            return owners.get(name);
        }

        public static Integer releaseLock(Connection connection, String name) throws SQLException {
            if (!Integer.valueOf(connectionId(connection)).equals(owners.get(name))) {
                return owners.containsKey(name) ? 0 : null;
            }
            ReentrantLock lock = locks.get(name);
            if (lock.getHoldCount() == 1) {
                owners.remove(name);
            }
            lock.unlock();
            return 1;
        }

        public static int connectionId(Connection connection) throws SQLException {
            try (var statement = connection.createStatement(); var rows = statement.executeQuery("CALL SESSION_ID()")) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private void storeImportedHeader(String total) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            RaHeader stored = new RaHeader();
            stored.setFilename(STORED_FILE);
            stored.setPaymentDate("20261115");
            stored.setPayable("PAYABLE");
            stored.setTotalAmount(total);
            stored.setRecords("1");
            stored.setClaims("1");
            stored.setStatus("N");
            stored.setReadDate("2026/11/16");
            stored.setContent("<xml_cheque>" + total + "</xml_cheque>");
            raHeaderDao.persist(stored);
        });
    }

    private List<RaHeader> headersOf(String filename) {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .createQuery("select h from RaHeader h where h.filename = ?1 order by h.id", RaHeader.class)
                .setParameter(1, filename)
                .getResultList());
    }

    /** Detail rows this test's files can write: every one carries the claim number {@value #CLAIM}. */
    private long detailCount() {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .createQuery("select count(d) from RaDetail d where d.claimNo = ?1", Long.class)
                .setParameter(1, CLAIM)
                .getSingleResult());
    }

    private void deleteRows() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createQuery("delete from RaDetail d where d.claimNo = ?1")
                    .setParameter(1, CLAIM).executeUpdate();
            entityManager.createQuery("delete from RaHeader h where h.filename in (?1)")
                    .setParameter(1, FILES).executeUpdate();
        });
    }

    private static String h1(String paymentDate, String total) {
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '1';
        put(line, 21, paymentDate);
        put(line, 29, "PAYABLE");
        put(line, 59, total);
        put(line, 68, "0");
        return new String(line);
    }

    private static String h4(String account) {
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '4';
        put(line, 3, CLAIM);
        put(line, 15, "123456");
        put(line, 23, account);
        put(line, 52, "123456789012");
        put(line, 64, "AB");
        put(line, 66, "HCP");
        return new String(line);
    }

    private static String h5() {
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '5';
        put(line, 3, CLAIM);
        put(line, 15, "20261101");
        put(line, 23, "01");
        put(line, 25, "A001A");
        put(line, 31, "001000");
        put(line, 37, "001000");
        put(line, 43, "+");
        put(line, 44, "00");
        return new String(line);
    }

    private static String h7() {
        return h7("40");
    }

    private static String h7(String transactionCode) {
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '7';
        put(line, 3, transactionCode);
        put(line, 5, "C");
        put(line, 6, "20261115");
        put(line, 14, "00012345");
        put(line, 22, "+");
        put(line, 23, "PAYMENT");
        return new String(line);
    }

    private static String h6(String claimsAdjustment) {
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '6';
        put(line, 3, claimsAdjustment + "+" + "000000000+".repeat(3));
        return new String(line);
    }

    private static char[] blankLine() {
        char[] line = new char[80];
        Arrays.fill(line, ' ');
        return line;
    }

    private static void put(char[] line, int start, String value) {
        for (int i = 0; i < value.length(); i++) {
            line[start + i] = value.charAt(i);
        }
    }
}
