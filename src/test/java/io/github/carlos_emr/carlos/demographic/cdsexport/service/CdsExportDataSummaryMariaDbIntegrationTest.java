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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao;
import io.github.carlos_emr.carlos.commn.dao.CdsExportSourceCatalogueDao;
import io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportListedSourceDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportIdentityDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryRegistry.Kind;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock;
import io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A chart with ticklers, a consent, a Rourke revision with checkbox values, an eForm, a
 * consultation, an e-mail, a patient photo and a removed-feature record, written as CARLOS writes
 * them, now passes the source gate; every data-summary table is captured from the pinned physical
 * contract into the authenticated capture, grouped into records, rendered to validated PDFs and
 * emitted as schema-valid Reports with every field assessed; the removed-feature rows are counted
 * for the ReadMe. A chart of an installation upgraded from an older OSCAR release (eChart,
 * immunization schedule, relationships, MDS and CML lab reports, requisition link, program
 * admission narrative) is exported the same way instead of being held.
 */
@Tag("integration")
@Tag("cds-export")
@org.junit.jupiter.api.condition.EnabledIfSystemProperty(
        named = "cds.export.test.properties",
        matches = ".+")
class CdsExportDataSummaryMariaDbIntegrationTest {
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {}

    private static final byte[] PNG =
            Base64.getDecoder()
                    .decode(
                            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    /** Larger than any page's inline share, so both reads use verified byte ranges. */
    private static final String LONG_TEXT = "Ongoing concern \u00e9 \ud83d\ude00 ".repeat(4_000) + "END";

    private static final String EFORM_HTML =
            "<html><body><input name=\"weight\" value=\"70\">" + LONG_TEXT + "</body></html>";

    private CarlosDataSource source;
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate sql;
    private TransactionTemplate read;
    private CdsExportSourceCatalogueDao catalogue;
    private CdsExportDataSummaryReadDao summaries;
    private final int patient =
            580_000_000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(9_000_000);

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
        source = new CarlosDataSource();
        source.setMaxTotal(4);
        source.setUrl(settings.getProperty("jdbcUrl"));
        source.setUsername(settings.getProperty("jdbcUser"));
        source.setPassword(settings.getProperty("jdbcPassword"));
        sql = new JdbcTemplate(source);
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
        context.register(
                CdsExportSourceCatalogueDao.class,
                CdsExportDataSummaryReadDao.class,
                io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.class);
        context.refresh();
        catalogue = context.getBean(CdsExportSourceCatalogueDao.class);
        summaries = context.getBean(CdsExportDataSummaryReadDao.class);
        read =
                new TransactionTemplate(
                        context.getBean(org.springframework.transaction.PlatformTransactionManager.class));
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        read.setTimeout(120);
    }

    @AfterEach
    void cleanup() throws Exception {
        try {
            if (sql != null) {
                sql.update("delete from tickler_comments where id=?", patient);
                sql.update("delete from tickler_update where id=?", patient);
                sql.update("delete from tickler where tickler_no=?", patient);
                sql.update("delete from Consent where id=?", patient);
                sql.update("delete from form_boolean_value where form_id=?", patient);
                sql.update("delete from formRourke2020 where ID=?", patient);
                sql.update("delete from formRourke2009 where ID=? and demographic_no=?", patient, patient);
                sql.update("delete from eform_values where id=?", patient);
                sql.update("delete from eform_data where fdid=?", patient);
                sql.update("delete from consultationRequestExt where id=?", patient);
                sql.update("delete from consultdocs where id=?", patient);
                sql.update("delete from consultationRequests where requestId=?", patient);
                sql.update("delete from consultationRequestExtArchive where id=?", patient);
                sql.update("delete from consultationRequestsArchive where Id=?", patient);
                sql.update("delete from emailAttachment where id=?", patient);
                sql.update("delete from emailLog where id=?", patient);
                sql.update("delete from client_image where image_id=?", patient);
                sql.update("delete from CdsHospitalisationDays where id=?", patient);
                sql.update("delete from DrugProduct where name=?", "synthetic-" + patient);
                sql.update("delete from DemographicContact where id=?", patient);
                sql.update("delete from Contact where id=?", patient);
                sql.update("delete from professionalSpecialists where specId=?", patient);
            }
        } finally {
            if (context != null) context.close();
            if (source != null) source.close();
        }
    }

    /** Rows shaped as the CARLOS screens and DAOs write them, all for one synthetic patient. */
    private void chart() {
        sql.update(
                "insert into tickler(tickler_no,demographic_no,program_id,message,status,update_date,"
                        + "service_date,creator,priority,task_assigned_to,creation_date)"
                        + " values(?,?,0,?,'A',now(),'2024-03-10 09:30:00','999998','Normal','999998',now())",
                patient,
                patient,
                "Call about results <b>unusual</b>\r\nsecond line 😀");
        sql.update(
                "insert into tickler_comments(id,tickler_no,message,provider_no,update_date)"
                        + " values(?,?,'Left a message','999998',now())",
                patient,
                patient);
        sql.update(
                "insert into tickler_update(id,tickler_no,status,provider_no,update_date)"
                        + " values(?,?,'C','999998',now())",
                patient,
                patient);
        sql.update(
                "insert into Consent(id,demographic_no,consent_type_id,explicit,optout,consent_date,"
                        + "last_entered_by,deleted) values(?,?,1,1,0,'2024-04-01 10:00:00','999998',0)",
                patient,
                patient);
        sql.update(
                "insert into formRourke2020(ID,demographic_no,provider_no,formCreated,formEdited,c_pName)"
                        + " values(?,?,'999998','2024-01-01',now(),'SAVED, BABY')",
                patient,
                patient);
        sql.update(
                "insert into form_boolean_value(form_name,form_id,field_name,value)"
                        + " values('formRourke2020',?,'p1_hearing',1),('formRourke2020',?,'p1_vision',null),"
                        + "('formRourke2017',?,'p1_hearing',1)",
                patient,
                patient,
                patient);
        sql.update(
                "insert into eform_data(fdid,fid,form_name,subject,demographic_no,status,form_date,"
                        + "form_time,form_provider,form_data,patient_independent,showLatestFormOnly,roleType)"
                        + " values(?,1,'Synthetic eForm','',?,1,'2024-05-06','13:00:00','999998',?,0,0,'')",
                patient,
                patient,
                EFORM_HTML);
        // The wide legacy form (Aria on ON) is read in column groups, and a value
        // larger than its group's inline share is read in verified byte ranges.
        sql.update(
                "insert into formRourke2009(ID,demographic_no,formCreated,formEdited,p4_problems48m)"
                        + " values(?,?,'2023-06-07',now(),?)",
                patient,
                patient,
                LONG_TEXT);
        sql.update(
                "insert into eform_values(id,fdid,fid,demographic_no,var_name,var_value)"
                        + " values(?,?,1,?,'weight','70')",
                patient,
                patient,
                patient);
        sql.update(
                "insert into consultationRequests(requestId,demographicNo,referalDate,reason,"
                        + "lastUpdateDate,status,urgency,providerNo,serviceId)"
                        + " values(?,?,'2024-07-08','Synthetic reason',now(),'1','2','999998',1)",
                patient,
                patient);
        sql.update(
                "insert into consultationRequestExt(id,requestId,name,value,dateCreated)"
                        + " values(?,?,'ebs','true','2024-07-08')",
                patient,
                patient);
        sql.update(
                "insert into consultdocs(id,requestId,document_no,doctype,provider_no,attach_date)"
                        + " values(?,?,1,'D','999998','2024-07-08')",
                patient,
                patient);
        // The version the request had before its last update, as CARLOS archives it.
        sql.update(
                "insert into consultationRequestsArchive(Id,requestId,demographicNo,referalDate,reason,"
                        + "lastUpdateDate,status,urgency) values(?,?,?,'2024-07-01','Earlier reason',"
                        + "'2024-07-02 10:00:00','1','3')",
                patient,
                patient,
                patient);
        sql.update(
                "insert into consultationRequestExtArchive(id,originalId,requestId,name,value,dateCreated,"
                        + "consultationRequestArchiveId) values(?,?,?,'ebs','true','2024-07-01',?)",
                patient,
                patient,
                patient,
                patient);
        sql.update(
                "insert into emailLog(id,demographicNo,fromEmail,toEmail,subject,body,status,"
                        + "timestamp,providerNo) values(?,?,'clinic@example.invalid',"
                        + "'patient@example.invalid','Synthetic subject',?,'SUCCESS','2024-11-03 01:30:00','999998')",
                patient,
                patient,
                Base64.getEncoder().encode("Your results are ready.".getBytes(StandardCharsets.UTF_8)));
        sql.update(
                "insert into emailAttachment(id,logId,fileName,filePath,documentType,documentId)"
                        + " values(?,?,'letter.pdf','/synthetic/letter.pdf','DOC',1)",
                patient,
                patient);
        sql.update(
                "insert into client_image(image_id,demographic_no,image_type,contents,update_date)"
                        + " values(?,?,'png',?,now())",
                patient,
                patient,
                Base64.getEncoder().encode(PNG));
        sql.update(
                "insert into CdsHospitalisationDays(id,clientId,admitted) values(?,?,'2024-02-29')",
                patient,
                patient);
        sql.update(
                "insert into DrugProduct(name,code,amount,lastUpdateDate,lastUpdateUser)"
                        + " values(?,'synthetic',1,now(),'999998')",
                "synthetic-" + patient);
    }

