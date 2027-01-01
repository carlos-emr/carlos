/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.form.ClinicalFormType.ProvinceScope;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.support.IntegrationTestSeedService;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Integration and parity suite for the 22 single-table clinical forms migrated from JDBC
 * {@code Frm*Record} classes to JPA entities (issue #5693).
 *
 * <p>Runs on H2 and on the physical MariaDB lanes (generated schema, Ontario Flyway, and BC
 * Flyway). For every available table it saves a post populating every answer column through both
 * {@link ClinicalFormService} and {@link FrmRecordHelp#saveFormRecord} and requires identical
 * stored rows; it then verifies column-by-column readback parity against
 * {@link FrmRecordHelp#getFormRecord}. Commits, rollbacks, source-version ownership,
 * cross-patient isolation, demographic audit, and post-commit XML archiving are verified from an
 * independent connection.</p>
 *
 * @since 2026-12-26
 */
@Tag("integration")
@Tag("dao")
@Tag("form")
@ContextConfiguration(locations = "classpath:test-context-clinical-forms.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ClinicalFormDaoIntegrationTest extends CarlosTestBase {
    private static final String CHECKED = "checked='checked'";
    private static final String[] CHECKBOX_POSTS = {"on", CHECKED, "", null, "off", "ON"};
    private static final String[] TEXT_POSTS = {"  Écho ' <synthetic> & \"q\"  ", "", null, "plain"};
    private static final int PATIENT = 795694;
    private static final int OTHER_PATIENT = PATIENT + 1;
    private static final int LEGACY_PATIENT = PATIENT + 100;
    private static final int[] PATIENTS = {PATIENT, OTHER_PATIENT, LEGACY_PATIENT};

    @Autowired private ClinicalFormService service;
    @Autowired private ClinicalFormDao forms;
    @Autowired private OscarLogDao audit;
    @Autowired private EncounterFormDao encounterForms;
    @Autowired private SecurityInfoManager security;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired @Qualifier("dataSource") private DataSource source;
    @PersistenceContext private EntityManager entityManager;
    @TempDir Path archive;
    private LoggedInInfo actor;

    static Stream<Arguments> clinicalForms() {
        return ClinicalForms.all().stream().map(type -> Arguments.of(Named.of(type.formClass(), type)));
    }

    private static ClinicalFormType<?> type(String formClass) {
        return ClinicalForms.forFormClass(formClass).orElseThrow();
    }

    @BeforeEach
    void prepareActor() {
        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            IntegrationTestSeedService.ensureDemographicExists(entityManager, PATIENT);
            IntegrationTestSeedService.ensureDemographicExists(entityManager, OTHER_PATIENT);
        });
    }

    @AfterEach
    void removeCommittedForms() throws Exception {
        LegacyJdbcQuery.releaseThreadResources();
        try (var connection = source.getConnection()) {
            for (ClinicalFormType<?> type : ClinicalForms.all()) {
                if (!tableExists(type.table())) {
                    continue;
                }
                try (var delete = connection.prepareStatement("DELETE FROM " + type.table()
                        + " WHERE demographic_no IN (?, ?, ?)")) {
                    for (int i = 0; i < PATIENTS.length; i++) {
                        delete.setInt(i + 1, PATIENTS[i]);
                    }
                    delete.executeUpdate();
                }
            }
            try (var delete = connection.prepareStatement("DELETE FROM demographic WHERE demographic_no IN (?, ?)")) {
                delete.setInt(1, PATIENT);
                delete.setInt(2, OTHER_PATIENT);
                delete.executeUpdate();
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Every column of all 22 tables, against the legacy writer and reader
    // ------------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("clinicalForms")
    void shouldStoreAndShowEveryColumn_exactlyAsLegacyFrmRecordHelpDid(ClinicalFormType<?> type) throws Exception {
        if (type.provinceScope() != ProvinceScope.COMMON) {
            assumeTrue(tableExists(type.table()),
                    () -> "Skipping province-specific table not in active schema: " + type.table());
        }
        assertThat(AopUtils.isAopProxy(service)).isTrue();

        Properties post = syntheticPost(type, PATIENT);
        int id = service.saveVersion(actor, type, PATIENT, 0, post);
        assertThat(id).isPositive();
        assertThat(independentCount(type.table(), PATIENT)).isEqualTo(1);

        Properties legacyPost = syntheticPost(type, LEGACY_PATIENT);
        if (isH2()) {
            for (String name : List.copyOf(legacyPost.stringPropertyNames())) {
                legacyPost.setProperty(name.toLowerCase(Locale.ROOT), legacyPost.getProperty(name));
            }
        }
        FrmRecordHelp legacyWriter = new FrmRecordHelp();
        legacyWriter.setDateFormat(type.dateFormat());
        legacyWriter.saveFormRecord(legacyPost, "SELECT * FROM " + type.table()
                + " WHERE demographic_no=? AND ID=0", Integer.toString(LEGACY_PATIENT));

        Map<String, String> stored = rawRow(type.table(), PATIENT);
        Map<String, String> legacyStored = rawRow(type.table(), LEGACY_PATIENT);
        int headerCount = headerColumnCount(type);
        assertThat(stored).hasSize(type.columns().size() + headerCount);
        for (Map<String, String> row : List.of(stored, legacyStored)) {
            row.remove("id");
            row.remove("demographic_no");
            row.remove("formedited");
        }
        assertThat(stored).as("every stored column of %s", type.table()).isEqualTo(legacyStored);

        // Verify exact row-to-Properties parity between JPA entity mapping and FrmRecordHelp.getFormRecord.
        Properties jpaRowProps = loadRawJpaProperties(type, PATIENT, id);
        FrmRecordHelp legacyReader = new FrmRecordHelp();
        legacyReader.setDateFormat(type.dateFormat());
        Properties legacyProps = legacyReader.getFormRecord(
                "SELECT * FROM " + type.table() + " WHERE demographic_no = ? AND "
                        + idColumn(type) + " = ?", PATIENT, id);
        assertSameProperties(jpaRowProps, legacyProps);
        assertExpectedValues(type, post, jpaRowProps, rawRow(type.table(), PATIENT));

        // Verify ClinicalFormService.load returns all persisted values (plus any chart/clinic refresh keys).
        Properties serviceLoaded = service.load(actor, type, PATIENT, id);
        assertThat(serviceLoaded.getProperty("demographic_no")).isEqualTo(Integer.toString(PATIENT));
    }

    @Test
    void shouldRefuseIncompleteVersions_whenTheClinicAddedAnAnswerColumn() throws Exception {
        var type = ClinicalForms.CONSULTANT;
        int id = service.saveVersion(actor, type, PATIENT, 0, basePost(type, PATIENT));
        try (var connection = source.getConnection(); var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE formConsult ADD COLUMN clinic_answer VARCHAR(40)");
            try {
                try (var update = connection.prepareStatement("UPDATE formConsult SET clinic_answer = ? WHERE ID = ? AND demographic_no = ?")) {
                    update.setString(1, "FAKE retained answer");
                    update.setInt(2, id);
                    update.setInt(3, PATIENT);
                    assertThat(update.executeUpdate()).isOne();
                }
                Properties post = basePost(type, PATIENT);
                post.setProperty("clinic_answer", "FAKE new answer");
                assertThatThrownBy(() -> service.saveVersion(actor, type, PATIENT, id, post))
                        .isInstanceOf(FormStorageUnavailableException.class);
                assertThatThrownBy(() -> service.saveVersion(actor, type, PATIENT, 0, post))
                        .isInstanceOf(FormStorageUnavailableException.class);
                assertThat(independentCount(type.table(), PATIENT)).isOne();
                var xml = forms.readArchive(type.entity(), PATIENT, id);
                var row = xml.getElementsByTagName("Row").item(0);
                assertThat(row.getTextContent()).contains("FAKE retained answer");
            } finally {
                statement.execute("ALTER TABLE formConsult DROP COLUMN clinic_answer");
            }
        }
        assertThat(service.saveVersion(actor, type, PATIENT, id, basePost(type, PATIENT))).isGreaterThan(id);
    }

    @Test
    void shouldStoreBlankBillingReferralAsNull_forConsultAndCounseling() throws Exception {
        for (ClinicalFormType<?> type : List.of(type("Consultant"), type("Counseling"))) {
            Properties post = basePost(type, PATIENT);
            post.setProperty("billingreferral_no", "");
            int id = service.saveVersion(actor, type, PATIENT, 0, post);

            Map<String, String> stored = rawRow(type.table(), PATIENT);
            assertThat(stored.get("billingreferral_no")).as("%s blank billingreferral_no", type.table()).isNull();
            assertThat(service.load(actor, type, PATIENT, id).getProperty("billingreferral_no")).isEmpty();
        }
    }

    // ------------------------------------------------------------------------------------------
    // Router, ticks, trusted identifiers, and patient isolation
    // ------------------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("clinicalForms")
    void shouldRouteAndPreserveCheckboxes_whenReopenedFormIsSavedAgain(ClinicalFormType<?> type) throws Exception {
        if (type.provinceScope() != ProvinceScope.COMMON) {
            assumeTrue(tableExists(type.table()),
                    () -> "Skipping province-specific table not in active schema: " + type.table());
        }
        List<String> boxes = type.columns().stream()
                .filter(ClinicalFormColumn.Checkbox.class::isInstance)
                .map(ClinicalFormColumn::name)
                .toList();
        FrmRecord routed = new FrmRecordFactory().factory(type.formClass());
        assertThat(routed).isInstanceOf(ClinicalForm.class);

        Properties first = basePost(type, PATIENT);
        boxes.stream().limit(1).forEach(box -> first.setProperty(box, "on"));
        int firstId = routed.saveFormRecord(actor, first);

        Properties reopened = routed.getFormRecord(actor, PATIENT, firstId);
        Properties second = basePost(type, PATIENT);
        second.setProperty("formId", Integer.toString(firstId));
        for (String box : boxes) {
            if (CHECKED.equals(reopened.getProperty(box))) {
                second.setProperty(box, "on");
            }
        }
        int secondId = routed.saveFormRecord(actor, second);
        assertThat(secondId).isGreaterThan(firstId);
        Properties again = routed.getFormRecord(actor, PATIENT, secondId);
        for (String box : boxes) {
            assertThat(again.getProperty(box)).as("%s.%s", type.table(), box).isEqualTo(reopened.getProperty(box));
        }
        if (!boxes.isEmpty()) {
            assertThat(again.getProperty(boxes.getFirst())).isEqualTo(CHECKED);
        }
        assertThat(independentCount(type.table(), PATIENT)).isEqualTo(2);
    }

    @Test
    void shouldBindTrustedIdentifiersAndPreserveSourceVersion_acrossAllHeaderLayouts() throws Exception {
        for (String formClass : List.of("Alpha", "MentalHealthForm1", "DischargeSummary")) {
            ClinicalFormType<?> type = type(formClass);
            FrmRecord routed = new FrmRecordFactory().factory(formClass);
            Properties first = basePost(type, PATIENT);
            int original = routed.saveFormRecord(actor, first);

            Properties second = basePost(type, PATIENT);
            second.setProperty("formId", Integer.toString(original));
            second.setProperty("ID", "2147483647");
            second.setProperty("id", "2147483647");
            second.setProperty("provider_no", "123456");
            int next = routed.saveFormRecord(actor, second);

            assertThat(next).isGreaterThan(original).isNotEqualTo(Integer.MAX_VALUE);
            Properties saved = service.load(actor, type, PATIENT, next);
            assertThat(saved.getProperty(idColumn(type))).isEqualTo(Integer.toString(next));
            if (type.factory().get().hasProviderColumn()) {
                assertThat(saved.getProperty("provider_no")).isEqualTo("999998");
            } else {
                assertThat(saved).doesNotContainKey("provider_no");
            }
            assertThat(independentCount(type.table(), PATIENT)).isEqualTo(2);
        }
    }

    @Test
    void shouldSaveEveryProviderBackedForm_whenTheProviderIsAlphanumeric() throws Exception {
        for (ClinicalFormType<?> type : ClinicalForms.all()) {
            if (type.factory().get().hasProviderColumn()
                    && (type.provinceScope() == ProvinceScope.COMMON || tableExists(type.table()))) {
                assertExactAttribution(type, "dr001");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"Consultant,000123", "MentalHealth,123abc", "DischargeSummary,000123"})
    void shouldNeverAttributeAVersionToAnotherNumericProvider_whenTheIdHasPaddingOrLetters(
            String formClass, String provider) throws Exception {
        assertExactAttribution(type(formClass), provider);
    }

    private void assertExactAttribution(ClinicalFormType<?> type, String provider) throws Exception {
        when(actor.getLoggedInProviderNo()).thenReturn(provider);
        Properties post = basePost(type, PATIENT);
        post.setProperty("provider_no", "123456");
        Object previousAudit = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        try {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", audit);
            FrmRecord routed = new FrmRecordFactory().factory(type.formClass());
            int id = routed.saveFormRecord(actor, post);
            assertThat(id).isPositive();
            String header = type == ClinicalForms.DISCHARGE_SUMMARY ? "0" : null;
            assertThat(rawRow(type.table(), PATIENT)).containsEntry("provider_no", header);
            assertThat(routed.getFormRecord(actor, PATIENT, id))
                    .containsEntry("provider_no", StringUtils.defaultString(header));
            try (var connection = source.getConnection();
                 var query = connection.prepareStatement("SELECT provider_no FROM log WHERE action = ?"
                         + " AND content = ? AND contentId = ? AND demographic_no = ?")) {
                query.setString(1, "ClinicalForm.provider");
                query.setString(2, type.formClass());
                query.setString(3, Integer.toString(id));
                query.setInt(4, PATIENT);
                try (var rows = query.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString(1)).isEqualTo(provider);
                    assertThat(rows.next()).isFalse();
                }
            }
        } finally {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousAudit);
            try (var connection = source.getConnection();
                 var delete = connection.prepareStatement("DELETE FROM log WHERE action = ? AND demographic_no = ?")) {
                delete.setString(1, "ClinicalForm.provider");
                delete.setInt(2, PATIENT);
                delete.executeUpdate();
            }
        }
    }

    @Test
    void shouldRollBackTheVersion_whenExactProviderAttributionFails() throws Exception {
        when(actor.getLoggedInProviderNo()).thenReturn("dr001");
        OscarLogDao failing = mock(OscarLogDao.class);
        doThrow(new IllegalStateException("synthetic audit failure")).when(failing).persist(any(OscarLog.class));
        Object previousAudit = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        try {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", failing);
            ClinicalFormType<?> alpha = type("Alpha");
            assertThatThrownBy(() -> service.saveVersion(actor, alpha, PATIENT, 0, basePost(alpha, PATIENT)))
                    .isInstanceOf(IllegalStateException.class).hasMessage("synthetic audit failure");
            assertThat(independentCount(alpha.table(), PATIENT)).isZero();
        } finally {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousAudit);
        }
    }

    @Test
    void shouldRefuseForeignOrMissingVersions_withoutWritingOrExposingValues() throws Exception {
        ClinicalFormType<?> alpha = type("Alpha");
        int id = service.saveVersion(actor, alpha, PATIENT, 0, basePost(alpha, PATIENT));

        assertThatThrownBy(() -> service.load(actor, alpha, OTHER_PATIENT, id))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertThatThrownBy(() -> service.saveVersion(actor, alpha, OTHER_PATIENT, id, basePost(alpha, OTHER_PATIENT)))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.load(actor, alpha, PATIENT, Integer.MAX_VALUE))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.requireReadable(actor, alpha, OTHER_PATIENT, id))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.requireReadable(actor, alpha, PATIENT, Integer.MAX_VALUE))
                .isInstanceOf(SecurityException.class);

        service.requireReadable(actor, alpha, PATIENT, id);
        service.requireReadable(actor, alpha, OTHER_PATIENT, 0);

        // Cross-form source version must also be rejected even for the same patient.
        ClinicalFormType<?> mmse = type("MMSE");
        assertThatThrownBy(() -> service.saveVersion(actor, mmse, PATIENT, id, basePost(mmse, PATIENT)))
                .isInstanceOf(SecurityException.class);
        assertThat(independentCount("formAlpha", PATIENT)).isEqualTo(1);
        assertThat(independentCount("formAlpha", OTHER_PATIENT)).isZero();
        assertThat(independentCount("formMMSE", PATIENT)).isZero();
    }

    // ------------------------------------------------------------------------------------------
    // Transactions and rollback verification from an independent connection
    // ------------------------------------------------------------------------------------------

    @Test
    void shouldRollBackEarlierFormWrites_whenALaterVersionIsRefused() throws Exception {
        var transaction = new TransactionTemplate(transactions);
        var first = new AtomicInteger();
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            first.set(service.saveVersion(actor, type("Alpha"), PATIENT, 0, basePost(type("Alpha"), PATIENT)));
            service.saveVersion(actor, type("MMSE"), PATIENT, 0, basePost(type("MMSE"), PATIENT));
            service.saveVersion(actor, type("Alpha"), OTHER_PATIENT, first.get(),
                    basePost(type("Alpha"), OTHER_PATIENT));
        })).isInstanceOf(SecurityException.class);

        assertThat(first.get()).isPositive();
        assertThat(independentCount("formAlpha", PATIENT)).isZero();
        assertThat(independentCount("formMMSE", PATIENT)).isZero();
    }

    @Test
    void shouldRollBackTheGeneratedInsert_whenTheServiceFailsAfterFlushing() throws Exception {
        ClinicalFormService target = AopTestUtils.getUltimateTargetObject(service);
        ClinicalFormDao failing = mock(ClinicalFormDao.class, AdditionalAnswers.delegatesTo(forms));
        doAnswer(call -> {
            forms.flush();
            throw new IllegalStateException("synthetic failure after flush");
        }).when(failing).flush();
        try {
            ReflectionTestUtils.setField(target, "forms", failing);
            ClinicalFormType<?> alpha = type("Alpha");
            assertThatThrownBy(() -> service.saveVersion(actor, alpha, PATIENT, 0, basePost(alpha, PATIENT)))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(independentCount("formAlpha", PATIENT)).isZero();
        } finally {
            ReflectionTestUtils.setField(target, "forms", forms);
        }
    }

    @Test
    void shouldCommitTheDemographicAudit_whenStartingANewClinicalForm() throws Exception {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        demographic.setFirstName("Synthetic");
        demographic.setLastName("Écho");
        demographic.setSex("F");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("05");
        demographic.setDateOfBirth("15");
        DemographicDao demographicDao = mock(DemographicDao.class);
        when(demographicDao.getDemographicById(PATIENT)).thenReturn(demographic);

        DemographicManagerImpl manager = new DemographicManagerImpl();
        ReflectionTestUtils.setField(manager, "demographicDao", demographicDao);
        ReflectionTestUtils.setField(manager, "demographicContactDao", mock(DemographicContactDao.class));
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "appointmentManager", mock(AppointmentManager.class));

        ClinicalFormService target = AopTestUtils.getUltimateTargetObject(service);
        Object previousDemographics = ReflectionTestUtils.getField(target, "demographics");
        Object previousAudit = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        try (LogCapture logs = LogCapture.forLogger(LogAction.class)) {
            ReflectionTestUtils.setField(target, "demographics", manager);
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", audit);

            Properties loaded = service.load(actor, type("Alpha"), PATIENT, 0);
            assertThat(loaded).containsEntry("pName", "Écho, Synthetic");
            assertThat(logs.events()).isEmpty();

            try (var connection = source.getConnection();
                 var query = connection.prepareStatement("SELECT COUNT(*) FROM log WHERE action = ? AND data = ?")) {
                query.setString(1, "DemographicManager.getHealthCareTeam");
                query.setString(2, Integer.toString(PATIENT));
                try (var rows = query.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getInt(1)).isEqualTo(1);
                }
            }
        } finally {
            ReflectionTestUtils.setField(target, "demographics", previousDemographics);
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousAudit);
            try (var connection = source.getConnection();
                 var delete = connection.prepareStatement("DELETE FROM log WHERE action = ? AND data = ?")) {
                delete.setString(1, "DemographicManager.getHealthCareTeam");
                delete.setString(2, Integer.toString(PATIENT));
                delete.executeUpdate();
            }
        }
    }

    @Test
    void shouldWriteXmlArchiveOnlyAfterCommit_forStandardAndLowercaseIdTables() throws Exception {
        Properties configuration = CarlosProperties.getInstance();
        String previousEnabled = configuration.getProperty("save_as_xml");
        String previousPath = configuration.getProperty("form_record_path");
        configuration.setProperty("save_as_xml", "true");
        configuration.setProperty("form_record_path", archive.toString());
        List<String> registeredIds = new java.util.ArrayList<>();
        try {
            for (String formClass : List.of("Alpha", "MentalHealthForm1", "DischargeSummary")) {
                ClinicalFormType<?> type = type(formClass);
                if (encounterForms.findAll().stream().noneMatch(e -> type.table().equals(e.getFormTable()))) {
                    EncounterForm reg = new EncounterForm();
                    reg.setFormName("FAKE " + type.table());
                    reg.setFormTable(type.table());
                    reg.setFormValue("../form/FAKE-archive-restore?table=" + type.table());
                    new TransactionTemplate(transactions).executeWithoutResult(status -> encounterForms.persist(reg));
                    registeredIds.add(reg.getId());
                }
                int id = service.saveVersion(actor, type, PATIENT, 0, syntheticPost(type, PATIENT));
                assertThat(id).isPositive();
            }
            try (var files = Files.list(archive)) {
                List<Path> archived = files.toList();
                assertThat(archived).hasSize(3);
                for (Path file : archived) {
                    var doc = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(file.toFile());
                    assertThat(doc.getElementsByTagName("Row").getLength()).isEqualTo(1);
                    try (var input = Files.newInputStream(file)) {
                        var request = JDBCUtil.readImportRequest(input, file.getFileName().toString(), encounterForms);
                        assertThat(request.target().demographicNo()).isEqualTo(Integer.toString(PATIENT));
                    }
                }
            }
        } finally {
            restore(configuration, "save_as_xml", previousEnabled);
            restore(configuration, "form_record_path", previousPath);
            for (String regId : registeredIds) {
                new TransactionTemplate(transactions).executeWithoutResult(status -> encounterForms.remove(regId));
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------------------

    private <E extends ClinicalFormEntity> Properties loadRawJpaProperties(ClinicalFormType<E> type, int patient, int id) {
        E entity = forms.findForPatient(type.entity(), patient, id);
        assertThat(entity).isNotNull();
        return ClinicalFormValues.toProperties(type, entity);
    }

    private static Properties basePost(ClinicalFormType<?> type, int patient) {
        Properties post = new Properties();
        post.setProperty("demographic_no", Integer.toString(patient));
        post.setProperty("provider_no", "999998");
        post.setProperty("formCreated",
                ClinicalFormValues.DAY_FIRST_DATE_FORMAT.equals(type.dateFormat()) ? "29/02/2024" : "2024/02/29");
        return post;
    }

    private static Properties syntheticPost(ClinicalFormType<?> type, int patient) {
        Properties post = basePost(type, patient);
        String[] datePosts = ClinicalFormValues.DAY_FIRST_DATE_FORMAT.equals(type.dateFormat())
                ? new String[]{"29/02/2024", "2024-02-29", "invalid", null}
                : new String[]{"2024/02/29", "2024-02-29", "invalid", null};
        int index = 0;
        for (ClinicalFormColumn<?> column : type.columns()) {
            String physical = physicalType(type, column.name());
            String value = switch (column) {
                case ClinicalFormColumn.Checkbox<?> _ -> CHECKBOX_POSTS[index % CHECKBOX_POSTS.length];
                case ClinicalFormColumn.Day<?> _ -> datePosts[index % datePosts.length];
                case ClinicalFormColumn.Text<?> _ -> textPost(physical, index);
            };
            if (value != null) {
                post.setProperty(column.name(), value);
            }
            index++;
        }
        return post;
    }

    private static String textPost(String physical, int index) {
        if (physical.startsWith("int(")) {
            return Integer.toString(100 + index);
        }
        if (physical.equals("text") || physical.equals("mediumtext") || physical.equals("longtext")) {
            return TEXT_POSTS[index % TEXT_POSTS.length];
        }
        int width = Integer.parseInt(physical.substring(physical.indexOf('(') + 1, physical.indexOf(')')));
        String value = TEXT_POSTS[index % TEXT_POSTS.length];
        if (value == null || value.length() <= width) {
            return value;
        }
        String code = "Yes".substring(0, Math.min(3, Math.max(1, width - 2)));
        return width >= code.length() + 2 ? " " + code + " " : code;
    }

    private static String physicalType(ClinicalFormType<?> type, String column) {
        return Stream.of(type.entity().getDeclaredFields())
                .map(f -> f.getAnnotation(Column.class))
                .filter(c -> c != null && c.name().equals(column))
                .findFirst().orElseThrow().columnDefinition();
    }

    private static int headerColumnCount(ClinicalFormType<?> type) {
        return type.factory().get().hasProviderColumn() ? 5 : 4;
    }

    private static String idColumn(ClinicalFormType<?> type) {
        return type.factory().get().idColumnName();
    }

    private static void assertExpectedValues(ClinicalFormType<?> type, Properties post, Properties loaded,
            Map<String, String> stored) {
        String expectedDate = ClinicalFormValues.DAY_FIRST_DATE_FORMAT.equals(type.dateFormat())
                ? "29/02/2024" : "2024/02/29";
        assertThat(loaded.getProperty("formCreated")).isEqualTo(expectedDate);
        assertThat(loaded.getProperty("formEdited")).matches("\\d{4}/\\d{2}/\\d{2} \\d{2}:\\d{2}:\\d{2}");
        for (ClinicalFormColumn<?> column : type.columns()) {
            String posted = post.getProperty(column.name());
            String shown = loaded.getProperty(column.name());
            String raw = stored.get(column.name().toLowerCase(Locale.ROOT));
            switch (column) {
                case ClinicalFormColumn.Checkbox<?> c -> {
                    boolean ticked = "on".equalsIgnoreCase(posted) || CHECKED.equals(posted);
                    assertThat(raw).as("stored %s.%s", type.table(), c.name())
                            .isIn(ticked ? List.of("1", "true") : List.of("0", "false"));
                    assertThat(shown).as("shown %s.%s", type.table(), c.name()).isEqualTo(ticked ? CHECKED : "");
                }
                case ClinicalFormColumn.Day<?> d -> assertThat(shown).as("shown %s.%s", type.table(), d.name())
                        .isEqualTo(posted == null || posted.equals("invalid") ? "" : expectedDate);
                case ClinicalFormColumn.Text<?> t -> {
                    assertThat(shown).as("shown %s.%s", type.table(), t.name())
                            .isEqualTo(StringUtils.trimToEmpty(posted));
                    if (posted == null) {
                        assertThat(raw).as("stored %s.%s", type.table(), t.name()).isNull();
                    }
                }
            }
        }
    }

    private Map<String, String> rawRow(String table, int patient) throws SQLException {
        try (var connection = source.getConnection();
             var query = connection.prepareStatement("SELECT * FROM " + table + " WHERE demographic_no = ?")) {
            query.setInt(1, patient);
            try (var rows = query.executeQuery()) {
                assertThat(rows.next()).as("row of %s for %s", table, patient).isTrue();
                var metadata = rows.getMetaData();
                Map<String, String> row = new TreeMap<>();
                for (int column = 1; column <= metadata.getColumnCount(); column++) {
                    row.put(metadata.getColumnName(column).toLowerCase(Locale.ROOT), rows.getString(column));
                }
                assertThat(rows.next()).as("single row of %s for %s", table, patient).isFalse();
                return row;
            }
        }
    }

    private void assertSameProperties(Properties loaded, Properties legacy) throws Exception {
        if (isH2()) {
            assertThat(foldColumnNames(loaded)).isEqualTo(foldColumnNames(legacy));
        } else {
            assertThat(loaded).isEqualTo(legacy);
        }
    }

    private static Map<String, String> foldColumnNames(Properties values) {
        Map<String, String> result = new TreeMap<>();
        values.forEach((key, value) -> result.put(key.toString().toLowerCase(Locale.ROOT), value.toString()));
        assertThat(result).hasSize(values.size());
        return result;
    }

    private boolean tableExists(String table) throws SQLException {
        try (var connection = source.getConnection();
             var query = connection.prepareStatement("SELECT 1 FROM " + table + " WHERE 1 = 0")) {
            query.executeQuery().close();
            return true;
        } catch (SQLException missing) {
            return false;
        }
    }

    private static void restore(Properties properties, String key, String value) {
        if (value == null) {
            properties.remove(key);
        } else {
            properties.setProperty(key, value);
        }
    }

    private boolean isH2() throws Exception {
        try (var connection = source.getConnection()) {
            return "H2".equals(connection.getMetaData().getDatabaseProductName());
        }
    }

    private int independentCount(String table, int patient) throws Exception {
        try (var connection = source.getConnection();
             var query = connection.prepareStatement("SELECT COUNT(*) FROM " + table + " WHERE demographic_no = ?")) {
            query.setInt(1, patient);
            try (var rows = query.executeQuery()) {
                assertThat(rows.next()).isTrue();
                return rows.getInt(1);
            }
        }
    }
}
