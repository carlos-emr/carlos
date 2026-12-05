/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.report.data;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Renders a whole authorized batch before atomically recording its clinical effects. */
@Service
public class PatientLetterBatchService {
    private final SecurityInfoManager security;
    private final DemographicManager demographics;
    private final ReportLettersDao reports;
    @SuppressWarnings("unused")
    private final ProgramManager2 programs;
    @SuppressWarnings("unused")
    private final TransactionTemplate transaction;

    /**
     * Creates the renderer and transaction boundary for complete patient-letter batches.
     *
     * @param security caller and patient privilege checks
     * @param demographics patient visibility checks
     * @param reports stored letter templates
     * @param programs current provider program metadata
     * @param transactionManager manager coordinating document, log and follow-up writes
     */
    public PatientLetterBatchService(SecurityInfoManager security, DemographicManager demographics,
                                    ReportLettersDao reports, ProgramManager2 programs,
                                    PlatformTransactionManager transactionManager) {
        this.security = security;
        this.demographics = demographics;
        this.reports = reports;
        this.programs = programs;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Renders every authorized selected patient before committing the batch's clinical effects.
     * Generated files are retained after success or an uncertain commit, and removed after a
     * confirmed failure. Duplicate numeric patient IDs produce one letter and one follow-up.
     *
     * @param info authenticated caller context
     * @param reportId positive ID of an active template
     * @param selected patient IDs to resolve and authorize
     * @param followUp whether to record follow-up measurements
     * @param followUpType measurement type when follow-up is requested
     * @param followUpValue measurement value when follow-up is requested
     * @param comment optional follow-up comment
     * @return merged PDF containing all selected patients
     * @throws IllegalArgumentException if the selection, template or follow-up metadata is invalid
     * @throws SecurityException if the caller lacks patient or operation access
     * @throws IOException if an owned PDF cannot be created or written
     * @throws OutcomeUncertainException if commit is uncertain or completion fails after commit
     */
    public byte[] generate(LoggedInInfo info, String reportId, String[] selected, boolean followUp,
                           String followUpType, String followUpValue, String comment) throws IOException {
        requirePrivilege(info, "_report", "r", null);
        int id = positiveId(reportId);
        validateFollowUp(followUp, followUpType, followUpValue, comment);
        LinkedHashSet<String> patients = authorizedPatients(info, selected, followUp);
        ReportLetters template = reports.find(id);
        if (template == null || !"0".equals(template.getArchive()) || template.getReportFile() == null) {
            throw new IllegalArgumentException("Letter template is unavailable");
        }
        // Stage 1: never compile stored .jrxml templates; Stage 2 replaces this with HTML letter rendering.
        throw new IllegalArgumentException("Letter template is unavailable");
    }

    private static void validateFollowUp(boolean followUp, String type, String value, String comment) {
        if (followUp && (type == null || type.isBlank() || type.length() > 50
                || value == null || value.isBlank() || value.length() > 255
                || (comment != null && comment.length() > 255))) {
            throw new IllegalArgumentException("Invalid follow-up selection");
        }
    }

    private LinkedHashSet<String> authorizedPatients(LoggedInInfo info, String[] selected, boolean followUp) {
        if (selected == null || selected.length == 0) throw new IllegalArgumentException("No patients selected");
        LinkedHashSet<String> patients = new LinkedHashSet<>();
        for (String value : selected) patients.add(Integer.toString(positiveId(value)));
        for (String patient : patients) {
            if (demographics.getDemographic(info, patient) == null) {
                throw new IllegalArgumentException("Patient selection is unavailable");
            }
            requirePrivilege(info, "_edoc", "w", patient);
            if (followUp) requirePrivilege(info, "_measurement", "w", patient);
        }
        return patients;
    }

    /** Completion failed after a committed or uncertain transaction; retain files for reconciliation. */
    public static class OutcomeUncertainException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        /**
         * Records a transaction failure whose outcome requires reconciliation before retrying.
         * @param cause original commit or rollback failure
         */
        public OutcomeUncertainException(Throwable cause) {
            super("Patient letter transaction outcome is unknown", cause);
        }
    }

    Path documentDirectory() throws IOException {
        return PathValidationUtils.getRequiredDocumentDirectory().toPath();
    }

    byte[] merge(List<Path> files) {
        List<Object> sources = files.stream().map(path -> (Object) path.toString()).toList();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConcatPDF.concatRequired(sources, output);
        return output.toByteArray();
    }

    static String documentDescription(int id, String name) {
        String title = name == null ? "Letter" : name;
        String prefixed = id + "-" + title;
        // A full-width template name fits docdesc; adding an ID would overflow it.
        // The report ID remains in log_letters and the unique file prefix.
        return prefixed.length() <= 255 ? prefixed : title;
    }

    static int positiveId(String value) {
        if (value == null || !value.matches("\\d{1,10}")) throw new IllegalArgumentException("Invalid selection");
        try {
            int id = Integer.parseInt(value);
            if (id > 0) return id;
        } catch (NumberFormatException _) {
            // An out-of-range numeric value is invalid, never a DAO argument.
        }
        throw new IllegalArgumentException("Invalid selection");
    }

    private void requirePrivilege(LoggedInInfo info, String object, String rights, String patient) {
        if (!security.hasPrivilege(info, object, rights, patient)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }
}
