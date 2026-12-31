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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The one reviewed grouping of data-summary (DOCUMENT) tables into exported records. Every
 * DOCUMENT table of the source catalogue has exactly one {@link Rule}; there is no fallback, and
 * {@code CdsExportDataSummaryRegistryUnitTest} fails the build when the catalogue and this registry
 * disagree.
 *
 * <p>A <em>root</em> table makes one record per row: an encounter-form revision, an eForm instance,
 * a consultation request or response, a tickler, an e-mail, a fax, a message, a consent and so on.
 * A <em>child</em> table's row joins the one record its link columns name (a tickler comment
 * joins its tickler; a Rourke checkbox value joins the Rourke revision its form_name and form_id
 * name). A child row whose parent is not part of this chart, or whose link names more than one
 * candidate record, becomes its own record instead of being guessed into one.
 *
 * <p>The CDS 5.2 {@code ReportClass} of each kind is a reviewed choice recorded here; the maintainer
 * may change it per kind without touching capture or emission.
 *
 * @since 2026-11-13
 */
public final class CdsExportDataSummaryRegistry {
    private static final String FORM_ID_COLUMN = "form_id";
    public static final String ENGINE_REVISIONS = "native_form_revision";
    private static final String ROURKE_2017_TABLE = "formRourke2017";

    /** One exported record kind: its SubClass label and its CDS 5.2 ReportClass. */
    public enum Kind {
        ENCOUNTER_FORM("Encounter form", "Medical Records Report"),
        EFORM("eForm", "Medical Records Report"),
        CONSULTATION_REQUEST("Consultation request", "Other Letter"),
        CONSULTATION_RESPONSE("Consultation response", "Consultant Report"),
        CONSULTATION_REQUEST_VERSION("Archived consultation", "Other Letter"),
        EREFERRAL("eReferral", "Other Letter"),
        DIGITAL_SIGNATURE("Digital signature", "Medical Records Report"),
        TICKLER("Tickler", "Medical Records Report"),
        EMAIL("E-mail", "Other Letter"),
        FAX("Fax transmission", "Other Letter"),
        MESSAGE("Message", "Other Letter"),
        PATIENT_PROFILE("Cumulative patient profile", "Medical Records Report"),
        PATIENT_PHOTO("Patient photo", "Medical Records Report"),
        CONSENT("Consent", "Medical Records Report"),
        WAITING_LIST("Waiting list entry", "Medical Records Report"),
        WORKFLOW("Workflow", "Medical Records Report"),
        PROGRAM_REFERRAL("Program referral", "Medical Records Report"),
        JOINT_ADMISSION("Joint admission", "Medical Records Report"),
        PROGRAM_RESTRICTION("Program restriction", "Medical Records Report"),
        PROGRAM_QUEUE("Program queue entry", "Medical Records Report"),
        PROGRAM_ADMISSION("Program admission", "Medical Records Report"),
        LEGACY_ENCOUNTER("Legacy encounter", "Medical Records Report"),
        IMMUNIZATION_SCHEDULE("Immunization schedule", "Medical Records Report"),
        PATIENT_RELATIONSHIP("Patient relationship", "Medical Records Report"),
        MDS_LAB_REPORT("MDS laboratory report", "Lab Report"),
        CML_LAB_REPORT("CML laboratory report", "Lab Report"),
        PATHNET_LAB_REPORT("PathNet laboratory report", "Lab Report"),
        LAB_REQUISITION_LINK("Laboratory requisition link", "Lab Report");

        private final String label;
        private final String reportClass;

        Kind(String label, String reportClass) {
            this.label = label;
            this.reportClass = reportClass;
        }

        public String label() {
            return label;
        }

        /** A value of the CDS 5.2 {@code cdsd:reportClass} enumeration. */
        public String reportClass() {
            return reportClass;
        }
    }

