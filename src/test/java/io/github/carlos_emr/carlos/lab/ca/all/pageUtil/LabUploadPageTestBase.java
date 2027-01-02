/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Result;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reads files in as the page HL7 Lab Upload does, with the real upload handlers, {@link MessageUploader} and the real
 * DAOs, against H2. Every test finds an empty document folder, and its rows are removed after it.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Isolated("MessageUploader and OscarAuditLogger cache Spring beans in static fields; DOCUMENT_DIR is process-global")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class LabUploadPageTestBase extends CarlosTestBase {
    @TempDir Path documentDir;
    @PersistenceContext(unitName = "entityManagerFactory") protected EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    protected final String fileName = "fake-" + UUID.randomUUID() + ".hl7";
    private String originalDocumentDir;
    protected TransactionTemplate tx;
    /** What became of the last file. */
    protected Result result;

    @BeforeEach
    void setUp() throws Exception {
        tx = new TransactionTemplate(transactions);
        // Provider routing takes a MySQL-only advisory-lock row that the H2 schema does not create.
        tx.executeWithoutResult(status -> em.createNativeQuery(
                "CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate());
        originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                for (Hl7TextMessage message : storedMessages()) {
                    // A matched upload commits measurements after the upload transaction.
                    // Remove only readings filed by this fixture before deleting their report.
                    var readings = em.createQuery("""
                            select distinct e.measurementId from MeasurementsExt e
                            where e.keyVal = 'lab_no' and e.val = :lab
                            """, Integer.class).setParameter("lab", message.getId().toString()).getResultList();
                    if (!readings.isEmpty()) {
                        em.createQuery("delete from MeasurementsExt e where e.measurementId in :ids")
                                .setParameter("ids", readings).executeUpdate();
                        em.createQuery("delete from Measurement m where m.id in :ids")
                                .setParameter("ids", readings).executeUpdate();
                        em.createQuery("delete from MeasurementsDeleted d where d.originalId in :ids")
                                .setParameter("ids", readings).executeUpdate();
                    }
                    for (String owned : List.of("Hl7TextInfo x where x.labNumber", "PatientLabRouting x where x.labNo",
                            "ProviderLabRoutingModel x where x.labNo", "Hl7TextMessage x where x.id")) {
                        em.createQuery("delete from " + owned + " = :lab").setParameter("lab", message.getId()).executeUpdate();
                    }
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no = :lab")
                            .setParameter("lab", message.getId()).executeUpdate();
                }
                em.createQuery("delete from FileUploadCheck c where c.filename like :name")
                        .setParameter("name", "%" + fileName + "%").executeUpdate();
            });
        } finally {
            if (originalDocumentDir == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
        }
    }

    protected String upload(String type, String content) {
        return upload(type, content, StandardCharsets.UTF_8);
    }

    protected OscarAuditLogger auditLogger() {
        return new OscarAuditLogger(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class));
    }

    protected String upload(String type, String content, Charset charset) {
        OscarAuditLogger auditLogger = auditLogger();
        MessageUploader uploader = new MessageUploader(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.RecycleBinDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.lab.service.MrpRoutingService.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                transactions,
                auditLogger);
        var repeated = new io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class),
                auditLogger);
        var phsFactory = new io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao.class),
                transactions,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicExtDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao.class));
        result = new LabFileImportService(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class),
                transactions,
                uploader,
                repeated,
                phsFactory)
                .importFile(new ByteArrayResource(content.getBytes(charset)), fileName,
                        "OTHER".equals(type) ? null : type, AuthUtils.initLoginContext(), "192.0.2.10");
        return result.outcome().name();
    }

    protected List<Hl7TextMessage> storedMessages() {
        return tx.execute(status -> em.createQuery("select m from Hl7TextMessage m where m.fileUploadCheckId in "
                        + "(select c.id from FileUploadCheck c where c.filename like :name)", Hl7TextMessage.class)
                .setParameter("name", "%" + fileName + "%").getResultList());
    }

    protected long recordedFiles() {
        return tx.execute(status -> em.createQuery(
                        "select count(c) from FileUploadCheck c where c.filename like :name", Long.class)
                .setParameter("name", "%" + fileName + "%").getSingleResult());
    }

    protected void assertNothingLeftBehind() throws IOException {
        assertThat(recordedFiles()).as("the file is not remembered as uploaded").isZero();
        assertThat(storedMessages()).as("no empty report is stored").isEmpty();
        try (var copies = Files.list(documentDir)) {
            assertThat(copies).as("no saved copy stays in the document folder").isEmpty();
        }
    }
}
