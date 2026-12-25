/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import java.util.Objects;

import jakarta.persistence.*;
import java.io.Serializable;

@Entity
@Table(name = "property")
public class UserProperty extends AbstractModel<Integer> implements Serializable {

    public static final String STALE_NOTEDATE = "cme_note_date";
    public static final String STALE_FORMAT = "cme_note_format";
    public static final String ONTARIO_MD_USERNAME = "ontario_md_username";
    public static final String ONTARIO_MD_PASSWORD = "ontario_md_password";
    public static final String CONSULTATION_TIME_PERIOD_WARNING = "consultation_time_period_warning";
    public static final String CONSULTATION_TEAM_WARNING = "consultation_team_warning";
    public static final String WORKLOAD_MANAGEMENT = "workload_management";
    public static final String CONSULTATION_REQ_PASTE_FMT = "consultation_req_paste_fmt";
    public static final String CONSULTATION_LETTERHEADNAME_DEFAULT = "consultation_letterheadname_default";
    public static final String RX_PAGE_SIZE = "rx_page_size";
    public static final String RX_DEFAULT_QUANTITY = "rx_default_quantity";
    public static final String RX_PROFILE_VIEW = "rx_profile_view";
    public static final String DMFLOW_SHEET_VIEW = "DMFlowsheet_view";
    public static final String DOC_DEFAULT_QUEUE = "doc_default_queue";
    public static final String HC_TYPE = "HC_Type";
    public static final String DEFAULT_SEX = "default_sex";
    public static final String DEFAULT_REF_PRACTITIONER= "default_ref_prac";
    public static final String EFORM_REFER_FAX = "eform_refer_fax";
    public static final String EFORM_FAVOURITE_GROUP = "favourite_eform_group";
    public static final String RX_SHOW_PATIENT_DOB = "rx_show_patient_dob";
    public static final String PATIENT_NAME_LENGTH = "patient_name_length";

    public static final String OFFICIAL_FIRST_NAME = "official_first_name";
    public static final String OFFICIAL_SECOND_NAME = "official_second_name";
    public static final String OFFICIAL_LAST_NAME = "official_last_name";
    public static final String LAB_MACRO_JSON = "labMacroJSON";

    //added to user properties with new interface
    public static final String FAX = "fax";
    public static final String SIGNATURE = "signature";
    public static final String PROVIDER_CONSULT_SIGNATURE = "provider_consult_signature";
    /** Filename prefix for provider stamp signature images: {@code consult_sig_<providerNo>.png} */
    public static final String CONSULT_SIGNATURE_PREFIX = "consult_sig_";
    public static final String COLOUR = "colour";
    public static final String SEX = "sex";
    public static final String SCHEDULE_START_HOUR = "schedule.start_hour";
    public static final String SCHEDULE_END_HOUR = "schedule.end_hour";
    public static final String SCHEDULE_PERIOD = "schedule.period";
    public static final String MYGROUP_NO = "mygroup_no";
    public static final String NEW_CME = "new_cme";
    public static final String ENCOUNTER_FORM_LENGTH = "encounter.form_length";
    public static final String ENCOUNTER_FORM_NAME = "encounter.form_name";
    public static final String EFORM_NAME = "encounter.eform_name";
    public static final String RX_SHOW_QR_CODE = "rx_show_qr_code";
    public static final String NEW_TICKLER_WARNING_WINDOW = "new_tickler_warning_window";
    public static final String CAISI_DEFAULT_PMM = "caisi.default_pmm";
    public static final String CAISI_PREV_BILLING = "caisi.prev_billing";
    public static final String DEFAULT_BILLING_FORM = "default_billing_form";
    public static final String DEFAULT_REFERRAL_TYPE = "default_referral_type";
    public static final String DEFAULT_PAYEE = "default_payee";
    public static final String DEFAULT_DX_CODE = "default_dx_code";
    public static final String CPP_SINGLE_LINE = "cpp_single_line";
    public static final String LAB_ACK_COMMENT = "lab_ack_comment";

    public static final String LAB_RECALL_DELEGATE = "lab_recall_delegate";
    public static final String LAB_RECALL_MSG_SUBJECT = "lab_recall_msg_subject";
    /**
     * The name the Lab Recall Settings page stored the message subject under before issue #4720.
     * Read only as a fallback, so a subject saved before the fix keeps working; a save moves it to
     * {@link #LAB_RECALL_MSG_SUBJECT}.
     */
    public static final String LAB_RECALL_MSG_SUBJECT_LEGACY = "labRecallMsgSubject";
    public static final String LAB_RECALL_TICKLER_ASSIGNEE = "lab_recall_tickler_assignee";
    public static final String LAB_RECALL_TICKLER_PRIORITY = "lab_recall_tickler_priority";

