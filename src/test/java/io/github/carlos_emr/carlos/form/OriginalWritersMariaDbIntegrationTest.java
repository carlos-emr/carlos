/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.form.model.clinical.FormConsult;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportController;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportForm;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportService;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.FormBPMHDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBooleanValueDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2009DAO;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2017Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.Rourke2020Dao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.store.StoreDatabase;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.form.model.FormBooleanValue;
import io.github.carlos_emr.carlos.form.model.FormGrowth0To36;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormNote;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.form.service.FormXmlImportService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.sql.DataSource;
import javax.xml.parsers.ParserConfigurationException;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.BindParam;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Everything outside of the engine that adds a row to the table of a form, with its own data access on the complete schema.
 * A row that one of them adds beside the records of the engine would open as the newest visit of the patient. In the table of
 * the injury reports it would also be sent to billing.
 */
@Tag("integration")
@Tag("form")
@Tag("mariadb-native")
@DisplayName("Writers of the original forms on MariaDB")
class OriginalWritersMariaDbIntegrationTest {
    private static final int PATIENT = StoreDatabase.PATIENT;
    private static final int OTHER_PATIENT = StoreDatabase.OTHER_PATIENT;
    private static final String PROVIDER = "999998";

    private enum Writer {
        ROURKE_2017("formRourke2017"), ROURKE_2020("formRourke2020"), BPMH("formBPMH"), WCB_REPORT("wcb"), BCAR_2020("formBCAR2020"),
        REHABILITATION("formCESD"), GROWTH("formGrowth0_36"), RECORD_HELP("formMMSE"), XML_FILE("formFalls"), XML_ARCHIVE("formCaregiver"), CLINICAL("formConsult");

        final String table;

        Writer(String table) {
            this.table = table;
        }
    }

