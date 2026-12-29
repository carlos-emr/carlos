/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.encounter.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

// FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
@SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
public class EctFormData {

    /** Growth form table routed through the patient-bound JPA DAO. */
    public static final String GROWTH_FORM_TABLE = "formGrowth0_36";

    private static final Pattern FORM_TABLE_NAME = Pattern.compile("^\\w+$");
    private static Logger logger = MiscUtils.getLogger();
    private static EncounterFormDao encounterFormDao() { return SpringUtils.getBean(EncounterFormDao.class); }

    public static final String DATE_FORMAT = "dd-MM-yyyy";
    public static final String DATETIME_FORMAT = "dd-MM-yyyy HH:mm:ss";

    /** Form names in the order that the chart's form lists have always had: the ones that start with BC first. */
    public static final Comparator<String> CHART_ORDER =
            Comparator.comparing((String name) -> !name.startsWith("BC")).thenComparing(Comparator.naturalOrder());

    private static final List<String> REMOVED_CAISI_FORM_NAMES = Arrays.asList(
            "Counsellor Assessment",
            "Discharge Summary",
            "Reception Assessment"
    );

    public static boolean isRemovedCaisiForm(String formName) {
        return REMOVED_CAISI_FORM_NAMES.stream().anyMatch(removedName -> removedName.equalsIgnoreCase(formName));
    }

    public static Form[] getForms() {
        List<EncounterForm> results = encounterFormDao().findAll();
        Collections.sort(results, EncounterForm.BC_FIRST_COMPARATOR);

        ArrayList<Form> forms = new ArrayList<Form>();
        for (EncounterForm encounterForm : results) {
            if (isRemovedCaisiForm(encounterForm.getFormName())) {
                continue;
            }

            Form frm = new Form(encounterForm.getFormName(), encounterForm.getFormValue(), encounterForm.getFormTable(), encounterForm.isHidden());
            forms.add(frm);
        }

        return (forms.toArray(new Form[0]));

    }

    public static class Form {
        private String formName;
        private String formPage;
        private String formTable;
        private boolean hidden;

        // Constructor
        public Form(String formName, String formPage, String formTable, boolean hidden) {
            this.formName = formName;
            this.formPage = formPage;
            this.formTable = formTable;
            this.hidden = hidden;
        }

        public Form() {
        }

        public String getFormName() {
            return formName;
        }

        public String getFormPage() {
            return formPage;
        }

        public String getFormTable() {
            return formTable;
        }

        public boolean isHidden() {
            return hidden;
        }

    }

    /**
     * Saved forms for a timeline of notes: one line per form and day, which is the newest record of that day. Empty when
     * the user may not see forms of this chart. A form that cannot be opened has a {@link PatientForm#problem}. What could
     * not be read has a line of its own, see {@link PatientForm#isGap}, because the others would look like all.
     */
    public static ArrayList<PatientForm> getGroupedPatientFormsFromAllTables(LoggedInInfo loggedInInfo, Integer demographicId) {
        ChartForms forms;
        try {
            forms = history().chart(loggedInInfo, demographicId);
        } catch (SecurityException _) {
            // The notes around this list have rights of their own.
            return new ArrayList<>();
        }
        Set<List<Object>> days = new HashSet<>();
        ArrayList<PatientForm> lines = forms.records().stream()
                .filter(record -> days.add(Arrays.asList(record.form(), record.demographicNo(),
                        record.edited() == null ? null : record.edited().toLocalDate())))
                .map(PatientForm::new).collect(Collectors.toCollection(ArrayList::new));
        for (HandlerProblem gap : forms.gaps()) lines.add(PatientForm.gap(gap, demographicId, -1 - lines.size()));
        return lines;
    }

    private static FormHistory history() {
        return SpringUtils.getBean(FormHistory.class);
    }

    public static ArrayList<PatientForm> getGroupedPatientFormsAsArrayList(String demoNo, String formName, String table, String jsp) {
        if (GROWTH_FORM_TABLE.equals(StringUtils.trimToNull(table))) {
            return growthForms(demoNo, formName, jsp, true);
        }
        String trustedTable = validateFormTable(table);
        if (trustedTable == null) return (new ArrayList<PatientForm>());

        ArrayList<PatientForm> forms = new ArrayList<PatientForm>();
        Integer demographicNo = parseDemographicNo(demoNo);
        if (demographicNo == null) return forms;

        for (EncounterFormDao.HistoryRow row : patientHistory(trustedTable, demographicNo, true)) {
            PatientForm form = "form".equals(trustedTable)
                    ? new PatientForm(formName, row.id(), row.demographicNo(), row.created(), row.edited())
                    : new PatientForm(formName, row.id(), row.demographicNo(), row.created(), row.edited(), jsp);
            forms.add(form);
        }

        return (forms);
    }