    /**
     * The capture's own guard: nothing is locked until a reader reads the non-transactional
     * table, which pins it for that read.
     */
    private void stableLegacy(Runnable work) {
        try (var held = CdsExportSourceReadLock.guard(source::openUnpooledCdsMaintenanceConnection)) {
            work.run();
        } catch (java.sql.SQLException failed) {
            throw new IllegalStateException("OWNED_SOURCE_SNAPSHOT_LOCK_FAILED", failed);
        }
    }

    private record Captured(
            Map<String, List<Row>> rows,
            Map<String, ReportRevision> revisions,
            List<CdsExportListedSourceDto> listed,
            List<CdsExportListedSourceDto> clinic) {}

    /** The same steps as the native capture, on the actual database, read back from the sealed bytes. */
    private Captured capture() {
        return capture(patient);
    }

    private Captured capture(int chart) {
        var result = new Captured[1];
        stableLegacy(
                () ->
                        result[0] =
                                read.execute(
                                        status -> {
                                            try {
                                                catalogue.readSourceSchema();
                                                // The chart is no longer refused at the source gate.
                                                catalogue.requireUnclassifiedSourcesEmpty(chart, () -> {});
                                                return captureInside(chart);
                                            } catch (java.io.IOException failed) {
                                                throw new java.io.UncheckedIOException(failed);
                                            }
                                        }));
        return result[0];
    }

