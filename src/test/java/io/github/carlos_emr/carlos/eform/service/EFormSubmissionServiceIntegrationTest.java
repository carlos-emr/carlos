/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormMeasurement;
import io.github.carlos_emr.carlos.eform.EFormSubmission;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormSubmissionService.Attachments;
import io.github.carlos_emr.carlos.eform.service.EFormSubmissionService.FilledEForm;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** A form is stored with its values, its measurements and its attachments, or not at all. */
@Tag("integration")
@Tag("eform")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class EFormSubmissionServiceIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 7489;
    private static final int FORM = 748_900;
    private static final int STORED = 748_901;
    private static final String PROVIDER = "999001";

    @Autowired
    private MeasurementDao measurements;
    @Autowired
    private MeasurementTypeDao types;
    @Autowired
    private EFormValueDao values;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    private final EformDataManager storedForms = mock(EformDataManager.class);
    private final DocumentAttachmentManager attachments = mock(DocumentAttachmentManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private EFormSubmissionService service;

    @BeforeEach
    void create() throws Exception {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(storedForms.saveEformData(any(), any())).thenReturn(STORED);
        doAnswer(call -> {
            for (String record : call.<String[]>getArgument(2)) {
                entityManager.persist(new EFormDocs(STORED, Integer.parseInt(record),
                        call.<DocumentType>getArgument(1).getType(), PROVIDER));
            }
            return null;
        }).when(attachments).attachToEForm(any(), any(), any(), anyString(), anyInt(), anyInt());
        service = TransactionalServices.around(new EFormSubmissionService(storedForms, attachments,
                mock(EFormDataDao.class), values, types, new HealthTrackerMeasurementPersister(measurements)), transactions);
        remove();
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            Validations weight = new Validations();
            weight.setName("FAKE weight");
            weight.setNumeric(true);
            weight.setMaxValue(300.0);
            define("Q7WT", "in kg", weight);
            Validations pressure = new Validations();
            pressure.setName("FAKE pressure");
            pressure.setRegularExp("[0-9]{2,3}/[0-9]{2,3}");
            define("Q7BP", "sitting position", pressure);
        });
    }

    @AfterEach
    void remove() {
        new TransactionTemplate(transactions).executeWithoutResult(_ -> {
            entityManager.createQuery("DELETE FROM Measurement m WHERE m.demographicId = " + PATIENT).executeUpdate();
            entityManager.createQuery("DELETE FROM EFormValue v WHERE v.formDataId = " + STORED).executeUpdate();
            entityManager.createQuery("DELETE FROM EFormDocs d WHERE d.fdid = " + STORED).executeUpdate();
            entityManager.createQuery("DELETE FROM MeasurementType t WHERE t.type IN ('Q7WT', 'Q7BP')").executeUpdate();
            entityManager.createQuery("DELETE FROM Validations v WHERE v.name LIKE 'FAKE %'").executeUpdate();
        });
    }

    private void define(String code, String instruction, Validations rule) {
        entityManager.persist(rule);
        MeasurementType type = new MeasurementType();
        type.setType(code);
        type.setTypeDisplayName(code);
        type.setTypeDescription("FAKE reading");
        type.setMeasuringInstruction(instruction);
        type.setValidation(rule.getId().toString());
        entityManager.persist(type);
    }

    /** @param fields names and values in turn; the page has shown all of them empty */
    private static FilledEForm form(String... fields) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/addEForm");
        Map<String, String> shown = new java.util.LinkedHashMap<>();
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
            shown.put(fields[i], "");
        }
        EFormSubmission submission = EFormSubmission.read(request);
        List<EFormMeasurement> readings = EFormMeasurement.changes(shown, submission.names(), submission.values(),
                submission.severalValues());
        return new FilledEForm(mock(EForm.class), submission, FORM, PATIENT, readings,
                new Attachments(List.of("11"), List.of("12"), List.of(), List.of(), List.of()), null);
    }

    private long rows(String entity, String property) {
        return entityManager.createQuery("SELECT COUNT(r) FROM " + entity + " r WHERE r." + property + " = :number", Long.class)
                .setParameter("number", "Measurement".equals(entity) ? PATIENT : STORED).getSingleResult();
    }

    private void assertNothingStored() {
        assertThat(rows("Measurement", "demographicId")).isZero();
        assertThat(rows("EFormValue", "formDataId")).isZero();
        assertThat(rows("EFormDocs", "fdid")).isZero();
    }

    @Test
    void shouldStoreOneObservationPerType_whenTheSameFormIsStoredTwice() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            assertThat(service.store(user, form("m$Q7WT#value", "82.5", "m$Q7BP#value", "136/84", "m$Q7BP#dateObserved",
                    "2024-02-29", "comment", "FAKE"), () -> assertThat(
                            TransactionSynchronizationManager.isActualTransactionActive()).isTrue())).isEqualTo(STORED);
            assertThat(measurements.findByType(PATIENT, "Q7WT")).singleElement().satisfies(row -> {
                assertThat(row.getDataField()).isEqualTo("82.5");
                assertThat(row.getDateObserved()).isToday();
                assertThat(row.getMeasuringInstruction()).isEqualTo("in kg");
            });
            assertThat(measurements.findByType(PATIENT, "Q7BP")).singleElement().satisfies(row -> {
                assertThat(row.getDataField()).isEqualTo("136/84");
                assertThat(row.getDateObserved()).isInSameDayAs("2024-02-29");
                assertThat(row.getProviderNo()).isEqualTo(PROVIDER);
            });
        }
        assertThat(values.findByFormDataIdAndKey(STORED, "comment").getVarValue()).isEqualTo("FAKE");
        assertThat(rows("EFormDocs", "fdid")).isEqualTo(4);
    }

    @Test
    void shouldStoreNothing_whenAnAttachmentFails() throws Exception {
        doThrow(new IllegalStateException("FAKE")).when(attachments).attachToEForm(any(), eq(DocumentType.HRM), any(),
                anyString(), anyInt(), anyInt());
        FilledEForm filled = form("m$Q7WT#value", "82.5", "comment", "FAKE");

        assertThatThrownBy(() -> service.store(user, filled, () -> { })).isInstanceOf(IllegalStateException.class);

        assertNothingStored();
    }

    @ParameterizedTest
    @CsvSource({"Q7WT, 301, 2024-02-29", "Q7WT, heavy, 2024-02-29", "Q7BP, 136, 2024-02-29", "Q7BP, 136/84, 29 February",
        "Q7BP, 136/84, 2024-02-30", "Q7XX, 1, 2024-02-29"})
    void shouldStoreNothing_withAReadingThatBreaksItsRule(String type, String value, String date) throws Exception {
        String valid = "Q7WT".equals(type) ? "m$Q7BP#value" : "m$Q7WT#value";
        FilledEForm filled = form(valid, "Q7WT".equals(type) ? "136/84" : "82.5", "m$" + type + "#value", value,
                "m$" + type + "#dateObserved", date, "comment", "FAKE");

        assertThatThrownBy(() -> service.store(user, filled, () -> { }))
                .isInstanceOf(EFormMeasurement.InvalidReading.class).hasMessage(type);

        assertNothingStored();
        verifyNoInteractions(storedForms);
    }

    /** The attachments of a stored letter are replaced as a whole. */
    @Test
    void shouldKeepTheOldAttachments_whenOneKindFails() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), (String) any())).thenReturn(true);
        doThrow(new IllegalStateException("FAKE")).when(attachments).attachToEForm(any(), eq(DocumentType.FORM), any(),
                anyString(), anyInt(), anyInt());
        EFormAttachmentService letter = TransactionalServices.around(
                new EFormAttachmentService(attachments, mock(EFormDataDao.class), rights), transactions);
        var selection = new EFormAttachmentService.Selection(List.of("21"), List.of(), List.of("22"), List.of("23"),
                List.of("24"), null);

        assertThatThrownBy(() -> letter.replace(user, STORED, PATIENT, selection)).isInstanceOf(IllegalStateException.class);

        assertThat(rows("EFormDocs", "fdid")).isZero();
    }
}