    public static ArrayList<PatientForm> getPatientFormsAsArrayList(String demoNo, String formName, String table) {
        if (GROWTH_FORM_TABLE.equals(StringUtils.trimToNull(table))) {
            return growthForms(demoNo, formName, null, false);
        }
        String trustedTable = validateFormTable(table);
        if (trustedTable == null) return (new ArrayList<PatientForm>());

        ArrayList<PatientForm> forms = new ArrayList<PatientForm>();
        Integer demographicNo = parseDemographicNo(demoNo);
        if (demographicNo == null) return forms;

        for (EncounterFormDao.HistoryRow row : patientHistory(trustedTable, demographicNo, false)) {
            PatientForm form = new PatientForm(formName, row.id(), row.demographicNo(), row.created(), row.edited());
            form.setTable(trustedTable);
            forms.add(form);
        }

        return (forms);
    }

    private static List<EncounterFormDao.HistoryRow> patientHistory(String table, int patient, boolean grouped) {
        try {
            return encounterFormDao().findPatientHistory(table, Integer.toString(patient), grouped);
        } catch (io.github.carlos_emr.carlos.commn.dao.UnknownEncounterFormTableException _) {
            logger.warn("Rejected unregistered encounter form table: {}", LogSafe.sanitize(table));
            return List.of();
        }
    }

    private static Integer parseDemographicNo(String demoNo) {
        try {
            return Integer.valueOf(demoNo);
        } catch (NumberFormatException e) {
            logger.warn("Invalid demographic_no for form lookup: {}", LogSafe.sanitize(demoNo));
            return null;
        }
    }

    private static String validateFormTable(String table) {
        String normalizedTable = StringUtils.trimToNull(table);
        if (normalizedTable == null) {
            return null;
        }
        if (!FORM_TABLE_NAME.matcher(normalizedTable).matches()) {
            if (logger.isWarnEnabled()) {
                logger.warn("Rejected invalid encounter form table name: {}", LogSafe.sanitize(normalizedTable));
            }
            return null;
        }
        // The DAO validates registry membership immediately before constructing
        // SQL. Repeating that query here adds one lookup per form on chart open.
        return normalizedTable;
    }

    private static ArrayList<PatientForm> growthForms(String patient, String formName, String jsp, boolean grouped) {
        ArrayList<PatientForm> results = new ArrayList<>();
        Integer patientNo = parseDemographicNo(patient);
        if (patientNo == null) return results;
        var dao = SpringUtils.getBean(FormGrowth0To36Dao.class);
        var versions = grouped ? dao.findGroupedHistory(patientNo) : dao.findHistory(patientNo);
        for (var version : versions) {
            PatientForm form = grouped
                    ? new PatientForm(formName, version.id(), version.patient(), version.created(), version.edited(), jsp)
                    : new PatientForm(formName, version.id(), version.patient(), version.created(), version.edited());
            form.setTable(GROWTH_FORM_TABLE);
            results.add(form);
        }
        return results;
    }



    public static PatientForm[] getPatientForms(String demoNo, String table) {
        return (getPatientFormsAsArrayList(demoNo, null, table).toArray(new PatientForm[0]));
    }

    /**
     * Records of one form in this chart, newest creation date first and highest number first within a day, as the page
     * scripts have always received them. An empty answer means that there are none.
     *
     * @param table registered relation, form id or registered name
     * @throws SecurityException when the user may not see forms of this patient
     * @throws HistoryUnavailable when they could not be read
     */
    public static PatientForm[] getPatientFormsFromLocalAndRemote(LoggedInInfo loggedInInfo, String demoNo, String table) {
        Integer demographicNo = parseDemographicNo(demoNo);
        if (demographicNo == null || StringUtils.isBlank(table)) return new PatientForm[0];
        return history().records(loggedInInfo, demographicNo, table.trim()).stream()
                .filter(record -> record.demographicNo() == demographicNo).map(PatientForm::new)
                .sorted(PatientForm.CREATED_DATE_COMPARATOR.thenComparing(form -> form.formId, Comparator.reverseOrder()))
                .toArray(PatientForm[]::new);
    }

    /** Whether {@link #getPatientFormsFromLocalAndRemote} leaves out records of this chart that the user may not see. */
    public static boolean hasWithheldForms(LoggedInInfo loggedInInfo, int demographicNo, String table) {
        return history().withheld(loggedInInfo, demographicNo, table).contains(demographicNo);
    }

    /** Answer for a page that only says whether a patient has a form. Its readers often have no access to forms. */
    public enum Completion {
        YES("msgFormCompleted"), NO("msgFormNotCompleted"), NO_ACCESS("msgFormNoAccess"), WITHHELD("msgFormWithheld"), UNREADABLE("msgFormUnreadable");

