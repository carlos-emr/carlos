/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.LabManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import static io.github.carlos_emr.carlos.clinical.summary.ChartClinicalSummaryProvider.*;

/** Patient-scoped clinical source readers. Every module checks its own read permission before lookup. */
final class SupplementalClinicalSummarySources {
    /**
     * The collaborators of every module reader, handed in by the constructor (CLAUDE.md: constructor injection
     * for new code). They are suppliers because a module whose read access is denied must look up nothing:
     * a bean is fetched only when its module is read. {@link #fromSpring()} is the one place a bean is looked up,
     * for the no-argument production path.
     */
    record Beans(Supplier<MeasurementDao> measurements, Supplier<PatientLabRoutingDao> labRoutes, Supplier<LabManager> labs,
            Supplier<DocumentManager> documents, Supplier<FormsManager> forms,
            Supplier<HRMDocumentToDemographicDao> hrmRoutes, Supplier<HRMDocumentDao> hrmDocuments,
            Supplier<PreventionManager> preventions, Supplier<DxresearchDAO> problems,
            Supplier<ConsultationRequestDao> consultationRequests, Supplier<ConsultResponseDao> consultationResponses) {
        static Beans fromSpring() {
            return new Beans(() -> SpringUtils.getBean(MeasurementDao.class), () -> SpringUtils.getBean(PatientLabRoutingDao.class),
                    () -> SpringUtils.getBean(LabManager.class), () -> SpringUtils.getBean(DocumentManager.class),
                    () -> SpringUtils.getBean(FormsManager.class), () -> SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                    () -> SpringUtils.getBean(HRMDocumentDao.class), () -> SpringUtils.getBean(PreventionManager.class),
                    () -> SpringUtils.getBean(DxresearchDAO.class), () -> SpringUtils.getBean(ConsultationRequestDao.class),
                    () -> SpringUtils.getBean(ConsultResponseDao.class));
        }
    }

    private final SecurityInfoManager security;
    private final Beans beans;

    SupplementalClinicalSummarySources(SecurityInfoManager security, Beans beans) {
        this.security = Objects.requireNonNull(security);
        this.beans = Objects.requireNonNull(beans);
    }

    void append(LoggedInInfo user, int patient, ObjectNode artifact) {
        if (allowed(user, patient, artifact, "_measurement", "measurements")) measurements(patient, artifact);
        if (allowed(user, patient, artifact, "_lab", "labs")) labs(user, patient, artifact);
        if (allowed(user, patient, artifact, "_edoc", "documents")) documents(user, patient, artifact);
        if (allowed(user, patient, artifact, "_eform", "eforms")) eforms(user, patient, artifact);
        if (allowed(user, patient, artifact, "_form", "forms")) forms(user, patient, artifact);
        if (allowed(user, patient, artifact, "_hrm", "hospital_reports")) hospitalReports(user, patient, artifact);
        if (allowed(user, patient, artifact, "_prevention", "preventions")) preventions(user, patient, artifact);
        if (allowed(user, patient, artifact, "_con", "consultations")) consultations(patient, artifact);
        if (allowed(user, patient, artifact, "_dxresearch", "problems")) problems(patient, artifact);
    }

    private boolean allowed(LoggedInInfo user, int patient, ObjectNode artifact, String privilege, String module) {
        if (security.hasPrivilege(user, privilege, "r", patient)) return true;
        warning(artifact, module + "_unavailable", module.replace('_', ' ') + " are not included because read access is unavailable.");
        return false;
    }