    /**
     * How a binary column is shown. Every binary value also shows its stored size and SHA-256.
     * {@code IMAGE}: the bytes, or their strict Base64 decoding, are embedded when they carry a PNG,
     * JPEG or GIF signature. {@code BASE64_TEXT}: the strict Base64 decoding is shown as text when it
     * is valid UTF-8 (CARLOS stores e-mail bodies this way). {@code ENCRYPTED_SIGNATURE}: a stored
     * signature image, which CARLOS keeps encrypted; the summary says so, and embeds the image only
     * as the stored value decrypts through the chart's own path (never the stored ciphertext), or
     * says it could not be decrypted ({@code SIGNATURE_UNAVAILABLE}).
     */
    public enum BinaryPresentation {
        IMAGE,
        BASE64_TEXT,
        ENCRYPTED_SIGNATURE
    }

    /**
     * A child row joins the record of {@code parent} whose {@code parentColumns} equal its
     * {@code childColumns} (exact captured text); {@code constantColumn}, when set, must hold the
     * specified discriminator (by default the parent table name). The parent is a root, or a child registered earlier (a PathNet result
     * joins its OBR, which joins its PID, which joins the report): the row then joins whichever
     * record its parent row joined.
     */
    public record Link(
            String parent,
            List<String> childColumns,
            List<String> parentColumns,
            String constantColumn,
            String discriminator) {
        public Link(String parent, List<String> childColumns, List<String> parentColumns, String constantColumn) {
            this(parent, childColumns, parentColumns, constantColumn, constantColumn == null ? null : parent);
        }

        public Link {
            if ((constantColumn == null) != (discriminator == null))
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
            Objects.requireNonNull(parent);
            childColumns = List.copyOf(childColumns);
            parentColumns = List.copyOf(parentColumns);
            if (childColumns.isEmpty() || childColumns.size() != parentColumns.size())
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_LINK_INVALID");
        }
    }

    /**
     * The clinical date of a record: {@code dateColumn} (a date or date-time) and, when the table
     * stores the time separately, {@code timeColumn}. Columns hold the clinic's wall-clock time
     * unless {@code utc} says that the date-time in {@code dateColumn} is stored in UTC.
     */
    public record Event(String dateColumn, String timeColumn, boolean utc) {
        Event(String dateColumn, String timeColumn) {
            this(dateColumn, timeColumn, false);
        }

        /** A date-time column whose writer stores UTC. */
        static Event inUtc(String column) {
            return new Event(column, null, true);
        }
    }

    /**
     * The reviewed rule of one table. A root has no links; a child has one or more candidate
     * parents. {@code revisioned} roots number their rows "revision n of m" in identity order:
     * across the patient's rows of the table, or, with a {@code revisionGroup} column, among the
     * rows that share its value (the archived versions of one consultation request).
     */
    public record Rule(
            String table,
            Kind kind,
            boolean revisioned,
            List<Link> links,
            Event event,
            Map<String, BinaryPresentation> binaries,
            String revisionGroup) {
        public Rule {
            Objects.requireNonNull(table);
            Objects.requireNonNull(kind);
            links = List.copyOf(links);
            binaries = Map.copyOf(binaries);
            if (revisionGroup != null && (!revisioned || !links.isEmpty()))
                throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_RULE_INVALID");
        }

        public Rule(
                String table,
                Kind kind,
                boolean revisioned,
                List<Link> links,
                Event event,
                Map<String, BinaryPresentation> binaries) {
            this(table, kind, revisioned, links, event, binaries, null);
        }

        public boolean root() {
            return links.isEmpty();
        }
    }

