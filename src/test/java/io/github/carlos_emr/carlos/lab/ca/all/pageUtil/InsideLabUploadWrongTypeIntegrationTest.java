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
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
 * Uploads the same file twice from the HL7 Lab Upload page, first under a wrong lab type.
 *
 * <p>Drives the page's action, the real upload handlers and {@link MessageUploader} against H2, so the
 * second attempt meets exactly what the first one left behind.</p>
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Isolated("MessageUploader caches Spring beans in static fields; DOCUMENT_DIR is process-global")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class InsideLabUploadWrongTypeIntegrationTest extends CarlosTestBase {
    @TempDir Path uploads;
    @TempDir Path documentDir;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private PlatformTransactionManager transactions;
    private final Map<Field, Object> originalBeans = new LinkedHashMap<>();
    private final String fileName = "fake-" + UUID.randomUUID() + ".hl7";
    private String originalDocumentDir;
    private TransactionTemplate tx;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() throws Exception {
        tx = new TransactionTemplate(transactions);
        // Provider routing takes a MySQL-only advisory-lock row that the H2 schema does not create.
        tx.executeWithoutResult(status -> em.createNativeQuery(
                "CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate());
        // A unit test may have initialized this legacy class first with mocked Spring beans.
        for (Field field : MessageUploader.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())
                    && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                field.setAccessible(true);
                originalBeans.put(field, field.get(null));
                field.set(null, applicationContext.getBean(field.getType()));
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

    /** One order with two results; which reader finds them depends on the HL7 version. */
    private String report(String version) {
        return "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + fileName + "|P|" + version + "\r\n"
                + "PID|1||9999999999||FAKE^UPLOAD||19800102|F\r\n"
                + "OBR|1||FAKE1|CHEM^Synthetic panel|||20260310080000\r\n"
                + "OBX|1|NM|QAGLU^Glucose||31.4|mmol/L|^4.0-6.0|HH|||F\r\n"
                + "OBX|2|ST|QANOTE^Remark||FAKE remark||||||F\r\n";
    }

    private String upload(String type, String content) throws IOException {
        Path file = Files.writeString(uploads.resolve(fileName), content);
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
            assertThat(action.execute()).isEqualTo("success");
        }
        return ((Map<?, ?>) request.getAttribute("filesStatusMap")).get(fileName).toString();
    }

    private List<Hl7TextMessage> storedMessages() {
        return tx.execute(status -> em.createQuery("select m from Hl7TextMessage m where m.fileUploadCheckId in "
                        + "(select c.id from FileUploadCheck c where c.filename like :name)", Hl7TextMessage.class)
                .setParameter("name", "%" + fileName + "%").getResultList());
    }

    private long recordedFiles() {
        return tx.execute(status -> em.createQuery(
                        "select count(c) from FileUploadCheck c where c.filename like :name", Long.class)
                .setParameter("name", "%" + fileName + "%").getSingleResult());
    }

    private void assertNothingLeftBehind() throws IOException {
        assertThat(recordedFiles()).as("the file is not remembered as uploaded").isZero();
        assertThat(storedMessages()).as("no empty report is stored").isEmpty();
        try (var copies = Files.list(documentDir)) {
            assertThat(copies).as("no saved copy stays in the document folder").isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"2.2,MDS,ALPHA", "2.4,ALPHA,CML"})
    void shouldFileTheReport_whenItIsSentAgainUnderTheRightType(String version, String wrongType, String rightType)
            throws Exception {
        assertThat(upload(wrongType, report(version))).as("a reader that finds no result").isEqualTo("INVALID");
        assertNothingLeftBehind();

        assertThat(upload(rightType, report(version))).as("the same file under the right type").isEqualTo("COMPLETED");
        assertThat(storedMessages()).singleElement()
                .satisfies(message -> assertThat(message.getType()).isEqualTo(rightType));
        assertThat(recordedFiles()).isEqualTo(1);
    }

    @Test
    void shouldAcceptTheReport_whenItsTestsAreStillPending() throws Exception {
        String pending = report("2.4").replace("31.4", "").replace("FAKE remark", " ");
        assertThat(upload("ALPHA", pending)).as("there is no value to lose").isEqualTo("COMPLETED");
    }

    @Test
    void shouldRefuseTheFile_whenItHoldsNoLabMessage() throws Exception {
        assertThat(upload("OTHER", "<Messages><Message>FAKE text, not a lab report</Message></Messages>"))
                .isEqualTo("INVALID");
        assertNothingLeftBehind();
    }

    @Test
    void shouldNameTheFirstUpload_whenTheFileIsAlreadyStored() throws Exception {
        assertThat(upload("ALPHA", report("2.2"))).isEqualTo("COMPLETED");
        assertThat(request.getAttribute("firstUploadNotes")).as("a new file has no first upload").isEqualTo(Map.of());

        assertThat(upload("MEDITECH", report("2.2"))).as("a stored report is not replaced").isEqualTo("EXISTS");
        assertThat(((Map<?, ?>) request.getAttribute("firstUploadNotes")).get(fileName)).asString()
                .matches("First uploaded as ALPHA on \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}\\.");
        assertThat(storedMessages()).singleElement()
                .satisfies(message -> assertThat(message.getType()).isEqualTo("ALPHA"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXCELLERIS", "SIOUX", "OTHER"})
    void shouldNameOnlyTheDate_whenTheFirstTypeHasNoReaderOfItsOwn(String firstType) throws Exception {
        assertThat(upload(firstType, report("2.4"))).isEqualTo("COMPLETED");

        assertThat(upload("CML", report("2.4"))).isEqualTo("EXISTS");
        assertThat(((Map<?, ?>) request.getAttribute("firstUploadNotes")).get(fileName)).asString()
                .as("the chosen type is not stored, so none is named")
                .matches("First uploaded on \\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}\\.");
    }
}
