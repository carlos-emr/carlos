/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.forms.RehabStudyFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.RehabStudyFormType.Prefill;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormScore;
import io.github.carlos_emr.carlos.form.structured.service.RehabSnapshot;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.util.Date;
import java.util.Properties;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Patient-bound load and transactional version save for the 2004 rehabilitation-study
 * questionnaires (issue #5693).
 *
 * <p>Reached only through its Spring proxy, so every save runs in a transaction and joins an
 * enclosing one. Each save inserts a new version attributed to the authenticated provider; the
 * version it was opened from is checked to be the same patient's and left unchanged.</p>
 *
 * @since 2026-11-26
 */
@Service
public class RehabStudyFormService {
    private static final String NOT_ENROLLED = "N/A";

    private final RehabStudyFormDao forms;
    private final DemographicManager demographics;
    private final SecurityInfoManager security;
    private final RecordDirectory records;

    /**
     * @param forms the patient-bound questionnaire DAO
     * @param demographics reads the master record a new form copies from
     * @param security checks form and patient-record access
     * @param records tells whether the forms engine keeps the table of a questionnaire
     */
    public RehabStudyFormService(RehabStudyFormDao forms, DemographicManager demographics,
            SecurityInfoManager security, RecordDirectory records) {
        this.forms = forms;
        this.demographics = demographics;
        this.security = security;
        this.records = records;
    }

    /**
     * Loads a patient's saved version, or the values a new form starts with: the patient number,
     * today's date ({@code yyyy/MM/dd}), the questionnaire's master-record prefill and the study
     * ID ({@code "N/A"} when the patient is not enrolled). A new form reads the master record,
     * which may write a health-care-team audit, so this transaction permits writes.
     *
     * @param actor the authenticated caller
     * @param type the questionnaire
     * @param patient the positive demographic number
     * @param id the saved version ID, or a non-positive value for a new form
     * @return the legacy form properties
     * @throws SecurityException if the actor lacks access, or a positive ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive
     */
    @Transactional
    public Properties load(LoggedInInfo actor, RehabStudyFormType<?> type, int patient, int id) {
        return loadValues(actor, type, patient, id);
    }

    private Properties loadValues(LoggedInInfo actor, RehabStudyFormType<?> type, int patient, int id) {
        require(actor, patient, "r");
        if (id > 0) {
            return savedValues(type, patient, id);
        }
        Properties values = new Properties();
        Demographic demographic = demographics.getDemographic(actor, patient);
        if (demographic != null) {
            values.setProperty("demographic_no", Integer.toString(patient));
            values.setProperty("formCreated",
                    UtilDateUtilities.DateToString(new Date(), RehabStudyFormValues.DATE_FORMAT));
            if (type.prefill().contains(Prefill.BIRTH_DATE)) {
                String year = StringUtils.trimToEmpty(demographic.getYearOfBirth());
                String month = StringUtils.trimToEmpty(demographic.getMonthOfBirth());
                String day = StringUtils.trimToEmpty(demographic.getDateOfBirth());
                // A malformed date must never roll into another day. Nullable DOB copies
                // stay blank and the new-record adapter supplies a chart-correction warning.
                try {
                    values.setProperty("dob", RehabSnapshot.birthDate(year, month, day));
                } catch (IllegalArgumentException _) {
                    values.setProperty("dob", "");
                    MiscUtils.getLogger().warn("Invalid chart birth date omitted from rehabilitation form prefill");
                }
            }
            if (type.prefill().contains(Prefill.SEX)) {
                values.setProperty("sex", StringUtils.trimToEmpty(demographic.getSex()));
            }
            if (type.prefill().contains(Prefill.PHONE)) {
                values.setProperty("phone", StringUtils.trimToEmpty(demographic.getPhone()));
            }
        }
        values.setProperty("studyID", forms.findStudyId(patient).orElse(NOT_ENROLLED));
        return values;
    }

    /**
     * Refuses, before a questionnaire page renders, what {@link #load} would refuse while it
     * renders: no form or patient-record access, or a saved version that is missing or another
     * patient's. The view gate calls this so a refusal is answered as one, not as a page failure.
     *
     * @param actor the authenticated caller
     * @param type the questionnaire
     * @param patient the positive demographic number
     * @param id the saved version ID, or a non-positive value for a new form
     * @throws SecurityException if the actor lacks access, or a positive ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive
     */
    @Transactional(readOnly = true)
    public void requireReadable(LoggedInInfo actor, RehabStudyFormType<?> type, int patient, int id) {
        require(actor, patient, "r");
        if (id > 0) requireVersion(type, patient, id);
    }

    /**
     * Appends a version without changing the source. Joins an existing transaction when present;
     * the optional XML copy is written only after commit.
     *
     * @param actor the authenticated caller whose provider number is stored
     * @param type the questionnaire
     * @param patient the positive demographic number
     * @param sourceId the patient's source version, or a non-positive value for a new form
     * @param values the posted form fields; submitted patient, provider and ID values are not trusted
     * @return the generated version ID (subject to rollback of any enclosing transaction)
     * @throws SecurityException if the actor lacks access, or a positive source ID is missing or another patient's
     * @throws IllegalArgumentException if the patient number is not positive, the post has no study ID,
     *         or the provider number is not numeric
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public int saveVersion(LoggedInInfo actor, RehabStudyFormType<?> type, int patient, int sourceId,
            Properties values) {
        require(actor, patient, "w");
        return insert(actor, type, patient, sourceId, values);
    }

    /** Load a reviewed native definition without the legacy HTML formatting or loss of SQL NULL. */
    @Transactional
    public RehabSnapshot openStructured(LoggedInInfo actor, Definition definition, int patient, int source) {
        return snapshot(actor, RehabAdapter.type(definition), patient, source);
    }

    private <E extends RehabStudyAssessment> RehabSnapshot snapshot(LoggedInInfo actor, RehabStudyFormType<E> type,
            int patient, int source) {
        require(actor, patient, "r");
        int latest = forms.latestId(type.entity(), patient);
        return source == 0 ? RehabSnapshot.initial(type, patient, latest, loadValues(actor, type, patient, 0))
                : RehabSnapshot.saved(type, patient, source, latest, requireVersion(type, patient, source));
    }

    /**
     * Recheck access and the exact opening under the same patient lock that serializes legacy
     * saves. A deliberate edit of a historical row remains possible, but an intervening save
     * invalidates the opening. Retries can never append a second version from the same page.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public int saveStructured(LoggedInInfo actor, Definition definition, int patient, int source,
            RehabSubmission submission) {
        require(actor, patient, "w");
        var type = RehabAdapter.type(definition);
        Date now = FormXmlArchive.currentSecond();
        Date edited = FormXmlArchive.nextEditTime(type.table(), patient, now,
                forms.lockAndFindEditsSince(type.entity(), patient, now));
        var baseline = submission.atOpening(snapshot(actor, type, patient, source));
        var candidate = submission.validate(baseline, definition);
        NativeFormScore.configured(definition).ifPresent(score -> score.validate(baseline, candidate));
        var form = baseline.version(type, candidate);
        form.setFormEdited(edited);
        return persist(actor, type, patient, form, edited);
    }

    private <E extends RehabStudyAssessment> int insert(LoggedInInfo actor, RehabStudyFormType<E> type, int patient,
            int sourceId, Properties values) {
        if (sourceId > 0) requireVersion(type, patient, sourceId);
        // Every page posts its studyID; the column is NOT NULL and the retired records failed without it.
        if (values.getProperty("studyID") == null) throw new IllegalArgumentException("A study identifier is required");
        Date now = FormXmlArchive.currentSecond();
        Date edited = FormXmlArchive.nextEditTime(type.table(), patient, now,
                forms.lockAndFindEditsSince(type.entity(), patient, now));
        E form = RehabStudyFormValues.fromProperties(type, values, edited);
        return persist(actor, type, patient, form, edited);
    }

    private int persist(LoggedInInfo actor, RehabStudyFormType<?> type, int patient,
            RehabStudyAssessment form, Date edited) {
        OriginalFormTable.requireWritable(records, type.table());
        form.setDemographicNo(patient);
        form.setProviderNo(Integer.valueOf(actor.getLoggedInProviderNo()));
        forms.persist(form);
        forms.flush();
        archiveAfterCommit(type, patient, form.getId(), edited);
        return form.getId();
    }

    private <E extends RehabStudyAssessment> Properties savedValues(RehabStudyFormType<E> type, int patient, int id) {
        return RehabStudyFormValues.toProperties(type, requireVersion(type, patient, id));
    }

    private <E extends RehabStudyAssessment> E requireVersion(RehabStudyFormType<E> type, int patient, int id) {
        E form = forms.findForPatient(type.entity(), patient, id);
        if (form == null) throw new SecurityException("missing required sec object (_form)");
        return form;
    }

    private void require(LoggedInInfo actor, int patient, String right) {
        if (patient <= 0) throw new IllegalArgumentException("A positive patient identifier is required");
        PatientRecordAccess.require(security, actor, Integer.toString(patient), "_form", right);
        // Saving a clinical form does not edit the patient's demographic profile.
        PatientRecordAccess.require(security, actor, Integer.toString(patient), "_demographic", "r");
    }

    private void archiveAfterCommit(RehabStudyFormType<?> type, int patient, int id, Date edited) {
        if (!FormXmlArchive.isEnabled()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    // Named for this version's stored edit time, never replacing another version's copy.
                    FormXmlArchive.write(type.table(), patient, edited, forms.readArchive(type.entity(), patient, id));
                } catch (Exception failure) {
                    // The exception class says where it failed (path, permission, XML, read); its
                    // message and trace can carry clinical values or the patient's file name.
                    MiscUtils.getLogger().error("Unable to archive committed rehabilitation study form XML ({});"
                            + " continuing without XML copy", failure.getClass().getSimpleName());
                }
            }
        });
    }
}