    /** Encounter-form tables: every saved row is one revision of the form. */
    static final List<String> FORMS =
            List.of(
                    "form2MinWalk",
                    "formAdfV2",
                    "formAlpha",
                    "formAnnual",
                    "formAnnualV2",
                    "formBCAR",
                    "formBCAR2007",
                    "formBCAR2012",
                    "formBCAR2020",
                    "formBCBirthSumMo",
                    "formBCBirthSumMo2008",
                    "formBCClientChartChecklist",
                    "formBCHP",
                    "formBCINR",
                    "formBCNewBorn",
                    "formBCNewBorn2008",
                    "formBPMH",
                    "formCaregiver",
                    "formCESD",
                    "formchf",
                    "formConsult",
                    "formCostQuestionnaire",
                    "formCounseling",
                    "formDischargeSummary",
                    "formFalls",
                    "formGripStrength",
                    "formGrowth0_36",
                    "formGrowthChart",
                    "formHomeFalls",
                    "formImmunAllergy",
                    "formIntakeInfo",
                    "formInternetAccess",
                    "formInvoice",
                    "formLabReq",
                    "formLabReq07",
                    "formLabReq10",
                    "formLateLifeFDIDisability",
                    "formLateLifeFDIFunction",
                    "formMentalHealth",
                    "formMentalHealthForm1",
                    "formMentalHealthForm14",
                    "formMentalHealthForm42",
                    "formMMSE",
                    "formPalliativeCare",
                    "formPeriMenopausal",
                    "formPositionHazard",
                    "formreceptionassessment",
                    "formRhImmuneGlobulin",
                    "formRourke",
                    "formRourke2006",
                    "formRourke2009",
                    ROURKE_2017_TABLE,
                    "formRourke2020",
                    "formSatisfactionScale",
                    "formSelfAdministered",
                    "formSelfAssessment",
                    "formSelfEfficacy",
                    "formSelfManagement",
                    "formSF36",
                    "formSF36Caregiver",
                    "formTreatmentPref",
                    "formVTForm",
                    "wcb");

    private static final Map<String, Rule> RULES = rules();

    private CdsExportDataSummaryRegistry() {}

    /** Every registered table, in registration order (roots before their children). */
    public static Set<String> tables() {
        return RULES.keySet();
    }

    /**
     * Columns whose stored value is an access credential rather than chart content: the password
     * a recipient enters to open an encrypted e-mail, and its hint. The summary says that a value
     * is held and withheld, never prints it, and the field is assessed OPERATIONAL under {@link
     * #WITHHELD_RULE}. Everything else of the record is printed exactly.
     */
    private static final Map<String, Set<String>> WITHHELD =
            Map.of("emailLog", Set.of("password", "passwordClue"));

    /** The assessment rule of a withheld credential value. */
    public static final String WITHHELD_RULE = "CARLOS_DATA_SUMMARY_CREDENTIAL_WITHHELD";

    /** True when the column's value is a credential the summary never prints. */
    public static boolean withheld(String table, String column) {
        return WITHHELD.getOrDefault(table, Set.of()).contains(column);
    }

    /**
     * The rule of a registered table.
     *
     * @throws IllegalArgumentException for a table without a reviewed rule
     */
    public static Rule rule(String table) {
        var rule = RULES.get(table);
        if (rule == null)
            throw new IllegalArgumentException("CDS_EXPORT_DATA_SUMMARY_TABLE_UNREGISTERED");
        return rule;
    }

    /** Only reviewed original form tables share the numeric record and ledger contract. */
    public static boolean formRoot(String table) {
        return FORMS.contains(table);
    }

    /** Include empty relations so an uncaptured table cannot look like an unanswered question. */
    public static List<String> formChildren(String table) {
        return RULES.values().stream()
                .filter(rule -> rule.links().stream().anyMatch(link -> link.parent().equals(table)))
                .map(Rule::table).toList();
    }