        private final String message;

        Completion(String message) {
            this.message = message;
        }

        public String messageKey() {
            return "appointment.addappointment." + message;
        }
    }

    /**
     * Whether the patient has a record of this form, under this number or an earlier one of a merged patient. What is not known is
     * never answered with no. That is also so when records exist and this user may see none of them.
     */
    public static Completion completion(LoggedInInfo loggedInInfo, String demoNo, String table) {
        Integer demographicNo = parseDemographicNo(demoNo);
        if (demographicNo == null || StringUtils.isBlank(table)) return Completion.NO;
        try {
            if (!history().records(loggedInInfo, demographicNo, table.trim()).isEmpty()) return Completion.YES;
            return history().withheld(loggedInInfo, demographicNo, table.trim()).isEmpty() ? Completion.NO : Completion.WITHHELD;
        } catch (SecurityException _) {
            return Completion.NO_ACCESS;
        } catch (HistoryUnavailable _) {
            return Completion.UNREADABLE;
        }
    }

    /**
     * Returns the saved row of a form that the {@code formId=latest} shortcut opens for this patient.
     *
     * <p>The shortcut ({@code FrmData.getShortcutFormValue}) resolves "latest" with
     * {@code ORDER BY formEdited DESC, ID DESC}. A caller that labels a link to that shortcut,
     * such as the eChart Forms module, must describe the same row. The database selects one row
     * in {@link PatientForm#SHORTCUT_LATEST_COMPARATOR} order. The creation-date order used for
     * history can disagree when forms are updated in place (issue #4678).</p>
     *
     * <p>The legacy XML {@code form} table is not covered: its shortcut filters by form name and
     * orders by {@code form_no}, while this lookup reads every XML form of the patient.</p>
     *
     * @param demoNo patient demographic number; an invalid value yields {@code null}
     * @param table registered encounter form table; an unknown or invalid name yields {@code null}
     * @return the row the latest shortcut opens, or {@code null} when the patient has none
     */
    public static PatientForm getShortcutLatestPatientForm(String demoNo, String table) {
        if ("form".equals(StringUtils.trimToNull(table))) {
            return getPatientFormsAsArrayList(demoNo, null, table).stream()
                    .min(PatientForm.SHORTCUT_LATEST_COMPARATOR)
                    .orElse(null);
        }
        String trustedTable = validateFormTable(table);
        if (trustedTable == null) {
            return null;
        }
        Integer demographicNo = parseDemographicNo(demoNo);
        if (demographicNo == null) {
            return null;
        }
        if (GROWTH_FORM_TABLE.equals(trustedTable)) {
            var version = SpringUtils.getBean(FormGrowth0To36Dao.class).findLatestEdited(demographicNo);
            return version == null ? null : new PatientForm(GROWTH_FORM_TABLE, null, version.id(),
                    version.patient(), version.created(), version.edited());
        }
        EncounterFormDao.HistoryRow row;
        try {
            row = encounterFormDao().findShortcutLatestPatientHistory(trustedTable, Integer.toString(demographicNo));
        } catch (io.github.carlos_emr.carlos.commn.dao.UnknownEncounterFormTableException _) {
            logger.warn("Rejected unregistered encounter form table: {}", LogSafe.sanitize(trustedTable));
            return null;
        }
        if (row == null) {
            return null;
        }
        PatientForm form = new PatientForm(null, row.id(), row.demographicNo(), row.created(), row.edited());
        form.setTable(trustedTable);
        return form;
    }

    public static PatientForm[] getPatientFormsFromLocalAndRemote(LoggedInInfo loggedInInfo, String demoNo, String table, Boolean sortByEdited) {
        PatientForm[] results = getPatientFormsFromLocalAndRemote(loggedInInfo, demoNo, table);

        if (sortByEdited) {
            Collections.sort(Arrays.asList(results), PatientForm.EDITED_DATE_COMPARATOR);
        }


        return (results);
    }

    /**
     * Due to backwards compatability hack, leave all the getter methods as returning String, direct field access can be used to get native types.
     */
    public static class PatientForm {

        private SimpleDateFormat dateTimeFormat = new SimpleDateFormat(EctFormData.DATETIME_FORMAT);
        private SimpleDateFormat dateFormat = new SimpleDateFormat(EctFormData.DATE_FORMAT);

