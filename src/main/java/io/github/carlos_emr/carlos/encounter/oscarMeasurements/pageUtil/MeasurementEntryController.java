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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.casemgmt.web.EncounterDraftService;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBeanHandler;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The entry of a patient's readings: the form of a measurement group, and the save that this form shares with the
 * entry window of the flowsheets.
 */
@Controller
public class MeasurementEntryController {

    static final int MAX_MEASUREMENTS = 500;

    private static final String RESULT_PAGE = "encounter/oscarMeasurements/ProcessMeasurementsSubmission";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter OBSERVATION_TIME = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-M-d[ H:mm[:ss]]")
            .parseDefaulting(ChronoField.HOUR_OF_DAY, 0).parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
            .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private final SecurityInfoManager securityInfoManager;
    private final PlatformTransactionManager transactionManager;
    private final MeasurementDao measurementDao;
    private final CaseManagementManager caseManagementManager;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final SecRoleDao secRoleDao;
    private final EncounterDraftService encounterDrafts;

    public MeasurementEntryController(SecurityInfoManager securityInfoManager,
            PlatformTransactionManager transactionManager, MeasurementDao measurementDao,
            CaseManagementManager caseManagementManager, FlowSheetCustomizationDao flowSheetCustomizationDao,
            SecRoleDao secRoleDao, EncounterDraftService encounterDrafts) {
        this.securityInfoManager = securityInfoManager;
        this.transactionManager = transactionManager;
        this.measurementDao = measurementDao;
        this.caseManagementManager = caseManagementManager;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.secRoleDao = secRoleDao;
        this.encounterDrafts = encounterDrafts;
    }

    private record Reading(String type, String value, String instruction, String comment, Date observed) {}

    /**
     * What one form brings into a chart.
     *
     * @param text     the readings as the chart notes them
     * @param openNote the note that is being written in the chart and gets the text, or null
     * @param ownNote  the note that holds nothing but the text, or null
     */
    private record Entry(String patient, String provider, List<Reading> readings, String text, String openNote,
                         CaseManagementNote ownNote) {}

    @GetMapping("/encounter/oscarMeasurements/SetupMeasurements")
    @RequiresSignIn("checks _measurement for the patient")
    public String showForm(HttpServletRequest request, LoggedInInfo user, Model model,
                           @RequestParam(required = false) String groupName) {
        String patient = patient(request, user, "r");
        model.addAttribute("demographicNo", patient);
        model.addAttribute("groupName", groupName);
        model.addAttribute("css", new EctValidation().getCssPath(groupName));
        model.addAttribute("measurementTypes", new EctMeasurementTypesBeanHandler(groupName, patient));
        return "encounter/oscarMeasurements/Measurements";
    }