    private static Map<String, Rule> rules() {
        var rules = new LinkedHashMap<String, Rule>();
        for (String form : FORMS)
            root(rules, form, Kind.ENCOUNTER_FORM, true, new Event("formCreated", null), Map.of());
        // Forms of the generic engine: the revisions of one record are numbered together.
        rules.put(
                ENGINE_REVISIONS,
                new Rule(
                        ENGINE_REVISIONS,
                        Kind.ENCOUNTER_FORM,
                        true,
                        List.of(),
                        new Event("recorded_at", null),
                        Map.of(),
                        "instance_id"));
        child(
                rules,
                "native_form_answer",
                Kind.ENCOUNTER_FORM,
                null,
                new Link(
                        ENGINE_REVISIONS,
                        List.of("demographic_no", "revision_id"),
                        List.of("demographic_no", "revision_id"),
                        null));
        // Children of encounter-form revisions.
        child(
                rules,
                "form_boolean_value",
                Kind.ENCOUNTER_FORM,
                null,
                new Link(ROURKE_2017_TABLE, List.of(FORM_ID_COLUMN), List.of("ID"), "form_name"),
                new Link("formRourke2020", List.of(FORM_ID_COLUMN), List.of("ID"), "form_name"));
        child(
                rules,
                "native_form_note",
                Kind.ENCOUNTER_FORM,
                null,
                new Link(ROURKE_2017_TABLE, List.of("demographic_no", FORM_ID_COLUMN),
                        List.of("demographic_no", "ID"), "form_class", "Rourke2017"));
        child(
                rules,
                "formBCAR2020Data",
                Kind.ENCOUNTER_FORM,
                new Event("field_edited", null),
                new Link("formBCAR2020", List.of(FORM_ID_COLUMN), List.of("id"), null));
        child(
                rules,
                "formBCAR2020Text",
                Kind.ENCOUNTER_FORM,
                new Event("field_edited", null),
                new Link("formBCAR2020", List.of(FORM_ID_COLUMN), List.of("id"), null));
        // The annual review planner is opened from these three forms with their revision id.
        child(
                rules,
                "desannualreviewplan",
                Kind.ENCOUNTER_FORM,
                new Event("des_date", "des_time"),
                new Link("formAnnual", List.of("form_no"), List.of("ID"), null),
                new Link("formAnnualV2", List.of("form_no"), List.of("ID"), null),
                new Link("formAdfV2", List.of("form_no"), List.of("ID"), null));
        // The antenatal planner is opened from the BC antenatal record pages with their id.
        child(
                rules,
                "desaprisk",
                Kind.ENCOUNTER_FORM,
                new Event("desaprisk_date", "desaprisk_time"),
                new Link("formBCAR", List.of("form_no"), List.of("ID"), null),
                new Link("formBCAR2007", List.of("form_no"), List.of("ID"), null),
                new Link("formBCAR2012", List.of("form_no"), List.of("ID"), null));
        root(rules, "workflow", Kind.WORKFLOW, false, new Event("create_date_time", null), Map.of());
        // eForms.
        root(rules, "eform_data", Kind.EFORM, false, new Event("form_date", "form_time"), Map.of());
        child(
                rules,
                "eform_values",
                Kind.EFORM,
                null,
                new Link("eform_data", List.of("fdid"), List.of("fdid"), null));
        child(
                rules,
                "EFormDocs",
                Kind.EFORM,
                new Event("attach_date", null),
                new Link("eform_data", List.of("fdid"), List.of("fdid"), null));
        // Consultations.
        root(
                rules,
                "consultationRequests",
                Kind.CONSULTATION_REQUEST,
                false,
                new Event("referalDate", null),
                Map.of());
        child(
                rules,
                "consultationRequestExt",
                Kind.CONSULTATION_REQUEST,
                new Event("dateCreated", null),
                new Link(
                        "consultationRequests",
                        List.of("requestId"),
                        List.of("requestId"),
                        null));
        child(
                rules,
                "consultdocs",
                Kind.CONSULTATION_REQUEST,
                new Event("attach_date", null),
                new Link(
                        "consultationRequests",
                        List.of("requestId"),
                        List.of("requestId"),
                        null));
        // Earlier versions of a request: each update copies the request (and its extensions)
        // here first. Numbered among the archived versions of the same request.
        rules.put(
                "consultationRequestsArchive",
                new Rule(
                        "consultationRequestsArchive",
                        Kind.CONSULTATION_REQUEST_VERSION,
                        true,
                        List.of(),
                        new Event("referalDate", null),
                        Map.of(),
                        "requestId"));
        child(
                rules,
                "consultationRequestExtArchive",
                Kind.CONSULTATION_REQUEST_VERSION,
                new Event("dateCreated", null),
                new Link(
                        "consultationRequestsArchive",
                        List.of("consultationRequestArchiveId"),
                        List.of("Id"),
                        null));
        root(
                rules,
                "consultationResponse",
                Kind.CONSULTATION_RESPONSE,
                false,
                new Event("responseDate", null),
                Map.of());
        child(
                rules,
                "consultResponseDoc",
                Kind.CONSULTATION_RESPONSE,
                new Event("attachDate", null),
                new Link(
                        "consultationResponse",
                        List.of("responseId"),
                        List.of("responseId"),
                        null));
        // The signature row names its module but not the record; it stays its own summary. Its
        // image is stored encrypted (DigitalSignatureManagerImpl): never shown as an image as stored.
        root(
                rules,
                "DigitalSignature",
                Kind.DIGITAL_SIGNATURE,
                false,
                new Event("dateSigned", null),
                Map.of("signatureImage", BinaryPresentation.ENCRYPTED_SIGNATURE));
        // Ticklers with their comments, updates and attachment references.
        root(rules, "tickler", Kind.TICKLER, false, new Event("service_date", null), Map.of());
        for (String table : List.of("tickler_comments", "tickler_update"))
            child(
                    rules,
                    table,
                    Kind.TICKLER,
                    new Event("update_date", null),
                    new Link("tickler", List.of("tickler_no"), List.of("tickler_no"), null));
        child(
                rules,
                "ticklerdocs",
                Kind.TICKLER,
                new Event("attach_date", null),
                new Link("tickler", List.of("tickler_id"), List.of("tickler_no"), null));
        // Messages.
        root(
                rules,
                "emailLog",
                Kind.EMAIL,
                false,
                new Event("timestamp", null),
                Map.of(
                        "body", BinaryPresentation.BASE64_TEXT,
                        "internalComment", BinaryPresentation.BASE64_TEXT));
        child(
                rules,
                "emailAttachment",
                Kind.EMAIL,
                null,
                new Link("emailLog", List.of("logId"), List.of("id"), null));
        // Ontario eReferral / eConsult clinical records. Their tables store UTC.
        root(
                rules,
                "ereferral_request",
                Kind.EREFERRAL,
                false,
                Event.inUtc("created_at"),
                Map.of());
        child(
                rules,
                "ereferral_communication",
                Kind.EREFERRAL,
                Event.inUtc("sent_at"),
                new Link("ereferral_request", List.of("ereferral_request_id"), List.of("id"), null));
        child(
                rules,
                "ereferral_questionnaire_response",
                Kind.EREFERRAL,
                Event.inUtc("authored_at"),
                new Link("ereferral_request", List.of("ereferral_request_id"), List.of("id"), null));
        root(rules, "faxes", Kind.FAX, false, new Event("stamp", null), Map.of());
        root(rules, "messagetbl", Kind.MESSAGE, false, new Event("thedate", "theime"), Map.of());
        child(
                rules,
                "msgDemoMap",
                Kind.MESSAGE,
                null,
                new Link("messagetbl", List.of("messageID"), List.of("messageid"), null));
        // Patient records with no CDS element of their own.
        root(
                rules,
                "casemgmt_cpp",
                Kind.PATIENT_PROFILE,
                false,
                new Event("update_date", null),
                Map.of());
        root(
                rules,
                "client_image",
                Kind.PATIENT_PHOTO,
                false,
                new Event("update_date", null),
                Map.of("contents", BinaryPresentation.IMAGE));
        root(rules, "Consent", Kind.CONSENT, false, new Event("consent_date", null), Map.of());
        root(
                rules,
                "waitingList",
                Kind.WAITING_LIST,
                false,
                new Event("onListSince", null),
                Map.of());
        root(
                rules,
                "client_referral",
                Kind.PROGRAM_REFERRAL,
                false,
                new Event("referral_date", null),
                Map.of());
        root(
                rules,
                "clinical_program_referral",
                Kind.PROGRAM_REFERRAL,
                false,
                new Event("referred_at", null),
                Map.of());
        root(
                rules,
                "joint_admissions",
                Kind.JOINT_ADMISSION,
                false,
                new Event("admission_date", null),
                Map.of());
        root(
                rules,
                "program_client_restriction",
                Kind.PROGRAM_RESTRICTION,
                false,
                new Event("start_date", null),
                Map.of());
        root(
                rules,
                "program_queue",
                Kind.PROGRAM_QUEUE,
                false,
                new Event("referral_date", null),
                Map.of());
        // Only admissions with an admission or discharge narrative or a discharge reason are
        // read (the table's clinical remainders); the rest is program membership.
        root(
                rules,
                "admission",
                Kind.PROGRAM_ADMISSION,
                false,
                new Event("admission_date", null),
                Map.of());
        legacy(rules);
        return Collections.unmodifiableMap(rules);
    }