    public static final String EDOC_BROWSER_IN_MASTER_FILE = "edoc_browser_in_master_file";
    public static final String EDOC_BROWSER_IN_DOCUMENT_REPORT = "edoc_browser_in_document_report";
    public static final String VIEW_DOCUMENT_AS = "view_document_as";
    public static final String INCOMING_DOCUMENT_DEFAULT_QUEUE = "incoming_document_default_queue";
    public static final String INCOMING_DOCUMENT_ENTRY_MODE = "incoming_document_entry_mode";
    /** Opt-in document-type folders in the eChart Documents panel; absent means a flat list. */
    public static final String ECHART_GROUP_DOCUMENTS_BY_TYPE = "echart_show_group_document_by_type";
    public static final String DISPLAY_DOCUMENT_AS = "display_document_as";
    public static final String PDF = "PDF";
    public static final String IMAGE = "Image";
    public static final String DOCUMENT_DESCRIPTION_TEMPLATE = "document_description_template";
    public static final String CLINIC = "Clinic";
    public static final String USER = "User";
    public static final String UPLOAD_DOCUMENT_DESTINATION = "upload_document_destination";
    public static final String INCOMINGDOCS = "incomingDocs";
    public static final String PENDINGDOCS = "pendingDocs";
    public static final String UPLOAD_INCOMING_DOCUMENT_FOLDER = "upload_incoming_document_folder";
    public static final String HIDE_OLD_ECHART_LINK_IN_APPT = "hide_old_echart_link_in_appointment";
    /** Provider preference key: when set to {@code "yes"}, encounters open in a browser tab instead of a popup window. */
    public static final String ENCOUNTER_OPEN_IN_TAB = "encounter_open_in_tab";
    /**
     * Provider preference key for the schedule top-menu launch mode.
     * Keep this separate from ENCOUNTER_OPEN_IN_TAB because the schedule shell
     * behavior is a navigation preference, while encounter tabs affect clinical
     * popup behavior across other screens.
     */
    public static final String SCHEDULE_NAVIGATION_MODE = "schedule_navigation_mode";
    public static final String SCHEDULE_NAVIGATION_MODE_POPUP = "popup";
    public static final String SCHEDULE_NAVIGATION_MODE_TAB = "tab";
    public static final String SCHEDULE_NAVIGATION_MODE_FOCUSED = "focused";
    public static String resolveScheduleNavigationMode(String savedMode, boolean legacyTabEnabled) {
        if (SCHEDULE_NAVIGATION_MODE_TAB.equals(savedMode)
                || SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(savedMode)
                || SCHEDULE_NAVIGATION_MODE_POPUP.equals(savedMode)) {
            return savedMode;
        }
        if (savedMode != null) {
            return SCHEDULE_NAVIGATION_MODE_POPUP;
        }
        if (legacyTabEnabled) {
            return SCHEDULE_NAVIGATION_MODE_TAB;
        }
        return SCHEDULE_NAVIGATION_MODE_FOCUSED;
    }

    public static final String DEFAULT_PRINTER_PDF_LABEL = "default_printer_pdf_label";
    public static final String DEFAULT_PRINTER_PDF_ENVELOPE = "default_printer_pdf_envelope";
    public static final String DEFAULT_PRINTER_APPOINTMENT_RECEIPT = "default_printer_appointment_receipt";
    public static final String DEFAULT_PRINTER_PDF_ADDRESS_LABEL = "default_printer_pdf_address_label";
    public static final String DEFAULT_PRINTER_PDF_CHART_LABEL = "default_printer_pdf_chart_label";
    public static final String DEFAULT_PRINTER_CLIENT_LAB_LABEL = "default_printer_client_lab_label";
    public static final String DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT = "default_printer_pdf_label_silent_print";
    public static final String DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT = "default_printer_pdf_envelope_silent_print";
    public static final String DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT = "default_printer_appointment_receipt_silent_print";
    public static final String DEFAULT_PRINTER_PDF_ADDRESS_LABEL_SILENT_PRINT = "default_printer_pdf_address_label_silent_print";
    public static final String DEFAULT_PRINTER_PDF_CHART_LABEL_SILENT_PRINT = "default_printer_pdf_chart_label_silent_print";
    public static final String DEFAULT_PRINTER_CLIENT_LAB_LABEL_SILENT_PRINT = "default_printer_client_lab_label_silent_print";

    public static final String STUDENT_PARTICIPATION_CONSENT = "student_participation_consent";
    public static final String PROVIDER_FOR_TICKLER_WARNING = "provider_for_tickler_warning";

