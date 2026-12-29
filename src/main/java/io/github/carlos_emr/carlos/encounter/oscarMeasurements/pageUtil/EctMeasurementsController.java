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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteLockLostException;
import io.github.carlos_emr.carlos.casemgmt.web.EncounterDraftService;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.owasp.encoder.Encode;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctMeasurementsController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final Logger logger = MiscUtils.getLogger();
    static final int MAX_MEASUREMENTS = 500;

    private static final DateTimeFormatter OBSERVATION_TIME = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-M-d[ H:mm[:ss]]")
            .parseDefaulting(ChronoField.HOUR_OF_DAY, 0).parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
            .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private final PlatformTransactionManager platformTransactionManager;
    private final MeasurementDao measurementDao;
    private final CaseManagementManager caseManagementManager;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final SecRoleDao secRoleDao;
    private final EncounterDraftService encounterDrafts;

    public EctMeasurementsController(SecurityInfoManager securityInfoManager,
            PlatformTransactionManager platformTransactionManager, MeasurementDao measurementDao,
            CaseManagementManager caseManagementManager, FlowSheetCustomizationDao flowSheetCustomizationDao,
            SecRoleDao secRoleDao, EncounterDraftService encounterDrafts) {
        this.securityInfoManager = securityInfoManager;
        this.platformTransactionManager = platformTransactionManager;
        this.measurementDao = measurementDao;
        this.caseManagementManager = caseManagementManager;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.secRoleDao = secRoleDao;
        this.encounterDrafts = encounterDrafts;
    }

    private record Reading(String type, String value, String instruction, String comment, Date observed) {}

    private static Date observedAt(String value) {
        if (StringUtils.isBlank(value)) return null;
        try {
            return Date.from(LocalDateTime.parse(value.trim(), OBSERVATION_TIME).atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    @RequestMapping(path = "/encounter/Measurements", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessMeasurementsSubmission.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(name = "submissionErrors",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessMeasurementsSubmission.jsp")
    public String measurements(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {
        return execute(request, response, messages);
    }

    @RequestMapping(path = "/encounter/Measurements2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/close.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    @Outcome(name = "submissionErrors",
            view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessMeasurementsSubmission.jsp")
    public String measurements2(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {
        return execute(request, response, messages);
    }

    // Comparison of the HTTP method
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Comparison of the HTTP method")
    public String execute(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            logger.warn("Rejected measurement submission request with method {} from {}",
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_measurement", "w",
                null)) {
            logger.warn("Denied measurement submission request with method {} from {}",
                    LogSafe.sanitize(String.valueOf(request.getMethod())),
                    LogSafe.sanitize(String.valueOf(request.getRemoteAddr())));
            throw new SecurityException("missing required sec object (_measurement)");
        }

        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                demographicNo, "_measurement", "w");

        boolean ajax = Boolean.parseBoolean(request.getParameter("ajax"));
        HttpSession session = request.getSession();
        String token = request.getParameter(FormSubmissionGuard.PARAMETER);
        String priorText = request.getParameter("note");
        String providerNo = (String) session.getAttribute("user");
        request.setAttribute("parentChanged", request.getParameter("parentChanged"));
        int count;
        try {
            count = Integer.parseInt(request.getParameter("numType"));
        } catch (NumberFormatException invalidCount) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (count < 0 || count > MAX_MEASUREMENTS) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        List<Reading> readings = new ArrayList<>();
        EctValidation validation = new EctValidation();
        for (int i = 0; i < count; i++) {
            String value = request.getParameter("inputValue-" + i);
            if (StringUtils.isBlank(value)) continue;
            Reading reading = new Reading(request.getParameter("inputType-" + i), value,
                    request.getParameter("inputMInstrc-" + i), StringUtils.defaultString(request.getParameter("comments-" + i)),
                    observedAt(request.getParameter("date-" + i)));
            validateReading(messages, validation, reading, request.getParameter("inputTypeDisplayName-" + i));
            readings.add(reading);
        }
        if (readings.isEmpty()) messages.addError("oscarEncounter.measurements.enterReading");
        if (!messages.errors().isEmpty()) {
            String replacement = ajax && priorText != null ? FormSubmissionGuard.replaceUnused(session, token,
                    FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS, demographicNo) : null;
            return errors(request, response, messages, ajax, demographicNo, token, replacement);
        }

        String separator = StringUtils.isNotEmpty(priorText) && !priorText.endsWith("\n") ? "\n" : "";
        String encounterText = separator + describe(request, readings, demographicNo, providerNo);
        // Older clients explicitly requested readings alone. The shipped entry forms save either the
        // active encounter draft or a standalone chart note with the group.
        boolean draft = priorText != null;
        boolean standalone = !draft && (StringUtils.isNotBlank(token) || !Boolean.parseBoolean(request.getParameter("skipCreateNote")));
        String standaloneProgram = null;
        if (standalone) {
            standaloneProgram = new EctProgram(session).getProgram(providerNo);
            if (!hasStandaloneNoteWriteAccess(loggedInInfo, providerNo, demographicNo, standaloneProgram)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
        }
        var submission = new ArrayList<>(java.util.Arrays.asList(providerNo,
                draft, standalone, request.getParameter("chartContext"), request.getParameter("note_id"),
                priorText, readings, encounterText));
        // Preserve the original digest for older forms. New editors distinguish a fresh draft
        // (empty ID) from replacing a specific opened draft.
        String openedDraft = request.getParameter("encounterDraftId");
        if (openedDraft != null) submission.add(openedDraft);
        String digest = DigestUtils.sha256Hex(objectMapper.writeValueAsBytes(submission));
        var attempt = FormSubmissionGuard.attempt(session, token, FormSubmissionGuard.Scope.ENCOUNTER_MEASUREMENTS,
                demographicNo, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case ALREADY_SAVED -> {
                String[] receipt = attempt.result().split("/", 2);
                if (!MessageDigest.isEqual(digest.getBytes(StandardCharsets.US_ASCII),
                        receipt[0].getBytes(StandardCharsets.US_ASCII))) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    messages.addError("oscarEncounter.measurements.previouslySaved");
                    return errors(request, response, messages, ajax);
                }
                // Replay the ID from this commit, even if the provider has since edited another draft.
                if (receipt.length == 2) {
                    response.setIntHeader(EncounterDraftService.DRAFT_ID_HEADER, Integer.parseInt(receipt[1]));
                }
                return success(request, response, ajax, demographicNo, encounterText, token, draft);
            }
            case PROCEED, ABSENT -> { /* One group, including tokenless legacy callers. */ }
            default -> { return refused(request, response, messages, ajax, attempt.verdict()); }
        }

        try (var claim = attempt.claim()) {
            Predicate<String> draftWriter = draft ? encounterDrafts.authorizedDraftWriter(request, response) : null;
            if (draft && draftWriter == null) return NONE;
            CaseManagementNote note = standalone
                    ? chartNote(demographicNo, providerNo, standaloneProgram, encounterText) : null;
            if (standalone && note == null) {
                // Leave the submission retryable. Neither write can proceed without the reporter role.
                logger.error("Cannot save a standalone measurement note without a configured doctor role ID");
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return NONE;
            }
            try {
                var transaction = new TransactionTemplate(platformTransactionManager);
                // Only confirm the form once this clinical write has actually committed.
                transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                transaction.executeWithoutResult(status -> {
                    if (claim != null) claim.storageStarted();
                    if (draftWriter != null && !draftWriter.test(priorText + encounterText)) {
                        throw new NoteLockLostException();
                    }
                    for (Reading reading : readings) {
                        Measurement measurement = new Measurement();
                        measurement.setType(reading.type());
                        measurement.setDemographicId(Integer.valueOf(demographicNo));
                        measurement.setProviderNo(providerNo);
                        measurement.setDataField(reading.value());
                        measurement.setMeasuringInstruction(reading.instruction());
                        measurement.setComments(reading.comment());
                        measurement.setDateObserved(reading.observed());
                        measurement.setAppointmentNo(0);
                        measurementDao.persist(measurement);
                        LogAction.addLogStrict(providerNo, LogConst.ADD, LogConst.CON_MEASUREMENT,
                                String.valueOf(measurement.getId()), request.getRemoteAddr(), demographicNo, null);
                    }
                    if (note != null) caseManagementManager.saveNoteSimple(note);
                });
            } catch (NoteLockLostException conflict) {
                return refused(request, response, messages, ajax, FormSubmissionGuard.Verdict.STALE);
            }
            if (claim != null) {
                int savedDraft = draft ? NumberUtils.toInt(response.getHeader(EncounterDraftService.DRAFT_ID_HEADER)) : 0;
                claim.saved(savedDraft > 0 ? digest + "/" + savedDraft : digest);
            }
        }
        return success(request, response, ajax, demographicNo, encounterText, token, draft);
    }

    private void validateReading(PageMessages messages, EctValidation checker, Reading row, String label) {
        if (row.comment().length() > Measurement.COMMENTS_MAX_LENGTH) {
            messages.addError("errors.maxlength", label, String.valueOf(Measurement.COMMENTS_MAX_LENGTH));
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
        if (!checker.isValidBloodPressure(rule.getRegularExp(), row.value())) messages.addError("errors.bloodPressure");
        if (row.observed() == null) {
            messages.addError("errors.invalidDate", label);
        } else if (checker.isFutureDate(row.observed())) {
            messages.addError("errors.futureDate", label);
        }
        if (!checker.isNumeric(rule.isNumeric(), row.value())) messages.addError("errors.numeric", label);
    }

    private String describe(HttpServletRequest request, List<Reading> readings, String patient, String provider) {
        String template = request.getParameter("template");
        MeasurementFlowSheet sheet = null;
        if (template != null) {
            var custom = flowSheetCustomizationDao
                    .getFlowSheetCustomizations(template, provider, Integer.parseInt(patient));
            sheet = MeasurementTemplateFlowSheetConfig.getInstance()
                    .getFlowSheet(template, provider, Integer.valueOf(patient), custom);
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

    private boolean hasStandaloneNoteWriteAccess(LoggedInInfo login, String providerNo, String demographicNo,
                                                 String programId) {
        if (login == null
                || !securityInfoManager.hasPrivilege(login, "_eChart", "w", demographicNo)
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, Integer.valueOf(demographicNo))) {
            return false;
        }
        String actorProvider = StringUtils.defaultIfBlank(login.getLoggedInProviderNo(), providerNo);
        return !caseManagementManager.hasAccessRight(
                "note-read-only", "access", actorProvider, demographicNo, programId);
    }

    private CaseManagementNote chartNote(String patient, String provider, String programId, String text) {
        var doctor = secRoleDao.findByName("doctor");
        Integer roleId = doctor == null ? null : doctor.getId();
        if (roleId == null) return null;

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
        note.setProgram_no(programId);
        note.setReporter_caisi_role(roleId.toString());
        note.setReporter_program_team("0");
        note.setLocked(false);
        note.setHistory(content + "-----hi story----");
        note.setPosition(0);
        note.setAppointmentNo(0);
        return note;
    }

    private String refused(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, boolean ajax, FormSubmissionGuard.Verdict verdict) throws IOException {
        String result = FormSubmissionGuard.refuse(request, response, verdict);
        if (!ajax) return result;
        messages.addError(FormSubmissionGuard.messageKey(verdict));
        return errors(request, response, messages, true);
    }

    private String errors(HttpServletRequest request, HttpServletResponse response, PageMessages messages,
            boolean ajax) throws IOException {
        return errors(request, response, messages, ajax, null, null, null);
    }

    private String errors(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, boolean ajax, String patient, String token, String replacement) throws IOException {
        if (!ajax) {
            return "submissionErrors";
        }
        var json = objectMapper.createObjectNode();
        json.set("errors", objectMapper.valueToTree(messages.errors()));
        if (replacement != null) {
            json.put("demographicNo", patient);
            json.put("submission", token);
            json.put("replacementSubmission", replacement);
        }
        writeJson(response, json);
        return NONE;
    }

    private String success(HttpServletRequest request, HttpServletResponse response,
            boolean ajax, String patient, String text, String token, boolean draft) throws IOException {
        request.getSession().removeAttribute("textOnEncounter");
        if (!ajax) {
            request.setAttribute("textOnEncounter", Encode.forJavaScript(text));
            return SUCCESS;
        }
        ObjectNode json = objectMapper.createObjectNode();
        json.put("encounterText", text);
        json.put("demographicNo", patient);
        json.put("draftSaved", draft);
        json.put("submission", token);
        writeJson(response, json);
        return NONE;
    }

    // Jackson serializes a JSON response.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "Jackson serializes a JSON response.")
    private void writeJson(HttpServletResponse response, ObjectNode json) throws IOException {
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-store");
        objectMapper.writeValue(response.getWriter(), json);
    }
}