    private Captured captureInside(int chart) throws java.io.IOException {
        var readers = new TreeMap<String, CdsExportNativeSourceReader>();
        for (var reader : CdsExportDataSummarySourceReader.readers(summaries))
            readers.put(reader.table(), reader);
        assertThat(readers.keySet()).containsExactlyInAnyOrderElementsOf(CdsExportDataSummaryRegistry.tables());
        var plan = new TreeMap<String, CdsExportNativeCaptureReader.Table>();
        var revisions = new TreeMap<String, ReportRevision>();
        var validator = new CdsExportSourceSchemaValidator();
        for (var entry : readers.entrySet()) {
            var reader = entry.getValue();
            var schema = reader.schema();
            // Like native capture, use the complete regional projection for the locked table.
            if (CdsExportSourceReadLock.TABLE.equals(reader.table()) && reader instanceof CdsExportDataSummarySourceReader summary) {
                reader = summary.forColumns(schema.columns().stream().map(c -> c.name()).collect(java.util.stream.Collectors.toSet()));
                entry.setValue(reader);
            }
            String digest = validator.verify(reader.table(), schema, reader.columns());
            assertThat(validator.acceptedSha256(reader.table(), reader.columns())).contains(digest);
            long rows = reader.count(chart);
            // Capture the report choice under the same read lock as the row. A missing pin
            // and an explicit historical revision with no digest are distinct cases.
            var revision = rows == 0 ? null : reader.reportRevision(chart);
            if (revision != null) revisions.put(reader.table(), revision);
            if (rows > 0) {
                for (var saved : reader.formRevisions(chart)) revisions.put(reader.table() + "#" + saved.record(), saved);
            }
            plan.put(reader.table(), new CdsExportNativeCaptureReader.Table(reader.columns(), rows));
        }
        var values = new ByteArrayOutputStream();
        var index = new ByteArrayOutputStream();
        new CdsExportNativeCaptureComposer()
                .compose(
                        values,
                        index,
                        readers.keySet(),
                        1_000_000,
                        1L << 30,
                        () -> {},
                        writer -> {
                            for (var reader : readers.values()) {
                                writer.beginTable(reader.table(), reader.columns(), plan.get(reader.table()).rows());
                                reader.capture(chart, writer, () -> {});
                                writer.endTable();
                            }
                        });
        // The production path: every whole row goes to a protected member, the collector keeps
        // its index entry, and the rows are read back from the member by verified range.
        Path root = Files.createTempDirectory("cds-data-summary-rows");
        try {
            Files.setPosixFilePermissions(
                    root, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            var store =
                    new CdsExportStagingService(
                            root,
                            java.util.UUID.randomUUID().toString(),
                            1,
                            new javax.crypto.spec.SecretKeySpec(new byte[32], "AES"),
                            0,
                            () -> {});
            var collector = new CdsExportDataSummaryRowsReader.Collector(readers.keySet());
            var member =
                    store.stage(
                            CdsExportDataSummaryRowsReader.ROWS_PURPOSE,
                            output -> {
                                collector.store(output);
                                new CdsExportNativeCaptureReader()
                                        .scan(
                                                new ByteArrayInputStream(values.toByteArray()),
                                                new ByteArrayInputStream(index.toByteArray()),
                                                plan,
                                                1_000_000,
                                                1L << 30,
                                                () -> {},
                                                collector);
                                collector.finish();
                                collector.stored();
                            });
            var rows = new TreeMap<String, List<Row>>();
            try (var result = collector.result(store, member)) {
                for (var table : result.rows().entrySet()) {
                    var whole = new ArrayList<Row>();
                    for (Row entry : table.getValue()) {
                        assertThat(entry.values().keySet())
                                .isSubsetOf(CdsExportDataSummaryPlanner.planning(table.getKey()));
                        whole.add(result.load(entry));
                    }
                    rows.put(table.getKey(), whole);
                }
            }
            try (var left = Files.list(root)) {
                assertThat(left).isEmpty();
            }
            var listed = summaries.listed(chart, () -> {});
            var clinic = summaries.listedClinicSources();
            return new Captured(rows, Map.copyOf(revisions), listed, clinic);
        } finally {
            Files.deleteIfExists(root);
        }
    }

    @Test
    void shouldExportPersonalInvoiceAndAntenatalHistory_onlyForTheOwningChart() throws Exception {
        int other = patient + 1;
        String note = "Synthetic O'Brien <text>\r\nÉpreuve 😀";
        try {
            sql.update(
                    "insert into formInvoice(ID,demographic_no,provider_no,formCreated,amountBilled,"
                            + "invoiceRef,comments) values(?,?,'999998','2024-01-01','012.30','',?),"
                            + "(?,?,'999998','2024-01-02','14.70',NULL,'other chart')",
                    patient, patient, note, other, other);
            sql.update(
                    "insert into formBCAR2020(id,demographic_no,provider_no,formCreated)"
                            + " values(?,?,'999998','2024-01-03'),(?,?,'999998','2024-01-04')",
                    patient, patient, other, other);
            sql.update(
                    "insert into formBCAR2020Data(form_id,provider_no,page_no,field,val)"
                            + " values(?,'999998',1,'question','0'),(?,'999998',1,'question','1')",
                    patient, other);
            sql.update(
                    "insert into formBCAR2020Text(form_id,provider_no,page_no,field,val)"
                            + " values(?,'999998',2,'note',?),(?,'999998',2,'note','other chart')",
                    patient, note, other);

            var captured = capture();
            var invoices = captured.rows().get("formInvoice");
            assertThat(invoices).hasSize(1);
            var invoice = invoices.getFirst();
            assertThat(invoice.values()).hasSize(21);
            assertThat(invoice.text("comments")).isEqualTo(note);
            assertThat(invoice.text("amountBilled")).isEqualTo("012.30");
            assertThat(invoice.text("invoiceRef")).isEmpty();
            assertThat(invoice.values().get("date_signature").storage())
                    .isEqualTo(CdsExportDataSummaryPlanner.Storage.SQL_NULL);
            assertThat(captured.rows().get("formBCAR2020Data")).extracting(row -> row.text("val"))
                    .containsExactly("0");
            assertThat(captured.rows().get("formBCAR2020Text")).extracting(row -> row.text("val"))
                    .containsExactly(note);
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Vancouver"));
            assertThat(groups).noneMatch(Group::detached);
            assertThat(groups).extracting(Group::table).containsExactlyInAnyOrder("formInvoice", "formBCAR2020");
            assertThat(emit(groups)).isEqualTo(2L);
        } finally {
            sql.update("delete from formBCAR2020Text where form_id in (?,?)", patient, other);
            sql.update("delete from formBCAR2020Data where form_id in (?,?)", patient, other);
            sql.update("delete from formBCAR2020 where id in (?,?) and id=demographic_no", patient, other);
            sql.update("delete from formInvoice where ID in (?,?) and ID=demographic_no", patient, other);
        }
    }

    /** One saved revision of the form engine with one answer. */
    private void engineRevision(int chart, String form, Integer original, int number, Integer address, String day, String answer) {
        String source = original == null ? null : "formRourke2006";
        if (number == 1)
            sql.update("insert into native_form_instance(demographic_no,form_key,provider_no,security_no,created_at,source_key,source_record_id,lastUpdateUser)"
                    + " values(?,?,'999998',1,?,?,?,'synthetic')", chart, form, day, source, original);
        int instance = sql.queryForObject("select max(instance_id) from native_form_instance where demographic_no=? and form_key=?", Integer.class, chart, form);
        String snapshot = "{\"format\":1,\"form\":\"" + form + "\",\"answers\":{\"remark\":[\"VALUE\",\"" + answer + "\"]}}";
        sql.update("insert into native_form_revision(instance_id,demographic_no,revision_no,previous_no,source_key,source_record_id,release_id,provider_no,security_no,recorded_at,"
                + "submission,is_complete,language_tag,snapshot,snapshot_sha256,lastUpdateUser) select ?,?,?,?,?,?,release_id,'999998',1,?,?,1,'en',?,unhex(sha2(?,256)),'synthetic'"
                + " from native_form_release where form_key=?", instance, chart, number, number == 1 ? null : number - 1, source, address, day, form + number, snapshot, snapshot, "fake-" + patient);
        sql.update("insert into native_form_answer(revision_id,demographic_no,link_id,answer_state,value_text,lastUpdateUser)"
                + " select revision_id,demographic_no,'remark','VALUE',?,'synthetic' from native_form_revision where instance_id=? and revision_no=?", answer, instance, number);
    }

    /** The table of the original visit is frozen. Its later versions are rows of the form engine, and so is a record of another form. Both provinces list this form. */
    @Test
    void shouldExportAContinuedVisitAsOneHistory_withoutTheOtherChart() throws Exception {
        int other = patient + 1;
        try {
            sql.update("insert into formRourke2006(ID,demographic_no,provider_no,formCreated,formEdited,c_birthRemarks) values(?,?,'999998','2023-06-07','2023-06-07 09:00:00','first version')",
                    patient, patient);
            engineRelease();
            engineRevision(patient, "fake-visits", patient, 1, 2_000_000_001, "2026-12-01 09:00:00", "second version");
            engineRevision(other, "fake-visits", other, 1, 2_000_000_002, "2026-12-01 10:00:00", "other chart");
            engineRevision(patient, "fake-visits", patient, 2, 2_000_000_003, "2026-12-02 09:00:00", "third version");
            engineRevision(patient, "fake-letter", null, 1, null, "2026-12-03 09:00:00", "own record");

            var captured = capture();
            assertThat(captured.rows().get("native_form_answer")).extracting(row -> row.text("value_text")).containsExactlyInAnyOrder("second version", "third version", "own record");
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
            assertThat(groups).noneMatch(Group::detached);
            assertThat(groups).extracting(Group::subClass).containsExactly("formRourke2006 revision 1 of 3", "formRourke2006 revision 2 of 3", "formRourke2006 revision 3 of 3",
                    "native_form_revision revision 1 of 1");
            assertThat(groups).extracting(Group::saved).containsExactly("2023-06-07 09:00:00", "2026-12-01 09:00:00", "2026-12-02 09:00:00", "2026-12-03 09:00:00");
            assertThat(groups.get(0).root().text("c_birthRemarks")).isEqualTo("first version");
            assertThat(groups.subList(1, 4)).extracting(group -> group.rows().getLast().text("value_text")).containsExactly("second version", "third version", "own record");
            assertThat(emit(groups)).isEqualTo(4L);

            // The record of this chart now continues the visit of the other chart. Nobody can say whose answers it holds.
            sql.update("insert into formRourke2006(ID,demographic_no,provider_no,formCreated,formEdited,c_birthRemarks) values(?,?,'999998','2023-06-08','2023-06-08 09:00:00','other visit')",
                    2_000_000_004, other);
            sql.update("update native_form_instance set source_record_id=2000000004 where demographic_no=? and form_key='fake-visits'", patient);
            assertThatThrownBy(() -> capture(patient)).hasStackTraceContaining("CDS_EXPORT_DATA_SUMMARY_FORM_CONTINUES_ANOTHER_CHART").hasMessageNotContaining("other visit");
            assertThat(CdsExportDataSummaryPlanner.plan(capture(other).rows(), ZoneId.of("America/Toronto"))).filteredOn(group -> group.table().equals("formRourke2006"))
                    .extracting(Group::subClass).containsExactly("formRourke2006 revision 1 of 2");
            sql.update("update native_form_instance set source_record_id=? where demographic_no=? and form_key='fake-visits'", patient, patient);

            // The database itself refuses a version that points into the record of another patient.
            assertThatThrownBy(() -> sql.update("update native_form_revision set demographic_no=? where demographic_no=? and source_record_id=2000000003", other, patient))
                    .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        } finally {
            cleanupEngine(patient, other);
            sql.update("delete from formRourke2006 where demographic_no in (?,?)", patient, other);
        }
    }

    /** An answer outside a repeated group has empty text as its row key. The key is the cursor of a page and the address of a long value. */
    @Test
    void shouldReadEveryAnswerOnce_whenAPageEndsOutsideARepeatedGroup() throws Exception {
        try {
            engineRelease();
            engineRevision(patient, "fake-letter", null, 1, null, "2026-12-03 09:00:00", "own record");
            engineAnswer("allergies", "", 0, "none");
            engineAnswer("story", "", 0, LONG_TEXT);
            engineAnswer("visits", "row-1", 1, "first visit");
            engineAnswer("visits", "row-2", 2, "second visit");
            engineAnswer("weight", "", 0, "70");
            long revision = sql.queryForObject("select revision_id from native_form_revision where demographic_no=?", Long.class, patient);
            var expected = List.<List<Object>>of(List.of(revision, "allergies", ""), List.of(revision, "remark", ""), List.of(revision, "story", ""),
                    List.of(revision, "visits", "row-1"), List.of(revision, "visits", "row-2"), List.of(revision, "weight", ""));
            var plan = CdsExportDataSummaryReadDao.plan("native_form_answer");

            for (int limit = 1; limit <= 6; limit++) assertThat(keys(plan, limit)).as("pages of %d", limit).containsExactlyElementsOf(expected);
            byte[] part = read.execute(status -> summaries.chunk(plan, patient, List.of(revision, "story", ""), "value_text", 0, 15));
            assertThat(new String(part, StandardCharsets.UTF_8)).isEqualTo("Ongoing concern");

            var captured = capture();
            assertThat(captured.rows().get("native_form_answer")).extracting(row -> row.text("link_id"), row -> row.text("row_key"), row -> row.text("value_text"))
                    .containsExactlyInAnyOrder(tuple("allergies", "", "none"), tuple("remark", "", "own record"), tuple("story", "", LONG_TEXT),
                            tuple("visits", "row-1", "first visit"), tuple("visits", "row-2", "second visit"), tuple("weight", "", "70"));
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
            assertThat(groups).singleElement().satisfies(group -> assertThat(group.rows()).hasSize(7));
            assertThat(emit(groups)).isEqualTo(1L);
        } finally {
            cleanupEngine(patient);
        }
    }

    /** The keys of all pages, each page read after the last key of the one before. */
    private List<List<Object>> keys(CdsExportDataSummaryReadDao.Plan plan, int limit) {
        return read.execute(status -> {
            var result = new ArrayList<List<Object>>();
            for (var page = summaries.page(plan, patient, null, limit); !page.isEmpty(); page = summaries.page(plan, patient, result.getLast(), limit)) {
                assertThat(page).hasSizeLessThanOrEqualTo(limit);
                page.forEach(row -> result.add(row.key()));
            }
            return result;
        });
    }

    @Test
    void shouldPinEveryEngineRevision_forTheCapturedPatientAndSavingRelease() throws Exception {
        String form = "fake-" + patient;
        try {
            engineRelease();
            engineRevision(patient, form, null, 1, null, "2026-12-01 09:00:00", "first");
            engineRevision(patient, form, null, 2, null, "2026-12-01 10:00:00", "second");
            engineRevision(patient + 1, form, null, 1, null, "2026-12-01 11:00:00", "other");
            var captured = capture();
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
            assertThat(groups).hasSize(2);
            var latest = groups.getLast();
            String digest = org.apache.commons.codec.digest.DigestUtils.sha256Hex(form);
            assertThat(captured.revisions()).containsOnlyKeys(latest.table() + "#" + latest.id(),
                            groups.getFirst().table() + "#" + groups.getFirst().id())
                    .containsValue(new ReportRevision(patient, latest.table(), Integer.parseInt(groups.getFirst().id()), form, "1", digest,
                            null, null, "2026-12-01 09:00:00.000000"))
                    .containsValue(new ReportRevision(patient, latest.table(), Integer.parseInt(latest.id()), form, "1", digest,
                            null, null, "2026-12-01 09:00:00.000000"));
            var plan = new CdsExportDataSummaryOccurrenceService.Plan(groups, null, List.of(), Map.of(), Map.of());
            assertThat(plan.previousCompletion(latest.id())).containsEntry("revision_id", groups.getFirst().id());
            assertThat(plan.previousCompletion(groups.getFirst().id())).isEmpty();
            sql.update("update native_form_revision set is_complete=0 where demographic_no=? and revision_no=1", patient);
            var afterDraft = CdsExportDataSummaryPlanner.plan(capture().rows(), ZoneId.of("America/Toronto"));
            assertThat(new CdsExportDataSummaryOccurrenceService.Plan(afterDraft, null, List.of(), Map.of(), Map.of())
                    .previousCompletion(latest.id())).isEmpty();
        } finally {
            cleanupEngine(patient, patient + 1);
        }
    }

    private void engineRelease() {
        sql.update("insert into native_form_release(form_key,edition,form_release,specification,language_tag,label,access_policy,manifest_sha256,lastUpdateUser)"
                + " values(?,'1','1.0.0','1','en','Synthetic','{}',unhex(sha2(?,256)),'synthetic')", "fake-" + patient, "fake-" + patient);
    }

    /** One more answer of the only revision of the patient. */
    private void engineAnswer(String question, String row, int ordinal, String text) {
        sql.update("insert into native_form_answer(revision_id,demographic_no,link_id,row_key,ordinal,answer_state,value_text,lastUpdateUser)"
                + " select revision_id,demographic_no,?,?,?,'VALUE',?,'synthetic' from native_form_revision where demographic_no=?", question, row, ordinal, text, patient);
    }

    private void cleanupEngine(int... charts) {
        for (int chart : charts) {
            sql.update("delete from native_form_answer where demographic_no=?", chart);
            sql.update("delete from native_form_revision where demographic_no=? order by revision_id desc", chart);
            sql.update("delete from native_form_instance where demographic_no=?", chart);
        }
        sql.update("delete from native_form_release where form_key=?", "fake-" + patient);
    }

    @Test
    void shouldCaptureSupplementalNotes_onlyWithTheirPatientAndSavedRourkeRevision() throws Exception {
        String note = "Synthetic O'Brien, naïve <text>\r\nsecond line 😀";
        try {
            sql.update(
                    "insert into formRourke2017(ID,demographic_no,provider_no,formCreated,formEdited)"
                            + " values(?,?,'999998','2024-01-01',now())",
                    patient, patient);
            sql.update(
                    "insert into native_form_note(form_class,demographic_no,form_id,note_key,note_text,lastUpdateUser)"
                            + " values('Rourke2017',?,?,'p3_immunization',?,'999998'),"
                            + "('Rourke2017',?,?,'p4_immunization','second note','999998'),"
                            + "('Rourke2017',?,?,'p3_immunization','other chart','999998')",
                    patient, patient, note, patient, patient, patient + 1, patient);

            var plan = CdsExportDataSummaryReadDao.plan("formRourke2017");
            var legacy = read.execute(status -> summaries.reportRevision(plan, patient));
            assertThat(legacy.record()).isEqualTo(patient);
            assertThat(legacy.digest()).isNull();

            String digest = "a1".repeat(32);
            sql.update(
                    "insert into native_form_ledger(native_table,demographic_no,record_id,form_key,"
                            + "edition,manifest_sha256,origin,security_no,provider_no,lastUpdateUser)"
                            + " values('formRourke2017',?,?,'rourke-2017','2017',unhex(?),"
                            + "'OSCAR19',1,'999998','999998')",
                    patient, patient, digest);
            var revision = read.execute(status -> summaries.reportRevision(plan, patient));
            assertThat(revision.patient()).isEqualTo(patient);
            assertThat(revision.record()).isEqualTo(patient);
            assertThat(revision.form()).isEqualTo("rourke-2017");
            assertThat(revision.edition()).isEqualTo("2017");
            assertThat(revision.digest()).isEqualTo(digest);

            // The same number on a second table belongs to an unpinned visit with its own notes.
            sql.update("insert into formRourke2020(ID,demographic_no,provider_no,formCreated,formEdited,p3_immunization,p4_immunization)"
                    + " values(?,?,'999998','2024-01-01',now(),'first scalar','second scalar')", patient, patient);
            var captured = capture();
            sql.update("update native_form_note set note_text='later edit' where demographic_no=? and form_id=? and note_key='p3_immunization'",
                    patient, patient);
            assertThat(captured.revisions()).containsEntry("formRourke2017", revision)
                    .containsEntry("formRourke2020", new ReportRevision(patient, "formRourke2020", patient, null, null, null));
            assertThat(captured.rows().get("native_form_note"))
                    .extracting(row -> row.text("note_text"))
                    .containsExactlyInAnyOrder(note, "second note");
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
            assertThat(groups).hasSize(2);
            var saved = groups.stream().filter(group -> "formRourke2017".equals(group.table())).findFirst().orElseThrow();
            var other = groups.stream().filter(group -> "formRourke2020".equals(group.table())).findFirst().orElseThrow();
            assertThat(saved.rows()).extracting(Row::table).containsExactly("formRourke2017", "native_form_note", "native_form_note");
            assertThat(saved.rows().stream().skip(1).collect(Collectors.toMap(row -> row.text("note_key"), row -> row.text("note_text"))))
                    .containsOnly(Map.entry("p3_immunization", note), Map.entry("p4_immunization", "second note"));
            assertThat(other.rows().getFirst().text("p3_immunization")).isEqualTo("first scalar");
            assertThat(other.rows().getFirst().text("p4_immunization")).isEqualTo("second scalar");
            assertThat(emit(groups)).isEqualTo(2L);
        } finally {
            sql.update("delete from native_form_ledger where native_table='formRourke2017'"
                    + " and demographic_no=? and record_id=? and origin='OSCAR19'"
                    + " and lastUpdateUser='999998'", patient, patient);
            sql.update("delete from native_form_note where form_class='Rourke2017' and form_id=?"
                    + " and demographic_no in (?,?)", patient, patient, patient + 1);
            sql.update("delete from formRourke2017 where ID=? and demographic_no=?", patient, patient);
        }
    }

    @Test
    void shouldExportAChartWithFormsTicklersMessagesAndPhoto_asDataSummaryReports() throws Exception {
        chart();
        var captured = capture();
        var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
        var byKind = new LinkedHashMap<Kind, List<Group>>();
        for (var group : groups) byKind.computeIfAbsent(group.kind(), k -> new ArrayList<>()).add(group);
        assertThat(byKind.keySet())
                .containsExactlyInAnyOrder(
                        Kind.ENCOUNTER_FORM,
                        Kind.EFORM,
                        Kind.CONSULTATION_REQUEST,
                        Kind.CONSULTATION_REQUEST_VERSION,
                        Kind.TICKLER,
                        Kind.EMAIL,
                        Kind.PATIENT_PHOTO,
                        Kind.CONSENT);
        assertThat(groups).noneMatch(Group::detached);
        var tickler = byKind.get(Kind.TICKLER).getFirst();
        assertThat(tickler.rows()).extracting(Row::table).containsExactly("tickler", "tickler_comments", "tickler_update");
        assertThat(tickler.rows().getFirst().text("message"))
                .isEqualTo("Call about results <b>unusual</b>\r\nsecond line 😀");
        var rourke =
                byKind.get(Kind.ENCOUNTER_FORM).stream()
                        .filter(group -> group.table().equals("formRourke2020"))
                        .findFirst()
                        .orElseThrow();
        var legacy =
                byKind.get(Kind.ENCOUNTER_FORM).stream()
                        .filter(group -> group.table().equals("formRourke2009"))
                        .findFirst()
                        .orElseThrow();
        assertThat(legacy.subClass()).isEqualTo("formRourke2009 revision 1 of 1");
        // The pinned Ontario and BC schemas differ. Require every column of the installed form.
        var legacyColumns = sql.queryForList(
                "select column_name from information_schema.columns where table_schema=database() and table_name='formRourke2009'",
                String.class);
        assertThat(legacy.rows().getFirst().values().keySet()).containsExactlyInAnyOrderElementsOf(legacyColumns);
        assertThat(legacy.rows().getFirst().text("p4_problems48m")).isEqualTo(LONG_TEXT);
        assertThat(byKind.get(Kind.EFORM).getFirst().rows().getFirst().text("form_data"))
                .isEqualTo(EFORM_HTML);
        assertThat(rourke.subClass()).isEqualTo("formRourke2020 revision 1 of 1");
        assertThat(rourke.rows().getFirst().text("c_pName")).isEqualTo("SAVED, BABY");
        assertThat(rourke.rows()).extracting(Row::table)
                .containsExactly("formRourke2020", "form_boolean_value", "form_boolean_value");
        // The checkbox naming the 2017 form with the same id belongs to no revision of this chart
        // (exact form_name bytes), so it is not captured for this patient at all.
        assertThat(captured.rows().get("form_boolean_value"))
                .extracting(row -> row.text("form_name"))
                .containsOnly("formRourke2020");
        // SQL NULL stays distinct from a stored value in the captured checkbox.
        assertThat(rourke.rows().get(2).values().get("value").storage())
                .isEqualTo(CdsExportDataSummaryPlanner.Storage.SQL_NULL);
        assertThat(byKind.get(Kind.EFORM).getFirst().rows()).extracting(Row::table)
                .containsExactly("eform_data", "eform_values");
        assertThat(byKind.get(Kind.CONSULTATION_REQUEST).getFirst().rows()).extracting(Row::table)
                .containsExactly("consultationRequests", "consultationRequestExt", "consultdocs");
        var version = byKind.get(Kind.CONSULTATION_REQUEST_VERSION).getFirst();
        assertThat(version.rows()).extracting(Row::table)
                .containsExactly("consultationRequestsArchive", "consultationRequestExtArchive");
        assertThat(version.revisionLabel()).isEqualTo("Revision 1 of 1, saved 2024-07-02 10:00:00");
        assertThat(version.rows().getFirst().text("reason")).isEqualTo("Earlier reason");
        assertThat(byKind.get(Kind.EMAIL).getFirst().rows()).extracting(Row::table)
                .containsExactly("emailLog", "emailAttachment");
        var photo = byKind.get(Kind.PATIENT_PHOTO).getFirst();
        assertThat(photo.hasImage()).isTrue();
        assertThat(photo.rows().getFirst().values().get("contents").content())
                .isEqualTo(Base64.getEncoder().encode(PNG));

        assertThat(emit(groups)).isEqualTo((long) groups.size());

        // The current consultation request and Rourke 2020 revision also print as CARLOS prints
        // them, from the captured rows and this installation's reference tables.
        var references =
                context.getBean(io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.class);
        var demographic =
                Map.of(
                        "demographic_no", Integer.toString(patient),
                        "last_name", "FIXTURE",
                        "first_name", "SYNTHETIC",
                        "year_of_birth", "2024",
                        "month_of_birth", "01",
                        "date_of_birth", "15");
        var revision = captured.revisions().get(rourke.table());
        assertThat(revision).isNotNull();
        assertThat(revision.record()).isEqualTo(Integer.parseInt(rourke.id()));
        assertThat(revision.patient()).isEqualTo(patient);
        assertThat(revision.digest()).isNull();
        var plan =
                new CdsExportDataSummaryOccurrenceService.Plan(
                        groups, CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                        demographic, null, captured.revisions());
        var consultation = byKind.get(Kind.CONSULTATION_REQUEST).getFirst();
        var letterComposer =
                new CdsExportConsultationLetterComposer(
                        references,
                        org.mockito.Mockito.mock(
                                io.github.carlos_emr.carlos.managers.DigitalSignatureManager.class));
        assertThat(letterComposer.prints(consultation)).isTrue();
        var letter = letterComposer.print(consultation, plan);
        CdsExportDataSummaryPdfService.requirePdf(letter.pdf());
        assertThat(letter.event().lexical()).isEqualTo("2024-07-08");
        // Only an installed package prints the Rourke guides. Without one the visit is refused by name.
        var unprintable = new CdsExportEncounterFormComposer(references, CdsExportEngineFormComposerUnitTest.engine());
        assertThat(unprintable.prints(rourke)).isTrue();
        assertThatThrownBy(() -> unprintable.print(rourke, plan))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage("FORM_ENGINE_NOT_RUNNING");
        var engine = mock(CdsExportEngineFormComposer.class);
        when(engine.print(any(), eq(revision), any())).thenAnswer(call -> {
            // A later change to the chart must not replace the identity saved with the visit.
            CapturedRecord rows = call.getArgument(2);
            assertThat(rows.record()).containsEntry("c_pName", "SAVED, BABY");
            return new CdsExportEngineFormComposer.Paper(letter.pdf(), "Rourke Baby Record 2020");
        });
        var chart = new CdsExportEncounterFormComposer(references, engine).print(rourke, plan);
        assertThat(chart.pdf()).isEqualTo(letter.pdf());
        assertThat(chart.event().lexical()).isEqualTo("2024-01-01");
        assertThat(chart.subClass()).isEqualTo("Rourke Baby Record 2020");

        // The removed-feature record is listed for this chart and never refused; the unlinked one
        // is listed for the whole job.
        assertThat(captured.listed()).contains(new CdsExportListedSourceDto("CdsHospitalisationDays", 1));
        assertThat(captured.clinic()).anySatisfy(listed -> assertThat(listed.table()).isEqualTo("DrugProduct"));
    }

    /**
     * Renders every record to a validated PDF and composes it as a Reports entry whose every
     * captured field is assessed; returns the Reports count of the schema-valid patient file.
     */
    private long emit(List<Group> groups) throws Exception {
        var pdfs = new CdsExportDataSummaryPdfService(HtmlPdfTestServices.newService());
        var header =
                CdsExportDataSummaryHtmlComposer.Patient.of(
                        Map.of("demographic_no", Integer.toString(patient), "last_name", "Fixture", "first_name", "Synthetic"));
        String key = "a".repeat(64);
        var sections = new ArrayList<CdsExportXmlComposer.Section>();
        var patientRow = new LinkedHashMap<String, String>();
        CdsExportDemographicRowDto.COLUMNS.forEach(column -> patientRow.put(column, null));
        patientRow.putAll(
                Map.of(
                        "first_name", "Synthetic",
                        "last_name", "Fixture",
                        "year_of_birth", "1980",
                        "month_of_birth", "01",
                        "date_of_birth", "01",
                        "patient_status", "AC",
                        "sex", "U"));
        var demographics =
                new CdsExportDemographicMapper().map(new CdsExportDemographicRowDto(27, patientRow));
        sections.add(
                new CdsExportXmlComposer.Section(
                        new CdsExportIdentityDto(key, CdsCategory.DEMOGRAPHICS, "b".repeat(64)),
                        writer -> new CdsExportDemographicXmlWriter().write(demographics, writer)));
        for (var group : groups) {
            byte[] pdf = pdfs.render(group, header);
            CdsExportDataSummaryPdfService.requirePdf(pdf);
            new CdsExportNativeFieldAssessmentValidator()
                    .requireRepresentable(
                            group.rows().stream().map(Row::assessed).toList(),
                            CdsExportDataSummaryOccurrenceService.assessments(group),
                            () -> {});
            sections.add(
                    new CdsExportXmlComposer.Section(
                            CdsExportDataSummaryOccurrenceService.identity(key, group),
                            writer ->
                                    CdsExportDataSummaryOccurrenceService.write(
                                            group, "Reports/" + group.table() + "-" + group.id() + ".pdf", writer)));
        }
        var xml = new ByteArrayOutputStream();
        var selected = Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.REPORTS);
        new CdsExportXmlComposer()
                .compose(
                        xml,
                        "d".repeat(64),
                        key,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        selected,
                        sections.iterator(),
                        ignored -> {},
                        16L << 20,
                        () -> {});
        var checked =
                new CdsExportXmlValidator()
                        .validate(
                                new ByteArrayInputStream(xml.toByteArray()),
                                "27",
                                selected,
                                "2026.08.0-test",
                                CdsLogicalProfile.ONTARIO_MD_5_2,
                                ignored -> {},
                                () -> {});
        return checked.occurrences().get(CdsCategory.REPORTS);
    }

