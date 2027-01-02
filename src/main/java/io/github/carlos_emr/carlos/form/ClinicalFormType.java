/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One single-table clinical form as the form router, form controller, and JPA service know it
 * (issue #5693).
 *
 * @param formClass            the router's exact, case-sensitive {@code form_class} name
 * @param views                every {@code form/<view>} JSP route backed by this form
 * @param table                the physical table name, which also names optional XML archive copies
 * @param entity               the clinical form JPA entity class
 * @param factory              creates an empty entity for a new version
 * @param columns              the entity's answer columns in physical order
 * @param dateFormat           the date pattern the form's JSP displays and submits
 * @param provinceScope        the Flyway schema scope owning the physical table
 * @param dedicatedRecordClass whether a thin {@code Frm*Record} subclass still exists for JSP
 *                             helper calls or static constants
 * @param <E>                  the clinical form JPA entity
 * @since 2026-12-26
 */
public record ClinicalFormType<E extends ClinicalFormEntity>(
        String formClass,
        Set<String> views,
        String table,
        Class<E> entity,
        Supplier<E> factory,
        List<ClinicalFormColumn<E>> columns,
        String dateFormat,
        ProvinceScope provinceScope,
        boolean dedicatedRecordClass) {

    /** Which provincial Flyway migrations define the form's physical table. */
    public enum ProvinceScope {
        /** Present identically in both Ontario and British Columbia schemas. */
        COMMON,
        /** Present only in the Ontario schema ({@code formPositionHazard}). */
        ONTARIO_ONLY,
        /** Present only in the British Columbia schema ({@code formBCClientChartChecklist}). */
        BC_ONLY
    }

    /** Copies collections so a registered form type is immutable after start-up. */
    public ClinicalFormType {
        Objects.requireNonNull(formClass, "formClass");
        Objects.requireNonNull(views, "views");
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(entity, "entity");
        Objects.requireNonNull(factory, "factory");
        Objects.requireNonNull(dateFormat, "dateFormat");
        Objects.requireNonNull(provinceScope, "provinceScope");
        views = Set.copyOf(views);
        columns = List.copyOf(columns);
    }
}
