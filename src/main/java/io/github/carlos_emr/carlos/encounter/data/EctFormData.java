/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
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

    public static ArrayList<PatientForm> getGroupedPatientFormsFromAllTables(Integer demographicId) {
        // grab all of the forms
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao().findAll();
        Collections.sort(encounterForms, EncounterForm.BC_FIRST_COMPARATOR);

        // grab patient forms for all the above form types grouped by date of edit
        ArrayList<PatientForm> allResults = new ArrayList<PatientForm>();
        for (EncounterForm encounterForm : encounterForms) {
            if (isRemovedCaisiForm(encounterForm.getFormName())) {
                continue;
            }

            String table = StringUtils.trimToNull(encounterForm.getFormTable());
            if (table != null) {
                allResults.addAll(getGroupedPatientFormsAsArrayList(demographicId.toString(), encounterForm.getFormName(), table, encounterForm.getFormValue()));
            }
        }

        return (allResults);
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

    public static ArrayList<PatientForm> getAllPatientFormsFromAllTables(Integer demographicId) {
        // grab all of the forms
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> encounterForms = encounterFormDao().findAll();
        Collections.sort(encounterForms, EncounterForm.BC_FIRST_COMPARATOR);

        // grab all patient forms for all the above form types
        ArrayList<PatientForm> allResults = new ArrayList<PatientForm>();
        for (EncounterForm encounterForm : encounterForms) {
            if (isRemovedCaisiForm(encounterForm.getFormName())) {
                continue;
            }

            String table = StringUtils.trimToNull(encounterForm.getFormTable());
            if (table != null) {
                allResults.addAll(getPatientFormsAsArrayList(demographicId.toString(), encounterForm.getFormName(), table));
            }
        }

        return (allResults);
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

    public static PatientForm[] getPatientFormsFromLocalAndRemote(LoggedInInfo loggedInInfo, String demoNo, String table) {
        ArrayList<PatientForm> results = getPatientFormsAsArrayList(demoNo, null, table);

        Collections.sort(results, PatientForm.CREATED_DATE_COMPARATOR);

        return (results.toArray(new PatientForm[0]));
    }

    /**
     * Returns the saved row of a form that the {@code formId=latest} shortcut opens for this patient.
     *
     * <p>The shortcut ({@code FrmData.getShortcutFormValue}) resolves "latest" with
     * {@code ORDER BY formEdited DESC, ID DESC}. A caller that labels a link to that shortcut,
     * such as the eChart Forms module, must describe the same row, so it selects with
     * {@link PatientForm#SHORTCUT_LATEST_COMPARATOR} rather than the creation-date order of
     * {@link #getPatientFormsFromLocalAndRemote(LoggedInInfo, String, String)}. The two orders
     * disagree for forms whose rows are updated in place (issue #4678).</p>
     *
     * <p>The legacy XML {@code form} table is not covered: its shortcut filters by form name and
     * orders by {@code form_no}, while this lookup reads every XML form of the patient.</p>
     *
     * @param demoNo patient demographic number; an invalid value yields {@code null}
     * @param table registered encounter form table; an unknown or invalid name yields {@code null}
     * @return the row the latest shortcut opens, or {@code null} when the patient has none
     */
    public static PatientForm getShortcutLatestPatientForm(String demoNo, String table) {
        return getPatientFormsAsArrayList(demoNo, null, table).stream()
                .min(PatientForm.SHORTCUT_LATEST_COMPARATOR)
                .orElse(null);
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
         * Newest first, rows with no date last. Compares epoch milliseconds so that a
         * {@code java.sql.Timestamp} and a plain {@code Date} order symmetrically.
         */
        private static final Comparator<Long> NEWEST_FIRST_UNDATED_LAST =
                Comparator.nullsLast(Comparator.<Long>reverseOrder());

        /** Highest ID first, the deterministic tie-break once two rows carry the same effective date. */
        private static final Comparator<Integer> HIGHEST_ID_FIRST =
                Comparator.nullsLast(Comparator.<Integer>reverseOrder());

        /**
         * Sorts PatientForm newest first by creation date, using the edit date for a row that has no
         * creation date. Rows with neither date sort last, then the highest ID first.
         *
         * <p>{@code formCreated} is nullable in every form table and {@code formEdited} in several, so a
         * row may carry either date, both or neither (issue #5994). The key is derived from one row at
         * a time, which keeps this a consistent total order; the earlier pairwise version compared one
         * row's created date with the other's edited date, which is not transitive.</p>
         */
        public static final Comparator<PatientForm> CREATED_DATE_COMPARATOR =
                Comparator.comparing((PatientForm form) -> epochMillis(form.created, form.edited),
                                NEWEST_FIRST_UNDATED_LAST)
                        .thenComparing(form -> form.formId, HIGHEST_ID_FIRST);

        /**
         * Sorts PatientForm newest first by edit date, using the creation date for a row that was
         * never edited. Rows with neither date sort last, then the highest ID first.
         *
         * <p>Used by {@code EmailNoteUtil} to list a sent email's form attachments after the message has
         * been accepted, so it must never throw on a row with a missing date (issue #5994). See
         * {@link #CREATED_DATE_COMPARATOR} for why the key is per row.</p>
         */
        public static final Comparator<PatientForm> EDITED_DATE_COMPARATOR =
                Comparator.comparing((PatientForm form) -> epochMillis(form.edited, form.created),
                                NEWEST_FIRST_UNDATED_LAST)
                        .thenComparing(form -> form.formId, HIGHEST_ID_FIRST);

        /** The time of {@code preferred}, else of {@code fallback}, else {@code null} when the row has neither. */
        private static Long epochMillis(Date preferred, Date fallback) {
            Date effective = preferred != null ? preferred : fallback;
            return effective == null ? null : effective.getTime();
        }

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
        public String jsp;
        public String table;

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