    /**
     * An Ontario chart of an installation upgraded from an older OSCAR release: two saved eChart
     * revisions, the encounter immunization schedule with an archived revision, a patient
     * relationship and its inverse, an MDS lab report with keyless segments (two identical
     * results), a CML report with its upload header, test lines and requisition link, and a
     * program admission with a discharge narrative beside one without.
     */
    private void legacyChart() {
        int other = patient + 1;
        sql.update(
                "insert into eChart(demographicNo,providerNo,subject,socialHistory,familyHistory,"
                        + "medicalHistory,ongoingConcerns,reminders,encounter,timeStamp)"
                        + " values(?,'999998','',?,?,?,?,?,?,'2004-03-02 10:00:00')",
                patient,
                "Smoker 😀",
                "Mother: diabetes",
                "Appendectomy 1990",
                "Hypertension",
                "Flu shot in fall",
                "[02-Mar-2004 .: annual] BP 150/95");
        sql.update(
                "insert into eChart(demographicNo,providerNo,subject,encounter,timeStamp)"
                        + " values(?,'999998','SPLIT CHART',?,'2005-07-08 11:00:00')",
                patient,
                LONG_TEXT);
        sql.update(
                "insert into immunizations(demographic_no,provider_no,immunizations,save_date,archived)"
                        + " values(?,'999998','<immunizationSet/>','2003-01-01',1),"
                        + "(?,'999998','<immunizationSet><row given=\"2003-02-03\"/></immunizationSet>','2003-02-03',0)",
                patient,
                patient);
        sql.update(
                "insert into relationships(facility_id,demographic_no,relation_demographic_no,relation,"
                        + "sub_decision_maker,emergency_contact,notes,creator,creation_date,deleted)"
                        + " values(0,?,?,'Mother','1','1','Call after 5','999998','2006-01-02 03:04:05','0'),"
                        + "(0,?,?,'Son','0','0','inverse row','999998','2006-01-02 03:04:05','0')",
                patient,
                other,
                other,
                patient);
        // MDS: the route names the chart; the header's demographic_no copy names another one.
        sql.update(
                "insert into mdsMSH(segmentID,sendingApp,dateTime,type,demographic_no)"
                        + " values(?,'MDS','2002-04-05 06:07:08','ORU^R01',?)",
                patient,
                other);
        sql.update("insert into mdsPID(segmentID,patientName,healthNumber) values(?,'SYNTHETIC^LEGACY','0000000000')", patient);
        sql.update("insert into mdsOBR(segmentID,obrID,universalServiceID) values(?,1,'CBC')", patient);
        sql.update(
                "insert into mdsOBX(segmentID,obxID,observationIden,observationValue,associatedOBR)"
                        + " values(?,1,'HGB','140',1),(?,1,'HGB','140',1),(?,2,'WBC',NULL,1)",
                patient,
                patient,
                patient);
        sql.update("insert into mdsNTE(segmentID,sourceOfComment,comment,associatedOBX) values(?,'L','Fasting',1)", patient);
        sql.update("insert into mdsZRG(segmentID,reportGroupDesc) values(?,'HEMATOLOGY')", patient);
        // CML: one upload header, one report routed to the chart, two test lines.
        sql.update(
                "insert into labReportInformation(id,location_id,print_date,print_time) values(?,'CML','20020405','0607')",
                patient);
        sql.update(
                "insert into labPatientPhysicianInfo(id,labReportInfo_id,accession_num,service_date,"
                        + "patient_last_name,patient_first_name,lastUpdateDate)"
                        + " values(?,?,'A1','20020405','LEGACY','SYNTHETIC',now())",
                patient,
                patient);
        sql.update(
                "insert into labTestResults(id,labPatientPhysicianInfo_id,line_type,test_name,result,units)"
                        + " values(?,?,'C','Glucose','5.1','mmol/L'),(?,?,'D',NULL,NULL,NULL)",
                patient,
                patient,
                patient + 1,
                patient);
        sql.update(
                "insert into patientLabRouting(lab_no,lab_type,demographic_no,created)"
                        + " values(?,'MDS',?,now()),(?,'CML',?,now())",
                patient,
                patient,
                patient,
                patient);
        // The requisition link of the CML report, and one whose table differs only by case.
        sql.update(
                "insert into labRequestReportLink(id,request_table,request_id,request_date,report_table,report_id)"
                        + " values(?,'formLabReq10',1,'2002-04-01 00:00:00','labPatientPhysicianInfo',?),"
                        + "(?,'formLabReq10',1,'2002-04-01 00:00:00','labpatientphysicianinfo',?)",
                patient,
                patient,
                patient + 1,
                patient);
        // A discharge narrative is clinical; a bare membership row is not a record.
        sql.update(
                "insert into admission(am_id,client_id,program_id,provider_no,admission_date,"
                        + "admission_from_transfer,discharge_date,discharge_from_transfer,discharge_notes,"
                        + "admission_status,radioDischargeReason,lastUpdateDate)"
                        + " values(?,?,0,'999998','2010-01-01 09:00:00',0,'2010-02-01 09:00:00',0,"
                        + "'Discharged home, follow up in clinic','discharged',NULL,now()),"
                        + "(?,?,0,'999998','2011-01-01 09:00:00',0,NULL,0,NULL,'current',NULL,now())",
                patient,
                patient,
                patient + 1,
                patient);
    }