    /**
     * Records of older OSCAR releases that CARLOS still shows: the pre-CME encounter (every saved
     * eChart row is a revision), the encounter immunization schedule (each save archives the
     * previous one), the patient relationships of the classic demographic page, and the legacy
     * laboratory formats with their segments.
     */
    private static void legacy(Map<String, Rule> rules) {
        root(rules, "eChart", Kind.LEGACY_ENCOUNTER, true, new Event("timeStamp", null), Map.of());
        root(
                rules,
                "immunizations",
                Kind.IMMUNIZATION_SCHEDULE,
                true,
                new Event("save_date", null),
                Map.of());
        root(
                rules,
                "relationships",
                Kind.PATIENT_RELATIONSHIP,
                false,
                new Event("creation_date", null),
                Map.of());
        // MDS: one report per message header; every segment names it by segmentID.
        root(rules, "mdsMSH", Kind.MDS_LAB_REPORT, false, new Event("dateTime", null), Map.of());
        for (String table :
                List.of(
                        "mdsPID", "mdsPV1", "mdsOBR", "mdsOBX", "mdsNTE", "mdsZMC", "mdsZMN",
                        "mdsZRG"))
            child(
                    rules,
                    table,
                    Kind.MDS_LAB_REPORT,
                    null,
                    new Link("mdsMSH", List.of("segmentID"), List.of("segmentID"), null));
        // CML: one report per patient section of an upload, with its test lines and the upload's
        // header (one header may serve several reports; it then stands as its own record).
        root(
                rules,
                "labPatientPhysicianInfo",
                Kind.CML_LAB_REPORT,
                false,
                new Event("service_date", null),
                Map.of());
        child(
                rules,
                "labTestResults",
                Kind.CML_LAB_REPORT,
                null,
                new Link(
                        "labPatientPhysicianInfo",
                        List.of("labPatientPhysicianInfo_id"),
                        List.of("id"),
                        null));
        child(
                rules,
                "labReportInformation",
                Kind.CML_LAB_REPORT,
                null,
                new Link(
                        "labPatientPhysicianInfo",
                        List.of("id"),
                        List.of("labReportInfo_id"),
                        null));
        // BC PathNet: one report per message, with its header, patient segment, the legacy
        // patient link, orders, requests and results.
        root(
                rules,
                "hl7_message",
                Kind.PATHNET_LAB_REPORT,
                false,
                new Event("date_time", null),
                Map.of());
        for (String table : List.of("hl7_msh", "hl7_pid"))
            child(
                    rules,
                    table,
                    Kind.PATHNET_LAB_REPORT,
                    null,
                    new Link("hl7_message", List.of("message_id"), List.of("message_id"), null));
        for (String table : List.of("hl7_link", "hl7_orc", "hl7_obr"))
            child(
                    rules,
                    table,
                    Kind.PATHNET_LAB_REPORT,
                    null,
                    new Link("hl7_pid", List.of("pid_id"), List.of("pid_id"), null));
        child(
                rules,
                "hl7_obx",
                Kind.PATHNET_LAB_REPORT,
                new Event("observation_date_time", null),
                new Link("hl7_obr", List.of("obr_id"), List.of("obr_id"), null));
        // The requisition a lab report was linked to (an HL7 or a CML report).
        root(
                rules,
                "labRequestReportLink",
                Kind.LAB_REQUISITION_LINK,
                false,
                new Event("request_date", null),
                Map.of());
    }

    private static void root(
            Map<String, Rule> rules,
            String table,
            Kind kind,
            boolean revisioned,
            Event event,
            Map<String, BinaryPresentation> binaries) {
        if (rules.putIfAbsent(table, new Rule(table, kind, revisioned, List.of(), event, binaries))
                != null) throw new IllegalStateException("CDS_EXPORT_DATA_SUMMARY_RULE_DUPLICATE");
    }

    private static void child(
            Map<String, Rule> rules, String table, Kind kind, Event event, Link... links) {
        if (rules.putIfAbsent(table, new Rule(table, kind, false, List.of(links), event, Map.of()))
                != null) throw new IllegalStateException("CDS_EXPORT_DATA_SUMMARY_RULE_DUPLICATE");
    }
}
