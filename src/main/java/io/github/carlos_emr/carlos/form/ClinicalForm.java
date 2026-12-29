/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

/**
 * The form router's view of a migrated single-table clinical form, replacing its retired
 * JDBC {@code Frm*Record} class (issue #5693).
 *
 * <p>Fifteen single-table forms route directly to an instance of this class via
 * {@link FrmRecordFactory}. Seven forms subclass it only to expose JSP-referenced constants or
 * provider/CAISI helper methods, delegating all persistence through {@link ClinicalFormService}.</p>
 *
 * @since 2026-12-26
 */
public class ClinicalForm extends FrmRecord {
    private final ClinicalFormType<?> type;
    private final ClinicalFormService service;

    /**
     * Uses the Spring service proxy so form routing keeps access checks and transactions.
     *
     * @param type the registered clinical form descriptor
     */
    public ClinicalForm(ClinicalFormType<?> type) {
        this(type, SpringUtils.getBean(ClinicalFormService.class));
    }

    ClinicalForm(ClinicalFormType<?> type, ClinicalFormService service) {
        this.type = Objects.requireNonNull(type, "type");
        this.service = Objects.requireNonNull(service, "service");
    }

    /** @return the clinical form descriptor this router entry serves */
    public ClinicalFormType<?> getType() {
        return type;
    }

    /** @return the backing transactional clinical form service */
    protected final ClinicalFormService service() {
        return service;
    }

    @Override
    public Properties getFormRecord(LoggedInInfo actor, int patient, int id) throws SQLException {
        return service.load(actor, type, patient, id);
    }

    /**
     * Saves the post as a new version. The source version is read from {@code formId}, or from
     * {@code ID} / {@code id} when {@code formId} is absent.
     */
    @Override
    public int saveFormRecord(LoggedInInfo actor, Properties values) throws SQLException {
        String patient = values.getProperty("demographic_no");
        if (patient == null || patient.isBlank()) {
            throw new IllegalArgumentException("A patient identifier is required");
        }
        String source = values.getProperty("formId");
        if (source == null || source.isBlank()) {
            source = values.getProperty("ID");
        }
        if (source == null || source.isBlank()) {
            source = values.getProperty("id", "0");
        }
        int sourceId = source == null || source.isBlank() ? 0 : Integer.parseInt(source.trim());
        return service.saveVersion(actor, type, Integer.parseInt(patient.trim()), sourceId, values);
    }

    @Override
    public int saveFormRecord(Properties values) throws SQLException {
        throw new IllegalStateException("Clinical form saves require an authenticated actor");
    }

    @Override
    public String findActionValue(String submit) throws SQLException {
        return new FrmRecordHelp().findActionValue(submit);
    }

    @Override
    public String createActionURL(String where, String action, String patient, String id) throws SQLException {
        return new FrmRecordHelp().createActionURL(where, action, patient, id);
    }
}