    private void cleanupLegacy() {
        sql.update("delete from eChart where demographicNo=?", patient);
        sql.update("delete from immunizations where demographic_no=?", patient);
        sql.update("delete from relationships where demographic_no in (?,?)", patient, patient + 1);
        for (String table :
                List.of("mdsMSH", "mdsPID", "mdsOBR", "mdsOBX", "mdsNTE", "mdsZRG"))
            sql.update("delete from " + table + " where segmentID=?", patient);
        sql.update("delete from labTestResults where labPatientPhysicianInfo_id=?", patient);
        sql.update("delete from labPatientPhysicianInfo where id=?", patient);
        sql.update("delete from labReportInformation where id=?", patient);
        sql.update("delete from labRequestReportLink where id in (?,?)", patient, patient + 1);
        sql.update("delete from patientLabRouting where lab_no=? and demographic_no=?", patient, patient);
        sql.update("delete from admission where am_id in (?,?)", patient, patient + 1);
    }

    @Test
    void shouldPrintAHealthCareTeamConsultant_fromTheContactTablesAsTheChartReadsThem()
            throws Exception {
        // A professional contact on the patient's health care team, as the contact screens write
        // it, and a directory specialist that happens to share its id, which is never printed.
        sql.update(
                "insert into DemographicContact(id,facilityId,creator,updateDate,deleted,demographicNo,"
                        + "contactId,role,type,category,consentToContact,active,mrp)"
                        + " values(?,0,'999998',now(),0,?,?,'Nurse Practitioner',2,'professional',1,1,0)",
                patient,
                patient,
                Integer.toString(patient));
        sql.update(
                "insert into Contact(id,type,lastName,firstName,address,address2,city,province,country,"
                        + "postal,workPhone,workPhoneExtension,fax,cpso,deleted)"
                        + " values(?,'ProfessionalContact','NURSE','Nora','8 Care Rd','Suite 2','Testville',"
                        + "'ON','Canada','A1A 1A1','555-0500','12','555-0501','12345',0)",
                patient);
        sql.update(
                "insert into professionalSpecialists(specId,fName,lName,proLetters,salutation,lastUpdated,"
                        + "institutionId,departmentId,hideFromView,deleted)"
                        + " values(?,'Other','DIRECTORY','NP','Dr.',now(),0,0,0,0)",
                patient);
        var references =
                context.getBean(io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.class);

        assertThat(references.teamLink(patient))
                .isEqualTo(
                        new io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.TeamLink(
                                2, "professional", Integer.toString(patient)));
        assertThat(references.contact(patient))
                .isEqualTo(
                        new io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.Contact(
                                "ProfessionalContact", "Nora", "NURSE", "8 Care Rd", "Suite 2", "Testville",
                                "A1A 1A1", "ON", "Canada", "555-0500", "12", "555-0501"));
        assertThat(references.teamLink(patient + 1)).isNull();
        assertThat(references.contact(patient + 1)).isNull();

        var key = io.github.carlos_emr.CarlosProperties.getInstance();
        String previous = key.getProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS");
        key.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        try {
            var values = new LinkedHashMap<String, CdsExportDataSummaryPlanner.Value>();
            values.put("requestId", CdsExportDataSummaryPlanner.Value.text(Integer.toString(patient)));
            values.put("demographicContactId", CdsExportDataSummaryPlanner.Value.text(Integer.toString(patient)));
            values.put("specId", CdsExportDataSummaryPlanner.Value.sqlNull());
            var request =
                    new Row("consultationRequests", CdsExportPatientTableSourceReader.key(patient), values);
            var consultant =
                    new CdsExportConsultationLetterComposer(
                                    references,
                                    org.mockito.Mockito.mock(
                                            io.github.carlos_emr.carlos.managers
                                                    .DigitalSignatureManager.class))
                            .consultant(request);
            assertThat(consultant.name()).isEqualTo("NURSE, Nora");
            assertThat(consultant.phone()).isEqualTo("555-0500 ext 12");
            assertThat(consultant.fax()).isEqualTo("555-0501");
            assertThat(consultant.address()).isEqualTo("8 Care Rd Suite 2, Testville, A1A 1A1, ON, Canada");
        } finally {
            if (previous == null) key.remove("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS");
            else key.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", previous);
        }
    }