        /**
         * Sorts PatientForm descending by created date. A row without a created date
         * ({@code formCreated} is nullable in every form table) sorts by its edited date instead,
         * and a row with neither ({@code formEdited} is nullable in {@code formBPMH}) sorts last
         * rather than failing the sort, and with it the chart Forms list (issue #5684). Rows that
         * have the dates compare exactly as before.
         */
        public static final Comparator<PatientForm> CREATED_DATE_COMPARATOR =
                Comparator.comparing((PatientForm form) -> form.created != null ? form.created : form.edited,
                        Comparator.nullsLast(Comparator.<Date>reverseOrder()));
        /** Uses the creation date for an unedited row and puts wholly undated rows last. */
        public static final Comparator<PatientForm> EDITED_DATE_COMPARATOR =
                Comparator.comparing((PatientForm form) -> form.edited != null ? form.edited : form.created,
                        Comparator.nullsLast(Comparator.<Date>reverseOrder()));

        /**
         * Orders rows the way {@code FrmData.getShortcutFormValue} resolves {@code formId=latest}:
         * newest {@code formEdited} first, rows without an edit time last (MySQL and H2 place
         * NULL last in a descending sort), then the highest ID first when edit times tie.
         * Timestamps compare with their full precision, as the database does.
         */
        public static final Comparator<PatientForm> SHORTCUT_LATEST_COMPARATOR =
                Comparator.comparing((PatientForm form) -> form.edited,
                                Comparator.nullsLast(Comparator.<Date>reverseOrder()))
                        .thenComparing(form -> form.formId,
                                Comparator.nullsLast(Comparator.<Integer>reverseOrder()));

        public Integer formId;
        public Integer demographicId;
        public Date created;
        public Date edited;
        public String formName;
        /** Address relative to the context path that opens the record, or explains why it cannot be opened. */
        public String jsp;
        public String table;
        /** Sentence for the clinician when the record cannot be opened, else null. */
        public String problem;

        public PatientForm(HistoryEntry entry) {
            this(entry.ref().source(), entry.label(), entry.ref().id(), entry.demographicNo(),
                    entry.created() == null ? null : java.sql.Date.valueOf(entry.created().toLocalDate()),
                    entry.edited() == null ? null : java.sql.Timestamp.valueOf(entry.edited()));
            this.jsp = entry.url();
            this.problem = entry.problem() == null ? null : entry.problem().clinical();
        }

        /** Line for forms that could not be read. It is dated now, so that it stands with the newest notes, and leads to the list of forms. */
        static PatientForm gap(HandlerProblem problem, Integer demographicId, int line) {
            PatientForm gap = new PatientForm((problem.label() == null ? "" : problem.label() + ": ") + problem.clinical(), line, demographicId, null, new Date());
            gap.jsp = "/encounter/ViewFormlist?demographic_no=" + demographicId;
            gap.problem = problem.clinical();
            return gap;
        }

        /** This is not a saved form. It says that some could not be read. */
        public boolean isGap() {
            return formId != null && formId < 0;
        }

        // Constructor
        public PatientForm(String table, String formName, Integer formId, Integer demographicId) {
            this.table = table;
            this.formName = formName;
            this.formId = formId;
            this.demographicId = demographicId;
        }

        // Constructor
        public PatientForm(String formName, Integer formId, Integer demographicId, Date created, Date edited) {
            this.formName = formName;
            this.formId = formId;
            this.demographicId = demographicId;
            this.created = created;
            this.edited = edited;
        }

        // Constructor
        public PatientForm(String table, String formName, Integer formId, Integer demographicId, Date created, Date edited) {
            this.table = table;
            this.formName = formName;
            this.formId = formId;
            this.demographicId = demographicId;
            this.created = created;
            this.edited = edited;
        }

        // Constructor
        public PatientForm(String formName, Integer formId, Integer demographicId, Date created, Date edited, String jsp) {
            this.formName = formName;
            this.formId = formId;
            this.demographicId = demographicId;
            this.created = created;
            this.edited = edited;

            if (jsp.indexOf("/") != -1) {
                jsp = jsp.substring(jsp.indexOf("/"));
            }
            this.jsp = jsp + String.valueOf(demographicId) + "&formId=" + String.valueOf(formId);
        }

        public String getFormId() {
            return formId.toString();
        }

        public String getDemoNo() {
            return demographicId.toString();
        }

        public String getCreated() {
            if (created == null) {
                return null;
            }
            return dateFormat.format(created);
        }

        public String getEdited() {
            return edited == null ? null : dateTimeFormat.format(edited);
        }

        public String getFormName() {
            return formName;
        }

        public void setFormName(String formName) {
            this.formName = formName;
        }

        /**
         * Get the database table name where this PatientForm is stored.
         * This table name can be used to fetch the form data.
         */
        public String getTable() {
            return table;
        }

        /**
         * Set the database table name where this PatientForm is stored.
         */
        public void setTable(String table) {
            this.table = table;
        }

    }
}
