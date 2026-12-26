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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.dto.*;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import javax.sql.DataSource;
import org.apache.commons.dbcp2.BasicDataSource;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/** Real owning-DAO patient scopes, snapshot chunks, physical receipts and adverse deleted/current ownership. */
@Tag("integration")
@Tag("cds-export")
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(
        named = "cds.export.test.properties",
        matches = ".+")
class CdsExportDocumentReadMariaDbIntegrationTest {
    /** A note id no test or demo row uses: a link to it reaches no chart. */
    private static final int ORPHAN_NOTE = 2_000_000_011;

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {}

    private BasicDataSource source;
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate sql;
    private TransactionTemplate read;
    private DocumentDao documents;
    private CtlDocumentDao links;
    private CdsExportSourceCatalogueDao catalogue;
    private final int patient =
            560_000_000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(9_000_000);
    private final String marker = "OwnedReport" + patient;
    private final String body = "Complete document 😀 & exact text\r\n".repeat(3000);
    private boolean owned;
    private boolean ownedReviewer;

    @BeforeEach
    void setup() throws Exception {
        var settings = new Properties();
        try (var input =
                Files.newInputStream(Path.of(System.getProperty("cds.export.test.properties")))) {
            settings.load(input);
        }
        if (!"true".equals(settings.getProperty("ownedDisposableDatabase"))
                || !settings.getProperty("jdbcUrl", "")
                        .matches("jdbc:mariadb://[^/]+/cds_export_test(?:\\?.*)?"))
            throw new IllegalArgumentException("Owned disposable care database required");
        source = new BasicDataSource();
        source.setMaxTotal(4);
        source.setUrl(settings.getProperty("jdbcUrl"));
        source.setUsername(settings.getProperty("jdbcUser"));
        source.setPassword(settings.getProperty("jdbcPassword"));
        sql = new JdbcTemplate(source);
        assertThat(sql.queryForObject("select version()", String.class)).contains("MariaDB");
        context = new AnnotationConfigApplicationContext();
        context.register(Config.class);
        context.registerBean("dataSource", DataSource.class, () -> source);
        context.registerBean(
                "entityManagerFactory",
                LocalContainerEntityManagerFactoryBean.class,
                () -> {
                    var factory = new LocalContainerEntityManagerFactoryBean();
                    factory.setDataSource(source);
                    factory.setPersistenceUnitName("entityManagerFactory");
                    factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
                    factory.setManagedTypes(PersistenceManagedTypes.of());
                    factory.setJpaPropertyMap(
                            Map.of(
                                    "hibernate.hbm2ddl.auto",
                                    "none",
                                    "hibernate.dialect",
                                    "org.hibernate.dialect.MariaDBDialect",
                                    "hibernate.show_sql",
                                    "false"));
                    return factory;
                });
        context.registerBean(PersistenceAnnotationBeanPostProcessor.class);
        context.registerBean(
                "transactionManager",
                JpaTransactionManager.class,
                () ->
                        new JpaTransactionManager(
                                context.getBean(jakarta.persistence.EntityManagerFactory.class)));
        context.registerBean(
                "cacheManager",
                org.springframework.cache.CacheManager.class,
                org.springframework.cache.support.NoOpCacheManager::new);
        context.register(
                CdsExportSourceCatalogueDao.class,
                DocumentDaoImpl.class,
                CtlDocumentDaoImpl.class,
                CdsExportDocumentProgramScopeService.class,
                CdsExportDataSummaryReadDao.class,
                io.github.carlos_emr.carlos.commn.dao.CdsExportReviewerReadDao.class);
        // Sealed native-baseline witnesses need an installation key (IMP-1).
        context.registerBean(
                io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTargetReceiptService.class,
                () ->
                        new io.github.carlos_emr.carlos.demographic.cdsimport.service
                                .CdsTargetReceiptService(
                                io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineTestKeys.keys()));
        context.refresh();
        catalogue = context.getBean(CdsExportSourceCatalogueDao.class);
        documents = context.getBean(DocumentDao.class);
        links = context.getBean(CtlDocumentDao.class);
        read = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        read.setTimeout(120);
        new TransactionTemplate(context.getBean(PlatformTransactionManager.class))
                .executeWithoutResult(
                        status -> {
                            for (int i = 0; i < 36; i++) {
                                sql.update(
                                        "insert into"
                                            + " document(document_no,docdesc,doctype,docfilename,doccreator,contenttype,responsible,public1,abnormal,status,restrictToProgram,docxml,source)"
                                            + " values(?,?,?,'owned-source.txt','','text/plain','','0','0','A',0,?,?)",
                                        patient + i,
                                        marker,
                                        marker,
                                        body,
                                        i == 0 ? null : "");
                                sql.update(
                                        "insert into"
                                            + " ctl_document(module,module_id,document_no,status)"
                                            + " values('demographic',?,?,'A')",
                                        i == 35 ? patient + 1 : patient,
                                        patient + i);
                            }
                        });
        owned = true;
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            if (owned) {
                sql.update(
                        "delete from HRMDocumentToDemographic where id=? and hrmDocumentId=?",
                        patient,
                        Integer.toString(patient + 500));
                sql.update(
                        "delete from casemgmt_cpp where id=? and demographic_no=?",
                        patient,
                        Integer.toString(patient));
                sql.update(
                        "delete from formRourke2009 where ID=? and demographic_no=?",
                        patient,
                        patient);
                sql.update(
                        "delete from document_review where id=? and document_no=? and"
                                + " provider_no='989875'",
                        patient,
                        patient);
                sql.update(
                        "delete from DocumentExtraReviewer where id=? and documentNo=? and"
                                + " reviewerProviderNo='989879'",
                        patient,
                        patient);
                sql.update(
                        "delete from document_storage where id=? and documentNo=?",
                        patient,
                        patient);
                sql.update(
                        "delete c from ctl_document c join document d on"
                            + " d.document_no=c.document_no where d.document_no between ? and ? and"
                            + " d.doctype=?",
                        patient,
                        patient + 35,
                        marker);
                sql.update(
                        "delete from ctl_document where module='demographic' and module_id=? and"
                                + " document_no=?",
                        patient,
                        patient + 100);
                sql.update(
                        "delete from document where document_no between ? and ? and doctype=?",
                        patient,
                        patient + 35,
                        marker);
                if (ownedReviewer)
                    assertThat(
                                    sql.update(
                                            "delete from provider where provider_no='989875' and"
                                                + " first_name='OwnedDocSource' and last_name='CDS"
                                                + " source fixture'"))
                            .isEqualTo(1);
            }
        } finally {
            if (context != null) context.close();
            if (source != null) source.close();
        }
    }

    @Test
    void shouldAllowTheInstalledClinicSiteDirectory_withoutHidingUnsupportedClinicalSources() {
        boolean siteCreated = false;
        boolean linkCreated = false;
        try {
            assertThat(
                            sql.update(
                                    "insert into site(site_id,name,short_name,bg_color,status)"
                                            + " values(?,?,?,'white',1)",
                                    patient,
                                    marker,
                                    "CDS-owned"))
                    .isEqualTo(1);
            siteCreated = true;
            assertThat(
                            sql.update(
                                    "insert into providersite(provider_no,site_id)"
                                            + " values('999998',?)",
                                    patient))
                    .isEqualTo(1);
            linkCreated = true;
            stableLegacy(
                    () ->
                            read.executeWithoutResult(
                                    status -> {
                                        catalogue.readSourceSchema();
                                        catalogue.requireUnclassifiedSourcesEmpty(
                                                patient, () -> {});
                                    }));
            // A clinical source remains subject to the same fail-closed closure check. Every
            // patient-linked table is now exported, listed or operational, so the example is a
            // note link whose note does not exist: it could belong to any chart, so it holds.
            sql.update(
                    "insert into casemgmt_note_link(id,table_name,table_id,note_id,other_id)"
                            + " values(?,5,1,?,'orphan')",
                    patient,
                    ORPHAN_NOTE);
            try {
                stableLegacy(
                        () ->
                                assertThatThrownBy(
                                                () ->
                                                        read.executeWithoutResult(
                                                                status ->
                                                                        catalogue
                                                                                .requireUnclassifiedSourcesEmpty(
                                                                                        patient,
                                                                                        () -> {})))
                                        .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED"));
            } finally {
                sql.update(
                        "delete from casemgmt_note_link where id=? and note_id=?",
                        patient,
                        ORPHAN_NOTE);
            }
        } finally {
            if (linkCreated)
                assertThat(
                                sql.update(
                                        "delete from providersite where provider_no='999998' and"
                                                + " site_id=?",
                                        patient))
                        .isEqualTo(1);
            if (siteCreated)
                assertThat(
                                sql.update(
                                        "delete from site where site_id=? and name=?",
                                        patient,
                                        marker))
                        .isEqualTo(1);
        }
    }

    @Test
    void shouldPageEveryOwnedDocument_andLinkIncludingInactiveRows() {
        sql.update(
                "update document set status='D' where document_no=? and doctype=?",
                patient,
                marker);
        sql.update(
                "update ctl_document set status='D' where module='demographic' and module_id=? and"
                        + " document_no=?",
                patient,
                patient);
        read.executeWithoutResult(
                status -> {
                    for (var dao : List.of((CdsExportPatientTableReadDao) documents, links)) {
                        assertThat(dao.countCdsExportRows(patient)).isEqualTo(35);
                        var first = dao.findCdsExportRowsAfter(patient, null, 32);
                        var last = dao.findCdsExportRowsAfter(patient, first.getLast().id(), 32);
                        assertThat(first).hasSize(32);
                        assertThat(last).hasSize(3);
                        assertThat(first.getFirst().id()).isEqualTo(patient);
                        assertThat(last.getLast().id()).isEqualTo(patient + 34);
                        assertThat(dao.findCdsExportRowsAfter(patient, last.getLast().id(), 32))
                                .isEmpty();
                    }
                });
    }

    @Test
    void shouldReadOnlyFilesTheChartShows_leavingRemovedAndStoredHtmlDocumentsUnopened() {
        // Every fixture row starts as status A with stored HTML in docxml, which the chart
        // renders instead of any file. Make some of them ordinary uploads (empty or NULL
        // docxml), then soft-delete, unlink, convert to an Add HTML document (status H) or
        // give another status. The chart shows the file of a document of any status but D, and
        // the comparison is exact (reviews R3 and R6), so the lowercase status is read too.
        sql.update(
                "update document set docxml='' where document_no in (?,?,?,?,?) and doctype=?",
                patient + 1,
                patient + 3,
                patient + 4,
                patient + 6,
                patient + 7,
                marker);
        sql.update(
                "update document set docxml=NULL where document_no=? and doctype=?",
                patient + 2,
                marker);
        sql.update(
                "update document set status='D' where document_no=? and doctype=?",
                patient + 3,
                marker);
        sql.update(
                "update ctl_document set status='D' where module='demographic' and module_id=?"
                        + " and document_no=?",
                patient,
                patient + 4);
        sql.update(
                "update document set status='H' where document_no=? and doctype=?",
                patient + 5,
                marker);
        sql.update(
                "update document set status='a' where document_no=? and doctype=?",
                patient + 6,
                marker);
        sql.update(
                "update ctl_document set status=NULL where module='demographic' and module_id=?"
                        + " and document_no=?",
                patient,
                patient + 7);
        // An imported eConsult keeps the digest of its import in docxml; its content is its file.
        String digest = "<otn-import sha256=\"" + "0a".repeat(32) + "\"/>";
        sql.update(
                "update document set docxml=? where document_no=? and doctype=?",
                digest,
                patient + 8,
                marker);
        sql.update(
                "update document set docxml=? where document_no=? and doctype=?",
                digest + "<p>Stored HTML</p>",
                patient + 9,
                marker);
        read.executeWithoutResult(
                status -> {
                    assertThat(documents.countCdsExportFileRows(patient)).isEqualTo(5);
                    var rows = documents.findCdsExportFileRowsAfter(patient, null, 32);
                    assertThat(rows)
                            .extracting(io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto::id)
                            .containsExactly(
                                    (long) patient + 1,
                                    (long) patient + 2,
                                    (long) patient + 6,
                                    (long) patient + 7,
                                    (long) patient + 8);
                    assertThat(rows.getFirst().cells().keySet())
                            .containsExactly("docfilename", "document_no");
                    assertThat(
                                    documents.findCdsExportFileRowsAfter(
                                            patient, rows.getLast().id(), 32))
                            .isEmpty();
                    // The metadata domain still captures every row for its explicit disposition.
                    assertThat(documents.countCdsExportRows(patient)).isEqualTo(35);
                    // Another patient's file is never in this patient's file domain.
                    assertThat(documents.countCdsExportFileRows(patient + 1)).isZero();
                });
    }

    @Test
    void shouldPreserveCompleteDocumentXml_andNullVersusEmptySource() {
        read.executeWithoutResult(
                status -> {
                    var rows = documents.findCdsExportRowsAfter(patient, null, 32);
                    assertThat(rows.getFirst().cells().get("source").sqlNull()).isTrue();
                    assertThat(rows.get(1).cells().get("source").sqlNull()).isFalse();
                    assertThat(rows.get(1).cells().get("source").bytes()).isZero();
                    var cell = rows.getFirst().cells().get("docxml");
                    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                    assertThat(cell.inlineBytes()).isNull();
                    assertThat(cell.bytes()).isEqualTo(bytes.length);
                    var hash = CdsImportKeys.digest();
                    for (int offset = 0; offset < bytes.length; offset += 65536)
                        hash.update(
                                documents.readCdsExportValueChunk(
                                        patient,
                                        patient,
                                        "docxml",
                                        offset,
                                        Math.min(65536, bytes.length - offset)));
                    assertThat(HexFormat.of().formatHex(hash.digest())).isEqualTo(cell.sha256());
                });
        assertThatThrownBy(
                        () ->
                                read.execute(
                                        status ->
                                                documents.readCdsExportValueChunk(
                                                        patient, patient + 35, "docxml", 0, 10)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                        () ->
                                read.execute(
                                        status ->
                                                links.readCdsExportValueChunk(
                                                        patient, patient + 35, "status", 0, 1)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldVerifyBothPhysicalSchemas_andWholeOriginalDriverRecipes() {
        read.executeWithoutResult(
                status -> {
                    for (var reader :
                            List.of(
                                    new CdsExportDocumentSourceReader(
                                            documents,
                                            context.getBean(
                                                    CdsExportDocumentProgramScopeService.class)),
                                    new CdsExportDocumentLinkSourceReader(links))) {
                        assertThatCode(
                                        () ->
                                                new CdsExportSourceSchemaValidator()
                                                        .verify(reader.schema(), reader.columns()))
                                .doesNotThrowAnyException();
                        assertThat(reader.receiptColumns())
                                .extracting(column -> column.name())
                                .containsExactlyInAnyOrderElementsOf(reader.columns());
                    }
                });
        assertThatThrownBy(() -> documents.readCdsExportReceiptColumns())
                .isInstanceOf(
                        org.springframework.transaction.IllegalTransactionStateException.class);
    }

    @Test
    void shouldRefuseSharedDocuments_forEitherPatientBeforeReturningHeaders() {
        sql.update(
                "insert into ctl_document(module,module_id,document_no,status)"
                        + " values('demographic',?,?,'A')",
                patient + 1,
                patient);
        assertThatThrownBy(() -> read.execute(status -> documents.countCdsExportRows(patient)))
                .hasMessage("CDS_EXPORT_AMBIGUOUS_SOURCE");
        assertThatThrownBy(
                        () ->
                                read.execute(
                                        status ->
                                                links.findCdsExportRowsAfter(
                                                        patient + 1, null, 32)))
                .hasMessage("CDS_EXPORT_AMBIGUOUS_SOURCE");
    }

    @Test
    void shouldRefuseDanglingLinks_insteadOfSilentlyDroppingAnOccurrence() {
        sql.update(
                "insert into ctl_document(module,module_id,document_no,status)"
                        + " values('demographic',?,?,'A')",
                patient,
                patient + 100);
        assertThatThrownBy(() -> read.execute(status -> documents.countCdsExportRows(patient)))
                .hasMessage("CDS_EXPORT_AMBIGUOUS_SOURCE");
    }

    private void restrict(String flag, String program) {
        sql.update(
                "update document set restrictToProgram=?,program_id=? where document_no=? and"
                        + " doctype=?",
                flag,
                program,
                patient,
                marker);
    }

    private SortedMap<Integer, Integer> restrictions() {
        SortedMap<Integer, Integer> found =
                read.execute(status -> documents.readCdsExportProgramRestrictions(patient));
        return found;
    }

    private long counted(CdsExportNativeSourceReader reader) {
        Long count = read.execute(status -> reader.count(patient));
        return count;
    }

    /** A run control whose live document program check answers {@code allowed}. */
    private static io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl
            programs(boolean allowed, List<String> asked) {
        return new io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportRunControl() {
            @Override
            public void checkpoint() {}

            @Override
            public void captureCheckpoint() {}

            @Override
            public void authorizePatient(int patient) {}

            @Override
            public void authorizeCategory(
                    int patient,
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory category,
                    boolean sensitiveLaboratory) {}

            @Override
            public boolean restrictedProgramReadable(
                    int patient,
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory category,
                    String program) {
                assertThat(category)
                        .isEqualTo(
                                io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                        .REPORTS);
                asked.add(program);
                return allowed;
            }
        };
    }

    @Test
    void shouldReadOnlyTheChartsProgramRestrictions_beforeAnyDocumentPayload() {
        restrict("1", "57");
        assertThat(restrictions()).containsExactly(entry(patient, 57));
        // The chart shows a flagged document with no program (NULL or -1) to everyone, and an
        // unflagged one whatever its program.
        for (var unrestricted : List.of(List.of("1", "-1"), List.of("0", "57"))) {
            restrict(unrestricted.get(0), unrestricted.get(1));
            assertThat(restrictions()).isEmpty();
        }
        restrict("1", null);
        assertThat(restrictions()).isEmpty();
        // The rows themselves are no longer refused by the DAO; the capture decides.
        restrict("1", "57");
        List<CdsExportRawRowDto> rows =
                read.execute(status -> documents.findCdsExportRowsAfter(patient, null, 32));
        assertThat(rows).isNotEmpty();
    }

    @Test
    void shouldReadTheLastProgramRestriction_whenAChartsDocumentsSpanTwoPages() {
        String batch = "ProgramRestriction-" + java.util.UUID.randomUUID();
        try {
            // The restriction reader takes 8,192 rows at a time. Only the last document belongs to program 77.
            assertThat(sql.update(
                    "insert into document(doctype,restrictToProgram,program_id,status)"
                            + " select ?,1,if(seq=8193,77,51),'A' from seq_1_to_8193 order by seq", batch))
                    .isEqualTo(8193);
            assertThat(sql.update(
                    "insert into ctl_document(module,module_id,document_no,status)"
                            + " select 'demographic',?,document_no,'A' from document where doctype=?",
                    patient, batch)).isEqualTo(8193);
            var lastDocument = sql.queryForObject(
                    "select document_no from document where doctype=? and program_id=77", Integer.class, batch);

            var found = restrictions();

            assertThat(found).hasSize(8193).containsEntry(lastDocument, 77);
            assertThat(found.lastKey()).isEqualTo(lastDocument);
            assertThat(found.headMap(lastDocument).values()).containsOnly(51);
        } finally {
            sql.update("delete c from ctl_document c join document d on d.document_no=c.document_no"
                    + " where c.module='demographic' and c.module_id=? and d.doctype=?", patient, batch);
            sql.update("delete from document where doctype=?", batch);
        }
    }

    @Test
    void shouldCaptureARestrictedDocument_onlyAfterEveryProgramIsAuthorizedLive()
            throws Exception {
        Long expected = read.execute(status -> documents.countCdsExportRows(patient));
        restrict("1", "57");
        var reader =
                new CdsExportDocumentSourceReader(
                        documents, context.getBean(CdsExportDocumentProgramScopeService.class));
        // A reader never prepared for this chart reads nothing restricted.
        assertThatThrownBy(() -> counted(reader)).hasMessage("CDS_EXPORT_DOCUMENT_PROGRAM_SCOPE");
        var asked = new ArrayList<String>();
        var allowed = programs(true, asked);
        var prepared = reader.forCapture(patient, allowed);
        prepared.authorizeReadScope(patient, allowed);
        assertThat(asked).containsExactly("57");
        assertThat(counted(prepared)).isEqualTo(expected);
        // Nobody exporting works in the program: the patient is held before any value is read.
        var refused = reader.forCapture(patient, programs(false, new ArrayList<>()));
        assertThatThrownBy(
                        () ->
                                refused.authorizeReadScope(
                                        patient, programs(false, new ArrayList<>())))
                .hasMessage("CDS_EXPORT_DOCUMENT_PROGRAM_SCOPE");
        // A restriction changed after its program was authorized is caught in the snapshot.
        restrict("1", "58");
        assertThatThrownBy(() -> counted(prepared)).hasMessage("CDS_EXPORT_SOURCE_CHANGED");
    }

    @Test
    void shouldCaptureSeparateNativeReviewerHistory_withThePatientsDocuments() {
        assertThat(
                        sql.queryForObject(
                                "select count(*) from provider where provider_no='989875'",
                                Long.class))
                .isZero();
        sql.update(
                "insert into"
                    + " provider(provider_no,first_name,last_name,provider_type,specialty,sex,status,lastUpdateDate)"
                    + " values('989875','OwnedDocSource','CDS source"
                    + " fixture','doctor','','U','1',CURRENT_TIMESTAMP)");
        ownedReviewer = true;
        sql.update(
                "insert into document_review(id,document_no,provider_no,date_reviewed)"
                        + " values(?,?,'989875',CURRENT_TIMESTAMP)",
                patient,
                patient);
        // A review is exported with its document now, so it no longer holds the chart.
        Long count = read.execute(status -> documents.countCdsExportRows(patient));
        assertThat(count).isEqualTo(35L);
        var reviewers =
                context.getBean(io.github.carlos_emr.carlos.commn.dao.CdsExportReviewerReadDao.class);
        var plan = CdsExportPatientTableReadSupport.Plan.DOCUMENT_REVIEWS;
        Long reviews = read.execute(status -> reviewers.count(plan, patient));
        assertThat(reviews).isEqualTo(1L);
        // Another patient's document review is not this chart's.
        Long others = read.execute(status -> reviewers.count(plan, patient + 1));
        assertThat(others).isZero();
        Long providers =
                read.execute(
                        status ->
                                (long)
                                        CdsExportProviderReadSupport.page(
                                                        org.springframework.orm.jpa
                                                                .EntityManagerFactoryUtils
                                                                .getTransactionalEntityManager(
                                                                        context.getBean(
                                                                                jakarta.persistence
                                                                                        .EntityManagerFactory
                                                                                        .class)),
                                                        patient,
                                                        Set.of("Reports"),
                                                        null,
                                                        32)
                                                .stream()
                                                .filter(row -> row.id().equals("989875"))
                                                .count());
        assertThat(providers).isEqualTo(1L);
    }

    @Test
    void shouldCaptureAdditionalNativeReviewersAndDocumentRoutes_withThePatientsDocuments() {
        long reviewTime = java.time.Instant.parse("2026-02-02T17:45:00Z").getEpochSecond();
        sql.update(
                "insert into DocumentExtraReviewer(id,documentNo,reviewerProviderNo,reviewDateTime)"
                        + " values(?,?,'989879',FROM_UNIXTIME(?))",
                patient,
                patient,
                reviewTime);
        sql.update(
                "insert into"
                    + " providerLabRouting(id,lab_no,lab_type,provider_no,status,comment,timestamp)"
                    + " values(?,?,'DOC','989879','A','Seen',CURRENT_TIMESTAMP),"
                    + " (?,?,'DOC','989879','N','',CURRENT_TIMESTAMP),"
                    + " (?,?,'HL7','989879','A','',CURRENT_TIMESTAMP)",
                patient,
                patient,
                patient + 1,
                patient + 35,
                patient + 2,
                patient);
        try {
            Long links = read.execute(status -> this.links.countCdsExportRows(patient));
            assertThat(links).isEqualTo(35L);
            var reviewers =
                    context.getBean(
                            io.github.carlos_emr.carlos.commn.dao.CdsExportReviewerReadDao.class);
            var extraPlan = CdsExportPatientTableReadSupport.Plan.DOCUMENT_EXTRA_REVIEWERS;
            Long extra = read.execute(status -> reviewers.count(extraPlan, patient));
            assertThat(extra).isEqualTo(1L);
            var extraRows = read.execute(status -> reviewers.page(extraPlan, patient, null, 32));
            assertThat(extraRows).extracting(CdsExportRawRowDto::id).containsExactly((long) patient);
            var cells = extraRows.getFirst().cells();
            assertThat(new String(cells.get("reviewerProviderNo").inlineBytes(), StandardCharsets.UTF_8))
                    .isEqualTo("989879");
            var exportedTime = new String(cells.get("reviewDateTime").inlineBytes(), StandardCharsets.US_ASCII);
            assertThat(new java.math.BigDecimal(exportedTime)).isEqualByComparingTo(java.math.BigDecimal.valueOf(reviewTime));
            // Only the DOC route of the patient's own document; document patient + 35 is filed
            // to another chart and the HL7 route is a lab.
            var routes =
                    read.execute(
                            status ->
                                    reviewers.page(
                                            CdsExportPatientTableReadSupport.Plan.DOCUMENT_ROUTES,
                                            patient,
                                            null,
                                            32));
            assertThat(routes).extracting(row -> row.id()).containsExactly((long) patient);
        } finally {
            sql.update(
                    "delete from providerLabRouting where id between ? and ? and provider_no='989879'",
                    patient,
                    patient + 2);
        }
    }

    @Test
    void shouldExportTheDocument_whenAnOlderReleaseAlsoKeptADatabaseCopy() {
        // No CARLOS screen reads document_storage; the stored file is the record, and the
        // database copy is a listed removed-feature row, counted and never a hold.
        sql.update(
                "insert into document_storage(id,documentNo,fileContents,uploadDate)"
                        + " values(?,?,?,CURRENT_TIMESTAMP)",
                patient,
                patient,
                body.getBytes(StandardCharsets.UTF_8));
        var rows = read.execute(status -> documents.findCdsExportRowsAfter(patient, null, 32));
        assertThat(rows).isNotEmpty();
    }

    @Test
    void shouldReproduceOriginalDocumentAndCompositeLinkReceipts_forDocumentReadContract() {
        read.executeWithoutResult(
                status -> {
                    var original =
                            context.getBean(
                                            io.github.carlos_emr.carlos.demographic.cdsimport
                                                    .service.CdsTargetReceiptService.class)
                                    .capture(
                                            Map.of(
                                                    "document",
                                                    Integer.toString(patient),
                                                    "ctl_document",
                                                    patient + "_" + patient));
                    try {
                        var refs =
                                new com.fasterxml.jackson.databind.ObjectMapper()
                                        .readTree(original.targetReferences())
                                        .get("refs");
                        assertThat(refs.size()).isEqualTo(2);
                        for (var ref : refs) {
                            var dao =
                                    ref.get("table").asText().equals("document")
                                            ? (CdsExportPatientTableReadDao) documents
                                            : links;
                            var row = dao.findCdsExportRowsAfter(patient, null, 32).getFirst();
                            var columns = dao.readCdsExportReceiptColumns();
                            var hash = CdsNativeRowDigest.hasher(columns);
                            for (var column : columns) {
                                var cell = row.cells().get(column.name());
                                hash.append(cell.sqlNull(), cell.bytes(), cell.sha256());
                            }
                            assertThat(hash.finish()).isEqualTo(ref.get("digest").asText());
                        }
                    } catch (java.io.IOException failed) {
                        throw new java.io.UncheckedIOException(failed);
                    }
                });
    }

    @Test
    void shouldKeepChunksInTheirCapturedSnapshot_afterConcurrentDocumentEdit() {
        try {
            read.executeWithoutResult(
                    status -> {
                        var cell =
                                documents
                                        .findCdsExportRowsAfter(patient, null, 32)
                                        .getFirst()
                                        .cells()
                                        .get("docxml");
                        try (var writer =
                                java.util.concurrent.Executors.newSingleThreadExecutor()) {
                            writer.submit(
                                            () ->
                                                    sql.update(
                                                            "update document set docxml='Owned"
                                                                + " concurrent edit' where"
                                                                + " document_no=? and doctype=?",
                                                            patient,
                                                            marker))
                                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (Exception failed) {
                            throw new IllegalStateException(failed);
                        }
                        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                        var hash = CdsImportKeys.digest();
                        for (int offset = 0; offset < bytes.length; offset += 65536)
                            hash.update(
                                    documents.readCdsExportValueChunk(
                                            patient,
                                            patient,
                                            "docxml",
                                            offset,
                                            Math.min(65536, bytes.length - offset)));
                        assertThat(HexFormat.of().formatHex(hash.digest()))
                                .isEqualTo(cell.sha256());
                    });
        } finally {
            sql.update(
                    "update document set docxml=? where document_no=? and doctype=?",
                    body,
                    patient,
                    marker);
        }
    }

    @Test
    void shouldVerifyTheWholePhysicalSourceContract_withoutReadingClinicalValues() {
        stableLegacy(
                () ->
                        read.executeWithoutResult(
                                status -> {
                                    var schema = catalogue.readSourceSchema();
                                    assertThatCode(
                                                    () ->
                                                            new CdsExportSourceSchemaValidator()
                                                                    .verify(
                                                                            schema,
                                                                            Set.of(
                                                                                    "catalogueSha256")))
                                            .doesNotThrowAnyException();
                                    catalogue.requireUnclassifiedSourcesEmpty(patient, () -> {});
                                }));
        assertThatThrownBy(catalogue::readSourceSchema)
                .isInstanceOf(
                        org.springframework.transaction.IllegalTransactionStateException.class);
    }

    @Test
    void shouldAllowReviewedProviderPreferencesAndReportDefinitions_withoutReadingTheirContents() {
        try {
            sql.update(
                    "INSERT INTO quickListUser(id,providerNo,quickListName,lastUsed)"
                            + " VALUES(?,'989875','owned',CURRENT_TIMESTAMP)",
                    patient);
            sql.update(
                    "INSERT INTO provider_default_program(id,provider_no,program_id,signnote)"
                            + " VALUES(?,'989875',17,0)",
                    patient);
            sql.update(
                    "INSERT INTO"
                        + " reportTemplates(templateid,templatetitle,templatedescription,templatesql,templatexml)"
                        + " VALUES(?,'Owned definition','Owned definition','SELECT"
                        + " private_definition_sentinel','<template/>')",
                    patient);
            sql.update("INSERT INTO messengerMembershipLock(id) VALUES(?)", patient);
            stableLegacy(
                    () ->
                            read.executeWithoutResult(
                                    status ->
                                            catalogue.requireUnclassifiedSourcesEmpty(
                                                    patient, () -> {})));
        } finally {
            sql.update(
                    "DELETE FROM quickListUser WHERE id=? AND providerNo='989875' AND"
                            + " quickListName='owned'",
                    patient);
            sql.update(
                    "DELETE FROM provider_default_program WHERE id=? AND provider_no='989875' AND"
                            + " program_id=17",
                    patient);
            sql.update(
                    "DELETE FROM reportTemplates WHERE templateid=? AND templatetitle='Owned"
                            + " definition'",
                    patient);
            sql.update("DELETE FROM messengerMembershipLock WHERE id=?", patient);
        }
    }

    @Test
    void shouldRefuseUnclassifiedClinicalSourceRows_insteadOfTreatingTheChartAsFullyCovered() {
        // A note link whose note does not exist could belong to any chart, so it still holds.
        // The patient-linked tables this test used before (the cumulative patient profile, the
        // Disease Registry, the legacy immunization schedule, group-note links) are now
        // exported or operational.
        sql.update(
                "insert into casemgmt_note_link(id,table_name,table_id,note_id,other_id)"
                        + " values(?,5,1,?,'orphan')",
                patient,
                ORPHAN_NOTE);
        try {
            assertThatThrownBy(
                            () ->
                                    read.executeWithoutResult(
                                            status ->
                                                    catalogue.requireUnclassifiedSourcesEmpty(
                                                            patient, () -> {})))
                    .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED");
        } finally {
            sql.update(
                    "delete from casemgmt_note_link where id=? and note_id=?",
                    patient,
                    ORPHAN_NOTE);
        }
    }

    @Test
    void shouldListAnUnknownLocalTableOnlyWhenPopulated_withoutRefusingTheExport() {
        // Decision 20: a local table the release does not know (another tool's bookkeeping, a
        // DBA's copy) neither blocks nor is exported; a populated one is listed by name.
        String table = "cds_export_coverage_probe_" + patient;
        sql.execute("create table `" + table + "` (id int primary key) engine=InnoDB");
        try {
            stableLegacy(
                    () -> {
                        read.executeWithoutResult(status -> catalogue.readSourceSchema());
                        java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportLocalSourceDto>
                                empty = read.execute(status -> catalogue.unreviewedLocalSources());
                        // The list may be empty: no unreviewed source is the expected state.
                        assertThat(
                                        empty.stream()
                                                .map(
                                                        io.github.carlos_emr.carlos.commn.dto
                                                                        .CdsExportLocalSourceDto
                                                                ::table)
                                                .anyMatch(table::equals))
                                .isFalse();
                    });
            sql.update("insert into `" + table + "` values (1)");
            stableLegacy(
                    () -> {
                        java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportLocalSourceDto>
                                listed = read.execute(status -> catalogue.unreviewedLocalSources());
                        assertThat(listed)
                                    .anySatisfy(
                                            local -> {
                                                assertThat(local.table()).isEqualTo(table);
                                                assertThat(local.estimatedRows()).isPositive();
                                            });
                    });
        } finally {
            sql.execute("drop table `" + table + "`");
        }
    }

    @Test
    void shouldNeitherStopTheJobNorHoldTheChart_forLegacyLabRowsRoutedToNoPatient() {
        // A CML upload header and an MDS segment used to stop the whole job: their tables were
        // must-be-empty with no patient link. They are now data summaries scoped through the
        // report's route, so rows routed to no patient (an unmatched upload) belong to no chart
        // and stop nothing. No must-be-empty table without a patient link remains.
        sql.update("insert into labReportInformation(location_id) values('synthetic')");
        sql.update(
                "insert into mdsOBX(segmentID,observationValue) values(?,'synthetic')",
                patient);
        try (var log =
                io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                        "carlos.cds.safeTechnical")) {
            stableLegacy(
                    () ->
                            read.executeWithoutResult(
                                    status ->
                                            catalogue.requireUnclassifiedSourcesEmpty(
                                                    patient, () -> {})));
            assertThat(log.messages()).noneMatch(message -> message.contains("CDS_EXPORT_SOURCE:"));
        } finally {
            sql.update("delete from labReportInformation where location_id='synthetic'");
            sql.update("delete from mdsOBX where segmentID=? and observationValue='synthetic'", patient);
        }
        var rulings = io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue.current();
        assertThat(rulings.tables(
                                io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue
                                        .Disposition.REQUIRE_EMPTY))
                .allMatch(
                        table ->
                                rulings.patientScopes().containsKey(table)
                                        || io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao
                                                .linked(table));
    }

    @Test
    void shouldRefuseAnUnknownColumnInAnOtherwiseOperationalTable_beforeExcludingItsValues() {
        String column = "cds_export_probe", value = "FAKE" + patient;
        sql.execute("alter table AppDefinition add column `" + column + "` varchar(32) null");
        sql.update("insert into AppDefinition(name,`" + column + "`) values('FAKE probe',?)", value);
        try (var log =
                io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(
                        "carlos.cds.safeTechnical")) {
            // A changed pinned table concerns every patient, so the whole job stops.
            stableLegacy(
                    () ->
                            assertThatThrownBy(
                                            () ->
                                                    read.executeWithoutResult(
                                                            status -> catalogue.readSourceSchema()))
                                    .hasMessage("CDS_EXPORT_CLINIC_SOURCE_UNREVIEWED"));
            assertThat(log.messages())
                    .anyMatch(message -> message.contains("\"tables\":[\"AppDefinition\"]")
                            && message.contains("\"columns\":[\"AppDefinition." + column + "\"]"))
                    .noneMatch(message -> message.contains(Integer.toString(patient)));
        } finally {
            sql.update("delete from AppDefinition where name='FAKE probe'");
            sql.execute("alter table AppDefinition drop column `" + column + "`");
        }
    }

    private io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
            legacyLock() throws java.sql.SQLException {
        return io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                .acquireUnpooled(
                        java.sql.DriverManager.getConnection(
                                source.getUrl(), source.getUsername(), source.getPassword()));
    }

    private void stableLegacy(Runnable work) {
        try (var held = legacyLock()) {
            work.run();
        } catch (java.sql.SQLException failed) {
            throw new IllegalStateException("OWNED_SOURCE_SNAPSHOT_LOCK_FAILED", failed);
        }
    }

    private void requireCatalogueScope() {
        stableLegacy(
                () ->
                        read.executeWithoutResult(
                                status -> {
                                    catalogue.readSourceSchema();
                                    catalogue.requireUnclassifiedSourcesEmpty(patient, () -> {});
                                }));
    }

    private java.util.Map<String, Long> unlinkedCounts() {
        var result = new java.util.TreeMap<String, Long>();
        stableLegacy(
                () ->
                        read.executeWithoutResult(
                                status -> {
                                    catalogue.readSourceSchema();
                                    for (var row : catalogue.unlinkedSourceRows())
                                        result.put(row.table(), row.rows());
                                }));
        return result;
    }

    @Test
    void shouldHoldNoChartForUnlinkedInboxRows_andCountThemForTheJob() {
        int report = patient + 600, lab = patient + 700, route = patient + 800;
        var before = unlinkedCounts();
        try {
            // An HRM report and an HL7 lab the inbox has not matched to any patient.
            sql.update(
                    "insert into HRMDocument(id,reportType,reportStatus,timeReceived)"
                            + " values(?,'synthetic','S',CURRENT_TIMESTAMP)",
                    report);
            sql.update(
                    "insert into"
                        + " providerLabRouting(id,lab_no,lab_type,provider_no,status,timestamp)"
                        + " values(?,?,'HL7','0','N',CURRENT_TIMESTAMP)",
                    route,
                    lab);
            requireCatalogueScope();
            var after = unlinkedCounts();
            assertThat(after.get("HRMDocument"))
                    .isGreaterThanOrEqualTo(before.getOrDefault("HRMDocument", 0L) + 1);
            assertThat(after.get("providerLabRouting"))
                    .isGreaterThanOrEqualTo(before.getOrDefault("providerLabRouting", 0L) + 1);
            // A route whose patient link names no existing chart could be anyone's: it holds.
            sql.update(
                    "insert into"
                        + " patientLabRouting(id,lab_no,lab_type,demographic_no,created,dateModified)"
                        + " values(?,?,'HL7',?,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",
                    route,
                    lab,
                    patient + 900);
            stableLegacy(
                    () ->
                            assertThatThrownBy(
                                            () ->
                                                    read.executeWithoutResult(
                                                            status ->
                                                                    catalogue
                                                                            .requireUnclassifiedSourcesEmpty(
                                                                                    patient,
                                                                                    () -> {})))
                                    .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED"));
        } finally {
            sql.update(
                    "delete from patientLabRouting where id=? and lab_no=? and lab_type='HL7'",
                    route,
                    lab);
            sql.update(
                    "delete from providerLabRouting where id=? and lab_no=? and lab_type='HL7'",
                    route,
                    lab);
            sql.update("delete from HRMDocument where id=? and reportType='synthetic'", report);
        }
    }

    @Test
    void shouldHoldNeitherChart_forAGroupNoteSharedWithAnotherPatient() {
        // A group-note link only shows another chart's note, read-only, in the recipient's
        // chart; the note is exported once with the chart that wrote it, so the link is
        // operational and holds neither the recipient nor anyone else.
        sql.update(
                "insert into GroupNoteLink(id,noteId,demographicNo,anonymous,active)"
                        + " values(?,?,?,0,1)",
                patient,
                patient,
                patient + 77);
        try {
            requireCatalogueScope();
            sql.update("update GroupNoteLink set demographicNo=? where id=?", patient, patient);
            requireCatalogueScope();
        } finally {
            sql.update(
                    "delete from GroupNoteLink where id=? and demographicNo in (?,?)",
                    patient,
                    patient,
                    patient + 77);
        }
    }

    @Test
    void shouldRefuseANumericTextPatientAlias_withoutHidingItBehindCanonicalStringEquality() {
        // The cumulative patient profile is now exported as a data summary (decision 6): its
        // numeric text alias still belongs to the patient, so the row is captured for this chart
        // instead of refusing it, and it is never hidden behind canonical string equality.
        String alias = "0" + patient;
        sql.update(
                "insert into casemgmt_cpp(id,demographic_no,provider_no,socialHistory)"
                        + " values(?,?,'0',?)",
                patient,
                alias,
                "OWNED_SOURCE_ALIAS");
        try {
            requireCatalogueScope();
            var summaries = context.getBean(CdsExportDataSummaryReadDao.class);
            var plan = CdsExportDataSummaryReadDao.plan("casemgmt_cpp");
            Long count = read.execute(status -> summaries.count(plan, patient));
            List<CdsExportDataSummaryReadDao.Row> rows =
                    read.execute(status -> summaries.page(plan, patient, null, 8));
            assertThat(count).isEqualTo(1L);
            assertThat(rows)
                    .singleElement()
                    .satisfies(
                            row ->
                                    assertThat(row.cells().get("demographic_no").inlineBytes())
                                            .isEqualTo(alias.getBytes(StandardCharsets.UTF_8)));
        } finally {
            sql.update("delete from casemgmt_cpp where id=? and demographic_no=?", patient, alias);
        }
    }

    private long summaryRows(String table, int chart) {
        var summaries = context.getBean(CdsExportDataSummaryReadDao.class);
        var plan = CdsExportDataSummaryReadDao.plan(table);
        Long count = read.execute(status -> summaries.count(plan, chart));
        return count;
    }

    @Test
    void shouldExportARelationshipWithTheChartThatShowsIt_andHoldNeitherEndpoint() {
        // A relationship used to hold both endpoints. It is now a data summary of the chart that
        // shows it (its demographic_no); the related patient's chart shows its own inverse row.
        sql.update(
                "insert into relationships(id,demographic_no,relation_demographic_no,notes)"
                        + " values(?,?,?,?)",
                patient,
                patient + 77,
                patient,
                "OWNED_RELATED_PATIENT_FACT");
        try {
            requireCatalogueScope();
            assertThat(summaryRows("relationships", patient)).isZero();
            assertThat(summaryRows("relationships", patient + 77)).isEqualTo(1L);
        } finally {
            sql.update(
                    "delete from relationships where id=? and relation_demographic_no=?",
                    patient,
                    patient);
        }
    }

    @Test
    void shouldExportEveryPopulatedAdmissionRemainder_andLeaveProgramAccessMetadataOut() {
        // An admission or discharge narrative or a discharge reason used to hold the chart; it now
        // travels as a "Program admission" data summary. A bare membership row is no record.
        sql.update(
                "insert into"
                    + " admission(am_id,client_id,program_id,admission_status,admission_date,admission_from_transfer,discharge_from_transfer,lastUpdateDate,radioDischargeReason)"
                    + " values(?, ?, 1, 'admitted', '2024-02-29 00:00:00',0,0,'2024-02-29"
                    + " 00:00:00','')",
                patient,
                patient);
        try {
            requireCatalogueScope();
            assertThat(summaryRows("admission", patient)).isZero();
            // The column's default '0' is no discharge reason: such a row is membership only.
            sql.update("update admission set radioDischargeReason='0' where am_id=?", patient);
            requireCatalogueScope();
            assertThat(summaryRows("admission", patient)).isZero();
            for (String update :
                    List.of(
                            "update admission set"
                                + " admission_notes='OWNED',discharge_notes=NULL,radioDischargeReason=NULL"
                                + " where am_id=?",
                            "update admission set"
                                + " admission_notes=NULL,discharge_notes='OWNED',radioDischargeReason=NULL"
                                + " where am_id=?",
                            "update admission set"
                                + " admission_notes=NULL,discharge_notes=NULL,radioDischargeReason='OWNED'"
                                + " where am_id=?")) {
                sql.update(update, patient);
                requireCatalogueScope();
                assertThat(summaryRows("admission", patient)).isEqualTo(1L);
            }
        } finally {
            sql.update("delete from admission where am_id=? and client_id=?", patient, patient);
        }
    }

    /** One writer's update of the legacy row, given one second to get the table. */
    private int legacyWrite(String created) throws java.sql.SQLException {
        try (var connection =
                        java.sql.DriverManager.getConnection(
                                source.getUrl(), source.getUsername(), source.getPassword());
                var statement =
                        connection.prepareStatement(
                                "update formRourke2009 set formCreated=? where ID=? and"
                                        + " demographic_no=?")) {
            statement.setQueryTimeout(1);
            statement.setString(1, created);
            statement.setInt(2, patient);
            statement.setInt(3, patient);
            return statement.executeUpdate();
        }
    }

    @Test
    void shouldLockTheLegacyTableOnlyWhileItIsRead_andLetWritersThroughBetweenReads()
            throws Exception {
        sql.update(
                "insert into formRourke2009(ID,demographic_no,provider_no) values(?,?,'989879')",
                patient,
                patient);
        var opened = new java.util.concurrent.atomic.AtomicInteger();
        try (var held =
                io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                        .guard(
                                () -> {
                                    opened.incrementAndGet();
                                    return java.sql.DriverManager.getConnection(
                                            source.getUrl(),
                                            source.getUsername(),
                                            source.getPassword());
                                })) {
            // The guard of a capture locks nothing until a reader reads the table, and it has
            // no deadline: a writer is not held for the length of a capture.
            held.verify();
            assertThat(legacyWrite("2000-01-01")).isEqualTo(1);
            io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                    .requirePinned();
            assertThatThrownBy(() -> legacyWrite("2000-01-02"))
                    .isInstanceOf(java.sql.SQLException.class);
            held.verify();
            // The reader's turn ends: the same writer goes through.
            held.release();
            assertThat(legacyWrite("2000-01-03")).isEqualTo(1);
            // A later read pins again, through the same dedicated connection.
            io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                    .requirePinned();
            assertThatThrownBy(() -> legacyWrite("2000-01-04"))
                    .isInstanceOf(java.sql.SQLException.class);
            io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                    .releasePinned();
            assertThat(legacyWrite("2000-01-05")).isEqualTo(1);
            assertThat(opened).hasValue(1);
        }
        assertThat(legacyWrite("2000-01-06")).isEqualTo(1);
        // Outside a guarded capture the table is still not read.
        assertThatThrownBy(
                        io.github.carlos_emr.carlos.demographic.cdsexport.support
                                        .CdsExportSourceReadLock
                                ::requirePinned)
                .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED");
    }

    @Test
    void shouldRefuseAnUnpinnedNontransactionalSource_evenWhenItsCurrentCountIsZero() {
        assertThatThrownBy(() -> read.executeWithoutResult(status -> catalogue.readSourceSchema()))
                .hasMessage("CDS_EXPORT_CLINICAL_SOURCE_UNREVIEWED");
    }

    @Test
    void
            shouldKeepTheLegacyTableStableUntilThePatientSnapshotReleasesItsReadLock_forDocumentReadContract()
                    throws Exception {
        sql.update(
                "insert into formRourke2009(ID,demographic_no,provider_no) values(?,?,'989879')",
                patient,
                patient);
        try (var writer = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            var started = new java.util.concurrent.CountDownLatch(1);
            var writerId = new java.util.concurrent.atomic.AtomicLong();
            java.util.concurrent.Future<Integer> pending;
            try (var held = legacyLock()) {
                pending =
                        writer.submit(
                                () -> {
                                    try (var connection =
                                                    java.sql.DriverManager.getConnection(
                                                            source.getUrl(),
                                                            source.getUsername(),
                                                            source.getPassword());
                                            var id = connection.createStatement();
                                            var ids = id.executeQuery("select CONNECTION_ID()")) {
                                        assertThat(ids.next()).isTrue();
                                        writerId.set(ids.getLong(1));
                                        try (var statement =
                                                connection.prepareStatement(
                                                        "update formRourke2009 set"
                                                            + " formCreated='2000-01-01' where ID=?"
                                                            + " and demographic_no=?")) {
                                            statement.setQueryTimeout(10);
                                            statement.setInt(1, patient);
                                            statement.setInt(2, patient);
                                            started.countDown();
                                            return statement.executeUpdate();
                                        }
                                    }
                                });
                assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                long deadline =
                        System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                boolean waiting = false;
                while (System.nanoTime() < deadline) {
                    var states =
                            sql.queryForList(
                                    "select STATE from information_schema.PROCESSLIST where ID=?",
                                    String.class,
                                    writerId.get());
                    waiting =
                            states.stream()
                                    .filter(Objects::nonNull)
                                    .anyMatch(
                                            value ->
                                                    value.toLowerCase(Locale.ROOT)
                                                            .contains("lock"));
                    if (waiting) break;
                    if (pending.isDone())
                        throw new AssertionError("Legacy writer bypassed the owned READ lock");
                    java.util.concurrent.locks.LockSupport.parkNanos(
                            java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(20));
                }
                assertThat(waiting).isTrue();
                assertThat(pending.isDone()).isFalse();
                held.verify();
            }
            assertThat(pending.get(10, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(1);
            assertThat(
                            sql.queryForObject(
                                    "select CAST(formCreated AS CHAR) from formRourke2009 where"
                                            + " ID=? and demographic_no=?",
                                    String.class,
                                    patient,
                                    patient))
                    .isEqualTo("2000-01-01");
        }
    }

    @Test
    void shouldRefuseAConnectionLostDuringTheLegacyReadLock_beforeItCanQualifySourceAbsence()
            throws Exception {
        var connection =
                java.sql.DriverManager.getConnection(
                        source.getUrl(), source.getUsername(), source.getPassword());
        var held =
                io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock
                        .acquireUnpooled(connection);
        try {
            held.verify();
            connection.close();
            assertThatThrownBy(held::verify).isInstanceOf(java.sql.SQLException.class);
            // The lost lock still refuses the read: it can qualify nothing. It is the
            // database's failure, not a finding about the chart, so the capture reads the chart
            // again instead of holding the patient for review.
            assertThatThrownBy(
                            io.github.carlos_emr.carlos.demographic.cdsexport.support
                                            .CdsExportSourceReadLock
                                    ::requirePinned)
                    .isInstanceOf(
                            io.github.carlos_emr.carlos.demographic.cdsexport.support
                                    .CdsExportDatabaseUnavailableException.class)
                    .hasMessage("CDS_EXPORT_DATABASE_UNAVAILABLE");
            assertThatThrownBy(held::close).isInstanceOf(java.sql.SQLException.class);
        } finally {
            try {
                held.close();
            } catch (java.sql.SQLException ignored) {
            }
            connection.close();
        }
    }
}