    @Test
    void shouldExportAnUpgradedInstallationsLegacyRecords_asDataSummaryReportsInsteadOfHolding()
            throws Exception {
        try {
            legacyChart();
            var captured = capture();
            var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
            var byKind = new LinkedHashMap<Kind, List<Group>>();
            for (var group : groups) byKind.computeIfAbsent(group.kind(), k -> new ArrayList<>()).add(group);
            assertThat(byKind.keySet())
                    .containsExactly(
                            Kind.PROGRAM_ADMISSION,
                            Kind.LEGACY_ENCOUNTER,
                            Kind.IMMUNIZATION_SCHEDULE,
                            Kind.PATIENT_RELATIONSHIP,
                            Kind.MDS_LAB_REPORT,
                            Kind.CML_LAB_REPORT,
                            Kind.LAB_REQUISITION_LINK);
            assertThat(groups).noneMatch(Group::detached);
            // Only the admission with a discharge narrative is a record.
            var admission = byKind.get(Kind.PROGRAM_ADMISSION);
            assertThat(admission).singleElement().extracting(Group::id).isEqualTo(Integer.toString(patient));
            assertThat(admission.getFirst().rows().getFirst().text("discharge_notes"))
                    .isEqualTo("Discharged home, follow up in clinic");
            var encounters = byKind.get(Kind.LEGACY_ENCOUNTER);
            assertThat(encounters).extracting(Group::subClass)
                    .containsExactly("eChart revision 1 of 2", "eChart revision 2 of 2");
            assertThat(encounters.getFirst().rows().getFirst().text("socialHistory")).isEqualTo("Smoker 😀");
            assertThat(encounters.get(1).rows().getFirst().text("encounter")).isEqualTo(LONG_TEXT);
            assertThat(byKind.get(Kind.IMMUNIZATION_SCHEDULE)).extracting(Group::subClass)
                    .containsExactly("immunizations revision 1 of 2", "immunizations revision 2 of 2");
            // The chart's own relationship row only; the related patient's inverse row is theirs.
            var relationship = byKind.get(Kind.PATIENT_RELATIONSHIP);
            assertThat(relationship).singleElement();
            assertThat(relationship.getFirst().rows().getFirst().text("relation")).isEqualTo("Mother");
            var mds = byKind.get(Kind.MDS_LAB_REPORT);
            assertThat(mds).singleElement();
            assertThat(mds.getFirst().rows()).extracting(Row::table)
                    .containsExactly("mdsMSH", "mdsPID", "mdsOBR", "mdsOBX", "mdsOBX", "mdsOBX", "mdsNTE", "mdsZRG");
            // The two identical keyless results stay two rows; SQL NULL stays NULL.
            assertThat(captured.rows().get("mdsOBX")).extracting(row -> row.text("observationValue"))
                    .containsExactly("140", "140", null);
            assertThat(mds.getFirst().event())
                    .isEqualTo(new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto(
                            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto.Precision.DATE_TIME,
                            "2002-04-05T06:07:08-05:00"));
            var cml = byKind.get(Kind.CML_LAB_REPORT);
            assertThat(cml).singleElement();
            assertThat(cml.getFirst().rows()).extracting(Row::table)
                    .containsExactly("labPatientPhysicianInfo", "labTestResults", "labTestResults", "labReportInformation");
            assertThat(cml.getFirst().event())
                    .isEqualTo(new io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto(
                            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportDateDto.Precision.DATE,
                            "2002-04-05"));
            // A report table spelled only by case names no chart.
            assertThat(byKind.get(Kind.LAB_REQUISITION_LINK)).singleElement().extracting(Group::id)
                    .isEqualTo(Integer.toString(patient));
            assertThat(emit(groups)).isEqualTo((long) groups.size());
            // The other chart gets its inverse relationship only: the MDS header's legacy copy of
            // its number does not move the report there.
            int other = patient + 1;
            var others = new Captured[1];
            stableLegacy(
                    () ->
                            others[0] =
                                    read.execute(
                                            status -> {
                                                try {
                                                    return captureInside(other);
                                                } catch (java.io.IOException failed) {
                                                    throw new java.io.UncheckedIOException(failed);
                                                }
                                            }));
            assertThat(CdsExportDataSummaryPlanner.plan(others[0].rows(), ZoneId.of("America/Toronto")))
                    .extracting(Group::kind)
                    .containsExactly(Kind.PATIENT_RELATIONSHIP);
            // Keyless segments are paged by position within the snapshot: one row per page reads
            // all three results, then nothing.
            var plan = CdsExportDataSummaryReadDao.plan("mdsOBX");
            List<List<Object>> keys =
                    read.execute(
                            status -> {
                                var result = new ArrayList<List<Object>>();
                                List<Object> after = null;
                                while (true) {
                                    var page = summaries.page(plan, patient, after, 1);
                                    if (page.isEmpty()) return result;
                                    after = page.getLast().key();
                                    result.add(after);
                                }
                            });
            assertThat(keys).containsExactly(List.of(1L), List.of(2L), List.of(3L));
        } finally {
            cleanupLegacy();
        }
    }
}
