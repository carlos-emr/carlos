/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn.Checkbox;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn.Day;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormColumn.Text;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import java.util.Date;
import java.util.Properties;
import org.apache.commons.lang3.StringUtils;

/**
 * The Properties contract between the migrated clinical form JSPs and their JPA entities.
 *
 * <p>Reproduces {@link FrmRecordHelp} column by column. Reading: a checkbox stored as {@code 1}
 * becomes {@code checked='checked'}, any other value becomes {@code ""}; text is trimmed with
 * {@code NULL} coalesced to {@code ""}; calendar dates use the form's configured date format
 * ({@code yyyy/MM/dd} or {@code dd/MM/yyyy}); the edit timestamp uses {@code yyyy/MM/dd HH:mm:ss}.
 * Writing: a checkbox posted as {@code on} or {@code checked='checked'} (any case) becomes
 * {@code 1}, anything else becomes {@code 0}; text is stored as posted with absent values and
 * blank numeric answers stored as {@code NULL}; a date containing a slash is parsed with the
 * form's date format, otherwise {@code yyyy-MM-dd}, and an unreadable date becomes {@code NULL}.</p>
 *
 * @since 2026-12-26
 */
final class ClinicalFormValues {
    static final String DEFAULT_DATE_FORMAT = "yyyy/MM/dd";
    static final String DAY_FIRST_DATE_FORMAT = "dd/MM/yyyy";
    static final String CHECKED = "checked='checked'";
    private static final String ISO_DATE_FORMAT = "yyyy-MM-dd";
    private static final String EDITED_FORMAT = "yyyy/MM/dd HH:mm:ss";
    private static final Byte TICKED = 1;
    private static final Byte UNTICKED = 0;

    private ClinicalFormValues() { }

    /**
     * Builds a new, unsaved entity populated with every body column from a form post.
     *
     * <p>The primary key, patient, provider, {@code formCreated}, and {@code formEdited} are bound
     * separately by {@link ClinicalFormService} from trusted session and clock sources.</p>
     *
     * @param type   the clinical form descriptor
     * @param values the posted form fields
     * @param <E>    the clinical form entity
     * @return the populated unsaved entity
     */
    static <E extends ClinicalFormEntity> E fromProperties(ClinicalFormType<E> type, Properties values) {
        E form = type.factory().get();
        for (ClinicalFormColumn<E> column : type.columns()) {
            String value = values.getProperty(column.name());
            switch (column) {
                case Checkbox<E> checkbox -> checkbox.writer().accept(form, ticked(value) ? TICKED : UNTICKED);
                case Text<E> text -> text.writer().accept(form, value);
                case Day<E> day -> day.writer().accept(form, parseDate(value, type.dateFormat()));
            }
        }
        return form;
    }

    /**
     * Converts a persisted entity back into the legacy {@link Properties} representation expected
     * by the form JSPs.
     *
     * @param type the clinical form descriptor
     * @param form a saved entity version
     * @param <E>  the clinical form entity
     * @return every column of the version, keyed by its physical column name
     */
    static <E extends ClinicalFormEntity> Properties toProperties(ClinicalFormType<E> type, E form) {
        Properties values = new Properties();
        values.setProperty(form.idColumnName(), text(form.versionId()));
        values.setProperty("demographic_no", text(form.demographicNoValue()));
        if (form.hasProviderColumn()) {
            values.setProperty("provider_no", text(form.providerNoValue()));
        }
        values.setProperty("formCreated", UtilDateUtilities.DateToString(form.getFormCreated(), type.dateFormat()));
        values.setProperty("formEdited", UtilDateUtilities.DateToString(form.getFormEdited(), EDITED_FORMAT));
        for (ClinicalFormColumn<E> column : type.columns()) {
            String value = switch (column) {
                case Checkbox<E> checkbox -> TICKED.equals(checkbox.reader().apply(form)) ? CHECKED : "";
                case Text<E> text -> text(text.reader().apply(form));
                case Day<E> day -> UtilDateUtilities.DateToString(day.reader().apply(form), type.dateFormat());
            };
            values.setProperty(column.name(), value);
        }
        return values;
    }

    /**
     * Parses a form date field matching {@link FrmRecordHelp#updateResultSet}: slash-delimited
     * inputs use {@code dateFormat}, all others fall back to {@code yyyy-MM-dd}.
     *
     * @param value      the posted date string; may be {@code null}
     * @param dateFormat the form's configured slash-delimited date pattern
     * @return the parsed date, or {@code null} when absent or unparseable
     */
    static Date parseDate(String value, String dateFormat) {
        return UtilDateUtilities.StringToDate(
                value, value == null || value.contains("/") ? dateFormat : ISO_DATE_FORMAT);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of the fixed ASCII value a page posts for a ticked box; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of the fixed ASCII value a page posts for a ticked box; not a security or authorization decision")
    private static boolean ticked(String value) {
        return "on".equalsIgnoreCase(value) || CHECKED.equalsIgnoreCase(value);
    }

    private static String text(Object value) {
        // Legacy FrmRecordHelp used Misc.getString: trimmed, with NULL coalesced to "".
        return value == null ? "" : StringUtils.trimToEmpty(value.toString());
    }
}