    @TempDir
    private Path files;
    private StoreDatabase database;
    private SessionFactory factory;
    private JpaTransactionManager transactions;
    private MockedStatic<SpringUtils> beans;
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        var vendor = new HibernateJpaVendorAdapter();
        var configuration = new Configuration();
        for (var entity : List.of(NativeFormNote.class, FormConsult.class, FormRourke2017.class, FormRourke2020.class, FormBooleanValue.class, FormBPMH.class, WCB.class, EncounterForm.class,
                FormBCAR2020.class, FormBCAR2020Data.class, FormBCAR2020Text.class, FormGrowth0To36.class)) configuration.addAnnotatedClass(entity);
        RehabStudyForms.all().forEach(type -> configuration.addAnnotatedClass(type.entity()));
        configuration.setProperty("hibernate.dialect", "io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect").setProperty("hibernate.hbm2ddl.auto", "none");
        configuration.getProperties().putAll(vendor.getJpaPropertyMap());
        configuration.getProperties().put("hibernate.connection.datasource", database.dataSource());
        factory = configuration.buildSessionFactory();
        transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(vendor.getJpaDialect());
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn(PROVIDER);
        beans = mockStatic(SpringUtils.class);
        // No package is installed: what the engine has saved is known from the database alone.
        bean(OriginalFormTable.class, new OriginalFormTable(database.directory(), mock(FormCatalog.class)));
        bean(FormBooleanValueDao.class, transactional(entity(new FormBooleanValueDao())));
        bean(BillingmasterDAO.class, transactional(entity(new BillingmasterDAO())));
        bean(EncounterFormDao.class, transactional(entity(new EncounterFormDaoImpl())));
        bean(SecurityInfoManager.class, security);
        bean(DataSource.class, database.dataSource());
    }

    @AfterEach
    void close() throws SQLException {
        if (beans != null) beans.close();
        if (factory != null) factory.close();
        if (database == null) return;
        database.sql("DELETE FROM formRourke2009 WHERE demographic_no IN (?, ?)", PATIENT, OTHER_PATIENT);
        database.sql("DELETE d FROM formBCAR2020Data d JOIN formBCAR2020 f ON f.id = d.form_id WHERE f.demographic_no IN (?, ?)", PATIENT, OTHER_PATIENT);
        for (String table : List.of(Writer.ROURKE_2017.table, Writer.ROURKE_2020.table)) {
            database.sql("DELETE v FROM form_boolean_value v JOIN " + table + " f ON f.ID = v.form_id AND v.form_name = ? WHERE f.demographic_no IN (?, ?)", table, PATIENT, OTHER_PATIENT);
        }
        for (Writer writer : Writer.values()) if (exists(writer.table)) database.sql("DELETE FROM " + writer.table + " WHERE demographic_no IN (?, ?)", PATIENT, OTHER_PATIENT);
        database.sql("DELETE FROM native_form_release WHERE form_key = 'fake-writer'");
        database.close();
    }

    private <T> void bean(Class<T> type, T value) {
        beans.when(() -> SpringUtils.getBean(type)).thenReturn(value);
    }

    private <T> T entity(T dao) {
        EntityManager entities = SharedEntityManagerCreator.createSharedEntityManager(factory);
        ReflectionTestUtils.setField(dao, "entityManager", entities);
        return dao;
    }

    /** As Spring gives it to its callers: with the transactions that its annotations ask for. */
    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }

    private boolean exists(String table) {
        return !database.rows("SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?", table).isEmpty();
    }

    private List<Map<String, String>> rows(String table, int patient) {
        return database.bytes(table, "demographic_no = " + patient);
    }

    /** What the engine leaves with every save: its release, and an entry for the record. */
    private void savedByTheEngine(String table) {
        database.sql("INSERT INTO native_form_release (form_key, edition, form_release, specification, language_tag, label, access_policy, manifest_sha256, lastUpdateUser) "
                + "VALUES ('fake-writer', '1', '1.0.0', '1', 'en', 'FAKE', '{}', UNHEX(REPEAT('5e', 32)), ?)", PROVIDER);
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, "
                + "security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                + "VALUES (?, ?, (SELECT MAX(ID) FROM " + table + " WHERE demographic_no = ?), 'fake-writer', '1', UNHEX(REPEAT('5e', 32)), 'MOUNTED', 128, ?, ?, 0, UNHEX(REPEAT('c0', 32)), ?)",
                table, PATIENT, PATIENT, PROVIDER, UUID.randomUUID().toString(), PROVIDER);
    }

    @ParameterizedTest
    @EnumSource
    void shouldAddNoRow_whenTheEngineHasSavedInTheTable(Writer writer) throws Exception {
        assumeTrue(exists(writer.table), "This province has no table " + writer.table);
        assertThat(save(writer, PATIENT)).as("saved while only the original form uses the table").isTrue();
        var before = rows(writer.table, PATIENT);
        assertThat(before).hasSize(1);
        savedByTheEngine(writer.table);

        assertThat(save(writer, PATIENT)).isFalse();
        assertThat(save(writer, OTHER_PATIENT)).as("a patient without any record of the engine").isFalse();

        assertThat(rows(writer.table, PATIENT)).isEqualTo(before);
        assertThat(rows(writer.table, OTHER_PATIENT)).isEmpty();
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE native_table = ? AND demographic_no IN (?, ?)", writer.table, PATIENT, OTHER_PATIENT)).isEqualTo("1");
    }

    @Test
    void shouldRoundTripThePhysicalRourke2009ColumnsAndRefuseAnEngineOwnedTable() throws Exception {
        var visits = entity(new Rourke2009DAO());
        ReflectionTestUtils.setField(visits, "originalFormTable", SpringUtils.getBean(OriginalFormTable.class));
        bean(Rourke2009DAO.class, visits);
        bean(PlatformTransactionManager.class, transactions);
        bean(DemographicManager.class, mock(DemographicManager.class));
        bean(DemographicExtDao.class, mock(DemographicExtDao.class));
        var form = RourkeVisitWriter.edition(2009);
        var fields = posted("demographic_no", Integer.toString(PATIENT));
        fields.setProperty("formId", "0");
        fields.setProperty("provider_no", PROVIDER);
        fields.setProperty("formCreated", "01/03/2026");
        fields.setProperty("c_birthDate", "29/02/2024");
        fields.setProperty("c_birthRemarks", "FAKE visit");
        fields.setProperty("p1_breastFeeding1wOk", "on");
        int first = form.saveFormRecord(fields);
        assertThat(first).isPositive();
        assertThat(visits.readVisit(PATIENT, first)).containsEntry("c_birthDate", "29/02/2024")
                .containsEntry("c_birthRemarks", "FAKE visit").containsEntry("p1_breastFeeding1wOk", "checked='checked'");
        assertThatThrownBy(() -> visits.readVisit(OTHER_PATIENT, first)).isInstanceOf(SecurityException.class);
        database.sql("UPDATE formRourke2009 SET c_famHistory = '  FAKE history  ', p1_breastFeeding1wNo = NULL WHERE ID = ?", first);
        database.sql("UPDATE formRourke2009 SET p1_date1w = '0000-00-00', formEdited = '0000-00-00 00:00:00' WHERE ID = ?", first);
        assertThat(visits.readVisit(PATIENT, first)).containsEntry("p1_date1w", "").containsEntry("formEdited", "");
        fields.setProperty("formId", Integer.toString(first));
        fields.setProperty("__choiceHistoryVersion", "2");
        fields.setProperty("__clearedChoices", "");
        fields.setProperty("c_birthRemarks", "FAKE revision");
        int second = form.saveFormRecord(fields);
        assertThat(second).isGreaterThan(first);
        assertThat(database.one("SELECT c_famHistory FROM formRourke2009 WHERE ID = ? AND p1_breastFeeding1wNo IS NULL", second))
                .isEqualTo("  FAKE history  ");
        assertThat(visits.readVisit(PATIENT, first)).containsEntry("c_birthRemarks", "FAKE visit");
        fields.setProperty("formId", Integer.toString(second));
        // An edit timestamp rewritten by the database would publish a snapshot under the wrong name.
        try (var settings = mockStatic(CarlosProperties.class)) {
            var config = mock(CarlosProperties.class);
            settings.when(CarlosProperties::getInstance).thenReturn(config);
            when(config.getProperty("db_type", "")).thenReturn("mysql");
            when(config.getProperty("save_as_xml", "false")).thenReturn("true");
            when(config.getProperty("form_record_path", "/root")).thenReturn(files.toString());
            database.sql("CREATE TRIGGER native_form_fake_edited BEFORE INSERT ON formRourke2009 "
                    + "FOR EACH ROW SET NEW.formEdited = NEW.formEdited + INTERVAL 1 SECOND");
            try {
                assertThatThrownBy(() -> form.saveFormRecord(fields)).isInstanceOf(FormStorageUnavailableException.class);
            } finally {
                database.sql("DROP TRIGGER native_form_fake_edited");
            }
            assertThat(files).isEmptyDirectory();
            assertThat(rows("formRourke2009", PATIENT)).hasSize(2);
            int durable;
            try (var xml = mockStatic(JDBCUtil.class)) {
                xml.when(() -> JDBCUtil.formDocument(any())).thenThrow(new ParserConfigurationException());
                durable = form.saveFormRecord(fields);
                xml.verify(() -> JDBCUtil.formDocument(any()));
            }
            assertThat(durable).isGreaterThan(second);
            assertThat(visits.readVisit(PATIENT, durable)).containsEntry("c_birthRemarks", "FAKE revision");
            assertThat(files).isEmptyDirectory();
            // A stale retry must not append again. A new edit uses the acknowledged durable ID.
            assertThatThrownBy(() -> form.saveFormRecord(fields)).isInstanceOf(StaleFormRevisionException.class);
            assertThat(rows("formRourke2009", PATIENT)).hasSize(3);
            fields.setProperty("formId", Integer.toString(durable));
            int archived = form.saveFormRecord(fields);
            fields.setProperty("formId", Integer.toString(archived));
            try (var snapshots = Files.list(files)) {
                var entries = snapshots.toList();
                assertThat(entries).hasSize(1);
                assertThat(Files.readString(entries.getFirst())).contains("FAKE revision", "sourceSha256");
            }
        }
        savedByTheEngine("formRourke2009");
        assertThatThrownBy(() -> form.saveFormRecord(fields)).isInstanceOf(StaleFormRevisionException.class);
        assertThat(rows("formRourke2009", PATIENT)).hasSize(4);
    }

    /** One transaction for the whole archive: the forms before the refused one are not stored either. */
    @Test
    void shouldImportNothingOfAnArchive_whenOneTableBelongsToTheEngine() throws Exception {
        assertThat(save(Writer.XML_ARCHIVE, PATIENT)).isTrue();
        savedByTheEngine(Writer.XML_ARCHIVE.table);

        assertThatThrownBy(() -> archive(OTHER_PATIENT, Writer.XML_FILE.table, Writer.XML_ARCHIVE.table))
                .isInstanceOfSatisfying(FormXmlImportService.NotImportable.class, refused -> assertThat(refused.table()).isEqualTo(Writer.XML_ARCHIVE.table));

        assertThat(rows(Writer.XML_FILE.table, OTHER_PATIENT)).isEmpty();
        assertThat(rows(Writer.XML_ARCHIVE.table, OTHER_PATIENT)).isEmpty();
        assertThat(archive(OTHER_PATIENT, Writer.XML_FILE.table)).isEqualTo(1);
        assertThat(rows(Writer.XML_FILE.table, OTHER_PATIENT)).hasSize(1);
    }

    /** @return whether the writer has saved; every other answer than its refusal fails the test */
    private boolean save(Writer writer, int patient) throws Exception {
        try {
            return switch (writer) {
                case ROURKE_2017 -> {
                    var draft = new FormRourke2017();
                    draft.setDemographicNo(patient);
                    draft.setProviderNo(PROVIDER);
                    var dao = entity(new Rourke2017Dao());
                    ReflectionTestUtils.setField(dao, "formBooleanValueDao", SpringUtils.getBean(FormBooleanValueDao.class));
                    ReflectionTestUtils.setField(dao, "originalFormTable", SpringUtils.getBean(OriginalFormTable.class));
                    yield transactional(dao).appendRevision(draft, posted("formId", "0")) > 0;
                }
                case ROURKE_2020 -> {
                    var draft = new FormRourke2020();
                    draft.setDemographicNo(patient);
                    draft.setProviderNo(PROVIDER);
                    var dao = entity(new Rourke2020Dao());
                    ReflectionTestUtils.setField(dao, "formBooleanValueDao", SpringUtils.getBean(FormBooleanValueDao.class));
                    ReflectionTestUtils.setField(dao, "originalFormTable", SpringUtils.getBean(OriginalFormTable.class));
                    yield transactional(dao).appendRevision(draft, posted("formId", "0")) > 0;
                }
                case BPMH -> {
                    var history = new FormBPMH();
                    history.setDemographicNo(patient);
                    history.setProviderNo(Integer.parseInt(PROVIDER));
                    var handler = new BpmhForm2Handler();
                    handler.setFormBPMHDao(transactional(entity(new FormBPMHDaoImpl())));
                    handler.setOriginalFormTable(SpringUtils.getBean(OriginalFormTable.class));
                    yield handler.savePreparedHistory(history) > 0;
                }
                case WCB_REPORT -> report(patient);
                case BCAR_2020 -> transactional(new BCAR2020FormSaveService(entity(new FormBCAR2020Dao()), entity(new FormBCAR2020DataDao()), entity(new FormBCAR2020TextDao()),
                        security, SpringUtils.getBean(OriginalFormTable.class))).saveVersion(actor, 0, patient, 1, Map.of("t_name", "FAKE name")).getId() > 0;
                case REHABILITATION -> transactional(new RehabStudyFormService(entity(new RehabStudyFormDao()), mock(DemographicManager.class), security,
                        SpringUtils.getBean(OriginalFormTable.class))).saveVersion(actor, RehabStudyForms.forFormClass("CESD").orElseThrow(), patient, 0, posted("studyID", "N/A")) > 0;
                case GROWTH -> transactional(new Growth0To36FormService(entity(new FormGrowth0To36Dao()), mock(DemographicManager.class), security,
                        SpringUtils.getBean(OriginalFormTable.class))).saveVersion(actor, patient, 0, new Properties()) > 0;
                case CLINICAL -> {
                    var dao = entity(new ClinicalFormDao());
                    ReflectionTestUtils.setField(dao, "originals", SpringUtils.getBean(OriginalFormTable.class));
                    var form = ClinicalFormValues.fromProperties(ClinicalForms.CONSULTANT, posted("billingreferral_no", "  "));
                    var now = new java.util.Date();
                    form.bindHeader(patient, Integer.valueOf(PROVIDER), now, now);
                    var writerDao = transactional(dao);
                    writerDao.persist(form);
                    int id = form.versionId();
                    assertThat(database.one("SELECT billingreferral_no IS NULL FROM formConsult WHERE ID = ?", id)).isEqualTo("1");
                    var xml = writerDao.readArchive(FormConsult.class, patient, id);
                    assertThat(xml.getElementsByTagName("ID").item(0).getTextContent()).isEqualTo(Integer.toString(id));
                    assertThat(xml.getElementsByTagName("billingreferral_no").item(0).getAttributes().getNamedItem("sqlNull").getNodeValue()).isEqualTo("true");
                    yield id > 0;
                }
                case RECORD_HELP -> new FrmRecordHelp().saveFormRecord(posted("demographic_no", Integer.toString(patient)),
                        "SELECT * FROM formMMSE WHERE demographic_no=? AND ID=0", patient) > 0;
                case XML_FILE -> importer().importEntry(new ByteArrayInputStream(document()), name(writer.table, patient)) > 0;
                case XML_ARCHIVE -> archive(patient, writer.table) == 1;
            };
        } catch (StaleFormRevisionException | FormXmlImportService.NotImportable _) {
            return false;
        }
    }

    private static Properties posted(String name, String value) {
        var fields = new Properties();
        fields.setProperty(name, value);
        return fields;
    }

    private FormXmlImportService importer() {
        return transactional(new FormXmlImportService(entity(new EncounterFormDaoImpl()), SpringUtils.getBean(OriginalFormTable.class)));
    }

    private static String name(String table, int patient) {
        return table + "_" + patient + "_20260102112233.xml";
    }

    private static byte[] document() {
        return "<Results><Row><provider_no>999998</provider_no></Row></Results>".getBytes(StandardCharsets.UTF_8);
    }

    private int archive(int patient, String... tables) throws Exception {
        Path archive = Files.createTempFile(files, "FAKE", ".zip");
        try (var output = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String table : tables) {
                output.putNextEntry(new ZipEntry(name(table, patient)));
                output.write(document());
                output.closeEntry();
            }
        }
        try (var zip = new ZipFile(archive.toFile())) {
            return importer().importArchive(zip);
        }
    }

    /** The report of the original page, which posts every text field, also the empty ones. */
    private boolean report(int patient) throws Exception {
        MockHttpServletRequest request;
        boolean saved;
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        try (ClinicSettings _ = new ClinicSettings().set("billregion", "BC");
             PageServletFixture pages = PageServletFixture.with(everyRight, WcbReportController.class, () -> new WcbReportController(
                     transactional(new WcbReportService(SpringUtils.getBean(OriginalFormTable.class), SpringUtils.getBean(BillingmasterDAO.class))),
                     mock(WcbReportLoader.class)))) {
            request = pages.signedIn("POST", "/billing/CA/BC/formwcbSaveAndBill");
            for (var answer : WcbReportForm.class.getDeclaredFields()) {
                BindParam field = answer.getAnnotation(BindParam.class);
                if (field != null) request.setParameter(field.value(), "");
            }
            request.setParameter("demographic_no", Integer.toString(patient));
            request.setParameter("w_duration", "0");
            request.setParameter("w_servicedate", "2026-11-01");
            request.setParameter("w_doi", "2026-10-31");
            request.setParameter("w_dob", "1980-01-01");
            MockHttpServletResponse response = pages.send(request);
            saved = response.getForwardedUrl() != null;
            assertThat(response.getStatus()).isEqualTo(saved ? 200 : 409);
        }
        assertThat(request.getAttribute("WCBFormId") != null).as("a report for billing").isEqualTo(saved);
        return saved;
    }
}