    private void measurements(int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "measurements", "Recorded measurements and vital signs");
        var budget = new RecordBudget(MEASUREMENTS_PER_OVERVIEW);
        for (var measurement : beans.measurements().get().findByDemographicNo(patient)) {
            // The ownership check comes first and covers every row, read or not: a row of another patient is never skipped.
            requirePatient(patient, measurement.getDemographicId());
            if (!budget.admit()) {
                if (budget.listLeftOut()) {
                    extracted(artifact, patient, "measurement-" + measurement.getId(), "Measurement",
                            date(measurement.getDateObserved()), leftOutExtract(), claims);
                }
                continue;
            }
            String text = "Measurement: " + value(measurement.getType()) + "\nValue: " + value(measurement.getDataField())
                    + "\nMeasuring instruction: " + value(measurement.getMeasuringInstruction())
                    + "\nComments: " + value(measurement.getComments());
            record(artifact, patient, "measurement-" + measurement.getId(), "Measurement", date(measurement.getDateObserved()), text, claims);
        }
        budget.warn(artifact, "measurements");
    }

    private void labs(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "labs", "Recorded laboratory reports");
        Set<Integer> seen = new HashSet<>();
        int limited = 0;
        var budget = ClinicalSummaryTextExtractor.ExtractionBudget.forRecords(LAB_MESSAGES_PER_OVERVIEW);
        var manager = beans.labs().get();
        for (var route : beans.labRoutes().get().findByDemographicAndLabType(patient, PatientLabRoutingDao.HL7)) {
            requirePatient(patient, route.getDemographicNo());
            requirePatient(PatientLabRoutingDao.HL7, route.getLabType());
            if (!seen.add(route.getLabNo())) continue;
            String id = "lab-" + route.getLabNo();
            var message = manager.getHl7Message(user, route.getLabNo());
            if (message == null) {
                extracted(artifact, patient, id, "Laboratory report", "Not recorded",
                        new ClinicalSummaryTextExtractor.Extract("", false, "Linked laboratory report is unavailable."), claims);
                continue;
            }
            requirePatient(route.getLabNo(), message.getId());
            ClinicalSummaryTextExtractor.Extract extract;
            if (!budget.tryStart(0)) {
                limited++;
                extract = new ClinicalSummaryTextExtractor.Extract("", false, ClinicalSummaryTextExtractor.LIMIT_REASON);
            } else try {
                var parser = Factory.getHandler(message);
                StringBuilder text = new StringBuilder();
                boolean omitted = false;
                for (int obr = 0; obr < parser.getOBRCount(); obr++) {
                    text.append("\nReport: ").append(value(parser.getOBRName(obr)));
                    for (int comment = 0; comment < parser.getOBRCommentCount(obr); comment++) {
                        text.append("\nReport comment: ").append(value(parser.getOBRComment(obr, comment)));
                    }
                    for (int obx = 0; obx < parser.getOBXCount(obr); obx++) {
                        if ("ED".equals(parser.getOBXValueType(obr, obx)) || "RP".equals(parser.getOBXValueType(obr, obx))) {
                            omitted = true;
                            text.append("\nEmbedded attachment requires review of the original laboratory report.");
                            continue;
                        }
                        text.append("\nObservation: ").append(value(parser.getOBXName(obr, obx)))
                                .append("\nResult: ").append(value(parser.getOBXResult(obr, obx)))
                                .append("\nUnits: ").append(value(parser.getOBXUnits(obr, obx)))
                                .append("\nReference range: ").append(value(parser.getOBXReferenceRange(obr, obx)))
                                .append("\nAbnormal flag: ").append(value(parser.getOBXAbnormalFlag(obr, obx)))
                                .append("\nResult status: ").append(value(parser.getOBXResultStatus(obr, obx)))
                                .append("\nObservation time: ").append(value(parser.getTimeStamp(obr, obx)));
                        for (int comment = 0; comment < parser.getOBXCommentCount(obr, obx); comment++) {
                            text.append("\nObservation comment: ").append(value(parser.getOBXComment(obr, obx, comment)));
                        }
                    }
                }
                extract = new ClinicalSummaryTextExtractor.Extract(text.toString(), !omitted && !text.isEmpty(),
                        omitted ? "Embedded laboratory attachments were not extracted; review the original report."
                                : "Laboratory parser returned no readable observations.");
            } catch (RuntimeException unreadable) {
                extract = new ClinicalSummaryTextExtractor.Extract("", false, "Laboratory report could not be read; open the original.");
            }
            extracted(artifact, patient, id, "Laboratory report", date(message.getCreated()), extract, claims);
        }
        limitedRecords(artifact, "labs", limited, LAB_MESSAGES_PER_OVERVIEW);
        for (String type : new String[]{"MDS", "CML", "BCP", "Epsilon"}) {
            for (var route : beans.labRoutes().get().findByDemographicAndLabType(patient, type)) {
                requirePatient(patient, route.getDemographicNo());
                requirePatient(type, route.getLabType());
                extracted(artifact, patient, "lab-" + type + "-" + route.getLabNo(), "Legacy laboratory report", date(route.getCreated()),
                        new ClinicalSummaryTextExtractor.Extract("", false, "Legacy laboratory format has no summary text reader; open the original report."), claims);
            }
        }
    }

    private void documents(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "documents", "Chart documents");
        var manager = beans.documents().get();
        int skipped = 0;
        int limited = 0;
        // One budget per overview: a chart with hundreds of large PDFs is not read in full on a page view.
        var budget = ClinicalSummaryTextExtractor.ExtractionBudget.display();
        // This is the same program/facility-filtered list as the document UI. Public templates
        // are not patient evidence. Recheck the ownership relation before any file access.
        for (var document : EDocUtil.listDocs(user, "demographic", String.valueOf(patient), "all",
                EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE, "active")) {
            int documentId;
            try {
                documentId = Integer.parseInt(document.getDocId());
            } catch (NumberFormatException notANumber) {
                skipped++;
                continue;
            }
            var ownership = manager.getCtlDocumentByDocumentId(user, documentId);
            if (ownership == null || !ownership.isDemographicDocument()) throw new SecurityException("Document scope unavailable");
            requirePatient(patient, ownership.getId().getModuleId());
            requirePatient(documentId, ownership.getId().getDocumentNo());
            ClinicalSummaryTextExtractor.Extract extract;
            try {
                extract = ClinicalSummaryTextExtractor.document(document.getFileName(), document.getContentType(), budget);
                if (ClinicalSummaryTextExtractor.LIMIT_REASON.equals(extract.reason())) limited++;
            } catch (IOException | IllegalArgumentException | FileValidationException unreadable) {
                // A stored filename that is not one path component, or resolves outside DOCUMENT_DIR, marks only this
                // document unavailable; authorization failures are other SecurityExceptions and still propagate.
                extract = new ClinicalSummaryTextExtractor.Extract("", false, "Document content is unavailable or unreadable; open the original.");
            }
            extracted(artifact, patient, "document-" + documentId, value(document.getDescription()),
                    value(document.getObservationDate()), extract, claims);
        }
        skippedRows(artifact, "documents", skipped);
        if (limited > 0) {
            warning(artifact, "documents_extraction_limited", limited + " of the stored documents were not read for this overview "
                    + "because it reached its reading limit (at most "
                    + ClinicalSummaryTextExtractor.ExtractionBudget.DISPLAY_DOCUMENTS + " documents, "
                    + ClinicalSummaryTextExtractor.ExtractionBudget.DISPLAY_BYTES / (1024 * 1024) + " MiB or "
                    + ClinicalSummaryTextExtractor.ExtractionBudget.DISPLAY_TIME.toSeconds()
                    + " seconds). Open the originals; this extract is incomplete for documents.");
        }
    }

    private void eforms(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "eforms", "Stored electronic forms");
        var budget = new RecordBudget(EFORMS_PER_OVERVIEW);
        for (var form : beans.forms().get().findByDemographicId(user, patient)) {
            requirePatient(patient, form.getDemographicId());
            if (!form.isCurrent()) continue;
            // Parsing a stored form's HTML is the cost: only an admitted record has its data read and parsed.
            if (!budget.admit()) {
                if (budget.listLeftOut()) {
                    extracted(artifact, patient, "eform-" + form.getId(), value(form.getFormName()), date(form.getFormDate()),
                            leftOutExtract(), claims);
                }
                continue;
            }
            extracted(artifact, patient, "eform-" + form.getId(), value(form.getFormName()), date(form.getFormDate()),
                    ClinicalSummaryTextExtractor.html(form.getFormData()), claims);
        }
        budget.warn(artifact, "eforms");
    }

    private void forms(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "forms", "Stored encounter forms");
        int skipped = 0;
        var budget = new RecordBudget(FORMS_PER_OVERVIEW);
        for (var form : beans.forms().get().getEncounterFormsbyDemographicNumber(user, patient, true, false)) {
            requirePatient(String.valueOf(patient), form.getDemoNo());
            String table = form.getTable();
            int formId;
            try {
                formId = Integer.parseInt(form.getFormId());
            } catch (NumberFormatException notANumber) {
                skipped++;
                continue;
            }
            // A custom or damaged table name cannot be read safely: this row only, counted below.
            if (table == null || !table.matches("form[A-Za-z0-9_]+")) {
                skipped++;
                continue;
            }
            String id = table + "-" + formId;
            // Reading a form's record is a database query per form: only an admitted record gets a reader and a read.
            if (!budget.admit()) {
                if (budget.listLeftOut()) {
                    extracted(artifact, patient, id, value(form.getFormName()), value(form.getCreated()), leftOutExtract(), claims);
                }
                continue;
            }
            var reader = new FrmRecordFactory().factory(table.substring(4));
            ClinicalSummaryTextExtractor.Extract extract;
            if (reader == null) {
                extract = new ClinicalSummaryTextExtractor.Extract("", false, "No text reader is available for this form; open the original.");
            } else {
                try {
                    var fields = reader.getFormRecord(user, patient, formId);
                    requirePatient(String.valueOf(patient), fields.getProperty("demographic_no"));
                    StringBuilder text = new StringBuilder();
                    for (String key : new TreeSet<>(fields.stringPropertyNames())) {
                        text.append(key).append(": ").append(fields.getProperty(key)).append('\n');
                    }
                    extract = new ClinicalSummaryTextExtractor.Extract(text.toString(), false,
                            "Stored form fields only. Field names, calculated values and visual layout require review of the original form.");
                } catch (SQLException unreadable) {
                    extract = new ClinicalSummaryTextExtractor.Extract("", false, "Stored form could not be read; open the original.");
                }
            }
            extracted(artifact, patient, id, value(form.getFormName()), value(form.getCreated()), extract, claims);
        }
        skippedRows(artifact, "forms", skipped);
        budget.warn(artifact, "forms");
    }

    private void hospitalReports(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "hospital_reports", "Hospital reports");
        Set<Integer> seen = new HashSet<>();
        int skipped = 0;
        int limited = 0;
        var budget = ClinicalSummaryTextExtractor.ExtractionBudget.forRecords(HOSPITAL_REPORTS_PER_OVERVIEW);
        for (var route : beans.hrmRoutes().get().findByDemographicNo(String.valueOf(patient))) {
            requirePatient(patient, route.getDemographicNo());
            if (!seen.add(route.getHrmDocumentId())) continue;
            var document = beans.hrmDocuments().get().find(route.getHrmDocumentId());
            if (document == null) {
                // A link whose report was deleted or never imported: this row only, never the whole overview.
                skipped++;
                continue;
            }
            requirePatient(route.getHrmDocumentId(), document.getId());
            ClinicalSummaryTextExtractor.Extract extract;
            // Parsing a report reads and decodes its stored file: count and time are bounded like documents (F2).
            if (!budget.tryStart(0)) {
                limited++;
                extract = new ClinicalSummaryTextExtractor.Extract("", false, ClinicalSummaryTextExtractor.LIMIT_REASON);
            } else try {
                var report = HRMReportParser.parseReport(user, document.getId());
                StringBuilder text = new StringBuilder();
                boolean omitted = false;
                for (var received : report.getDocumentRoot().getPatientRecord().getReportsReceived()) {
                    String content = received.getContent() == null ? null : received.getContent().getTextContent();
                    if (content == null || content.isBlank()) {
                        omitted = true;
                    } else {
                        text.append("\nReport status: ").append(value(document.getReportStatus())).append('\n').append(content);
                    }
                }
                extract = new ClinicalSummaryTextExtractor.Extract(text.toString(), !omitted && !text.isEmpty(),
                        "Hospital report contains unreadable or binary content; open the original.");
            } catch (RuntimeException unreadable) {
                extract = new ClinicalSummaryTextExtractor.Extract("", false, "Hospital report could not be read; open the original.");
            }
            extracted(artifact, patient, "hrm-" + document.getId(), value(document.getDescription()), date(document.getReportDate()), extract, claims);
        }
        skippedRows(artifact, "hospital_reports", skipped);
        limitedRecords(artifact, "hospital_reports", limited, HOSPITAL_REPORTS_PER_OVERVIEW);
    }

    /** Parsing budgets per overview (hospital reports, laboratory messages): the count; the time limit is the extractor's. */
    static final int HOSPITAL_REPORTS_PER_OVERVIEW = 40;
    static final int LAB_MESSAGES_PER_OVERVIEW = 200;

    /*
     * The same budget for the other modules (#3630 F2): a count per module, plus the extractor's time limit, so no
     * module is read without a bound on every page view. The caps are far above a normal chart (a long-lived chart
     * has tens of encounter forms, up to a few hundred eForms, and, for a patient on a flowsheet, a few thousand
     * measurements over ten years); a chart past one is shown with a warning that says so and the original is one
     * click away. They are also the only thing standing between a page view and an unbounded read of a module whose
     * records are parsed or looked up one by one (eForms, encounter forms, preventions, problems), and between
     * the page and an unbounded size for the ones that are not (measurements, consultations).
     */
    static final int FORMS_PER_OVERVIEW = 200;
    static final int EFORMS_PER_OVERVIEW = 300;
    static final int MEASUREMENTS_PER_OVERVIEW = 3000;
    static final int PREVENTIONS_PER_OVERVIEW = 500;
    static final int PROBLEMS_PER_OVERVIEW = 500;
    static final int CONSULTATION_REQUESTS_PER_OVERVIEW = 300;
    static final int CONSULTATION_RESPONSES_PER_OVERVIEW = 300;
    /**
     * Of the records of one module left out by its budget, how many are still listed as sources that were not
     * extracted (so the clinician sees what is missing). The rest are only counted, in the warning: listing tens of
     * thousands of stubs would put back the page weight the cap exists to remove.
     */
    static final int LEFT_OUT_LISTED_PER_MODULE = 25;

    /** One module's reading budget for the overview: {@code cap} records within the extractor's time limit. */
    private static final class RecordBudget {
        private final ClinicalSummaryTextExtractor.ExtractionBudget budget;
        private final int cap;
        private int leftOut;

        RecordBudget(int cap) {
            this.cap = cap;
            this.budget = ClinicalSummaryTextExtractor.ExtractionBudget.forRecords(cap);
        }

        /** True when this record may be read; false counts it as left out (the caller then skips its parsing). */
        boolean admit() {
            if (budget.tryStart(0)) return true;
            leftOut++;
            return false;
        }

        /** Whether the record just refused by {@link #admit()} is still listed, as a source that was not extracted. */
        boolean listLeftOut() {
            return leftOut <= LEFT_OUT_LISTED_PER_MODULE;
        }

        /** The warning for this module, when anything was left out. */
        void warn(ObjectNode artifact, String module) {
            limitedRecords(artifact, module, leftOut, cap);
        }
    }

    /** A source that the budget left unread: only its identity and date, the reason it is not extracted, no content. */
    private static ClinicalSummaryTextExtractor.Extract leftOutExtract() {
        return new ClinicalSummaryTextExtractor.Extract("", false, ClinicalSummaryTextExtractor.LIMIT_REASON);
    }

    private static void limitedRecords(ObjectNode artifact, String module, int limited, int maximum) {
        if (limited <= 0) return;
        warning(artifact, module + "_extraction_limited", limited + " of the " + module.replace('_', ' ')
                + " were not read for this overview because it reached its reading limit (at most " + maximum
                + " records or "
                + ClinicalSummaryTextExtractor.ExtractionBudget.DISPLAY_TIME.toSeconds()
                + " seconds). Open the originals; this extract is incomplete for this module.");
    }

    /**
     * One unreadable row must not take the overview down. The count (never an id, a table name or any text) is
     * shown as a warning, so a clinician knows the module is incomplete. Cross-patient mismatches are not
     * "unreadable rows": {@link ChartClinicalSummaryProvider#requirePatient} still throws for those.
     */
    private static void skippedRows(ObjectNode artifact, String module, int skipped) {
        if (skipped <= 0) return;
        warning(artifact, module + "_rows_skipped", skipped + " of the " + module.replace('_', ' ')
                + " records could not be read and were skipped. Open the originals; this extract is incomplete for this module.");
    }

    private void preventions(LoggedInInfo user, int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "preventions", "Preventions and immunizations");
        var budget = new RecordBudget(PREVENTIONS_PER_OVERVIEW);
        for (var prevention : beans.preventions().get().getPreventionsByDemographicNo(user, patient)) {
            requirePatient(patient, prevention.getDemographicId());
            if (prevention.isDeleted()) continue;
            // Loading a prevention's extended properties is a lookup per record: only an admitted one is read.
            if (!budget.admit()) {
                if (budget.listLeftOut()) {
                    extracted(artifact, patient, "prevention-" + prevention.getId(), "Prevention",
                            date(prevention.getPreventionDate()), leftOutExtract(), claims);
                }
                continue;
            }
            StringBuilder text = new StringBuilder("Prevention: ").append(value(prevention.getPreventionType()))
                    .append("\nRefused: ").append(prevention.isRefused()).append("\nIneligible: ").append(prevention.isIneligible())
                    .append("\nCompleted externally: ").append(prevention.isCompletedExternally())
                    .append("\nRecorded next date: ").append(date(prevention.getNextDate()));
            prevention.setPreventionExtendedProperties();
            var fields = prevention.getPreventionExtendedProperties();
            for (String key : new TreeSet<>(fields.keySet())) text.append('\n').append(key).append(": ").append(value(fields.get(key)));
            record(artifact, patient, "prevention-" + prevention.getId(), "Prevention", date(prevention.getPreventionDate()), text.toString(), claims);
        }
        budget.warn(artifact, "preventions");
    }

    private void problems(int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "problems", "Recorded problem registry");
        var dao = beans.problems().get();
        var budget = new RecordBudget(PROBLEMS_PER_OVERVIEW);
        for (var problem : dao.findNonDeletedByDemographicNo(patient)) {
            requirePatient(patient, problem.getDemographicNo());
            // The description of a problem's code is a lookup per record: only an admitted one is read.
            if (!budget.admit()) {
                if (budget.listLeftOut()) {
                    extracted(artifact, patient, "problem-" + problem.getId(), "Problem registry entry",
                            date(problem.getStartDate()), leftOutExtract(), claims);
                }
                continue;
            }
            String text = "Recorded problem: " + value(dao.getDescription(problem.getCodingSystem(), problem.getDxresearchCode()))
                    + "\nCoding system: " + value(problem.getCodingSystem()) + "\nCode: " + value(problem.getDxresearchCode())
                    + "\nRecorded status: " + problem.getStatus() + "\nLast updated: " + date(problem.getUpdateDate());
            record(artifact, patient, "problem-" + problem.getId(), "Problem registry entry", date(problem.getStartDate()), text, claims);
        }
        budget.warn(artifact, "problems");
    }

    private void consultations(int patient, ObjectNode artifact) {
        ArrayNode claims = section(artifact, "consultations", "Consultation requests and responses");
        var requests = new RecordBudget(CONSULTATION_REQUESTS_PER_OVERVIEW);
        for (var consult : beans.consultationRequests().get().findByDemographicNo(patient)) {
            requirePatient(patient, consult.getDemographicId());
            if (!requests.admit()) {
                if (requests.listLeftOut()) {
                    extracted(artifact, patient, "consult-request-" + consult.getId(), "Consultation request",
                            date(consult.getReferralDate()), leftOutExtract(), claims);
                }
                continue;
            }
            String text = "Referral reason: " + value(consult.getReasonForReferral())
                    + "\nClinical information: " + value(consult.getClinicalInfo())
                    + "\nRecorded medications: " + value(consult.getCurrentMeds())
                    + "\nRecorded allergies: " + value(consult.getAllergies())
                    + "\nConcurrent problems: " + value(consult.getConcurrentProblems())
                    + "\nStatus: " + value(consult.getStatus()) + " " + value(consult.getStatusText())
                    + "\nUrgency: " + value(consult.getUrgency())
                    + "\nAppointment: " + date(consult.getAppointmentDate())
                    + "\nFollow-up: " + date(consult.getFollowUpDate());
            record(artifact, patient, "consult-request-" + consult.getId(), "Consultation request", date(consult.getReferralDate()), text, claims);
        }
        requests.warn(artifact, "consultation_requests");
        var responses = new RecordBudget(CONSULTATION_RESPONSES_PER_OVERVIEW);
        for (var consult : beans.consultationResponses().get().findByDemographicNo(patient)) {
            requirePatient(patient, consult.getDemographicNo());
            if (!responses.admit()) {
                if (responses.listLeftOut()) {
                    extracted(artifact, patient, "consult-response-" + consult.getId(), "Consultation response",
                            date(consult.getResponseDate()), leftOutExtract(), claims);
                }
                continue;
            }
            String text = "Referral reason: " + value(consult.getReferralReason())
                    + "\nClinical information: " + value(consult.getClinicalInfo())
                    + "\nExamination: " + value(consult.getExamination()) + "\nImpression: " + value(consult.getImpression())
                    + "\nPlan: " + value(consult.getPlan()) + "\nRecorded medications: " + value(consult.getCurrentMeds())
                    + "\nRecorded allergies: " + value(consult.getAllergies())
                    + "\nConcurrent problems: " + value(consult.getConcurrentProblems())
                    + "\nStatus: " + value(consult.getStatus()) + "\nUrgency: " + value(consult.getUrgency())
                    + "\nAppointment: " + date(consult.getAppointmentDate()) + "\nAppointment note: " + value(consult.getAppointmentNote())
                    + "\nFollow-up: " + date(consult.getFollowUpDate());
            record(artifact, patient, "consult-response-" + consult.getId(), "Consultation response", date(consult.getResponseDate()), text, claims);
        }
        responses.warn(artifact, "consultation_responses");
    }

    private static void record(ObjectNode artifact, int patient, String id, String title, String date, String text, ArrayNode claims) {
        addRecord(artifact, "demographic-" + patient, id, title, date, text, text, title, claims);
    }

    private static void extracted(ObjectNode artifact, int patient, String id, String title, String date,
            ClinicalSummaryTextExtractor.Extract extract, ArrayNode claims) {
        if (extract.text() == null || extract.text().isBlank()) {
            addSource(artifact, "demographic-" + patient, id, title, date, "Content not extracted. " + extract.reason(), false);
            ObjectNode coverage = (ObjectNode) artifact.get("coverage").get(artifact.get("coverage").size() - 1);
            coverage.put("status", "excluded").put("reason", extract.reason());
        } else {
            record(artifact, patient, id, title, date, extract.text(), claims);
        }
        if (!extract.complete()) {
            ((ArrayNode) artifact.get("validation")).addObject().put("severity", "warning")
                    .put("code", "source_extraction_incomplete").put("message", extract.reason()).putArray("source_ids").add(id);
        }
    }
}
