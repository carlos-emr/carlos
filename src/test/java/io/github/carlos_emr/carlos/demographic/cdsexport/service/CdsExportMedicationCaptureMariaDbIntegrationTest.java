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
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.dto.CdsExportRawKeyRowDto;
import io.github.carlos_emr.carlos.commn.model.*;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.support.PersistenceAnnotationBeanPostProcessor;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

/** Real owning prescription/precision DAO snapshots, including archived/hidden rows and foreign-parent isolation. */
@Tag("integration")
@Tag("cds-export")
@EnabledIfSystemProperty(named = "cds.export.test.properties", matches = ".+")
class CdsExportMedicationCaptureMariaDbIntegrationTest {
    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {}

    private CarlosDataSource source;
    private AnnotationConfigApplicationContext context;
    private JdbcTemplate sql;
    private TransactionTemplate read;
    private final int patient =
            550_000_000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(40_000_000);
    private static final io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory ALLERGY =
            io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                    .ALLERGIES_AND_ADVERSE_REACTIONS;
    private static final io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
            MEDICATION =
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                            .MEDICATIONS_AND_TREATMENTS;
    private final String provider =
            "m" + UUID.randomUUID().toString().replace("-", "").substring(0, 5);
    private boolean providerInserted;

    @BeforeEach
    void prepareOwnedRows() throws Exception {
        var properties = new Properties();
        try (var input =
                Files.newInputStream(Path.of(System.getProperty("cds.export.test.properties")))) {
            properties.load(input);
        }
        if (!properties
                        .getProperty("jdbcUrl", "")
                        .matches("jdbc:mariadb://[^/]+/cds_export_test(?:\\?.*)?")
                || !"true".equals(properties.getProperty("ownedDisposableDatabase")))
            throw new IllegalArgumentException("Owned CDS database required");
        source = new CarlosDataSource();
        source.setMaxTotal(4);
        source.setUrl(properties.getProperty("jdbcUrl"));
        source.setUsername(properties.getProperty("jdbcUser"));
        source.setPassword(properties.getProperty("jdbcPassword"));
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
                    factory.setManagedTypes(
                            PersistenceManagedTypes.of(
                                    Drug.class.getName(),
                                    PartialDate.class.getName(),
                                    Provider.class.getName()));
                    factory.setJpaPropertyMap(
                            Map.of(
                                    "hibernate.hbm2ddl.auto",
                                    "none",
                                    "hibernate.dialect",
                                    "org.hibernate.dialect.MariaDBDialect"));
                    return factory;
                });
        context.registerBean(
                "transactionManager",
                PlatformTransactionManager.class,
                () ->
                        new JpaTransactionManager(
                                context.getBean(jakarta.persistence.EntityManagerFactory.class)));
        context.registerBean(PersistenceAnnotationBeanPostProcessor.class);
        context.register(
                DrugDaoImpl.class,
                io.github.carlos_emr.carlos.commn.dao.PrescriptionDaoImpl.class,
                PartialDateDaoImpl.class,
                io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl.class);
        context.refresh();
        read = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        read.setReadOnly(true);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        read.setTimeout(120);
        for (int n = 0; n < 35; n++)
            sql.update(
                    "insert into"
                        + " drugs(drugid,demographic_no,provider_no,GCN_SEQNO,archived,prn,position,lastUpdateDate,dispenseInternal,customName,hide_from_drug_profile,takemin,takemax,comment)"
                        + " values(?,?,'',0,?,0,0,CURRENT_TIMESTAMP,0,?,1,NULL,NULL,?)",
                    patient + n,
                    patient,
                    n % 2,
                    "Synthetic café 😀 " + n,
                    n == 0 ? null : n == 1 ? "" : "Synthetic note");
        sql.update(
                "insert into"
                    + " drugs(drugid,demographic_no,provider_no,GCN_SEQNO,archived,prn,position,lastUpdateDate,dispenseInternal)"
                    + " values(?,?,'',0,0,0,0,CURRENT_TIMESTAMP,0)",
                patient + 40,
                patient + 1);
        sql.update(
                "insert into"
                    + " allergies(allergyid,demographic_no,DESCRIPTION,TYPECODE,archived,position,lastUpdateDate)"
                    + " values(?,?,'Synthetic allergy',0,0,0,CURRENT_TIMESTAMP)",
                patient,
                patient);
        sql.update(
                "insert into"
                    + " allergies(allergyid,demographic_no,DESCRIPTION,TYPECODE,archived,position,lastUpdateDate)"
                    + " values(?,?,'Foreign synthetic allergy',0,0,0,CURRENT_TIMESTAMP)",
                patient + 40,
                patient + 1);
        assertThat(
                        sql.queryForObject(
                                "select count(*) from provider where provider_no=?",
                                Integer.class,
                                provider))
                .isZero();
        sql.update(
                "insert into"
                    + " provider(provider_no,first_name,last_name,ohip_no,comments,dob,status,lastUpdateDate)"
                    + " values(?,'Synthetic','Prescriber','001234','PRIVATE_PROVIDER_SENTINEL','1900-01-01','0',CURRENT_TIMESTAMP)",
                provider);
        providerInserted = true;
        sql.update(
                "update drugs set provider_no=? where drugid=? and demographic_no=?",
                provider,
                patient + 34,
                patient);
        precision(0, 1, patient, 1, "YYYY");
        precision(1, 2, patient, 3, "YYYY-MM");
        precision(2, 2, patient, 5, "YYYY");
        precision(3, 2, patient, 5, "UNREVIEWED");
        precision(4, 3, patient, 4, "YYYY");
        precision(5, 1, patient + 40, 1, "YYYY");
        precision(6, 2, patient + 40, 3, "YYYY");
    }

    @AfterEach
    void cleanOnlyOwnedRows() throws Exception {
        try {
            if (sql != null) {
                sql.update(
                        "delete from partial_date where id between ? and ?", patient, patient + 6);
                sql.update(
                        "delete from allergies where allergyid in (?,?) and demographic_no in"
                                + " (?,?)",
                        patient,
                        patient + 40,
                        patient,
                        patient + 1);
                sql.update(
                        "delete from drugs where demographic_no in (?,?) and drugid between ? and"
                                + " ?",
                        patient,
                        patient + 1,
                        patient,
                        patient + 40);
                if (providerInserted)
                    sql.update(
                            "delete from provider where provider_no=? and first_name='Synthetic'"
                                    + " and last_name='Prescriber'",
                            provider);
            }
        } finally {
            try {
                if (context != null) context.close();
            } finally {
                if (source != null) source.close();
            }
        }
    }

    @Test
    void shouldDiscoverThePatientsBoundedDrugCatalogueKeys_withoutReadingOrSendingChartPayloads() {
        var drugs = context.getBean(DrugDaoImpl.class);
        sql.update(
                "UPDATE drugs SET GCN_SEQNO=17,regional_identifier='00123456' WHERE drugid=? AND"
                        + " demographic_no=?",
                patient,
                patient);
        try {
            var inputs =
                    read.execute(status -> drugs.readCdsExportDrugReferenceInputs(patient));
            assertThat(inputs).hasSize(35);
            assertThat(inputs.getFirst().drugId()).isEqualTo(patient);
            assertThat(inputs.getFirst().catalogueId()).isEqualTo(java.math.BigInteger.valueOf(17));
            assertThat(inputs.getFirst().regionalIdentifier()).isEqualTo("00123456");
            var otherPatient =
                    read.execute(
                            status -> drugs.readCdsExportDrugReferenceInputs(patient + 1));
            assertThat(otherPatient)
                    .extracting(
                            io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto
                                    ::drugId)
                    .containsExactly((long) patient + 40);
        } finally {
            sql.update(
                    "UPDATE drugs SET GCN_SEQNO=0,regional_identifier=NULL WHERE drugid=? AND"
                            + " demographic_no=?",
                    patient,
                    patient);
        }
    }

    @Test
    void shouldCaptureOnlyThePatientsCompletePrintedScriptHistory_withExactLargeComments()
            throws Exception {
        var prescriptions =
                context.getBean(io.github.carlos_emr.carlos.commn.dao.PrescriptionDaoImpl.class);
        String comment = "Native café 😀 parent\r\n".repeat(4096);
        try {
            sql.update(
                    "INSERT INTO"
                        + " prescription(script_no,provider_no,demographic_no,rx_comments,textView,lastUpdateDate)"
                        + " VALUES(?,?,?,?,?,CURRENT_TIMESTAMP)",
                    patient,
                    provider,
                    patient,
                    comment,
                    "Exact printed SIG");
            sql.update(
                    "INSERT INTO"
                        + " prescription(script_no,provider_no,demographic_no,rx_comments,lastUpdateDate)"
                        + " VALUES(?,?,?,?,CURRENT_TIMESTAMP)",
                    patient + 1,
                    provider,
                    patient + 1,
                    "Other patient");
            read.executeWithoutResult(
                    status -> {
                        try {
                            new CdsExportSourceSchemaValidator()
                                    .verify(
                                            prescriptions.readCdsExportSourceSchema(),
                                            Set.copyOf(
                                                    CdsExportPatientTableReadSupport.Plan
                                                            .PRESCRIPTIONS
                                                            .columns()));
                        } catch (java.io.IOException invalid) {
                            throw new java.io.UncheckedIOException(invalid);
                        }
                        assertThat(prescriptions.countCdsExportRows(patient)).isEqualTo(1);
                        var page = prescriptions.findCdsExportRowsAfter(patient, null, 32);
                        assertThat(page).hasSize(1);
                        assertThat(page.getFirst().id()).isEqualTo(patient);
                        assertThat(prescriptions.readCdsExportReceiptColumns()).hasSize(11);
                        byte[] expected = comment.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                        assertThat(
                                        prescriptions.readCdsExportValueChunk(
                                                patient, patient, "rx_comments", 0, 4096))
                                .isEqualTo(java.util.Arrays.copyOf(expected, 4096));
                    });
            assertThatThrownBy(
                            () ->
                                    read.executeWithoutResult(
                                            status ->
                                                    prescriptions.readCdsExportValueChunk(
                                                            patient,
                                                            patient + 1,
                                                            "rx_comments",
                                                            0,
                                                            32)))
                    .hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        } finally {
            sql.update(
                    "DELETE FROM prescription WHERE script_no IN (?,?) AND demographic_no IN (?,?)",
                    patient,
                    patient + 1,
                    patient,
                    patient + 1);
        }
    }

    @Test
    void
            shouldReconcileAnActuallyPersistedImporterProjection_andPreserveItsSourceMeaningAfterANativeNoteEdit()
                    throws Exception {
        var result =
                reconcileActualProjection(
                                CdsExportMedicationFieldReconcilerUnitTest.source(),
                                CdsExportMedicationFieldReconcilerUnitTest.fixture(
                                        CdsExportMedicationFieldReconcilerUnitTest.baseline(),
                                        CdsExportMedicationFieldReconcilerUnitTest.numbers(),
                                        true),
                                "Edited actual native provider note")
                        .result();
        assertThat(
                        result.mapping().fields().values().stream()
                                .filter(
                                        value ->
                                                value.outcome()
                                                        == io.github.carlos_emr.carlos
                                                                .demographic.cdsexport.dto
                                                                .CdsExportFieldAssessmentDto
                                                                .Outcome.REQUIRES_REVIEW)
                                .toList())
                .isEmpty();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields())
                .containsEntry(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportMedicationDto.Field.Notes,
                        "Edited actual native provider note");
        assertThat(result.mapping().value().strengthAmount()).isEqualTo("5");
        assertThat(result.mapping().value().prescriber().lastName()).isEqualTo("Physician");
    }

    @Test
    void shouldReconcileAnActuallyPersistedRestoredQuantityUnitAndAsNeededFlag_withoutAHold()
            throws Exception {
        // #6198: the persister writes the quantity unit and as-needed flag restored from a CARLOS
        // sender's carrier; the sealed native baseline of the real row proves them, so the
        // unchanged prescription re-exports its original Quantity and Frequency with no hold.
        var prepared = CdsExportMedicationFieldReconcilerUnitTest.restoredSource();
        var outcome =
                reconcileActualProjection(
                        prepared,
                        CdsExportMedicationFieldReconcilerUnitTest.fixture(
                                CdsExportMedicationFieldReconcilerUnitTest.restoredBaseline(),
                                CdsExportMedicationFieldReconcilerUnitTest.numbers(),
                                true,
                                prepared,
                                CdsExportMedicationFieldReconcilerUnitTest.restoredBaseline()),
                        null);
        assertThat(outcome.row().fields())
                .containsEntry("unitName", "mL")
                .containsEntry("prn", "1")
                .containsEntry("quantity", "12.5")
                .containsEntry("freqcode", "BID PRN");
        var result = outcome.result();
        assertThat(
                        result.mapping().fields().values().stream()
                                .filter(
                                        value ->
                                                value.outcome()
                                                        == io.github.carlos_emr.carlos
                                                                .demographic.cdsexport.dto
                                                                .CdsExportFieldAssessmentDto
                                                                .Outcome.REQUIRES_REVIEW)
                                .toList())
                .isEmpty();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(result.mapping().value().fields())
                .containsEntry(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportMedicationDto.Field.Quantity,
                        "12.5 mL")
                .containsEntry(
                        io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                .CdsExportMedicationDto.Field.Frequency,
                        "BID PRN");
        assertThat(result.preparedPaths()).contains("Quantity", "Frequency/TreatmentType");
        assertThat(result.currentPaths()).isEmpty();

        // The same migrated flag has a numeric JDBC type when boolean projection is disabled.
        String jdbcUrl = source.getUrl() + (source.getUrl().contains("?") ? "&" : "?") + "tinyInt1isBit=false";
        var credentials = new java.util.Properties();
        credentials.setProperty("user", source.getUsername());
        credentials.setProperty("password", source.getPassword());
        try (var connection = new io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver()
                        .connect(jdbcUrl, credentials);
                var statement = connection.prepareStatement("SELECT archived_before_lifecycle FROM drugs WHERE 1=0");
                var rows = statement.executeQuery()) {
            var metadata = rows.getMetaData();
            var flag = new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column(
                    metadata.getColumnName(1), metadata.getColumnTypeName(1), metadata.getPrecision(1), metadata.getScale(1));
            assertThat(flag.type()).isEqualTo("TINYINT");
            assertThat(CdsExportMedicationFieldReconcilerUnitTest.preUpgradeSchemaChangedWith(flag)).isFalse();
        }
    }

    private record Reconciled(
            CdsExportMedicationFieldReconciler.Result result,
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto row,
            io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedIndexDto index,
            io.github.carlos_emr.carlos.demographic.cdsexport.dto
                            .CdsExportRetainedReceiptVerificationDto
                    checked) {}

    @Test
    void shouldCarryTheCurrentRowOfAStoredImportedPrescription_throughExportAndImport(
            @org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
        // An imported prescription, written by the real persister and DAO, is then hidden from
        // the CPP (RxHideCppController updates hide_cpp in place). The row read back through the
        // owning DAO reconciles without a hold; the retained assembler adds
        // CARLOS.Medication.CurrentSource.v1 with that stored row; the composed, schema-valid
        // document is read by the CARLOS importer, which keeps the carrier as protected source.
        var prepared = CdsExportMedicationFieldReconcilerUnitTest.source();
        var outcome =
                reconcileActualProjection(
                        prepared,
                        CdsExportMedicationFieldReconcilerUnitTest.fixture(
                                CdsExportMedicationFieldReconcilerUnitTest.baseline(),
                                CdsExportMedicationFieldReconcilerUnitTest.numbers(),
                                true),
                        null,
                        "update drugs set hide_cpp=1 where drugid=? and demographic_no=?");
        var result = outcome.result();
        assertThat(result.mapping().nativeRowRepresentable()).isTrue();
        assertThat(outcome.row().fields()).containsEntry("hide_cpp", "1");
        assertThat(result.currentSource()).isNotNull();
        var assembled =
                CdsExportMedicationRetainedAssemblerUnitTest.attach(
                        patient,
                        outcome.index(),
                        outcome.checked(),
                        result,
                        null,
                        false,
                        true,
                        List.of());
        var plan = CdsExportMedicationRetainedAssemblerUnitTest.prepare(assembled, patient);
        var record =
                CdsExportMedicationRetainedAssemblerUnitTest.parse(
                                directory, plan.content(), "stored-current-source")
                        .get(1);
        var parser =
                new io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsFieldParser();
        var names = new ArrayList<String>();
        var contents = new ArrayList<String>();
        parser.forEachField(
                record,
                field -> {
                    try {
                        String path =
                                io.github.carlos_emr.carlos.demographic.cdsimport.service
                                        .CdsFieldParser.unindexed(field.path());
                        if (path.equals("ResidualInfo/DataElement/Name"))
                            names.add(parser.readToken(record, field, 128));
                        if (path.equals("ResidualInfo/DataElement/Content"))
                            contents.add(parser.readToken(record, field, 1 << 20));
                    } catch (java.io.IOException invalid) {
                        throw new java.io.UncheckedIOException(invalid);
                    }
                });
        int carrier =
                names.indexOf(
                        io.github.carlos_emr.carlos.demographic.cds.contract
                                .CdsNativeExtensionContract.MEDICATION_CURRENT_SOURCE);
        assertThat(carrier).isNotNegative();
        var stored =
                new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(contents.get(carrier))
                        .get("fields");
        // Every column of the row MariaDB holds is in the carrier, exactly.
        outcome.row()
                .fields()
                .forEach(
                        (column, value) -> {
                            assertThat(stored.has(column)).as(column).isTrue();
                            if (value == null) assertThat(stored.get(column).isNull()).isTrue();
                            else assertThat(stored.get(column).asText()).isEqualTo(value);
                        });
        assertThat(stored.get("hide_cpp").asText()).isEqualTo("1");
        assertThat(stored.get("demographic_no").asText()).isEqualTo(Integer.toString(patient));
        // The importer reads the prescription; the carrier does not disturb it.
        var imported =
                new io.github.carlos_emr.carlos.demographic.cdsimport.service
                                .CdsClinicalNormalizationService(parser)
                        .medication(record);
        assertThat(imported.din()).isEqualTo("00123456");
    }

    /**
     * Persists the importer's projection of {@code preparedSource} through the real persister and
     * DAO, captures its sealed native baseline, optionally edits the provider note in SQL, and
     * reconciles the captured row against {@code base}'s preparation.
     */
    private Reconciled reconcileActualProjection(
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto preparedSource,
            CdsExportMedicationFieldReconcilerUnitTest.Fixture base,
            String editedNote)
            throws Exception {
        return reconcileActualProjection(preparedSource, base, editedNote, null);
    }

    /**
     * @param edit an SQL update of the stored prescription run after the import's receipt, with
     *     the drug id and the patient as its two parameters; null for none
     */
    private Reconciled reconcileActualProjection(
            io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationDto preparedSource,
            CdsExportMedicationFieldReconcilerUnitTest.Fixture base,
            String editedNote,
            String edit)
            throws Exception {
        var drugs = context.getBean(DrugDaoImpl.class);
        var persister =
                new io.github.carlos_emr.carlos.demographic.cdsimport.service
                        .CdsMedicationPersister(
                        drugs, context.getBean(PartialDateDaoImpl.class), null);
        var method =
                persister
                        .getClass()
                        .getDeclaredMethod(
                                "candidate",
                                int.class,
                                io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                        .CdsMedicationDto.class,
                                io.github.carlos_emr.carlos.demographic.cdsimport.dto
                                        .CdsProviderMatchDto.class);
        method.setAccessible(true);
        var providerMatch =
                new io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsProviderMatchDto(
                        null,
                        io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsProviderMatchDto
                                .Outcome.UNMATCHED_IDENTIFIER);
        var candidate = (Drug) method.invoke(persister, patient, preparedSource, providerMatch);
        Object targetDao = org.springframework.test.util.AopTestUtils.getTargetObject(drugs);
        var em =
                (jakarta.persistence.EntityManager)
                        org.springframework.test.util.ReflectionTestUtils.getField(
                                targetDao, "entityManager");
        var receipts =
                new io.github.carlos_emr.carlos.demographic.cdsimport.service
                        .CdsTargetReceiptService(
                        io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineTestKeys.keys());
        org.springframework.test.util.ReflectionTestUtils.setField(receipts, "entityManager", em);
        var write = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
        write.setTimeout(30);
        Integer inserted = null;
        try {
            var original =
                    write.execute(
                            status -> {
                                drugs.persist(candidate);
                                drugs.flush();
                                return receipts.capture(
                                        Map.of("drugs", candidate.getId().toString()));
                            });
            inserted = candidate.getId();
            assertThat(original).isNotNull();
            if (editedNote != null)
                sql.update(
                        "update drugs set comment=? where drugid=? and demographic_no=?",
                        editedNote,
                        inserted,
                        patient);
            if (edit != null) sql.update(edit, inserted, patient);
            var currentReceipt =
                    write.execute(
                            status ->
                                    receipts.capture(
                                            Map.of("drugs", candidate.getId().toString())));
            var old =
                    io
                            .github
                            .carlos_emr
                            .carlos
                            .demographic
                            .cds
                            .contract
                            .CdsNativeBaselineCodec
                            .unseal(
                                    original.nativeBaseline(),
                                    original.targetReferences(),
                                    original.targetDigest(),
                                    io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineTestKeys.keys())
                            .rows()
                            .stream()
                            .filter(row -> row.table().equals("drugs"))
                            .findFirst()
                            .orElseThrow();
            var now =
                    io
                            .github
                            .carlos_emr
                            .carlos
                            .demographic
                            .cds
                            .contract
                            .CdsNativeBaselineCodec
                            .unseal(
                                    currentReceipt.nativeBaseline(),
                                    currentReceipt.targetReferences(),
                                    currentReceipt.targetDigest(),
                                    io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineTestKeys.keys())
                            .rows()
                            .stream()
                            .filter(row -> row.table().equals("drugs"))
                            .findFirst()
                            .orElseThrow();
            var captured =
                    read.execute(
                            status ->
                                    drugs.findCdsExportRowsAfter(
                                                    patient, candidate.getId().longValue() - 1, 1)
                                            .getFirst());
            assertThat(captured.id()).isEqualTo(candidate.getId().longValue());
            var text = new LinkedHashMap<String, String>();
            var numbers =
                    new LinkedHashMap<
                            String,
                            io.github.carlos_emr.carlos.demographic.cds.contract.CdsExactNumeric>();
            captured.cells()
                    .forEach(
                            (column, cell) -> {
                                text.put(
                                        column,
                                        cell.sqlNull()
                                                ? null
                                                : new String(
                                                        java.util.Objects.requireNonNull(
                                                                cell.inlineBytes()),
                                                        StandardCharsets.UTF_8));
                                if (cell.exactNumeric() != null)
                                    numbers.put(column, cell.exactNumeric());
                            });
            var row =
                    new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                            .CdsExportCapturedTextRowDto(
                            "drugs",
                            CdsExportPatientTableSourceReader.key(captured.id()),
                            text,
                            numbers);
            String address = CdsExportMedicationFieldReconcilerUnitTest.ADDRESS,
                    unitId =
                            io.github.carlos_emr.carlos.utility.CdsImportKeys.hash(
                                    CdsExportMedicationFieldReconcilerUnitTest.RUN,
                                    CdsExportMedicationFieldReconcilerUnitTest.UNIT);
            var tables = new LinkedHashMap<>(base.index().tables());
            var unit = new LinkedHashMap<>(tables.get("cds_import_unit").get(unitId).fields());
            unit.put("target_references", original.targetReferences());
            unit.put("target_digest", original.targetDigest());
            // The retained index holds the unsealed witness; the stored form is sealed (IMP-1).
            unit.put(
                    "native_baseline",
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec
                            .unsealedText(
                                    original.nativeBaseline(),
                                    original.targetReferences(),
                                    original.targetDigest(),
                                    io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineTestKeys.keys()));
            tables.put(
                    "cds_import_unit",
                    Map.of(
                            unitId,
                            new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                    .CdsExportCapturedTextRowDto("cds_import_unit", unitId, unit)));
            var reference =
                    new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                            .CdsExportRetainedIndexDto.Reference(
                            "drugs", inserted.toString(), old.digest());
            var index =
                    new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                            .CdsExportRetainedIndexDto(
                            base.index().sourceManifestSha256(),
                            3,
                            4096,
                            tables,
                            Set.of(address),
                            Map.of(address, List.of(reference)),
                            Map.of());
            var difference =
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowComparison
                            .compare(old, now);
            boolean unchanged = old.digest().equals(now.digest());
            var checked =
                    new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                            .CdsExportRetainedReceiptVerificationDto(
                            index.sourceManifestSha256(),
                            Map.of(
                                    address,
                                    List.of(
                                            new io.github.carlos_emr.carlos.demographic.cdsexport
                                                    .dto.CdsExportRetainedReceiptVerificationDto
                                                    .CheckedReference(
                                                    reference,
                                                    now.digest(),
                                                    unchanged
                                                            ? io.github.carlos_emr.carlos
                                                                    .demographic.cdsexport.dto
                                                                    .CdsExportRetainedReceiptVerificationDto
                                                                    .Reason.UNCHANGED_ROW
                                                            : io.github.carlos_emr.carlos
                                                                    .demographic.cdsexport.dto
                                                                    .CdsExportRetainedReceiptVerificationDto
                                                                    .Reason.CHANGED_ROW,
                                                    difference))),
                            unchanged ? Set.of(address) : Set.of(),
                            unchanged ? Set.of() : Set.of(address));
            var result =
                    new CdsExportMedicationFieldReconciler()
                            .reconcile(
                                    patient,
                                    index,
                                    address,
                                    checked,
                                    row,
                                    new io.github.carlos_emr.carlos.demographic.cdsexport.dto
                                            .CdsExportNativeRowReceiptDto(
                                            "drugs",
                                            inserted.toString(),
                                            row.recordKey(),
                                            now.digest(),
                                            now),
                                    List.of(),
                                    Map.of());
            return new Reconciled(result, row, index, checked);
        } finally {
            Integer cleanupId = inserted == null ? candidate.getId() : inserted;
            if (cleanupId != null)
                sql.update(
                        "delete from drugs where drugid=? and demographic_no=?",
                        cleanupId,
                        patient);
        }
    }

    @Test
    void
            shouldCountAndPageAllCurrentArchivedAndHiddenPrescriptionRows_withEveryReviewedPhysicalColumn() {
        var drugs = context.getBean(DrugDaoImpl.class);
        read.executeWithoutResult(
                status -> {
                    var reviewedColumns = CdsExportPatientTableReadSupport.Plan.DRUGS.columns();
                    var schema = drugs.readCdsExportSourceSchema();
                    try (var input = getClass().getResourceAsStream("/cds-export/source-schema/drugs.json")) {
                        var expected = new com.fasterxml.jackson.databind.ObjectMapper().readValue(input,
                                io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto.class);
                        assertThat(schema.table()).isEqualTo(expected.table());
                        assertThat(schema.engine()).isEqualTo(expected.engine());
                        assertThat(schema.primaryKeyColumns()).isEqualTo(expected.primaryKeyColumns());
                        assertThat(schema.columns()).extracting(column -> column.name())
                                .containsExactlyInAnyOrderElementsOf(reviewedColumns);
                        assertThat(schema.columns()).hasSameSizeAs(expected.columns());
                        for (int index = 0; index < schema.columns().size(); index++) {
                            assertThat(schema.columns().get(index)).as("physical drugs column %s", index)
                                    .isEqualTo(expected.columns().get(index));
                        }
                        new CdsExportSourceSchemaValidator().verify(schema, Set.copyOf(reviewedColumns));
                    } catch (java.io.IOException invalid) {
                        throw new java.io.UncheckedIOException(invalid);
                    }
                    assertThat(reviewedColumns).hasSize(69).contains("unit", "unitName");
                    assertThat(drugs.readCdsExportReceiptColumns())
                            .extracting(column -> column.name())
                            .containsExactlyInAnyOrderElementsOf(reviewedColumns);
                    var physical = drugs.readCdsExportReceiptColumns();
                    var empty = new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState.Cell(true, 0, null);
                    var current = new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState("drugs", "1",
                            physical, java.util.Collections.nCopies(physical.size(), empty));
                    for (var absent : List.of(CdsExportMedicationProjectionEvidence.ADDED_DRUG_COLUMNS,
                            Set.of("medication_components"), Set.<String>of())) {
                        var previous = physical.stream().filter(column -> !absent.contains(column.name()))
                                .map(column -> "method".equals(column.name())
                                        ? new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column(
                                                "method", "VARCHAR", 5, column.scale()) : column).toList();
                        var recorded = new io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState("drugs", "1",
                                previous, java.util.Collections.nCopies(previous.size(), empty));
                        assertThat(CdsExportMedicationProjectionEvidence.compare(recorded, current).unchangedProjection()).isTrue();
                    }
                    assertThat(drugs.countCdsExportRows(patient)).isEqualTo(35);
                    var first = drugs.findCdsExportRowsAfter(patient, null, 32);
                    var last = drugs.findCdsExportRowsAfter(patient, first.getLast().id(), 32);
                    assertThat(first).hasSize(32);
                    assertThat(last).hasSize(3);
                    assertThat(first.getFirst().cells().keySet())
                            .containsExactlyInAnyOrderElementsOf(reviewedColumns);
                    assertThat(first.getFirst().cells().get("comment").sqlNull()).isTrue();
                    assertThat(first.get(1).cells().get("comment").sqlNull()).isFalse();
                    assertThat(first.get(1).cells().get("comment").bytes()).isZero();
                    assertThat(
                                    new String(
                                            first.getFirst()
                                                    .cells()
                                                    .get("customName")
                                                    .inlineBytes(),
                                            StandardCharsets.UTF_8))
                            .isEqualTo("Synthetic café 😀 0");
                    assertThat(
                                    new String(
                                            first.get(1).cells().get("archived").inlineBytes(),
                                            StandardCharsets.UTF_8))
                            .isEqualTo("1");
                    assertThat(
                                    new String(
                                            first.getFirst()
                                                    .cells()
                                                    .get("hide_from_drug_profile")
                                                    .inlineBytes(),
                                            StandardCharsets.UTF_8))
                            .isEqualTo("1");
                    assertThat(drugs.countCdsExportRows(patient + 1)).isEqualTo(1);
                });
    }

    @Test
    void shouldCaptureTheStoredDoseBits_insteadOfTheRoundedSqlDisplayAndKeepItsSnapshot() {
        sql.update(
                "update drugs set takemin=0.1,takemax=0.10000000894069672 where drugid=?", patient);
        var drugs = context.getBean(DrugDaoImpl.class);
        read.executeWithoutResult(
                status -> {
                    var before = drugs.findCdsExportRowsAfter(patient, null, 1).getFirst();
                    var low = before.cells().get("takemin");
                    var high = before.cells().get("takemax");
                    assertThat(low.inlineBytes()).isEqualTo(high.inlineBytes());
                    assertThat(low.sha256()).isEqualTo(high.sha256());
                    assertThat(low.exactNumeric().bits()).isEqualTo("3dcccccd");
                    assertThat(high.exactNumeric().bits()).isEqualTo("3dccccce");
                    try (var writer = source.getConnection();
                            var update =
                                    writer.prepareStatement(
                                            "update drugs set takemin=0.2 where drugid=?")) {
                        update.setInt(1, patient);
                        assertThat(update.executeUpdate()).isEqualTo(1);
                    } catch (java.sql.SQLException failed) {
                        throw new IllegalStateException(failed);
                    }
                    assertThat(
                                    drugs.findCdsExportRowsAfter(patient, null, 1)
                                            .getFirst()
                                            .cells()
                                            .get("takemin")
                                            .exactNumeric())
                            .isEqualTo(low.exactNumeric());
                });
        read.executeWithoutResult(
                status ->
                        assertThat(
                                        drugs.findCdsExportRowsAfter(patient, null, 1)
                                                .getFirst()
                                                .cells()
                                                .get("takemin")
                                                .exactNumeric()
                                                .bits())
                                .isEqualTo("3e4ccccd"));
    }

    @Test
    void
            shouldCapturePrecisionOnlyForSelectedPatientOwnedDomains_withoutLosingDuplicateOrUnknownRows() {
        var dates = context.getBean(PartialDateDaoImpl.class);
        read.executeWithoutResult(
                status -> {
                    assertThat(dates.countCdsExportScopedRows(patient, Set.of(ALLERGY)))
                            .isEqualTo(1);
                    assertThat(dates.countCdsExportScopedRows(patient, Set.of(MEDICATION)))
                            .isEqualTo(3);
                    assertThat(dates.countCdsExportScopedRows(patient, Set.of(ALLERGY, MEDICATION)))
                            .isEqualTo(4);
                    assertThat(
                                    dates.findCdsExportScopedRowsAfter(
                                            patient, Set.of(MEDICATION), null, 32))
                            .hasSize(3);
                    assertThat(
                                    dates.countCdsExportScopedRows(
                                            patient + 1, Set.of(ALLERGY, MEDICATION)))
                            .isEqualTo(2);
                    assertThat(
                                    dates
                                            .findCdsExportScopedRowsAfter(
                                                    patient, Set.of(MEDICATION), null, 32)
                                            .stream()
                                            .map(
                                                    row ->
                                                            new String(
                                                                    row.cells()
                                                                            .get("format")
                                                                            .inlineBytes(),
                                                                    StandardCharsets.UTF_8)))
                            .contains("UNREVIEWED");
                });
    }

    @Test
    void shouldKeepTheOriginalLargeValueAndRowHashesInOneSnapshot_acrossAConcurrentNativeEdit() {
        String expected = "Frozen café 😀\r\n".repeat(10000);
        sql.update("update drugs set special_instruction=? where drugid=?", expected, patient);
        var drugs = context.getBean(DrugDaoImpl.class);
        read.executeWithoutResult(
                status -> {
                    var row = drugs.findCdsExportRowsAfter(patient, null, 1).getFirst();
                    var field = row.cells().get("special_instruction");
                    assertThat(field.inlineBytes()).isNull();
                    try (var writer = source.getConnection();
                            var update =
                                    writer.prepareStatement(
                                            "update drugs set special_instruction='Later native"
                                                    + " edit' where drugid=?")) {
                        update.setInt(1, patient);
                        assertThat(update.executeUpdate()).isEqualTo(1);
                    } catch (java.sql.SQLException failed) {
                        throw new IllegalStateException(failed);
                    }
                    try (var input =
                            new CdsExportRawValueInputStream(
                                    drugs, patient, row.id(), "special_instruction", field)) {
                        assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8))
                                .isEqualTo(expected);
                    } catch (java.io.IOException invalid) {
                        throw new java.io.UncheckedIOException(invalid);
                    }
                });
        assertThat(
                        sql.queryForObject(
                                "select special_instruction from drugs where drugid=?",
                                String.class,
                                patient))
                .isEqualTo("Later native edit");
    }

    @Test
    void shouldRefuseCrossDomainAndForeignPatientChunks_andRequireTheCallerSnapshot() {
        var drugs = context.getBean(DrugDaoImpl.class);
        var dates = context.getBean(PartialDateDaoImpl.class);
        assertThatThrownBy(() -> drugs.countCdsExportRows(patient))
                .isInstanceOf(
                        org.springframework.transaction.IllegalTransactionStateException.class);
        for (Runnable refused :
                List.<Runnable>of(
                        () -> drugs.readCdsExportValueChunk(patient, patient + 40, "comment", 0, 1),
                        () ->
                                dates.readCdsExportScopedChunk(
                                        patient, Set.of(ALLERGY), patient + 1, "format", 0, 1),
                        () ->
                                dates.readCdsExportScopedChunk(
                                        patient, Set.of(MEDICATION), patient, "format", 0, 1),
                        () ->
                                dates.countCdsExportScopedRows(
                                        patient,
                                        Set.of(
                                                io.github.carlos_emr.carlos.demographic.cds.contract
                                                        .CdsCategory.DEMOGRAPHICS)))) {
            assertThatThrownBy(() -> read.executeWithoutResult(status -> refused.run()))
                    .isInstanceOfAny(IllegalArgumentException.class, IllegalStateException.class)
                    .hasMessageContaining("CDS_EXPORT_");
        }
    }

    @Test
    void
            shouldCaptureInactiveMedicationPrescribersOnlyForTheSelectedDomain_withoutPrivateProviderValues() {
        var providers =
                context.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl.class);
        read.executeWithoutResult(
                status -> {
                    assertThat(
                                    providers.countCdsExportPublicProviders(
                                            patient, Set.of("MedicationsAndTreatments")))
                            .isEqualTo(1);
                    assertThat(
                                    providers.countCdsExportPublicProviders(
                                            patient, Set.of("AllergiesAndAdverseReactions")))
                            .isZero();
                    assertThat(
                                    providers.countCdsExportPublicProviders(
                                            patient + 1, Set.of("MedicationsAndTreatments")))
                            .isZero();
                    var rows =
                            providers.findCdsExportPublicProvidersAfter(
                                    patient, Set.of("MedicationsAndTreatments"), null, 32);
                    assertThat(rows).hasSize(1);
                    assertThat(rows.getFirst().id()).isEqualTo(provider);
                    assertThat(rows.getFirst().cells().keySet())
                            .isEqualTo(
                                    io.github.carlos_emr.carlos.commn.dto.CdsExportProviderRowDto
                                            .COLUMNS);
                    assertThat(rows.getFirst().cells().keySet())
                            .doesNotContain("comments", "dob", "billing_no");
                    assertThat(
                                    new String(
                                            rows.getFirst().cells().get("ohip_no").inlineBytes(),
                                            StandardCharsets.UTF_8))
                            .isEqualTo("001234");
                });
    }

    private void precision(int n, int owner, int parent, int field, String format) {
        sql.update(
                "insert into partial_date(id,table_name,table_id,field_name,format)"
                        + " values(?,?,?,?,?)",
                patient + n,
                owner,
                parent,
                field,
                format);
    }
}