    public static final String MCEDT_ACCOUNT_PASSWORD = "mcedt_account_password";
    public static final String MCEDT_PASSWORD_PREFIX = "{MCEDT:1}";
    public static final String TICKLER_EMAIL_PROVIDER = "tickler_email_provider";

    public static final String DASHBOARD_SHARE = "dashboard_share";

    public static final String CODE_TO_ADD_PATIENTDX = "code_to_add_patientDx";
    public static final String CODE_TO_MATCH_PATIENTDX = "code_to_match_patientDx";

    public static final String PREVENTION_SSO_WARNING = "prevention_sso_warning";
    public static final String PREVENTION_ISPA_WARNING = "prevention_ispa_warning";
    public static final String PREVENTION_NON_ISPA_WARNING = "prevention_non_ispa_warning";

    public static final String TICKLER_TASK_ASSIGNEE = "tickler_task_assignee";

    public static final String EMAIL_COMMUNICATION = "email_communication";

    public static final String SCHEDULE_WEEK_VIEW_WEEKENDS = "schedule.week_view_weekends";

    /**
     * Provider preference key (Preferences &gt; Schedule, #7452): {@code "true"} opens the schedule in
     * the Schedule Workspace ({@code /schedule/workspace}) instead of the legacy day and month pages,
     * {@code "false"} keeps the legacy pages. With no saved value the clinic default
     * ({@code SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled}) applies,
     * and that is off unless an administrator turned it on.
     */
    public static final String SCHEDULE_WORKSPACE_ENABLED = "schedule_open_workspace";

    /**
     * Provider preference key (Preferences &gt; Schedule, #7452): {@code "false"} lets the Schedule
     * Workspace move a billed appointment, or move one to another provider, without asking first.
     * Any other value, including none, asks.
     */
    public static final String SCHEDULE_CONFIRM_RISKY_DRAG = "schedule_confirm_risky_drag";


    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    @Access(AccessType.FIELD)
    private String name;
    @Access(AccessType.FIELD)
    private String value;
    @Column(name = "provider_no")
    private String providerNo;
    @Transient
    private String[] valueArray;
    @Transient
    private boolean checked;

    public boolean isChecked() {

        return this.checked;
    }

    public void setChecked(boolean checked) {

        this.checked = checked;
    }

    public String[] getValueArray() {
        return this.valueArray;
    }

    public void setValueArray(String[] va) {
        this.valueArray = va;
    }

    public String getProviderNo() {
        return this.providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getValue() {
        return PhoneColumn.shownKeyValue("property", name, value);
    }

    public void setValue(String value) {
        assign(name, value);
    }

    /** The physical value, including the original spelling for a non-contact key. */
    public String storedValue() { return value; }

    /** The number under this key, or empty for extensions, settings and free text. */
    public PhoneNumber valueAsNumber() {
        return PhoneColumn.numberForKey("property", name, value);
    }

    /** Names as a form shows them. Duplicate contact keys use their lowest physical row id, even for NULL. */
    public static Map<String, String> displayedValues(List<UserProperty> properties) {
        var values = new HashMap<String, String>();
        var contactIds = new HashMap<String, Integer>();
        for (UserProperty row : properties) {
            String key = row.getName();
            if (PhoneFields.isContactKey("property", key)) {
                int id = row.getId() == null ? Integer.MAX_VALUE : row.getId();
                Integer lowest = contactIds.get(key);
                if (lowest != null && lowest <= id) continue;
                contactIds.put(key, id);
            }
            values.put(key, row.getValue());
        }
        return values;
    }

    private void assign(String name, String typed) {
        String current = Objects.equals(this.name, name) ? this.value : null;
        this.name = name;
        this.value = PhoneColumn.assignKeyValue("property", name, current, typed);
    }

    public String getName() {
        return this.name;
    }

    public void setName(String name) {
        assign(name, value);
    }

    public Integer getId() {
        return this.id;
    }

    public void setId(Integer id) {
        this.id = id;
    }


    /**
     * Creates a new instance of UserProperty
     */
    public UserProperty() {
        assign(null, null);
    }

    /**
     * Returns a detached copy of {@code source} copying raw backing fields directly (without
     * re-normalizing phone values), or {@code null} when {@code source} is {@code null}.
     *
     * @param source UserProperty entity to copy, may be {@code null}
     * @return UserProperty detached copy, or {@code null}
     */
    public static UserProperty copyOf(UserProperty source) {
        if (source == null) {
            return null;
        }
        UserProperty copy = new UserProperty();
        copy.id = source.id;
        copy.name = source.name;
        copy.value = source.value;
        copy.providerNo = source.providerNo;
        copy.valueArray = source.valueArray == null ? null : source.valueArray.clone();
        copy.checked = source.checked;
        return copy;
    }

}