    /**
     * Stores the filled rows of the form, and their text in the chart: with the note that is being written there if the
     * form sends its {@code note}, as a note of its own otherwise.
     *
     * @param ajax whether a script reads the answer; without one it is a page that closes its window
     */
    @PostMapping("/encounter/Measurements")
    @RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.WRITE)
    public String save(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                       PageMessages messages, @RequestParam int numType,
                       @RequestParam(defaultValue = "false") boolean ajax, @RequestParam(required = false) String note,
                       @RequestParam(defaultValue = "false") boolean skipCreateNote) throws IOException {
        String patient = patient(request, user, "w");
        String provider = user.getLoggedInProviderNo();
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        List<Reading> readings = readings(request, numType, messages);
        if (!messages.errors().isEmpty()) {
            return ajax ? answer(response, invalid(request, messages, patient, note, token)) : RESULT_PAGE;
        }

        String text = (StringUtils.isNotEmpty(note) && !note.endsWith("\n") ? "\n" : "")
                + describe(readings, request.getParameter("template"), patient, provider);
        // Only an older client, whose form has no token, can ask for the readings alone.
        boolean ownNote = note == null && (StringUtils.isNotBlank(token) || !skipCreateNote);
        Entry entry = new Entry(patient, provider, readings, text, note,
                ownNote ? chartNote(request, user, patient, text) : null);
        String digest = digest(request, entry);
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token,
                FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, patient, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ALREADY_SAVED -> {
                return repeated(response, messages, ajax, attempt.result(), digest, saved(entry, token));
            }
            case PROCEED, ABSENT -> { /* An older client sends no token. */ }
            default -> {
                return refused(request, response, messages, ajax, attempt.verdict());
            }
        }

        try (var claim = attempt.claim()) {
            Predicate<String> draftWriter = null;
            if (note != null) {
                draftWriter = encounterDrafts.authorizedDraftWriter(request, response);
                if (draftWriter == null) {
                    return null; // The service has answered the refusal.
                }
            }
            store(entry, draftWriter, claim, request.getRemoteAddr());
            if (claim != null) {
                int draft = note == null ? 0
                        : NumberUtils.toInt(response.getHeader(EncounterDraftService.DRAFT_ID_HEADER));
                claim.saved(draft > 0 ? digest + "/" + draft : digest);
            }
        } catch (NoteLockLostException conflict) {
            return refused(request, response, messages, ajax, FormSubmissionGuard.Verdict.STALE);
        }
        return ajax ? answer(response, saved(entry, token)) : RESULT_PAGE;
    }

    private String patient(HttpServletRequest request, LoggedInInfo user, String right) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(securityInfoManager, user, patient, "_measurement", right);
        return patient;
    }

    /** The filled rows. What is wrong with them, or that there is none, is added to the messages. */
    private static List<Reading> readings(HttpServletRequest request, int rows, PageMessages messages) {
        if (rows < 0 || rows > MAX_MEASUREMENTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<Reading> readings = new ArrayList<>();
        EctValidation validation = new EctValidation();
        for (int i = 0; i < rows; i++) {
            String value = request.getParameter("inputValue-" + i);
            if (StringUtils.isBlank(value)) {
                continue;
            }
            Reading reading = new Reading(request.getParameter("inputType-" + i), value,
                    request.getParameter("inputMInstrc-" + i),
                    StringUtils.defaultString(request.getParameter("comments-" + i)),
                    observedAt(request.getParameter("date-" + i)));
            validate(messages, validation, reading, request.getParameter("inputTypeDisplayName-" + i));
            readings.add(reading);
        }
        if (readings.isEmpty()) {
            messages.addError("oscarEncounter.measurements.enterReading");
        }
        return readings;
    }

    private static Date observedAt(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        try {
            return Date.from(LocalDateTime.parse(value.trim(), OBSERVATION_TIME)
                    .atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    private static void validate(PageMessages messages, EctValidation checker, Reading row, String label) {
        if (row.comment().length() > Measurement.COMMENTS_MAX_LENGTH) {
            messages.addError("oscarEncounter.measurements.commentTooLong", label,
                    String.valueOf(Measurement.COMMENTS_MAX_LENGTH));
        }
        List<Validations> rules = checker.getValidationType(row.type(), row.instruction());
        Validations rule = rules.isEmpty() ? new Validations() : rules.getFirst();
        double min = rule.getMinValue() == null ? 0 : rule.getMinValue();
        double max = rule.getMaxValue() == null ? 0 : rule.getMaxValue();
        if (!checker.isInRange(max, min, row.value())) {
            messages.addError("errors.range", label, DoseText.of(min), DoseText.of(max));
        }
        if (!checker.maxLength(rule.getMaxLength(), row.value())) {
            messages.addError("errors.maxlength", label, String.valueOf(rule.getMaxLength()));
        }
        if (!checker.minLength(rule.getMinLength(), row.value())) {
            messages.addError("errors.minlength", label, String.valueOf(rule.getMinLength()));
        }
        if (!checker.matchRegExp(rule.getRegularExp(), row.value())) {
            messages.addError("errors.invalid", label);
        }
        if (!checker.isValidBloodPressure(rule.getRegularExp(), row.value())) {
            messages.addError("errors.bloodPressure");
        }
        if (row.observed() == null) {
            messages.addError("errors.invalidDate", label);
        } else if (checker.isFutureDate(row.observed())) {
            messages.addError("errors.futureDate", label);
        }
        if (!checker.isNumeric(rule.isNumeric(), row.value())) {
            messages.addError("errors.numeric", label);
        }
    }

    /** One line for each reading, with the names of the flowsheet if the form belongs to one. */
    private String describe(List<Reading> readings, String template, String patient, String provider) {
        MeasurementFlowSheet sheet = null;
        if (template != null) {
            Integer chart = Integer.valueOf(patient);
            sheet = MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(template, provider, chart,
                    flowSheetCustomizationDao.getFlowSheetCustomizations(template, provider, chart));
        }
        StringBuilder text = new StringBuilder();
        for (Reading row : readings) {
            if (sheet == null) {
                text.append(row.type()).append("    ").append(row.value()).append(' ').append(row.instruction());
            } else {
                FlowSheetItem item = sheet.getFlowSheetItem(row.type());
                text.append(item == null ? row.type() : item.getDisplayName()).append("    ").append(row.value());
            }
            text.append(' ').append(row.comment()).append('\n');
        }
        return text.toString();
    }

    /** A signed note with the text, for a provider who may write notes in this chart. */
    private CaseManagementNote chartNote(HttpServletRequest request, LoggedInInfo user, String patient, String text) {
        PatientRecordAccess.require(securityInfoManager, user, patient, "_eChart", "w");
        PatientRecordAccess.require(securityInfoManager, user, patient, "_casemgmt.notes", "w");
        String provider = user.getLoggedInProviderNo();
        String program = new EctProgram(request.getSession()).getProgram(provider);
        if (caseManagementManager.hasAccessRight("note-read-only", "access", provider, patient, program)) {
            throw new SecurityException("missing required sec object (_casemgmt.notes)");
        }
        SecRole doctor = secRoleDao.findByName("doctor");
        if (doctor == null || doctor.getId() == null) {
            throw new IllegalStateException("A note needs the role \"doctor\", which this clinic does not have");
        }

        Date now = new Date();
        String content = "[" + new SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(now) + " .: ]\n" + text;
        CaseManagementNote note = new CaseManagementNote();
        note.setUpdate_date(now);
        note.setObservation_date(now);
        note.setDemographic_no(patient);
        note.setProviderNo(provider);
        note.setNote(content);
        note.setSigned(true);
        note.setSigning_provider_no(provider);
        note.setProgram_no(program);
        note.setReporter_caisi_role(doctor.getId().toString());
        note.setReporter_program_team("0");
        note.setLocked(false);
        note.setHistory(content + "-----hi story----");
        note.setPosition(0);
        note.setAppointmentNo(0);
        return note;
    }

    /** What a repeat of the form must have in common with the one that was stored. */
    private static String digest(HttpServletRequest request, Entry entry) throws IOException {
        return DigestUtils.sha256Hex(JSON.writeValueAsBytes(Arrays.asList(entry.provider(), entry.readings(),
                entry.text(), entry.openNote(), entry.ownNote() != null, request.getParameter("chartContext"),
                request.getParameter("note_id"), request.getParameter("encounterDraftId"))));
    }

    /** Stores everything or nothing. */
    private void store(Entry entry, Predicate<String> draftWriter, FormSubmissionGuard.Claim claim, String ip) {
        var transaction = new TransactionTemplate(transactionManager);
        // The form counts as saved only when this transaction has committed.
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.executeWithoutResult(status -> {
            if (claim != null) {
                claim.storageStarted();
            }
            if (draftWriter != null && !draftWriter.test(entry.openNote() + entry.text())) {
                throw new NoteLockLostException();
            }
            entry.readings().forEach(reading -> store(reading, entry, ip));
            if (entry.ownNote() != null) {
                caseManagementManager.saveNoteSimple(entry.ownNote());
            }
        });
    }

    private void store(Reading reading, Entry entry, String ip) {
        Measurement measurement = new Measurement();
        measurement.setType(reading.type());
        measurement.setDemographicId(Integer.valueOf(entry.patient()));
        measurement.setProviderNo(entry.provider());
        measurement.setDataField(reading.value());
        measurement.setMeasuringInstruction(reading.instruction());
        measurement.setComments(reading.comment());
        measurement.setDateObserved(reading.observed());
        measurement.setAppointmentNo(0);
        measurementDao.persist(measurement);
        LogAction.addLogStrict(entry.provider(), LogConst.ADD, LogConst.CON_MEASUREMENT,
                String.valueOf(measurement.getId()), ip, entry.patient(), null);
    }

    private static ObjectNode saved(Entry entry, String token) {
        return JSON.createObjectNode().put("encounterText", entry.text()).put("demographicNo", entry.patient())
                .put("draftSaved", entry.openNote() != null).put("submission", token);
    }

    private static ObjectNode errors(PageMessages messages) {
        return JSON.createObjectNode().set("errors", JSON.valueToTree(messages.errors()));
    }

    /** The errors and, for a form that goes with the open note, a new token for the next try. */
    private static ObjectNode invalid(HttpServletRequest request, PageMessages messages, String patient, String note,
                                      String token) {
        ObjectNode errors = errors(messages);
        String replacement = note == null ? null : FormSubmissionGuard.replaceUnused(request.getSession(), token,
                FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, patient);
        if (replacement != null) {
            errors.put("demographicNo", patient).put("submission", token).put("replacementSubmission", replacement);
        }
        return errors;
    }

    /**
     * Answers a form that is stored already as the first time, or refuses it if its content has changed since.
     *
     * @param receipt the digest of the stored form and, after a slash, the id of the draft that it wrote
     */
    private static String repeated(HttpServletResponse response, PageMessages messages, boolean ajax, String receipt,
                                   String digest, ObjectNode saved) throws IOException {
        String[] stored = receipt.split("/", 2);
        if (!digest.equals(stored[0])) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            messages.addError("oscarEncounter.measurements.previouslySaved");
            return ajax ? answer(response, errors(messages)) : RESULT_PAGE;
        }
        // The draft of this save, even if the provider has worked on another one since.
        if (stored.length == 2) {
            response.setIntHeader(EncounterDraftService.DRAFT_ID_HEADER, Integer.parseInt(stored[1]));
        }
        return ajax ? answer(response, saved) : RESULT_PAGE;
    }

    private static String refused(HttpServletRequest request, HttpServletResponse response, PageMessages messages,
                                  boolean ajax, FormSubmissionGuard.Verdict verdict) throws IOException {
        FormSubmissionGuard.refuse(request, response, verdict);
        if (!ajax) {
            return "common/formSubmissionRefused";
        }
        messages.addError(FormSubmissionGuard.messageKey(verdict));
        return answer(response, errors(messages));
    }

    private static String answer(HttpServletResponse response, ObjectNode json) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        JsonResponseWriter.write(response, json);
        return null;
    }
}
