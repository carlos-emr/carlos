/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.OscarAuditLogger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/**
 * Sends files through the HL7 Lab Upload page: its action, the real upload handlers, {@link MessageUploader}
 * and the real DAOs, against H2. Every test finds an empty document folder, and its rows are removed after it.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Isolated("MessageUploader and OscarAuditLogger cache Spring beans in static fields; DOCUMENT_DIR is process-global")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class LabUploadPageTestBase extends CarlosTestBase {
    @TempDir Path uploads;
    @TempDir Path documentDir;
    @PersistenceContext(unitName = "entityManagerFactory") protected EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    private final Map<Field, Object> originalBeans = new LinkedHashMap<>();
    protected final String fileName = "fake-" + UUID.randomUUID() + ".hl7";
    private String originalDocumentDir;
    protected TransactionTemplate tx;
    protected MockHttpServletRequest request;

    @BeforeEach
    void setUp() throws Exception {
        tx = new TransactionTemplate(transactions);
        // Provider routing takes a MySQL-only advisory-lock row that the H2 schema does not create.
        tx.executeWithoutResult(status -> em.createNativeQuery(
                "CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate());
        // A unit test may have initialized these legacy classes first with mocked Spring beans.
        for (Class<?> legacy : List.of(MessageUploader.class, OscarAuditLogger.class)) {
            for (Field field : legacy.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())
                        && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                    field.setAccessible(true);
                    originalBeans.put(field, field.get(null));
                    field.set(null, applicationContext.getBean(field.getType()));
                }
            }
        }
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
            for (var entry : originalBeans.entrySet()) entry.getKey().set(null, entry.getValue());
            if (originalDocumentDir == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
        }
    }

    protected String upload(String type, String content) throws IOException {
        return upload(type, content, StandardCharsets.UTF_8);
    }

    protected String upload(String type, String content, Charset charset) throws IOException {
        assertThat(submitUpload(type, content, charset)).isEqualTo("success");
        return ((Map<?, ?>) request.getAttribute("filesStatusMap")).get(fileName).toString();
    }

    protected String submitUpload(String type, String content, Charset charset) throws IOException {
        Path file = Files.writeString(uploads.resolve(fileName), content, charset);
        request = new MockHttpServletRequest("POST", "/lab/CA/ALL/insideLabUpload");
        request.addPreferredLocale(Locale.ENGLISH);
        request.setParameter("type", type);
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), AuthUtils.initLoginContext());
        try (MockedStatic<ServletActionContext> context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            InsideLabUpload2Action action = new InsideLabUpload2Action();
            action.setImportFiles(List.of(file.toFile()));
            action.setImportFilesFileName(List.of(fileName));
            action.setImportFilesContentType(List.of("text/plain"));
            return action.execute();
        }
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
