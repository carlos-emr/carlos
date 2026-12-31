/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dto.CdsExportRawCellDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportRawKeyRowDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FlushModeType;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Mechanical projections for finite patient-owned source tables. Each DAO supplies its own
 * compile-time plan; no client SQL, identifier or generic cross-entity query is accepted.
 * Character/date/integer values use exact SQL binary casts. Prescription FLOAT columns
 * additionally require the owning DAO's server-binary read; SQL display alone is insufficient.
 * Binary and session-dependent timestamp mappings still require their own reviewed codecs; the
 * reviewer TIMESTAMP columns are captured as instants ({@link Plan#instant}).
 */
public final class CdsExportPatientTableReadSupport {
    public enum Plan {
        HRM_REPORT_LINKS(
                "HRMDocumentToDemographic",
                "id",
                "demographicNo",
                List.of("cds_patient_key", "demographicNo", "hrmDocumentId", "id", "timeAssigned")),
        /**
         * Hospital Report Manager reports linked to the patient: every report an
         * {@code HRMDocumentToDemographic} row of the patient names, exactly as the inbox scope
         * calls such a report linked ({@code CdsExportIndirectPatientScopeReadSupport.owned}).
         * A report linked to two charts belongs to both.
         */
        HRM_REPORTS(
                "HRMDocument",
                "id",
                null,
                List.of(
                        "className",
                        "description",
                        "dob",
                        "formattedName",
                        "gender",
                        "hcn",
                        "hrmCategoryId",
                        "id",
                        "independent",
                        "numDuplicatesReceived",
                        "parentReport",
                        "recipientId",
                        "recipientName",
                        "recipientProviderNo",
                        "reportDate",
                        "reportFile",
                        "reportHash",
                        "reportLessDemographicInfoHash",
                        "reportLessTransactionInfoHash",
                        "reportStatus",
                        "reportType",
                        "sourceFacility",
                        "sourceFacilityReportNo",
                        "subClassName",
                        "timeReceived",
                        "unmatchedProviders")),
        /** The stored message file of each of those reports, which the file capture opens. */
        HRM_REPORT_FILES("HRMDocument", "id", null, List.of("id", "reportFile")),
        /** Comments written on the patient's HRM reports, deleted ones included. */
        HRM_REPORT_COMMENTS(
                "HRMDocumentComment",
                "id",
                null,
                List.of("comment", "commentTime", "deleted", "hrmDocumentId", "id", "providerNo")),
        /** The accompanying subclasses CARLOS copied from each report's OBR content. */
        HRM_REPORT_SUBCLASSES(
                "HRMDocumentSubClass",
                "id",
                null,
                List.of(
                        "hrmDocumentId",
                        "id",
                        "isActive",
                        "sendingFacilityId",
                        "subClass",
                        "subClassDateTime",
                        "subClassDescription",
                        "subClassMnemonic")),
        /** The providers each report was routed to, with their sign-offs. */
        HRM_REPORT_ROUTES(
                "HRMDocumentToProvider",
                "id",
                null,
                List.of(
                        "filed",
                        "hrmDocumentId",
                        "id",
                        "mrpDemographicNo",
                        "providerNo",
                        "signedOff",
                        "signedOffTimestamp",
                        "viewed")),
        DOCUMENTS(
                "document",
                "document_no",
                null,
                List.of(
                        "abnormal",
                        "appointment_no",
                        "cds_content_precision",
                        "contentdatetime",
                        "contenttype",
                        "docClass",
                        "docSubClass",
                        "doccreator",
                        "docdesc",
                        "docfilename",
                        "doctype",
                        "document_no",
                        "docxml",
                        "number_of_pages",
                        "observationdate",
                        "program_id",
                        "public1",
                        "receivedDate",
                        "report_media",
                        "responsible",
                        "restrictToProgram",
                        "reviewdatetime",
                        "reviewer",
                        "sent_date_time",
                        "source",
                        "sourceFacility",
                        "status",
                        "updatedatetime")),
        DOCUMENT_LINKS(
                "ctl_document",
                "document_no",
                null,
                List.of("document_no", "module", "module_id", "status")),
        /**
         * The documents whose stored file the chart shows, and so the only files capture reads
         * (CdsExportDocumentRepresentation.FILE): any status but D, no stored HTML in docxml
         * (an imported eConsult keeps only a digest there), and a patient link that is not deleted.
         * Soft-deleted documents, deleted links and Add HTML/Add Link documents (content in docxml,
         * no file) are never opened.
         */
        DOCUMENT_FILES("document", "document_no", null, List.of("docfilename", "document_no")),
        MEASUREMENTS_CURRENT(
                "measurements",
                "id",
                "demographicNo",
                List.of(
                        "appointmentNo",
                        "comments",
                        "dataField",
                        "dateEntered",
                        "dateObserved",
                        "demographicNo",
                        "id",
                        "measuringInstruction",
                        "providerNo",
                        "type")),
        MEASUREMENTS_EXT(
                "measurementsExt", "id", null, List.of("id", "keyval", "measurement_id", "val")),
        MEASUREMENTS_DELETED(
                "measurementsDeleted",
                "id",
                "demographicNo",
                List.of(
                        "comments",
                        "dataField",
                        "dateDeleted",
                        "dateEntered",
                        "dateObserved",
                        "demographicNo",
                        "id",
                        "measuringInstruction",
                        "originalId",
                        "providerNo",
                        "type")),
        MEASUREMENT_TYPES(
                "measurementType",
                "id",
                null,
                List.of(
                        "createDate",
                        "id",
                        "measuringInstruction",
                        "type",
                        "typeDescription",
                        "typeDisplayName",
                        "validation")),
        LABORATORY_RESULTS(
                "cds_laboratory_result",
                "id",
                "demographicNo",
                List.of(
                        "abnormalFlag",
                        "accessionNumber",
                        "collectionDate",
                        "collectionPrecision",
                        "demographicNo",
                        "highLimit",
                        "id",
                        "importedBy",
                        "informationFromLab",
                        "laboratoryName",
                        "lowLimit",
                        "nativeLabNo",
                        "notesFromLab",
                        "physiciansNotes",
                        "referenceRange",
                        "reportedTestName",
                        "requisitionDate",
                        "requisitionPrecision",
                        "resultStatus",
                        "resultValue",
                        "runId",
                        "sourceBlocked",
                        "sourcePath",
                        "testCode",
                        "testName",
                        "unitOfMeasure")),
        LABORATORY_MESSAGES(
                "hl7TextMessage",
                "lab_id",
                null,
                List.of(
                        "created",
                        "fileUploadCheck_id",
                        "lab_id",
                        "message",
                        "serviceName",
                        "type")),
        LABORATORY_INFORMATION(
                "hl7TextInfo",
                "id",
                null,
                List.of(
                        "accessionNum",
                        "discipline",
                        "filler_order_num",
                        "final_result_count",
                        "first_name",
                        "health_no",
                        "id",
                        "lab_no",
                        "label",
                        "last_name",
                        "obr_date",
                        "priority",
                        "report_status",
                        "requesting_client",
                        "result_status",
                        "sending_facility",
                        "sex")),
        LABORATORY_ROUTING(
                "patientLabRouting",
                "id",
                "demographic_no",
                List.of("created", "dateModified", "demographic_no", "id", "lab_no", "lab_type")),
        /**
         * Inbox routes of the patient's HL7 reports: the provider each report was routed to, the
         * provider's status (new, filed, removed, acknowledged), its time and comment. Scoped as
         * the indirect presence scope scopes them: a {@code patientLabRouting} row of the same
         * lab number and exactly the same type, here HL7, owned by the patient. Every status is
         * captured; the laboratory mapper decides which route is a review.
         */
        LABORATORY_REVIEWERS(
                "providerLabRouting",
                "id",
                null,
                List.of(
                        "comment",
                        "id",
                        "lab_no",
                        "lab_type",
                        "mrpDemographicNo",
                        "provider_no",
                        "status",
                        "timestamp")),
        /**
         * Inbox routes of the patient's documents ({@code lab_type} DOC): the providers a document
         * was routed to for review, their status, time and comment. A document's chart is its
         * {@code ctl_document} link, exactly as {@link #DOCUMENTS} scopes the documents, not its
         * {@code patientLabRouting} DOC row, which a reassigned document keeps.
         */
        DOCUMENT_ROUTES(
                "providerLabRouting",
                "id",
                null,
                List.of(
                        "comment",
                        "id",
                        "lab_no",
                        "lab_type",
                        "mrpDemographicNo",
                        "provider_no",
                        "status",
                        "timestamp")),
        /** Review records of the patient's documents, as {@link #DOCUMENTS} scopes the documents. */
        DOCUMENT_REVIEWS(
                "document_review",
                "id",
                null,
                List.of("date_reviewed", "document_no", "id", "provider_no")),
        /**
         * Additional reviewers of the patient's documents ({@code AddEditDocumentController}: the
         * first review is {@code document.reviewer}, each later one a row here).
         */
        DOCUMENT_EXTRA_REVIEWERS(
                "DocumentExtraReviewer",
                "id",
                null,
                List.of("documentNo", "id", "reviewDateTime", "reviewerProviderNo")),
        CASE_ISSUES(
                "casemgmt_issue",
                "id",
                "demographic_no",
                List.of(
                        "acute",
                        "certain",
                        "demographic_no",
                        "id",
                        "issue_id",
                        "major",
                        "program_id",
                        "resolved",
                        "type",
                        "update_date")),
        ISSUE_CATALOGUE(
                "issue",
                "issue_id",
                null,
                List.of(
                        "code",
                        "description",
                        "issue_id",
                        "priority",
                        "role",
                        "sortOrderId",
                        "type",
                        "update_date")),
        /**
         * The patient's Disease Registry entries, in every status. Deleted ('D') entries stay
         * captured so the exporter can account for them field by field instead of skipping them.
         */
        DISEASE_REGISTRY(
                "dxresearch",
                "dxresearch_no",
                "demographic_no",
                List.of(
                        "association",
                        "coding_system",
                        "demographic_no",
                        "dxresearch_code",
                        "dxresearch_no",
                        "providerNo",
                        "start_date",
                        "status",
                        "update_date")),
        /**
         * Date-precision rows (partial_date table 3) of this patient's Disease Registry entries.
         * The registry's start date is shown at the stored year or year-month precision.
         */
        DISEASE_REGISTRY_PRECISION(
                "partial_date",
                "id",
                null,
                List.of("field_name", "format", "id", "table_id", "table_name")),
        /** The patient's coded episodes (pregnancies and other episodes), in every status. */
        EPISODES(
                "Episode",
                "id",
                "demographicNo",
                List.of(
                        "code",
                        "codingSystem",
                        "demographicNo",
                        "description",
                        "endDate",
                        "id",
                        "lastUpdateTime",
                        "lastUpdateUser",
                        "notes",
                        "startDate",
                        "status")),
        CASE_NOTE_ISSUE_LINK("casemgmt_issue_notes", "note_id", null, List.of("id", "note_id")),
        CASE_NOTE_EXT(
                "casemgmt_note_ext",
                "id",
                null,
                List.of("date_value", "id", "key_val", "note_id", "value")),
        /**
         * The records a note is attached to (casemgmt_note_link: a document, prescription, eForm,
         * tickler, e-mail, another note, ...), owned by the chart of the note that carries them.
         * Every row of every revision is kept, whatever record type it names.
         */
        CASE_NOTE_LINK(
                "casemgmt_note_link",
                "id",
                null,
                List.of("id", "note_id", "other_id", "table_id", "table_name")),
        CASE_NOTES(
                "casemgmt_note",
                "note_id",
                "demographic_no",
                List.of(
                        "appointmentNo",
                        "archived",
                        "billing_code",
                        "demographic_no",
                        "encounter_type",
                        "history",
                        "hourOfEncTransportationTime",
                        "hourOfEncounterTime",
                        "include_issue_innote",
                        "locked",
                        "minuteOfEncTransportationTime",
                        "minuteOfEncounterTime",
                        "note",
                        "note_id",
                        "observation_date",
                        "password",
                        "position",
                        "program_no",
                        "provider_no",
                        "reporter_caisi_role",
                        "reporter_program_team",
                        "signed",
                        "signing_provider_no",
                        "update_date",
                        "uuid")),
        PREVENTIONS_FULL(
                "preventions",
                "id",
                null,
                List.of(
                        "creation_date",
                        "creator",
                        "deleted",
                        "demographic_no",
                        "id",
                        "lastUpdateDate",
                        "never",
                        "next_date",
                        "prevention_date",
                        "prevention_type",
                        "programNo",
                        "provider_name",
                        "provider_no",
                        "refused",
                        "restrictToProgram",
                        "snomedId")),
        PREVENTIONS_EXT(
                "preventionsExt", "id", null, List.of("id", "keyval", "prevention_id", "val")),
        PREVENTION_PRECISION(
                "partial_date",
                "id",
                null,
                List.of("field_name", "format", "id", "table_id", "table_name")),
        PREVENTION_SCOPE(
                "preventions",
                "id",
                "demographic_no",
                List.of(
                        "demographic_no",
                        "id",
                        "prevention_type",
                        "programNo",
                        "restrictToProgram",
                        "snomedId")),
        CVC_IMMUNIZATION(
                "CVCImmunization",
                "id",
                null,
                List.of(
                        "displayName",
                        "generic",
                        "id",
                        "ispa",
                        "parentConceptId",
                        "picklistName",
                        "prevalence",
                        "snomedConceptId",
                        "versionId")),
        CVC_MAPPING(
                "CVCMapping", "id", null, List.of("cvcSnomedId", "id", "oscarName", "preferCVC")),
        PUBLIC_PROVIDERS(
                "provider",
                "provider_no",
                null,
                List.of(
                        "first_name",
                        "last_name",
                        "ohip_no",
                        "practitionerNo",
                        "practitionerNoType",
                        "provider_no")),
        DEMOGRAPHIC_MERGES(
                "demographic_merged",
                "id",
                null,
                List.of(
                        "deleted",
                        "demographic_no",
                        "id",
                        "lastUpdateDate",
                        "lastUpdateUser",
                        "merged_to")),
        DEMOGRAPHIC_ARCHIVE(
                "demographicArchive",
                "id",
                "demographic_no",
                List.of(
                        "address",
                        "alias",
                        "anonymous",
                        "chart_no",
                        "children",
                        "citizenship",
                        "city",
                        "country_of_origin",
                        "date_joined",
                        "date_of_birth",
                        "demographic_no",
                        "eff_date",
                        "email",
                        "end_date",
                        "family_doctor",
                        "first_name",
                        "gender",
                        "genderId",
                        "hc_renew_date",
                        "hc_type",
                        "hin",
                        "id",
                        "lastUpdateDate",
                        "lastUpdateUser",
                        "last_name",
                        "middleNames",
                        "month_of_birth",
                        "myOscarUserName",
                        "newsletter",
                        "official_lang",
                        "patient_status",
                        "patient_status_date",
                        "pcn_indicator",
                        "phone",
                        "phone2",
                        "postal",
                        "pref_name",
                        "previousAddress",
                        "pronoun",
                        "pronounId",
                        "provider_no",
                        "province",
                        "residentialAddress",
                        "residentialCity",
                        "residentialPostal",
                        "residentialProvince",
                        "roster_date",
                        "roster_enrolled_to",
                        "roster_status",
                        "roster_termination_date",
                        "roster_termination_reason",
                        "sex",
                        "sin",
                        "sourceOfIncome",
                        "spoken_lang",
                        "title",
                        "ver",
                        "year_of_birth")),
        APPOINTMENT_ARCHIVE(
                "appointmentArchive",
                "id",
                "demographic_no",
                List.of(
                        "appointment_date",
                        "appointment_no",
                        "billing",
                        "bookingSource",
                        "createdatetime",
                        "creator",
                        "creatorSecurityId",
                        "demographic_no",
                        "end_time",
                        "id",
                        "imported_status",
                        "lastupdateuser",
                        "location",
                        "name",
                        "notes",
                        "program_id",
                        "provider_no",
                        "reason",
                        "remarks",
                        "resources",
                        "start_time",
                        "status",
                        "style",
                        "type",
                        "updatedatetime",
                        "urgency")),
        APPOINTMENT_STATUSES(
                "appointment_status",
                "id",
                null,
                List.of(
                        "active",
                        "color",
                        "description",
                        "editable",
                        "icon",
                        "id",
                        "short_letter_colour",
                        "short_letters",
                        "status")),
        /**
         * Reason-list items named by this patient's current appointments. The day sheet shows the
         * label of the item in the list named {@code reasonCode} before the free-text reason, so
         * the exporter needs the label to send what CARLOS displays.
         */
        APPOINTMENT_REASON_CODES(
                "LookupListItem",
                "id",
                null,
                List.of(
                        "active",
                        "createdBy",
                        "dateCreated",
                        "displayOrder",
                        "id",
                        "label",
                        "lookupListId",
                        "value")),
        APPOINTMENTS(
                "appointment",
                "appointment_no",
                "demographic_no",
                List.of(
                        "appointment_date",
                        "appointment_no",
                        "billing",
                        "bookingSource",
                        "createdatetime",
                        "creator",
                        "creatorSecurityId",
                        "demographic_no",
                        "end_time",
                        "imported_status",
                        "lastupdateuser",
                        "location",
                        "name",
                        "notes",
                        "program_id",
                        "provider_no",
                        "reason",
                        "reasonCode",
                        "remarks",
                        "resources",
                        "start_time",
                        "status",
                        "style",
                        "type",
                        "updatedatetime",
                        "urgency")),
        PRESCRIPTIONS(
                "prescription",
                "script_no",
                "demographic_no",
                List.of(
                        "date_prescribed",
                        "date_printed",
                        "dates_reprinted",
                        "demographic_no",
                        "digital_signature_id",
                        "lastUpdateDate",
                        "provider_no",
                        "row_version",
                        "rx_comments",
                        "script_no",
                        "textView")),
        DRUGS(
                "drugs",
                "drugid",
                "demographic_no",
                List.of(
                        "ATC",
                        "BN",
                        "GCN_SEQNO",
                        "GN",
                        "archived",
                        "archived_before_lifecycle",
                        "archived_date",
                        "archived_date_before_lifecycle",
                        "archived_reason",
                        "archived_reason_before_lifecycle",
                        "cds_currentness",
                        "cds_dose_text",
                        "cds_projection_incomplete",
                        "comment",
                        "create_date",
                        "customName",
                        "custom_instructions",
                        "custom_note",
                        "demographic_contact_id",
                        "demographic_no",
                        "dispenseInternal",
                        "dispense_interval",
                        "dosage",
                        "drug_form",
                        "drugid",
                        "duration",
                        "durunit",
                        "eTreatmentType",
                        "end_date",
                        "freqcode",
                        "hide_cpp",
                        "hide_from_drug_profile",
                        "lastUpdateDate",
                        "last_refill_date",
                        "long_term",
                        "medication_components",
                        "method",
                        "non_authoritative",
                        "nosubs",
                        "outside_provider_name",
                        "outside_provider_ohip",
                        "past_med",
                        "patient_compliance",
                        "pharmacyId",
                        "pickup_datetime",
                        "position",
                        "priorRxProtocol",
                        "prn",
                        "protocol",
                        "provider_no",
                        "quantity",
                        "refill_duration",
                        "refill_quantity",
                        "regional_identifier",
                        "repeat",
                        "route",
                        "row_version",
                        "rxStatus",
                        "rx_date",
                        "script_no",
                        "short_term",
                        "special",
                        "special_instruction",
                        "start_date_unknown",
                        "takemax",
                        "takemin",
                        "unit",
                        "unitName",
                        "written_date")),
        /**
         * The indications (reasons) of the patient's prescriptions, archived ones included. A
         * reason belongs to the chart only when its own {@code demographicNo} and the owner of
         * its {@code drugId} are both the patient;
         * {@link CdsExportPatientTableReadSupport#requireLocalDrugReasonAssociations} refuses a
         * reason on which the two disagree, or whose drug is missing, before any row is read, so
         * no reason is left outside every chart's capture.
         */
        DRUG_REASONS(
                "drugReason",
                "id",
                "demographicNo",
                List.of(
                        "archivedFlag",
                        "archivedReason",
                        "code",
                        "codingSystem",
                        "comments",
                        "dateCoded",
                        "demographicNo",
                        "drugId",
                        "id",
                        "primaryReasonFlag",
                        "providerNo")),
        ALLERGIES(
                "allergies",
                "allergyid",
                "demographic_no",
                List.of(
                        "AGCCS",
                        "AGCSP",
                        "DESCRIPTION",
                        "HICL_SEQNO",
                        "HIC_SEQNO",
                        "TYPECODE",
                        "age_of_onset",
                        "allergyid",
                        "archived",
                        "atc",
                        "demographic_no",
                        "drugref_id",
                        "entry_date",
                        "lastUpdateDate",
                        "life_stage",
                        "nonDrug",
                        "onset_of_reaction",
                        "position",
                        "providerNo",
                        "reaction",
                        "reaction_type",
                        "regional_identifier",
                        "severity_of_reaction",
                        "start_date")),
        PARTIAL_DATE_ALLERGIES(
                "partial_date",
                "id",
                null,
                List.of("field_name", "format", "id", "table_id", "table_name")),
        PARTIAL_DATE_MEDICATIONS(
                "partial_date",
                "id",
                null,
                List.of("field_name", "format", "id", "table_id", "table_name")),
        PARTIAL_DATE_ALLERGIES_AND_MEDICATIONS(
                "partial_date",
                "id",
                null,
                List.of("field_name", "format", "id", "table_id", "table_name")),
        DEMOGRAPHIC_CONTACT(
                "DemographicContact",
                "id",
                "demographicNo",
                List.of(
                        "active",
                        "category",
                        "consentToContact",
                        "contactId",
                        "created",
                        "creator",
                        "deleted",
                        "demographicNo",
                        "ec",
                        "facilityId",
                        "id",
                        "mrp",
                        "note",
                        "programNo",
                        "role",
                        "sdm",
                        "type",
                        "updateDate")),
        CONTACT(
                "Contact",
                "id",
                null,
                List.of(
                        "address",
                        "address2",
                        "cellPhone",
                        "city",
                        "country",
                        "cpso",
                        "deleted",
                        "email",
                        "fax",
                        "firstName",
                        "id",
                        "lastName",
                        "note",
                        "postal",
                        "province",
                        "residencePhone",
                        "specialty",
                        "systemId",
                        "type",
                        "updateDate",
                        "workPhone",
                        "workPhoneExtension")),
        PHARMACY_LINK(
                "demographicPharmacy",
                "id",
                "demographic_no",
                List.of(
                        "addDate",
                        "consentToContact",
                        "demographic_no",
                        "id",
                        "pharmacyID",
                        "preferredOrder",
                        "status")),
        PHARMACY(
                "pharmacyInfo",
                "recordID",
                null,
                List.of(
                        "addDate",
                        "address",
                        "city",
                        "email",
                        "fax",
                        "name",
                        "notes",
                        "phone1",
                        "phone2",
                        "postalCode",
                        "province",
                        "recordID",
                        "serviceLocationIdentifier",
                        "status",
                        "uid")),
        DEMOGRAPHIC_EXT(
                "demographicExt",
                "id",
                "demographic_no",
                List.of(
                        "dashboard_single_value_key",
                        "date_time",
                        "demographic_no",
                        "hidden",
                        "id",
                        "key_val",
                        "provider_no",
                        "value")),
        DEMOGRAPHIC_CUST(
                "demographiccust",
                "demographic_no",
                "demographic_no",
                List.of("content", "cust1", "cust2", "cust3", "cust4", "demographic_no")),
        DEMOGRAPHIC_CUST_DEMOGRAPHICS(
                "demographiccust",
                "demographic_no",
                "demographic_no",
                List.of("content", "cust1", "cust2", "cust4", "demographic_no")),
        IMPORT_FIELDS(
                "cds_import_field",
                "id",
                "demographic_no",
                List.of(
                        "category",
                        "date_precision",
                        "demographic_no",
                        "id",
                        "normalized_value",
                        "occurrence",
                        "original_value",
                        "patient_key",
                        "payload_digest",
                        "payload_length",
                        "payload_location",
                        "payload_offset",
                        "run_id",
                        "source_namespace",
                        "source_path",
                        "unit_key",
                        "value_type")),
        IMPORT_FILES(
                "cds_import_file",
                "id",
                null,
                List.of(
                        "byte_length",
                        "digest",
                        "generation",
                        "id",
                        "location",
                        "location_key",
                        "run_id",
                        "state",
                        "verified_epoch")),
        IMPORT_FILE_REFERENCES(
                "cds_import_file_reference",
                "id",
                null,
                List.of("file_id", "id", "run_id", "unit_key")),
        IMPORT_UNITS(
                "cds_import_unit",
                "id",
                null,
                List.of(
                        "category",
                        "committed_at",
                        "id",
                        "lineage_key",
                        "native_baseline",
                        "ordinal",
                        "patient_key",
                        "run_id",
                        "source_digest",
                        "spool_location",
                        "state",
                        "target_digest",
                        "target_references",
                        "unit_key")),
        IMPORT_PREPARATIONS(
                "cds_import_preparation",
                "id",
                null,
                List.of(
                        "digest",
                        "id",
                        "options_digest",
                        "payload",
                        "payload_type",
                        "ruleset_digest",
                        "run_id",
                        "source_digest",
                        "unit_key")),
        IMPORT_DEPENDENCIES(
                "cds_import_dependency",
                "id",
                null,
                List.of("depends_on_unit_key", "id", "run_id", "unit_key")),
        IMPORT_PATIENTS(
                "cds_import_patient",
                "id",
                "target_demographic_no",
                List.of(
                        "copy_key",
                        "execution_digest",
                        "expected_units",
                        "held",
                        "id",
                        "lineage_key",
                        "patient_key",
                        "run_id",
                        "source_digest",
                        "source_patient_id",
                        "state",
                        "target_demographic_no")),
        IMPORT_RUNS(
                "cds_import_run",
                "id",
                null,
                List.of(
                        "cancel_requested",
                        "cleanup_state",
                        "created_at",
                        "discovered_files",
                        "discovery_complete",
                        "dry_run",
                        "execution_digest",
                        "expected_patients",
                        "expected_units",
                        "id",
                        "manifest_digest",
                        "operator",
                        "options_digest",
                        "owner_epoch",
                        "patient_xml_files",
                        "profile",
                        "provider_no",
                        "report_digest",
                        "report_generation",
                        "report_location",
                        "report_state",
                        "resume_requested",
                        "review_version",
                        "ruleset_digest",
                        "safe_error_code",
                        "snapshot_location",
                        "source_bytes",
                        "source_digest",
                        "source_namespace",
                        "state",
                        "submission_key",
                        "updated_at"));
        private final String table, key, patient;
        private final List<String> columns;

        Plan(String table, String key, String patient, List<String> columns) {
            this.table = table;
            this.key = key;
            this.patient = patient;
            this.columns = List.copyOf(columns);
        }

        public String table() {
            return table;
        }

        public List<String> columns() {
            return columns;
        }

        /**
         * A TIMESTAMP column the database renders in its session time zone. It is captured as the
         * stored instant ({@code UNIX_TIMESTAMP}, seconds since the epoch), which no session or
         * server zone changes, and the mapper places it in the clinic zone. Only the reviewer
         * times that become CDS date-times are read this way.
         */
        public boolean instant(String column) {
            return switch (this) {
                case LABORATORY_REVIEWERS, DOCUMENT_ROUTES -> "timestamp".equals(column);
                case DOCUMENT_EXTRA_REVIEWERS -> "reviewDateTime".equals(column);
                default -> false;
            };
        }

        /** The exact captured value expression of a column of alias {@code d}. */
        String value(String column) {
            return instant(column)
                    ? "CAST(UNIX_TIMESTAMP(d.`" + column + "`) AS BINARY)"
                    : "CAST(d.`" + column + "` AS BINARY)";
        }

        /** Exact original identifiers; UUID run keys and digest field/unit keys never undergo numeric coercion. */
        public boolean validRetainedKey(String value) {
            return value != null
                    && (this == IMPORT_RUNS || this == IMPORT_FILES
                            ? value.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                            : value.matches("[0-9a-f]{64}"));
        }

        /** Only explicit patient-owned native date domains may broaden the precision scope. */
        public static Plan partialDates(
                Set<io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory> categories) {
            var allergy =
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                            .ALLERGIES_AND_ADVERSE_REACTIONS;
            var medication =
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                            .MEDICATIONS_AND_TREATMENTS;
            if (categories == null
                    || categories.isEmpty()
                    || !Set.of(allergy, medication).containsAll(categories)) {
                throw new IllegalArgumentException("CDS_EXPORT_PRECISION_SCOPE_INVALID");
            }
            return categories.size() == 2
                    ? PARTIAL_DATE_ALLERGIES_AND_MEDICATIONS
                    : categories.contains(allergy)
                            ? PARTIAL_DATE_ALLERGIES
                            : PARTIAL_DATE_MEDICATIONS;
        }

        private boolean retained() {
            return switch (this) {
                case IMPORT_FILES,
                        IMPORT_FILE_REFERENCES,
                        IMPORT_FIELDS,
                        IMPORT_UNITS,
                        IMPORT_PREPARATIONS,
                        IMPORT_DEPENDENCIES,
                        IMPORT_PATIENTS,
                        IMPORT_RUNS ->
                        true;
                default -> false;
            };
        }

        /**
         * No exact lab_no extension on the observation id. A scalar count keeps the lookup a
         * dependent index probe on measurement_id; NOT EXISTS lets the optimizer materialize
         * every lab_no row of the clinic first.
         */
        private static final String NOT_LABORATORY_FILED =
                "(select count(*) from `measurementsExt` l where l.`measurement_id`=%s and"
                        + " l.`keyval`='lab_no' and CAST(l.`keyval` AS BINARY)='lab_no')=0";

        /**
         * The patient's HRM reports, as the inbox scope links them: the report id equals the
         * numeric value of a link's VARCHAR {@code hrmDocumentId} (the same CAST the scope
         * uses) and the link's indexed numeric patient key is the patient. The report must
         * exist, so a child of a missing report is never read.
         */
        private static final String HRM_PATIENT_REPORTS =
                "select h.`id` from `HRMDocument` h join `HRMDocumentToDemographic` l on"
                        + " h.`id`=CAST(l.`hrmDocumentId` AS DECIMAL(65,0)) where"
                        + " l.`cds_patient_key`=:patient";

        String patientPredicate() {
            if (this == HRM_REPORT_LINKS) return "d.`cds_patient_key`=:patient";
            // The patient key index drives the semi-join; a report linked twice is read once.
            if (this == HRM_REPORTS || this == HRM_REPORT_FILES)
                return "d.`id` in (select CAST(l.`hrmDocumentId` AS DECIMAL(65,0)) from"
                        + " `HRMDocumentToDemographic` l where l.`cds_patient_key`=:patient)";
            if (this == HRM_REPORT_COMMENTS || this == HRM_REPORT_SUBCLASSES)
                return "d.`hrmDocumentId` in (" + HRM_PATIENT_REPORTS + ")";
            // HRMDocumentToProvider.hrmDocumentId is VARCHAR, compared numerically as the
            // inbox scope compares it.
            if (this == HRM_REPORT_ROUTES)
                return "CAST(d.`hrmDocumentId` AS DECIMAL(65,0)) in (" + HRM_PATIENT_REPORTS + ")";
            if (this == DOCUMENT_LINKS)
                return "d.`module`='demographic' and d.`module_id`=:patient";
            if (this == DOCUMENTS)
                return "exists (select 1 from `ctl_document` c where c.`module`='demographic' and"
                        + " c.`module_id`=:patient and c.`document_no`=d.`document_no`)";
            // Exact byte comparisons, as CdsExportDocumentRepresentation compares the captured
            // text: a NULL link status is a live legacy link, and only an empty or NULL docxml, or
            // the digest of an eConsult import (Document.isEconsultImportMarker), leaves the file as
            // what the chart shows.
            if (this == DOCUMENT_FILES)
                return "exists (select 1 from `ctl_document` c where c.`module`='demographic' and"
                        + " c.`module_id`=:patient and c.`document_no`=d.`document_no` and"
                        + " (c.`status` is null or CAST(c.`status` AS BINARY)<>'D')) and"
                        + " CAST(d.`status` AS BINARY)<>'D' and"
                        + " (COALESCE(OCTET_LENGTH(CAST(d.`docxml` AS BINARY)),0)=0 or"
                        + " CAST(d.`docxml` AS BINARY) like '<otn-import sha256=\""
                        // Written out: the CDS maintenance guard refuses REPEAT().
                        + "_".repeat(64)
                        + "\"/>')";
            // A measurement carrying a lab_no extension is an HL7 result that
            // Hl7textResultsData.fileMeasurements indexed for flowsheets. It is a laboratory
            // result: the complete report is exported (and authorized, including sensitive
            // results) by the LaboratoryResults path, so care capture never reads its values.
            // Its own rows, its extensions and the vocabulary only it uses stay out of every
            // measurement plan; a filed result naming no report that path can export is counted
            // separately: the package ReadMe lists them (unlinkedLaboratoryReadings).
            if (this == MEASUREMENTS_CURRENT)
                return "d.`demographicNo`=:patient and " + NOT_LABORATORY_FILED.formatted("d.`id`");
            if (this == MEASUREMENTS_DELETED)
                return "d.`demographicNo`=:patient and "
                        + NOT_LABORATORY_FILED.formatted("d.`originalId`");
            // Deleting an observation (MeasurementHistoryController, a superseded HL7 version) moves the
            // measurements row to measurementsDeleted but leaves its extensions keyed by the old
            // id, so an extension belongs to the patient through either owner. The owner ids are
            // gathered once in a derived table: two OR'ed EXISTS would defeat the semi-join and
            // scan the whole extension table for every page.
            if (this == MEASUREMENTS_EXT)
                return "d.`measurement_id` in (select o.`k` from (select m.`id` k from"
                        + " `measurements` m where m.`demographicNo`=:patient and "
                        + NOT_LABORATORY_FILED.formatted("m.`id`")
                        + " union all select x.`originalId` from `measurementsDeleted` x where"
                        + " x.`demographicNo`=:patient and "
                        + NOT_LABORATORY_FILED.formatted("x.`originalId`")
                        + ") o)";
            if (this == MEASUREMENT_TYPES)
                return "exists (select 1 from `measurements` m where m.`demographicNo`=:patient and"
                        + " CAST(m.`type` AS BINARY)=CAST(d.`type` AS BINARY) and"
                        + " CAST(m.`measuringInstruction` AS"
                        + " BINARY)=CAST(d.`measuringInstruction` AS BINARY) and "
                        + NOT_LABORATORY_FILED.formatted("m.`id`")
                        + ")";
            if (this == LABORATORY_ROUTING)
                return "d.`demographic_no`=:patient and d.`lab_type`='HL7'";
            // The collation comparisons let the type and patient indexes drive the semi-join;
            // the byte comparisons keep a type spelled differently out, as the presence scope
            // does (CdsExportIndirectPatientScopeReadSupport).
            if (this == DOCUMENT_ROUTES)
                return "d.`lab_type`='DOC' and CAST(d.`lab_type` AS BINARY)=CAST('DOC' AS BINARY)"
                        + " and d.`lab_no` in (select c.`document_no` from `ctl_document` c where"
                        + " c.`module`='demographic' and c.`module_id`=:patient)";
            if (this == DOCUMENT_REVIEWS)
                return "d.`document_no` in (select c.`document_no` from `ctl_document` c where"
                        + " c.`module`='demographic' and c.`module_id`=:patient)";
            if (this == DOCUMENT_EXTRA_REVIEWERS)
                return "d.`documentNo` in (select c.`document_no` from `ctl_document` c where"
                        + " c.`module`='demographic' and c.`module_id`=:patient)";
            if (this == LABORATORY_REVIEWERS)
                return "d.`lab_type`='HL7' and CAST(d.`lab_type` AS BINARY)=CAST('HL7' AS BINARY)"
                        + " and d.`lab_no` in (select r.`lab_no` from `patientLabRouting` r where"
                        + " r.`demographic_no`=:patient and r.`lab_type`='HL7' and"
                        + " CAST(r.`lab_type` AS BINARY)=CAST('HL7' AS BINARY))";
            if (this == LABORATORY_MESSAGES || this == LABORATORY_INFORMATION) {
                String lab = this == LABORATORY_MESSAGES ? "d.`lab_id`" : "d.`lab_no`";
                return "(exists (select 1 from `patientLabRouting` r where r.`lab_type`='HL7' and"
                        + " r.`demographic_no`=:patient and r.`lab_no`="
                        + lab
                        + ") or exists (select 1 from `cds_laboratory_result` l where"
                        + " l.`demographicNo`=:patient and l.`nativeLabNo`="
                        + lab
                        + "))";
            }
            if (this == ISSUE_CATALOGUE)
                return "exists (select 1 from `casemgmt_issue` i where i.`issue_id`=d.`issue_id`"
                        + " and i.`demographic_no`=:patient)";
            // A note link belongs to the chart of the note it attaches, exactly as the presence
            // scope (CdsExportIndirectPatientScopeReadSupport) reaches that chart.
            if (this == CASE_NOTE_EXT || this == CASE_NOTE_LINK)
                return "exists (select 1 from `casemgmt_note` n where n.`note_id`=d.`note_id` and"
                        + " n.`demographic_no`=:patient)";
            // PartialDate.DXRESEARCH (3): every precision row of the patient's own registry entries,
            // whatever its field, so an unknown field is reviewed instead of left behind.
            if (this == DISEASE_REGISTRY_PRECISION)
                return "d.`table_name`=3 and exists (select 1 from `dxresearch` x where"
                        + " x.`dxresearch_no`=d.`table_id` and x.`demographic_no`=:patient)";
            // No activity/deletion filtering: historical associations remain captured and require
            // an explicit disposition.
            // Exact text reference matching avoids MySQL's permissive string-to-number coercion.
            if (this == CONTACT)
                return "exists (select 1 from `DemographicContact` p where"
                        + " p.`demographicNo`=:patient and p.`type`=2 and CAST(p.`contactId` AS"
                        + " BINARY)=CAST(CAST(d.`id` AS CHAR) AS BINARY))";
            if (this == PHARMACY)
                return "exists (select 1 from `demographicPharmacy` p where"
                        + " p.`demographic_no`=:patient and p.`pharmacyID`=d.`recordID`)";
            if (this == PREVENTIONS_FULL)
                return "d.`demographic_no`=:patient and d.`id` in (:preventionIds)";
            if (this == PREVENTIONS_EXT)
                return "exists (select 1 from `preventions` p where p.`demographic_no`=:patient and"
                        + " p.`id`=d.`prevention_id` and p.`id` in (:preventionIds))";
            if (this == PREVENTION_PRECISION)
                return "d.`table_name`=4 and exists (select 1 from `preventions` p where"
                        + " p.`demographic_no`=:patient and p.`id`=d.`table_id` and p.`id` in"
                        + " (:preventionIds))";
            // Public vocabulary definitions are global; the caller must still hold an issued
            // positive patient scope.
            if (this == CVC_IMMUNIZATION || this == CVC_MAPPING) return ":patient > 0";
            if (this == DEMOGRAPHIC_MERGES)
                return "(d.`demographic_no`=:patient or d.`merged_to`=:patient)";
            if (this == APPOINTMENT_STATUSES) {
                // Signing or verifying appends S or V to a status (H becomes HS); the chart shows
                // the first letter's status (ApptStatusData), so that row is the definition.
                // CAST(... AS BINARY) is MariaDB's BINARY operator spelled so the CDS maintenance
                // guard can parse it; a node that runs imports refused the shorthand (census D1).
                String definition =
                        "d.`status`=case when char_length(a.`status`)=2 and"
                                + " CAST(right(a.`status`,1) AS BINARY) in ('S','V') then"
                                + " left(a.`status`,1) else a.`status` end";
                return "(exists (select 1 from `appointment` a where a.`demographic_no`=:patient"
                        + " and "
                        + definition
                        + ") or exists (select 1 from `appointmentArchive` a where"
                        + " a.`demographic_no`=:patient and "
                        + definition
                        + "))";
            }
            // Only appointment rows carry reasonCode (appointmentArchive has no such column). The
            // list name uses the column's own collation, exactly as LookupListDao.findByName does
            // for the day sheet, so a list the schedule resolves is the list captured here.
            if (this == APPOINTMENT_REASON_CODES) {
                return "exists (select 1 from `appointment` a where a.`demographic_no`=:patient"
                        + " and a.`reasonCode`=d.`id`) and exists (select 1 from `LookupList` l"
                        + " where l.`id`=d.`lookupListId` and l.`name`='reasonCode')";
            }
            if (this == PARTIAL_DATE_ALLERGIES
                    || this == PARTIAL_DATE_MEDICATIONS
                    || this == PARTIAL_DATE_ALLERGIES_AND_MEDICATIONS) {
                String allergies =
                        "(d.`table_name`=1 and exists (select 1 from `allergies` a where"
                                + " a.`allergyid`=d.`table_id` and a.`demographic_no`=:patient))";
                String medications =
                        "(d.`table_name`=2 and exists (select 1 from `drugs` a where"
                                + " a.`drugid`=d.`table_id` and a.`demographic_no`=:patient))";
                return this == PARTIAL_DATE_ALLERGIES
                        ? allergies
                        : this == PARTIAL_DATE_MEDICATIONS
                                ? medications
                                : "(" + allergies + " or " + medications + ")";
            }
            // Both owners must be the patient. The drugs index on demographic_no and the
            // drugReason index on drugId drive the semi-join; drugReason has no demographicNo index.
            if (this == DRUG_REASONS)
                return "d.`demographicNo`=:patient and d.`drugId` in (select x.`drugid` from"
                        + " `drugs` x where x.`demographic_no`=:patient)";
            if (this == IMPORT_FIELDS)
                return "d.`demographic_no`=:patient and d.`category` in (:categories)";
            if (this == IMPORT_RUNS)
                return "exists (select 1 from `cds_import_patient` p where p.`run_id`=d.`id` and"
                        + " p.`target_demographic_no`=:patient)";
            if (this == IMPORT_UNITS)
                return "d.`category` in (:categories) and " + importedPatient("d");
            if (this == IMPORT_FILES) {
                return "exists (select 1 from `cds_import_file_reference` r join `cds_import_unit`"
                        + " u on u.`run_id`=r.`run_id` and u.`unit_key`=r.`unit_key` where"
                        + " r.`file_id`=d.`id` and u.`category` in (:categories) and "
                        + importedPatient("u")
                        + ")";
            }
            if (this == IMPORT_FILE_REFERENCES
                    || this == IMPORT_PREPARATIONS
                    || this == IMPORT_DEPENDENCIES) {
                return "exists (select 1 from `cds_import_unit` u where u.`run_id`=d.`run_id` and"
                        + " u.`unit_key`=d.`unit_key` and u.`category` in (:categories) and "
                        + importedPatient("u")
                        + ")";
            }
            return "d.`" + patient + "`=:patient";
        }

        private static String importedPatient(String unitAlias) {
            return "exists (select 1 from `cds_import_patient` p where p.`run_id`="
                    + unitAlias
                    + ".`run_id`"
                    + " and p.`patient_key`="
                    + unitAlias
                    + ".`patient_key` and p.`target_demographic_no`=:patient)";
        }
    }

    private record Bindings(Set<String> categories, Set<Integer> preventionIds) {}

    private static boolean selectedPreventions(Plan plan) {
        return plan == Plan.PREVENTIONS_FULL
                || plan == Plan.PREVENTIONS_EXT
                || plan == Plan.PREVENTION_PRECISION;
    }

    private static Set<Integer> requireSelected(Plan plan, int patient, Set<Integer> ids) {
        requireReadTransaction();
        patient(patient);
        // Any number of selected rows: no count refuses a chart. A statement names at most
        // PREVENTION_ID_BATCH of them, and a chart with more is read in further statements.
        if (!selectedPreventions(plan)
                || ids == null
                || ids.stream().anyMatch(java.util.Objects::isNull)) invalid();
        return Set.copyOf(ids);
    }

    /**
     * The most selected prevention rows one statement names. It changes how a chart's selected
     * preventions are read, never whether: a chart with more is read in further statements,
     * whose rows are put back in key order here.
     */
    static final int PREVENTION_ID_BATCH = 8_192;

    /**
     * The bindings each statement of a read is sent with: the selected prevention ids in
     * ascending batches of {@link #PREVENTION_ID_BATCH}, and the bindings as they are for every
     * other plan. A prevention, an extension row and a precision row each belong to exactly one
     * prevention id, so the batches partition the rows: no row is read twice and none is missed.
     */
    private static List<Bindings> batches(Plan plan, Bindings bindings) {
        if (!selectedPreventions(plan)) return List.of(bindings);
        if (bindings.preventionIds() == null || bindings.preventionIds().isEmpty()) invalid();
        if (bindings.preventionIds().size() <= PREVENTION_ID_BATCH) return List.of(bindings);
        var sorted = bindings.preventionIds().stream().sorted().toList();
        var result = new ArrayList<Bindings>();
        for (int from = 0; from < sorted.size(); from += PREVENTION_ID_BATCH)
            result.add(
                    new Bindings(
                            bindings.categories(),
                            Set.copyOf(
                                    sorted.subList(
                                            from,
                                            Math.min(
                                                    sorted.size(),
                                                    from + PREVENTION_ID_BATCH)))));
        return result;
    }

    public static long preventionCount(EntityManager em, Plan plan, int patient, Set<Integer> ids) {
        var selected = requireSelected(plan, patient, ids);
        if (selected.isEmpty()) return 0;
        return countBound(em, plan, patient, new Bindings(null, selected));
    }

    public static List<CdsExportRawRowDto> preventionPage(
            EntityManager em, Plan plan, int patient, Set<Integer> ids, Long after, int limit) {
        var selected = requireSelected(plan, patient, ids);
        if (limit < 1 || limit > 32) invalid();
        if (selected.isEmpty()) return List.of();
        return pageBound(em, plan, patient, after, limit, new Bindings(null, selected)).stream()
                .map(row -> new CdsExportRawRowDto(Long.parseLong(row.id()), row.cells()))
                .toList();
    }

    public static byte[] preventionChunk(
            EntityManager em,
            Plan plan,
            int patient,
            Set<Integer> ids,
            long row,
            String column,
            long offset,
            int length) {
        var selected = requireSelected(plan, patient, ids);
        if (selected.isEmpty()) invalid();
        return chunkBound(
                em, plan, patient, row, column, offset, length, new Bindings(null, selected));
    }

    private CdsExportPatientTableReadSupport() {}

    /** Whole document associations remain in scope, including inactive/deleted links and rows. */
    public static void requireLocalDocumentAssociations(EntityManager em, int patient) {
        patient(patient);
        var ambiguous =
                query(
                                em,
                                """
                                select 1,1 from ctl_document own
                                where own.module='demographic' and own.module_id=:patient
                                and (not exists (select 1 from document d where d.document_no=own.document_no)
                                or exists (select 1 from ctl_document other where other.module='demographic'
                                  and other.document_no=own.document_no and other.module_id<>:patient))
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        if (!ambiguous.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.AMBIGUOUS_SOURCE);
        // A document_storage row is a database copy of a document's bytes that only an older
        // release wrote and no CARLOS screen reads: the chart shows the stored file, which is the
        // exported Report. It is LISTED (counted in the ReadMe), never a hold.
        // A document restricted to a program is not refused here: the Reports capture reads its
        // restrictions first (documentProgramRestrictions), authorizes each program live before
        // any document value is read, and proves the restrictions unchanged inside this snapshot.
    }

    /**
     * The restriction rows one statement returns. A chart may have any number of documents or
     * preventions restricted to a program: they are read a page a statement, each continuing
     * after the last key of the one before, and every one is authorized.
     */
    private static final int RESTRICTION_PAGE = 8192;

    /**
     * Restriction metadata only, before any document value is read: document number to program
     * for each of the patient's documents the chart shows only to providers working in a program.
     * That is the chart's own rule (EDocUtil program filtering, DocumentPatientLink): the
     * restriction flag set and a program other than none or {@code -1}. A legacy NULL flag beside
     * a program counts as restricted. No other column is read.
     */
    public static java.util.SortedMap<Integer, Integer> documentProgramRestrictions(
            EntityManager em, int patient) {
        return restrictions(
                em,
                patient,
                "select d.document_no, d.program_id from document d where exists (select 1 from"
                        + " ctl_document c where c.module='demographic' and c.module_id=:patient"
                        + " and c.document_no=d.document_no) and d.program_id is not null and"
                        + " d.program_id<>-1 and (d.restrictToProgram is null or"
                        + " d.restrictToProgram<>0)",
                "d.document_no");
    }

    /** Every restriction row of {@code select}, keyed and ordered by {@code key}, page by page. */
    private static java.util.SortedMap<Integer, Integer> restrictions(
            EntityManager em, int patient, String select, String key) {
        patient(patient);
        var result = new java.util.TreeMap<Integer, Integer>();
        Integer after = null;
        while (true) {
            var query =
                    query(
                                    em,
                                    select
                                            + (after == null ? "" : " and " + key + ">:after")
                                            + " order by "
                                            + key)
                            .setParameter("patient", patient)
                            .setMaxResults(RESTRICTION_PAGE);
            if (after != null) query.setParameter("after", after);
            var found = rows(query);
            for (Object[] row : found) {
                if (row.length != 2) invalid();
                int id = Math.toIntExact(number(row[0]));
                if (after != null && id <= after
                        || result.put(id, Math.toIntExact(number(row[1]))) != null) invalid();
                after = id;
            }
            if (found.size() < RESTRICTION_PAGE) break;
        }
        return java.util.Collections.unmodifiableSortedMap(result);
    }

    /** Extensions cannot disambiguate a reused measurement identity belonging to another chart's deleted record. */
    public static void requireLocalMeasurementAssociations(EntityManager em, int patient) {
        patient(patient);
        if (measurementAssociationsVerified(patient)) return;
        // One branch for each side the patient can own, so each is driven by a patient index
        // (measurements, idx_measurementsDeleted_demographicNo) and probes the other side by
        // id (PRIMARY, idx_measurementsDeleted_originalId_demographicNo). A single OR across
        // the two tables scanned all of measurementsDeleted for every patient (#6200, CARE-4).
        var shared =
                query(
                                em,
                                """
                                select 1,1 from measurements m join measurementsDeleted d on d.originalId=m.id
                                where m.demographicNo=:patient and d.demographicNo<>:patient
                                union all
                                select 1,1 from measurementsDeleted d join measurements m on m.id=d.originalId
                                where d.demographicNo=:patient and m.demographicNo<>:patient
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        // Extensions of a deleted observation are captured through its originalId; the same
        // original id deleted from another chart would make them unattributable.
        var deletedElsewhere =
                shared.isEmpty()
                        ? query(
                                        em,
                                        """
                                        select 1,1 from measurementsDeleted d join measurementsDeleted o on o.originalId=d.originalId
                                        where d.demographicNo=:patient and o.demographicNo<>d.demographicNo
                                        """)
                                .setParameter("patient", patient)
                                .setMaxResults(1)
                                .getResultList()
                        : shared;
        if (!shared.isEmpty() || !deletedElsewhere.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.AMBIGUOUS_SOURCE);
        rememberMeasurementAssociations(patient);
    }

    /** Transaction resource key for the patients whose measurement associations were proven. */
    private static final Object MEASUREMENT_ASSOCIATIONS = new Object();

    /** Transaction resource key for the patients whose drug reason associations were proven. */
    private static final Object DRUG_REASON_ASSOCIATIONS = new Object();

    /**
     * Every count, page and chunk call of the four measurement DAOs runs the association check.
     * It reads measurementsDeleted by patient and by original id through the indexes of
     * migration V1.0.59.46 (before them, it scanned the table). Inside one read-only REPEATABLE
     * READ (or SERIALIZABLE) transaction every read sees the same snapshot, so a proof for a
     * patient stays true until the transaction ends; it is remembered for that transaction only.
     * Any other transaction checks on every call, as before.
     */
    private static boolean measurementAssociationsVerified(int patient) {
        return associationsVerified(MEASUREMENT_ASSOCIATIONS, patient);
    }

    private static void rememberMeasurementAssociations(int patient) {
        rememberAssociations(MEASUREMENT_ASSOCIATIONS, patient);
    }

    /** True when this snapshot transaction already proved the associations named by {@code key}. */
    private static boolean associationsVerified(Object key, int patient) {
        if (!snapshotTransaction()) return false;
        return TransactionSynchronizationManager.getResource(key)
                        instanceof java.util.Set<?> verified
                && verified.contains(patient);
    }

    @SuppressWarnings("unchecked")
    private static void rememberAssociations(Object key, int patient) {
        if (!snapshotTransaction() || !TransactionSynchronizationManager.isSynchronizationActive())
            return;
        var verified = (java.util.Set<Integer>) TransactionSynchronizationManager.getResource(key);
        if (verified == null) {
            verified = new java.util.HashSet<>();
            TransactionSynchronizationManager.bindResource(key, verified);
            TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            TransactionSynchronizationManager.unbindResourceIfPossible(key);
                        }
                    });
        }
        verified.add(patient);
    }

    /**
     * A drug reason belongs to a chart only when its {@code demographicNo} and the owner of its
     * {@code drugId} are both that chart ({@link Plan#DRUG_REASONS}). CARLOS writes a reason only
     * on the patient's own drug ({@code RxReasonController}, {@code RxWriteScriptController}), so a
     * reason on which the two disagree, or whose drug no longer exists, is shown in two charts
     * (the drug's prescription list and the named patient's flowsheet) or in none: it holds the
     * drug's owner and the named patient alike instead of being left out of both captures.
     *
     * <p>The second probe scans drugReason, which has no demographicNo index; like the
     * measurement check it runs once per patient in a read-only snapshot transaction.</p>
     */
    public static void requireLocalDrugReasonAssociations(EntityManager em, int patient) {
        patient(patient);
        if (associationsVerified(DRUG_REASON_ASSOCIATIONS, patient)) return;
        var foreignOwner =
                query(
                                em,
                                """
                                select 1,1 from drugs x join drugReason r on r.drugId=x.drugid
                                where x.demographic_no=:patient and r.demographicNo<>:patient
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        var foreignDrug =
                foreignOwner.isEmpty()
                        ? query(
                                        em,
                                        """
                                        select 1,1 from drugReason r where r.demographicNo=:patient
                                        and not exists (select 1 from drugs x where x.drugid=r.drugId
                                        and x.demographic_no=:patient)
                                        """)
                                .setParameter("patient", patient)
                                .setMaxResults(1)
                                .getResultList()
                        : foreignOwner;
        if (!foreignOwner.isEmpty() || !foreignDrug.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.AMBIGUOUS_SOURCE);
        rememberAssociations(DRUG_REASON_ASSOCIATIONS, patient);
    }

    private static boolean snapshotTransaction() {
        Integer level = TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        return TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                && level != null
                && (level == java.sql.Connection.TRANSACTION_REPEATABLE_READ
                        || level == java.sql.Connection.TRANSACTION_SERIALIZABLE);
    }

    /**
     * HL7 results filed as measurements ({@code Hl7textResultsData.fileMeasurements}: a {@code
     * lab_no} extension) whose {@code lab_no} names no HL7 report routed to this patient, counted
     * by test name and observation date. The LaboratoryResults path exports only routed HL7
     * reports and care capture never reads laboratory-filed rows, so these readings are not
     * exported; the package ReadMe lists them (owner decision 2026-11-14). The number is compared
     * exactly with the routed number's decimal spelling, never coerced to a number. The test name
     * is the reading's {@code name} extension (the lowest id when there are several, empty when
     * there is none) and the date the day of {@code dateObserved} (none for a legacy zero date);
     * no result value is read.
     */
    static final String UNLINKED_LABORATORY_READINGS =
            """
            select t.test_name, t.observed, count(*) from (select coalesce((select n.val from measurementsExt n
            where n.measurement_id=m.id and n.keyval='name' and CAST(n.keyval AS BINARY)=CAST('name' AS BINARY)
            order by n.id limit 1),'') test_name, CASE WHEN YEAR(m.dateObserved)=0 THEN NULL ELSE CAST(m.dateObserved AS DATE) END
            observed from measurements m
            where m.demographicNo=:patient and exists (select 1 from measurementsExt e where e.measurement_id=m.id
            and e.keyval='lab_no' and CAST(e.keyval AS BINARY)=CAST('lab_no' AS BINARY)
            and not exists (select 1 from patientLabRouting r where r.lab_type='HL7' and r.demographic_no=:patient
            and CAST(CAST(r.lab_no AS CHAR) AS BINARY)=CAST(e.val AS BINARY)))) t
            group by t.test_name, t.observed
            """;

    /**
     * The patient's unlinked laboratory readings ({@link #UNLINKED_LABORATORY_READINGS}), ordered by
     * date and then test name (as Java orders text) so a capture is the same whatever order the
     * database returns.
     */
    public static List<io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto>
            unlinkedLaboratoryReadings(EntityManager em, int patient) {
        patient(patient);
        var result =
                new ArrayList<io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto>();
        for (Object value :
                query(em, UNLINKED_LABORATORY_READINGS).setParameter("patient", patient).getResultList()) {
            var row = (Object[]) value;
            String name = row[0] == null ? "" : row[0].toString();
            // A DATE: java.sql.Date or LocalDate, both written yyyy-MM-dd.
            String observed = row[1] == null ? "" : row[1].toString();
            result.add(
                    new io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto(
                            name, observed, ((Number) row[2]).longValue()));
        }
        result.sort(
                java.util.Comparator.comparing(
                                io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto
                                        ::observed)
                        .thenComparing(
                                io.github.carlos_emr.carlos.commn.dto.CdsExportUnlinkedLaboratoryReadingDto
                                        ::testName));
        return List.copyOf(result);
    }

    /** Exact string-key paging for the structured result's SHA-256 identity, never a numeric conversion. */
    public static List<CdsExportRawKeyRowDto> laboratoryPage(
            EntityManager em, int patient, String after, int limit) {
        if (after != null && !after.matches("[0-9a-f]{64}")) invalid();
        return pageBound(
                em, Plan.LABORATORY_RESULTS, patient, after, limit, new Bindings(null, null));
    }

    public static byte[] laboratoryChunk(
            EntityManager em, int patient, String rowId, String column, long offset, int length) {
        if (rowId == null || !rowId.matches("[0-9a-f]{64}")) invalid();
        return chunkBound(
                em,
                Plan.LABORATORY_RESULTS,
                patient,
                rowId,
                column,
                offset,
                length,
                new Bindings(null, null));
    }

    /** Refuse unsupported routes and shared, dangling or duplicated HL7 ownership before any result body is read. */
    public static void requireLocalLaboratoryAssociations(EntityManager em, int patient) {
        patient(patient);
        // A projection limited to HL7 must prove that it is not hiding this patient's unknown
        // routing. Numeric lab IDs are local to each type; interpreting another route as HL7
        // would bind an unrelated result body. A DOC route is the inbox's link to a document
        // (DocumentManagerImpl, ManageDocumentController), written for every document assigned to a
        // patient; the document itself belongs to the Reports path. An MDS, CML or BCP route is a
        // legacy-format report, exported whole as a data summary in Reports, never read here;
        // a LaboratoryResults export without Reports captures and writes those data summaries
        // too (CdsExportLegacyLaboratoryReports).
        var unsupported =
                query(
                                em,
                                """
                                select 1,1 from patientLabRouting r where r.demographic_no=:patient
                                and (r.lab_type is null or (CAST(r.lab_type AS BINARY)<>CAST('HL7' AS BINARY)
                                and CAST(r.lab_type AS BINARY)<>CAST('DOC' AS BINARY)
                                and CAST(r.lab_type AS BINARY)<>CAST('MDS' AS BINARY)
                                and CAST(r.lab_type AS BINARY)<>CAST('CML' AS BINARY)
                                and CAST(r.lab_type AS BINARY)<>CAST('BCP' AS BINARY)))
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        if (!unsupported.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.UNMAPPED_DATA);
        // Another chart routing one of this patient's reports: its own HL7 routes, and the local
        // reports its imported results are bound to. Both reads start from the patient's rows and
        // probe the other routes by report (all_index: lab_type, lab_no, demographic_no), so
        // their cost follows the chart, not the clinic's whole inbox.
        var sharedRoute =
                query(
                                em,
                                """
                                select 1,1 from patientLabRouting p join patientLabRouting r
                                on r.lab_type='HL7' and r.lab_no=p.lab_no and r.demographic_no<>:patient
                                where p.lab_type='HL7' and p.demographic_no=:patient
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        var sharedResult =
                query(
                                em,
                                """
                                select 1,1 from cds_laboratory_result l join patientLabRouting r
                                on r.lab_type='HL7' and r.lab_no=l.nativeLabNo and r.demographic_no<>:patient
                                where l.demographicNo=:patient
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        boolean shared = !sharedRoute.isEmpty() || !sharedResult.isEmpty();
        var dangling =
                query(
                                em,
                                """
                                select 1,1 from patientLabRouting r where r.demographic_no=:patient and r.lab_type='HL7'
                                and (not exists (select 1 from hl7TextMessage m where m.lab_id=r.lab_no)
                                or (select count(*) from hl7TextInfo i where i.lab_no=r.lab_no)<>1)
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        var duplicate =
                query(
                                em,
                                "select 1,1 from patientLabRouting r where"
                                        + " r.demographic_no=:patient and r.lab_type='HL7' group by"
                                        + " r.lab_no having count(*)<>1")
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        var broken =
                query(
                                em,
                                """
                                select 1,1 from cds_laboratory_result l where l.demographicNo=:patient
                                and ((l.nativeLabNo is null and coalesce(l.sourceBlocked,'')<>'Y') or (l.nativeLabNo is not null
                                and (l.sourceBlocked='Y' or not exists (select 1 from hl7TextMessage m where m.lab_id=l.nativeLabNo)
                                or (select count(*) from hl7TextInfo i where i.lab_no=l.nativeLabNo)<>1
                                or (select count(*) from patientLabRouting r where r.lab_type='HL7' and r.demographic_no=:patient and r.lab_no=l.nativeLabNo)<>1
                                or exists (select 1 from cds_laboratory_result other where other.nativeLabNo=l.nativeLabNo and other.id<>l.id))))
                                """)
                        .setParameter("patient", patient)
                        .setMaxResults(1)
                        .getResultList();
        if (shared || !dangling.isEmpty() || !duplicate.isEmpty() || !broken.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.AMBIGUOUS_SOURCE);
    }

    public static CdsExportTableSchemaDto schema(EntityManager em, Plan plan) {
        return schema(em, plan.table);
    }

    /**
     * The structure of the Merge Records privilege table, {@code secObjPrivilege}, read as every
     * plan's table is ({@code merge_privileges} capture).
     */
    static CdsExportTableSchemaDto mergePrivilegeSchema(EntityManager em) {
        return schema(em, "secObjPrivilege");
    }

    /** One fixed table's structure; the name is a constant of this class, never a request value. */
    private static CdsExportTableSchemaDto schema(EntityManager em, String table) {
        // Inside a capture's schema pass the same structure comes from the transaction's one
        // complete catalogue read (CdsExportPhysicalSchemaReadSupport says how visibility and
        // stability are then kept).
        var pass = CdsExportPhysicalSchemaReadSupport.current();
        if (pass != null) {
            var found = pass.named(table);
            if (found.size() != 1
                    || found.getFirst().columns().isEmpty()
                    || found.getFirst().columns().size() > 4096
                    || found.getFirst().primaryKeyColumns().size() > 16) invalid();
            if (pass.unprobed(table)) {
                query(em, "select d.* from `" + table + "` d limit 0").getResultList();
                pass.probed(table);
            }
            return new CdsExportTableSchemaDto(
                    table,
                    found.getFirst().engine(),
                    found.getFirst().columns(),
                    found.getFirst().primaryKeyColumns());
        }
        // Verify whole-table column visibility, including invisible columns, before trusting
        // the privilege-filtered information_schema catalogue. No source values are returned.
        query(em, "select d.* from `" + table + "` d limit 0").getResultList();
        var engines =
                rows(
                        query(
                                        em,
                                        "select ENGINE,TABLE_NAME from information_schema.TABLES"
                                            + " where TABLE_SCHEMA=DATABASE() and TABLE_NAME=:table"
                                            + " and TABLE_TYPE='BASE TABLE'")
                                .setParameter("table", table)
                                .setMaxResults(2));
        var columns =
                rows(
                        query(
                                        em,
                                        "select"
                                            + " COLUMN_NAME,COLUMN_TYPE,IS_NULLABLE,CHARACTER_SET_NAME,COLLATION_NAME,NULLIF(GENERATION_EXPRESSION,'')"
                                            + " from information_schema.COLUMNS where"
                                            + " TABLE_SCHEMA=DATABASE() and TABLE_NAME=:table")
                                .setParameter("table", table)
                                .setMaxResults(4097));
        var keys =
                rows(
                        query(
                                        em,
                                        "select COLUMN_NAME,ORDINAL_POSITION from"
                                            + " information_schema.KEY_COLUMN_USAGE where"
                                            + " TABLE_SCHEMA=DATABASE() and TABLE_NAME=:table and"
                                            + " CONSTRAINT_NAME='PRIMARY' order by"
                                            + " ORDINAL_POSITION")
                                .setParameter("table", table)
                                .setMaxResults(17));
        if (engines.size() != 1 || columns.isEmpty() || columns.size() > 4096 || keys.size() > 16)
            invalid();
        var captured = new ArrayList<CdsExportTableSchemaDto.Column>();
        for (var column : columns) {
            if (column.length != 6) invalid();
            captured.add(
                    new CdsExportTableSchemaDto.Column(
                            (String) column[0],
                            (String) column[1],
                            (String) column[2],
                            (String) column[3],
                            (String) column[4],
                            (String) column[5]));
        }
        captured.sort(java.util.Comparator.comparing(CdsExportTableSchemaDto.Column::name));
        var primary = new ArrayList<String>();
        for (var key : keys) primary.add((String) key[0]);
        query(em, "select d.* from `" + table + "` d limit 0").getResultList();
        return new CdsExportTableSchemaDto(
                table, (String) engines.getFirst()[0], captured, primary);
    }

    /**
     * Restriction metadata only, before any prevention type or clinical value is loaded:
     * prevention id to program for each of the patient's prevention rows (every version, deleted
     * ones included) restricted to a program. The rule is the one the chart applies to a
     * document restricted to a program ({@link #documentProgramRestrictions}): the flag set and
     * a program other than none or {@code -1}; a legacy NULL flag beside a program counts as
     * restricted, a flag set without a program and an explicit 0 flag do not. A malformed flag
     * beside a program is listed here, so its program is authorized before the row is read; the
     * classification still names the malformed flag as a review. No other column is read.
     */
    public static java.util.SortedMap<Integer, Integer> preventionProgramRestrictions(
            EntityManager em, int patient) {
        return restrictions(
                em,
                patient,
                "select d.`id`, d.`programNo` from `preventions` d where"
                        + " d.`demographic_no`=:patient and d.`programNo` is not null and"
                        + " d.`programNo`<>-1 and (d.`restrictToProgram` is null or"
                        + " d.`restrictToProgram`<>0)",
                "d.`id`");
    }

    /**
     * All associations for patient-owned notes, with independent physical row counting.
     * No DISTINCT hides duplicates and no foreign patient relation is silently omitted.
     */
    public static long noteIssueLinkCount(EntityManager em, int patient) {
        requireLocalNoteIssueLinks(em, patient);
        var found =
                rows(
                        query(
                                        em,
                                        "select count(*),1 from casemgmt_issue_notes l join"
                                                + " casemgmt_note n on n.note_id=l.note_id where"
                                                + " n.demographic_no=:patient")
                                .setParameter("patient", patient));
        if (found.size() != 1) invalid();
        return number(found.getFirst()[0]);
    }

    /** Bounded keyset page for the physical table's two-column identity; there is no primary key. */
    public static List<io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto>
            noteIssueLinkPage(
                    EntityManager em,
                    int patient,
                    io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto after,
                    int limit) {
        if (limit < 1 || limit > 32) invalid();
        requireLocalNoteIssueLinks(em, patient);
        String sql =
                "select l.note_id,l.id from casemgmt_issue_notes l join casemgmt_note n on"
                        + " n.note_id=l.note_id where n.demographic_no=:patient";
        if (after != null) sql += " and (l.note_id>:note or (l.note_id=:note and l.id>:issue))";
        var query =
                query(em, sql + " order by l.note_id,l.id")
                        .setParameter("patient", patient)
                        .setMaxResults(limit);
        if (after != null)
            query.setParameter("note", after.noteId())
                    .setParameter("issue", after.patientIssueId());
        var result =
                new ArrayList<io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto>();
        for (var row : rows(query))
            result.add(
                    new io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto(
                            number(row[0]), number(row[1])));
        return List.copyOf(result);
    }

    private static void requireLocalNoteIssueLinks(EntityManager em, int patient) {
        patient(patient);
        var foreign =
                rows(
                        query(
                                        em,
                                        """
                                        select 1,1 from casemgmt_issue_notes l
                                        left join casemgmt_note n on n.note_id=l.note_id
                                        left join casemgmt_issue i on i.id=l.id
                                        where (n.demographic_no=:patient or i.demographic_no=:patient)
                                        and (n.demographic_no is null or n.demographic_no<>:patient or i.demographic_no is null or i.demographic_no<>:patient)
                                        """)
                                .setParameter("patient", patient)
                                .setMaxResults(1));
        var duplicates =
                rows(
                        query(
                                        em,
                                        """
                                        select 1,1 from casemgmt_issue_notes l join casemgmt_note n on n.note_id=l.note_id
                                        where n.demographic_no=:patient group by l.note_id,l.id having count(*)>1
                                        """)
                                .setParameter("patient", patient)
                                .setMaxResults(1));
        if (!foreign.isEmpty() || !duplicates.isEmpty())
            throw new io.github.carlos_emr.carlos.demographic.cdsexport.support
                    .CdsExportReviewException(
                    io.github.carlos_emr.carlos.demographic.cdsexport.support
                            .CdsExportReviewException.Reason.AMBIGUOUS_SOURCE);
    }

    public static long count(EntityManager em, Plan plan, int patient) {
        if (plan.retained()
                || plan == Plan.CASE_NOTE_ISSUE_LINK
                || plan == Plan.PUBLIC_PROVIDERS
                || selectedPreventions(plan)) invalid();
        return count(em, plan, patient, null);
    }

    public static long retainedCount(
            EntityManager em, Plan plan, int patient, Set<String> categories) {
        requireRetained(plan, categories);
        patient(patient);
        if (plan == Plan.IMPORT_FIELDS || plan == Plan.IMPORT_UNITS) {
            var known =
                    new java.util.TreeSet<>(
                            io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                    .wireNames());
            if (plan == Plan.IMPORT_UNITS)
                for (String category :
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory
                                .wireNames()) {
                    known.add(category + "_FIELDS");
                    known.add(category + "_CONTACT");
                    known.add(category + "_CARE");
                    if (io.github.carlos_emr.carlos.demographic.cds.contract.CdsCppExtensionProjection
                            .SECTIONS.contains(category)) known.add(category + "_EXTENSION");
                }
            String scope =
                    plan == Plan.IMPORT_FIELDS
                            ? "d.`demographic_no`=:patient"
                            : Plan.importedPatient("d");
            var unclassified =
                    rows(
                            query(
                                            em,
                                            "select count(*),1 from `"
                                                    + plan.table
                                                    + "` d where "
                                                    + scope
                                                    + " and d.`category` not in (:knownCategories)")
                                    .setParameter("patient", patient)
                                    .setParameter("knownCategories", List.copyOf(known)));
            if (unclassified.size() != 1 || number(unclassified.getFirst()[0]) != 0) {
                throw new IllegalStateException("CDS_EXPORT_RETAINED_CATEGORY_REQUIRES_REVIEW");
            }
        }
        return count(em, plan, patient, categories);
    }

    private static long count(EntityManager em, Plan plan, int patient, Set<String> categories) {
        return countBound(em, plan, patient, new Bindings(categories, null));
    }

    private static long countBound(EntityManager em, Plan plan, int patient, Bindings bindings) {
        patient(patient);
        long count = 0;
        for (var batch : batches(plan, bindings)) {
            var found =
                    rows(
                            query(
                                            em,
                                            "select count(*),1 from `"
                                                    + plan.table
                                                    + "` d where "
                                                    + plan.patientPredicate())
                                    .setParameter("patient", patient),
                            plan,
                            batch);
            if (found.size() != 1) invalid();
            long part = number(found.getFirst()[0]);
            if (part < 0) invalid();
            count = Math.addExact(count, part);
        }
        return count;
    }

    public static List<CdsExportRawRowDto> page(
            EntityManager em, Plan plan, int patient, Long after, int limit) {
        if (plan == Plan.LABORATORY_RESULTS
                || plan.retained()
                || plan == Plan.CASE_NOTE_ISSUE_LINK
                || plan == Plan.PUBLIC_PROVIDERS
                || selectedPreventions(plan)) invalid();
        return page(em, plan, patient, after, limit, null).stream()
                .map(row -> new CdsExportRawRowDto(Long.parseLong(row.id()), row.cells()))
                .toList();
    }

    public static List<CdsExportRawKeyRowDto> retainedPage(
            EntityManager em,
            Plan plan,
            int patient,
            Set<String> categories,
            String after,
            int limit) {
        requireRetained(plan, categories);
        if (after != null) retainedKey(plan, after);
        return page(em, plan, patient, after, limit, categories);
    }

    private static List<CdsExportRawKeyRowDto> page(
            EntityManager em,
            Plan plan,
            int patient,
            Object after,
            int limit,
            Set<String> categories) {
        return pageBound(em, plan, patient, after, limit, new Bindings(categories, null));
    }

    /**
     * The most keys one read-ahead window holds (about 7 MiB of 64-character keys). It changes
     * how a table is read, never whether: a table with more rows is read in further windows.
     */
    static final int KEY_WINDOW = 65_536;

    /** Transaction resource key for the read-ahead key windows of this snapshot. */
    private static final Object KEY_WINDOWS = new Object();

    private record WindowScope(Plan plan, int patient, Bindings bindings) {}

    /**
     * The keys a snapshot read ahead for one plan and patient: {@code position} is the key the
     * next page follows, {@code keys} the keys after it in order, and {@code last} is true when
     * no key follows the window.
     */
    private static final class KeyWindow {
        private final java.util.ArrayDeque<Object> keys = new java.util.ArrayDeque<>();
        private Object position;
        private boolean last;
    }

    /**
     * One page: the keys first, then exactly those rows by key.
     *
     * <p>The keys of a page used to be found by the page's own statement, which ordered every
     * remaining row of the patient to return thirty-two, so a table of N rows cost N squared
     * (#5706: an imported chart of 2,048 notes and results spent about a minute of its capture
     * ordering {@code cds_import_unit} 257 times). Keys are now read ahead {@link #KEY_WINDOW}
     * at a time and the rows of a page are fetched by primary key. Inside the capture's
     * read-only snapshot a window read earlier is exactly what a later statement would return,
     * so reading ahead is invisible to the caller; any other transaction reads only the keys of
     * the page it asked for. Every row is still read under the plan's own patient predicate,
     * and a row the window named that the predicate no longer returns fails the read.</p>
     */
    private static List<CdsExportRawKeyRowDto> pageBound(
            EntityManager em, Plan plan, int patient, Object after, int limit, Bindings bindings) {
        patient(patient);
        if (limit < 1 || limit > 32) invalid();
        var keys = nextKeys(em, plan, patient, after, limit, bindings);
        if (keys.isEmpty()) return List.of();
        return rowsByKey(em, plan, patient, after, keys, bindings);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> nextKeys(
            EntityManager em, Plan plan, int patient, Object after, int limit, Bindings bindings) {
        if (!snapshotTransaction() || !TransactionSynchronizationManager.isSynchronizationActive())
            return keysAfter(em, plan, patient, after, limit, bindings);
        var windows =
                (java.util.Map<WindowScope, KeyWindow>)
                        TransactionSynchronizationManager.getResource(KEY_WINDOWS);
        if (windows == null) {
            windows = new java.util.HashMap<>();
            TransactionSynchronizationManager.bindResource(KEY_WINDOWS, windows);
            TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            TransactionSynchronizationManager.unbindResourceIfPossible(KEY_WINDOWS);
                        }
                    });
        }
        var scope = new WindowScope(plan, patient, bindings);
        var window = windows.get(scope);
        if (window == null
                || !java.util.Objects.equals(window.position, after)
                || window.keys.size() < limit && !window.last) {
            window = new KeyWindow();
            window.position = after;
            var read = keysAfter(em, plan, patient, after, KEY_WINDOW, bindings);
            window.keys.addAll(read);
            window.last = read.size() < KEY_WINDOW;
            windows.put(scope, window);
        }
        var page = new ArrayList<Object>(limit);
        while (page.size() < limit && !window.keys.isEmpty()) page.add(window.keys.removeFirst());
        if (!page.isEmpty()) window.position = page.getLast();
        return page;
    }

    /**
     * The next keys of the plan's rows for the patient after {@code after}, ascending, at most
     * {@code limit}. The import ledger's tables are read from the patient's side (their own
     * predicates start at the row and made the server walk the table, or every row of the
     * patient, for each page); every other plan uses its own predicate.
     */
    private static List<Object> keysAfter(
            EntityManager em, Plan plan, int patient, Object after, int limit, Bindings bindings) {
        boolean text = plan.retained() || plan == Plan.LABORATORY_RESULTS;
        var found = new ArrayList<Object>();
        switch (plan) {
            case IMPORT_UNITS -> {
                // One patient's units of one run are ordered by id in
                // idx_cds_units_patient_id (run_id, patient_key, id, category), so each run is a
                // range read of that index; runs are merged here.
                var merged = new java.util.TreeSet<String>();
                for (Object[] run :
                        rows(
                                query(
                                                em,
                                                "select p.`run_id`,p.`patient_key` from"
                                                    + " `cds_import_patient` p where"
                                                    + " p.`target_demographic_no`=:patient order by"
                                                    + " p.`run_id`,p.`patient_key`")
                                        .setParameter("patient", patient))) {
                    var query =
                            query(
                                            em,
                                            "select d.`id`,1 from `cds_import_unit` d where"
                                                + " d.`run_id`=:run and d.`patient_key`=:key and"
                                                + " d.`category` in (:categories)"
                                                    + (after == null ? "" : " and d.`id`>:after")
                                                    + " order by d.`id`")
                                    .setParameter("run", run[0])
                                    .setParameter("key", run[1])
                                    .setParameter("categories", categories(plan, bindings))
                                    .setMaxResults(limit);
                    if (after != null) query.setParameter("after", after);
                    for (Object[] row : rows(query)) merged.add(textKey(plan, row[0]));
                    while (merged.size() > limit) merged.pollLast();
                }
                found.addAll(merged);
            }
            case IMPORT_FIELDS -> {
                // idx_cds_field_category (demographic_no, category, id) orders one category's
                // fields by id; the selected categories are merged here.
                var merged = new java.util.TreeSet<String>();
                for (String category : categories(plan, bindings)) {
                    var query =
                            query(
                                            em,
                                            "select d.`id`,1 from `cds_import_field` d where"
                                                + " d.`demographic_no`=:patient and"
                                                + " d.`category`=:category"
                                                    + (after == null ? "" : " and d.`id`>:after")
                                                    + " order by d.`id`")
                                    .setParameter("patient", patient)
                                    .setParameter("category", category)
                                    .setMaxResults(limit);
                    if (after != null) query.setParameter("after", after);
                    for (Object[] row : rows(query)) merged.add(textKey(plan, row[0]));
                    while (merged.size() > limit) merged.pollLast();
                }
                found.addAll(merged);
            }
            case IMPORT_DEPENDENCIES, IMPORT_FILE_REFERENCES, IMPORT_PREPARATIONS, IMPORT_FILES -> {
                // From the patient to the patient's units to their rows. (run_id, patient_key)
                // and (run_id, unit_key) are unique, so no row is returned twice; a file is
                // named once however many of the patient's units reference it.
                // cds_import_preparation keys are ASCII columns: the unit's keys are converted
                // for the index lookup and compared again unconverted, so a key that is not
                // ASCII matches nothing.
                String source =
                        plan == Plan.IMPORT_FILES ? "cds_import_file_reference" : plan.table;
                String unit =
                        plan == Plan.IMPORT_PREPARATIONS
                                ? "d.`run_id`=CONVERT(u.`run_id` USING ascii) and"
                                        + " d.`unit_key`=CONVERT(u.`unit_key` USING ascii) and"
                                        + " d.`run_id`=u.`run_id` and d.`unit_key`=u.`unit_key`"
                                : "d.`run_id`=u.`run_id` and d.`unit_key`=u.`unit_key`";
                String key = plan == Plan.IMPORT_FILES ? "f.`id`" : "d.`id`";
                var query =
                        query(
                                        em,
                                        "select "
                                                + (plan == Plan.IMPORT_FILES ? "distinct " : "")
                                                + key
                                                + ",1 from `cds_import_patient` p join"
                                                + " `cds_import_unit` u on u.`run_id`=p.`run_id` and"
                                                + " u.`patient_key`=p.`patient_key` join `"
                                                + source
                                                + "` d on "
                                                + unit
                                                + (plan == Plan.IMPORT_FILES
                                                        ? " join `cds_import_file` f on"
                                                                + " f.`id`=d.`file_id`"
                                                        : "")
                                                + " where p.`target_demographic_no`=:patient and"
                                                + " u.`category` in (:categories)"
                                                + (after == null ? "" : " and " + key + ">:after")
                                                + " order by "
                                                + key)
                                .setParameter("patient", patient)
                                .setParameter("categories", categories(plan, bindings))
                                .setMaxResults(limit);
                if (after != null) query.setParameter("after", after);
                for (Object[] row : rows(query)) found.add(textKey(plan, row[0]));
            }
            default -> {
                var batches = batches(plan, bindings);
                // More than one batch only for a chart's selected preventions, whose keys are
                // numbers: the next keys of each batch are merged and the first kept.
                var merged = batches.size() > 1 ? new java.util.TreeSet<Long>() : null;
                for (var batch : batches) {
                    var query =
                            query(
                                            em,
                                            "select d.`"
                                                    + plan.key
                                                    + "`,1 from `"
                                                    + plan.table
                                                    + "` d where "
                                                    + plan.patientPredicate()
                                                    + (after == null
                                                            ? ""
                                                            : " and d.`" + plan.key + "`>:after")
                                                    + " order by d.`"
                                                    + plan.key
                                                    + '`')
                                    .setParameter("patient", patient)
                                    .setMaxResults(limit);
                    if (after != null) query.setParameter("after", after);
                    for (Object[] row : rows(query, plan, batch)) {
                        if (merged == null)
                            found.add(text ? textKey(plan, row[0]) : (Object) number(row[0]));
                        else if (!merged.add(number(row[0]))) invalid();
                    }
                    while (merged != null && merged.size() > limit) merged.pollLast();
                }
                if (merged != null) found.addAll(merged);
            }
        }
        // Strictly ascending and after the caller's position, whichever statement read them.
        Object previous = after;
        for (Object key : found) {
            if (previous != null
                    && (text
                            ? ((String) key).compareTo((String) previous) <= 0
                            : (Long) key <= (Long) previous)) invalid();
            previous = key;
        }
        if (found.size() > limit) invalid();
        return found;
    }

    private static String textKey(Plan plan, Object value) {
        if (!(value instanceof String id))
            throw new IllegalStateException("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        if (plan == Plan.LABORATORY_RESULTS) {
            if (!id.matches("[0-9a-f]{64}")) invalid();
        } else retainedKey(plan, id);
        return id;
    }

    /** The category names a retained plan's rows may carry for the selected categories. */
    private static List<String> categories(Plan plan, Bindings bindings) {
        var selected = new java.util.TreeSet<>(bindings.categories());
        if (plan != Plan.IMPORT_FIELDS)
            for (String category : bindings.categories()) {
                selected.add(category + "_FIELDS");
                selected.add(category + "_CONTACT");
                selected.add(category + "_CARE");
                if (io.github.carlos_emr.carlos.demographic.cds.contract.CdsCppExtensionProjection
                        .SECTIONS.contains(category)) selected.add(category + "_EXTENSION");
            }
        return List.copyOf(selected);
    }

    /** Exactly the rows of {@code keys}, in key order, under the plan's own patient predicate. */
    private static List<CdsExportRawKeyRowDto> rowsByKey(
            EntityManager em,
            Plan plan,
            int patient,
            Object after,
            List<Object> keys,
            Bindings bindings) {
        int inline = Math.min(16_384, 1_048_576 / plan.columns.size());
        var projection = new StringBuilder("select d.`" + plan.key + "`");
        for (String column : plan.columns) {
            String value = plan.value(column);
            projection
                    .append(",d.`")
                    .append(column)
                    .append("` IS NULL,OCTET_LENGTH(")
                    .append(value)
                    .append("),SHA2(")
                    .append(value)
                    .append(",256),CASE WHEN OCTET_LENGTH(")
                    .append(value)
                    .append(")<=:inline THEN ")
                    .append(value)
                    .append(" ELSE NULL END");
        }
        projection
                .append(" from `")
                .append(plan.table)
                .append("` d where ")
                .append(plan.patientPredicate())
                .append(" and d.`")
                .append(plan.key)
                .append("` in (:keys) order by d.`")
                .append(plan.key)
                .append('`');
        var read = new ArrayList<Object[]>();
        var batches = batches(plan, bindings);
        for (var batch : batches) {
            var query =
                    query(em, projection.toString())
                            .setParameter("patient", patient)
                            .setParameter("inline", inline)
                            .setParameter("keys", keys)
                            .setMaxResults(keys.size() + 1);
            read.addAll(rows(query, plan, batch));
            if (read.size() > keys.size()) invalid();
        }
        // Each batch returned its rows in key order; the page is in key order.
        if (batches.size() > 1) read.sort(java.util.Comparator.comparingLong(row -> number(row[0])));
        var result = new ArrayList<CdsExportRawKeyRowDto>();
        Object previous = after;
        for (var row : read) {
            if (row.length != 1 + 4 * plan.columns.size()) invalid();
            String id;
            if (plan.retained() || plan == Plan.LABORATORY_RESULTS) {
                if (!(row[0] instanceof String)) invalid();
                id = (String) row[0];
                if (plan == Plan.LABORATORY_RESULTS) {
                    if (!id.matches("[0-9a-f]{64}")) invalid();
                } else retainedKey(plan, id);
                if (previous != null && id.compareTo((String) previous) <= 0) invalid();
                previous = id;
                // The row the key read named, and no other.
                if (result.size() >= keys.size() || !id.equals(keys.get(result.size())))
                    invalid();
            } else {
                long number = number(row[0]);
                if (previous != null && number <= (Long) previous) invalid();
                previous = number;
                if (result.size() >= keys.size()
                        || number != (Long) keys.get(result.size())) invalid();
                id = Long.toString(number);
            }
            var values = new TreeMap<String, CdsExportRawCellDto>();
            int index = 1;
            for (String column : plan.columns) {
                boolean missing = missing(row[index]);
                long bytes = missing ? 0 : number(row[index + 1]);
                String hash = missing ? CdsExportRawCellDto.EMPTY_SHA256 : (String) row[index + 2];
                byte[] data = (byte[]) row[index + 3];
                if (missing && (row[index + 1] != null || row[index + 2] != null || data != null)
                        || !missing && bytes <= inline && data == null
                        || !missing && bytes > inline && data != null) invalid();
                values.put(column, new CdsExportRawCellDto(missing, bytes, hash, data));
                index += 4;
            }
            result.add(new CdsExportRawKeyRowDto(id, values));
        }
        // A key the read-ahead named and this statement did not return is a changed source.
        if (result.size() != keys.size()) invalid();
        return List.copyOf(result);
    }

    public static byte[] chunk(
            EntityManager em,
            Plan plan,
            int patient,
            long rowId,
            String column,
            long offset,
            int length) {
        if (plan == Plan.LABORATORY_RESULTS
                || plan.retained()
                || plan == Plan.CASE_NOTE_ISSUE_LINK
                || plan == Plan.PUBLIC_PROVIDERS
                || selectedPreventions(plan)) invalid();
        return chunk(em, plan, patient, rowId, column, offset, length, null);
    }

    public static byte[] retainedChunk(
            EntityManager em,
            Plan plan,
            int patient,
            Set<String> categories,
            String rowId,
            String column,
            long offset,
            int length) {
        requireRetained(plan, categories);
        retainedKey(plan, rowId);
        return chunk(em, plan, patient, rowId, column, offset, length, categories);
    }

    private static byte[] chunk(
            EntityManager em,
            Plan plan,
            int patient,
            Object rowId,
            String column,
            long offset,
            int length,
            Set<String> categories) {
        return chunkBound(
                em, plan, patient, rowId, column, offset, length, new Bindings(categories, null));
    }

    private static byte[] chunkBound(
            EntityManager em,
            Plan plan,
            int patient,
            Object rowId,
            String column,
            long offset,
            int length,
            Bindings bindings) {
        patient(patient);
        if (column == null
                || !plan.columns.contains(column)
                || offset < 0
                || offset == Long.MAX_VALUE
                || length < 1
                || length > 65_536) invalid();
        var found = new ArrayList<Object[]>();
        // The row belongs to one batch of a chart's selected preventions; every other plan has
        // one batch.
        for (var batch : batches(plan, bindings)) {
            found.addAll(
                    rows(
                            query(
                                            em,
                                            "select d.`"
                                                    + plan.key
                                                    + "`,SUBSTRING("
                                                    + plan.value(column)
                                                    + ",:position,:length) from `"
                                                    + plan.table
                                                    + "` d where "
                                                    + plan.patientPredicate()
                                                    + " and d.`"
                                                    + plan.key
                                                    + "`=:row")
                                    .setParameter("position", offset + 1)
                                    .setParameter("length", length)
                                    .setParameter("patient", patient)
                                    .setParameter("row", rowId)
                                    .setMaxResults(2),
                            plan,
                            batch));
            if (found.size() > 1) invalid();
        }
        if (found.size() != 1
                || (plan.retained() || plan == Plan.LABORATORY_RESULTS
                        ? !rowId.equals(found.getFirst()[0])
                        : number(found.getFirst()[0]) != (Long) rowId)
                || !(found.getFirst()[1] instanceof byte[] data)
                || data.length > length) invalid();
        return ((byte[]) found.getFirst()[1]).clone();
    }

    static Query query(EntityManager em, String sql) {
        requireReadTransaction();
        // Package-owned callers use finite enum identifier plans; patient, keys, offsets and
        // lengths are bound values. No client SQL enters this boundary.
        // The suppression sits on the line before createNativeQuery, where Semgrep reports.
        // nosemgrep:java.lang.security.audit.formatted-sql-string.formatted-sql-string,java.lang.security.audit.sqli.jpa-sqli.jpa-sqli
        Query query = em.createNativeQuery(sql, Object[].class).setFlushMode(FlushModeType.COMMIT);
        // A read waits for its answer and is sent again when the server ends it at its
        // deadline: no statement of an export fails for how long the database takes.
        return CdsExportStatementWaitReadSupport.waiting(em, query);
    }

    /** Every export read runs inside an explicit read-only transaction. */
    static void requireReadTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("CDS_EXPORT_READ_CAPTURE_TRANSACTION_REQUIRED");
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> rows(Query query) {
        return query.getResultList();
    }

    private static List<Object[]> rows(Query query, Plan plan, Set<String> categories) {
        return rows(query, plan, new Bindings(categories, null));
    }

    private static List<Object[]> rows(Query query, Plan plan, Bindings bindings) {
        if (selectedPreventions(plan)) {
            if (bindings.preventionIds() == null || bindings.preventionIds().isEmpty()) invalid();
            query.setParameter(
                    "preventionIds", bindings.preventionIds().stream().sorted().toList());
        }
        if (plan.retained() && plan != Plan.IMPORT_PATIENTS && plan != Plan.IMPORT_RUNS)
            query.setParameter("categories", categories(plan, bindings));
        return rows(query);
    }

    private static void requireRetained(Plan plan, Set<String> categories) {
        if (plan == null
                || !plan.retained()
                || categories == null
                || categories.isEmpty()
                || !io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory.wireNames()
                        .containsAll(categories)) invalid();
    }

    private static void retainedKey(Plan plan, String value) {
        if (!plan.validRetainedKey(value)) invalid();
    }

    private static long number(Object value) {
        if (!(value instanceof Number)) invalid();
        try {
            return new BigDecimal(value.toString()).longValueExact();
        } catch (NumberFormatException | ArithmeticException invalid) {
            throw new IllegalStateException("CDS_EXPORT_NATIVE_SCALAR_INVALID");
        }
    }

    private static boolean missing(Object value) {
        if (value instanceof Boolean flag) return flag;
        long number = number(value);
        if (number != 0 && number != 1) invalid();
        return number == 1;
    }

    private static void patient(int id) {
        if (id < 1) invalid();
    }

    private static void invalid() {
        throw new IllegalStateException("CDS_EXPORT_NATIVE_SOURCE_INVALID");
    }
}
