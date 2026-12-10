/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.dao.RaHeaderDao;
import io.github.carlos_emr.carlos.commn.model.RaHeader;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
class BillingOnRaImportTransactionIntegrationTest extends CarlosTestBase {
    private static final String STORED_FILE = "PA9901.001";
    private static final String RENAMED_COPY = "PA9901.001-2";
    private static final List<String> FILES = List.of(STORED_FILE, RENAMED_COPY);
    private static final String CLAIM = "CLAIM990001";

    @Autowired private PlatformTransactionManager transactions;
    @Autowired private RaHeaderDao raHeaderDao;
    @Autowired private RaDetailDao raDetailDao;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    @TempDir Path documentDir;
    private String previousDocumentDir;
    private BillingOnRaService service;

    @BeforeEach
    void setUp() throws Exception {
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toAbsolutePath().toString());
        var factory = new ProxyFactory(new BillingOnRaService(raDetailDao, raHeaderDao, mock(BillingONCHeader1Dao.class)));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (BillingOnRaService) factory.getProxy();
        widenContentColumnToProductionText();
        deleteRows();
    }

    /**
     * {@code raheader.content} is {@code text} in the Flyway schema, but the schema the tests
     * generate from the entity makes it {@code varchar(255)}, which cannot hold the summary the
     * import merges into every header. Widen it (once; a wider column changes nothing else) so
     * the import runs here as it does in production.
     */
    private void widenContentColumnToProductionText() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            int size = Integer.MAX_VALUE;
            try (ResultSet column = metaData.getColumns(null, null, "raheader", "content")) {
                if (column.next()) {
                    size = column.getInt("COLUMN_SIZE");
                }
            }
            if (size >= 65535) {
                return;
            }
            String widen = metaData.getDatabaseProductName().toLowerCase(java.util.Locale.ROOT).contains("h2")
                    ? "ALTER TABLE raheader ALTER COLUMN content SET DATA TYPE VARCHAR(65535)"
                    : "ALTER TABLE raheader MODIFY content TEXT";
            try (Statement statement = connection.createStatement()) {
                statement.execute(widen);
            }
        }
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
        Path file = documentDir.resolve(RENAMED_COPY);
        Files.write(file, List.of(
                h1("20261101", "000099999"), h4("00000001"), h5(),
                h1("20261115", "000012345"), h4("00000002"), h5()));

        assertThatThrownBy(() -> service.importRAFile(file.toString()))
                .isInstanceOf(RaAlreadyImportedException.class);

        assertThat(headersOf(RENAMED_COPY)).isEmpty();
        assertThat(detailCount()).isZero();
        assertThat(headersOf(STORED_FILE)).extracting(RaHeader::getTotalAmount).containsExactly("123.45");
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
        char[] line = blankLine();
        line[0] = 'H';
        line[2] = '7';
        put(line, 3, "40");
        put(line, 5, "C");
        put(line, 6, "20261115");
        put(line, 14, "00012345");
        put(line, 22, "+");
        put(line, 23, "PAYMENT");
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
