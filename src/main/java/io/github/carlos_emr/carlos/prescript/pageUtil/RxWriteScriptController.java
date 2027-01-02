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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import com.google.common.base.Ascii;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The prescribing page and the changes of its cards, the prescriptions of a patient that are staged and not saved yet.
 *
 * <p>Every change names the patient of its window ({@code demographicNo}) and works on the page of that patient, never
 * on the one that was opened last (#3875). It also names the card and the version it was drawn with: another window
 * may have changed the card, and an older request must not undo that (409). Nothing is stored in the chart here.</p>
 *
 * @see RxStashController for cards that come and go
 * @see RxSavePrescriptionController for the save
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxWriteScriptController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final Set<String> VALID_DURATION_UNITS = Set.of("D", "W", "M");
    private static final String FIELD_TAKE_MIN = "takeMin";
    private static final String FIELD_TAKE_MAX = "takeMax";
    private static final String FIELD_QUANTITY_NOTICE = "quantityNotice";
    private static final String FIELD_CALCULATION_SEQUENCE = "calculationSequence";
    private static final String FIELD_MINIMUM = "minimum";
    private static final String FIELD_MAXIMUM = "maximum";

    private final SecurityInfoManager securityInfoManager;
    private final RxPrescribeViewModelAssembler prescribeCards;
    private final RxSearchDrugViewModelAssembler searchDrugViewAssembler;

    RxWriteScriptController(SecurityInfoManager securityInfoManager,
            RxPrescribeViewModelAssembler prescribeCards, RxSearchDrugViewModelAssembler searchDrugViewAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.prescribeCards = prescribeCards;
        this.searchDrugViewAssembler = searchDrugViewAssembler;
    }

    /** Shows the prescribing page of the patient. Old bookmarks use this address. */
    @GetMapping(path = "/rx/writeScript", params = "!parameterValue")
    public String showPrescribingPage(LoggedInInfo user, HttpServletRequest request) {
        return RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r") == null
                ? "redirect:/rx/error.html" : searchDrugViewAssembler.prepareView(user, request, false);
    }

    /** Reads new directions of a card: dose, frequency, duration and the quantity they suggest. */
    @PostMapping({"/rx/writeScriptParseInstructions", "/carlosrx/writeScriptParseInstructions"})
    public void parseInstructions(HttpServletRequest request, HttpServletResponse response) throws IOException {
        calculate(request, response, true);
    }

    /** Takes a quantity that the prescriber typed on a card. */
    @PostMapping({"/rx/writeScriptUpdateQuantity", "/carlosrx/writeScriptUpdateQuantity"})
    public void updateQuantity(HttpServletRequest request, HttpServletResponse response) throws IOException {
        calculate(request, response, false);
    }

    private void calculate(HttpServletRequest request, HttpServletResponse response, boolean parseInstructions)
            throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }

        synchronized (bean) {
            calculateLocked(request, response, bean, parseInstructions);
        }
    }

    private void calculateLocked(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean, boolean parseInstructions) throws IOException {
        RxPrescriptionData.Prescription current = RxStagedCards.stagedCard(bean, request.getParameter("randomId"));
        if (current == null || current.getPendingSubmission() != null) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }
        String revision = request.getParameter("draftRevision");
        if (revision == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (!current.getDraftRevision().equals(revision)) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }
        // Older requests without a sequence may only update an untouched draft.
        int sequence = 1;
        String requestedSequence = request.getParameter(FIELD_CALCULATION_SEQUENCE);
        String calculationWindow = null;
        int acknowledged = 0;
        if (requestedSequence != null) {
            String acknowledgement = request.getParameter("calculationAck");
            calculationWindow = request.getParameter("calculationWindow");
            if (!requestedSequence.matches(RxStagedCards.UP_TO_NINE_DIGITS)
                    || acknowledgement == null || !acknowledgement.matches(RxStagedCards.UP_TO_NINE_DIGITS)
                    || (calculationWindow != null && !calculationWindow.matches("[0-9a-f]{32}"))) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            sequence = Integer.parseInt(requestedSequence);
            acknowledged = Integer.parseInt(acknowledgement);
        }
        if (!current.canCalculateFrom(acknowledged, calculationWindow)
                || sequence <= current.getCalculationSequence()) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }
        String input = request.getParameter(parseInstructions ? "instruction" : "quantity");
        if (input == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        try {
            var staged = current.copyForCalculation();
            // The page knows that the quantity was typed even when the number is the same or has not been sent yet.
            // The browser continues to send this flag after the first edit. Claiming again would
            // clear an existing mismatch warning even when a blur just echoes the same number.
            if (Boolean.parseBoolean(request.getParameter("quantityTyped")) && !staged.isQuantityTyped()) {
                staged.claimQuantity();
            }
            String pendingQuantity = parseInstructions ? request.getParameter("pendingQuantity") : null;
            if (pendingQuantity != null) {
                StagedSigCalculator.applyQuantityEdit(staged, pendingQuantity);
            }
            var calculated = staged.copyForCalculation();
            if (parseInstructions) {
                StagedSigCalculator.applyStagedInstructions(calculated, input);
                StagedSigCalculator.finishDirectionsEdit(staged, calculated, false);
            } else {
                StagedSigCalculator.applyQuantityEdit(calculated, input);
                StagedSigCalculator.compareEditedQuantity(current, calculated);
            }
            if (!Float.isFinite(calculated.getTakeMin()) || !Float.isFinite(calculated.getTakeMax())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return;
            }
            JsonResponseWriter.write(response, calculationResult(request, calculated, parseInstructions, sequence));
            current.applyWindowCalculation(calculated, sequence, acknowledged, calculationWindow);
            // Re-rendering a staged card must preserve the acknowledged quantity and directions.
            current.retainStructuredDirections();
        } catch (RuntimeException | IOException failure) {
            logger.error("Staged prescription calculation failed ({})", LogSafe.exceptionTrace(failure));
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    private Map<String, Object> calculationResult(HttpServletRequest request,
            RxPrescriptionData.Prescription rx, boolean directions, int sequence) {
        Map<String, Object> result = new HashMap<>();
        // Zero tells the page to keep the quantity it shows. An empty suggestion explicitly clears it.
        String calQuantity = directions && !rx.isQuantitySuggested() ? "0" : cardQuantity(rx);
        if (directions && calQuantity.isEmpty()) result.put("clearCalculatedQuantity", true);
        result.put(FIELD_CALCULATION_SEQUENCE, sequence);
        result.put("method", rx.getMethod());
        result.put(FIELD_TAKE_MIN, rx.getTakeMin());
        result.put(FIELD_TAKE_MAX, rx.getTakeMax());
        result.put("duration", rx.getDuration());
        result.put("frequency", rx.getFrequencyCode());
        result.put("route", rx.getRoute());
        result.put("durationUnit", rx.getDurationUnit());
        result.put("prn", rx.getPrn());
        result.put("calQuantity", calQuantity);
        result.put("unitName", rx.getUnitName());
        result.put("priceQuantity", DrugPriceEstimate.dispenseQuantity(rx.getQuantity(), rx.getUnitName(), rx.getDrugForm()));
        result.put("policyViolations", StagedSigNoticeFormatter.openQuestions(rx,
                rx.getStagedSig().isUnchangedIssuedRenewal(sequence), StagedSigNoticeFormatter.resolveLocale(request)));
        result.put(FIELD_QUANTITY_NOTICE, StagedSigNoticeFormatter.notice(rx, request));
        return result;
    }

    /** The amount the card's quantity field shows, which is empty while no quantity has been entered or calculated. */
    private static String cardQuantity(RxPrescriptionData.Prescription rx) {
        return rx.getDispenseQuantityText().isEmpty() ? "" : rx.getQuantity();
    }

    /** Sets the special instruction of a card. */
    @PostMapping({"/rx/writeScriptUpdateSpecialInstruction", "/carlosrx/writeScriptUpdateSpecialInstruction"})
    public void updateSpecialInstruction(@RequestParam(required = false) String randomId,
            @RequestParam(required = false) String specialInstruction, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        synchronized (bean) {
            updatePropertyLocked(request, response, bean, randomId == null ? null : "siInput_" + randomId,
                    specialInstruction);
        }
    }

    /**
     * Sets one field of a card: {@code elementId} is the name of the field and the key of the card, for example
     * {@code repeats_123}. The answer has the fields that the change has set as well.
     */
    @PostMapping({"/rx/writeScriptUpdateProperty", "/carlosrx/writeScriptUpdateProperty"})
    public void updateProperty(@RequestParam(required = false) String elementId,
            @RequestParam(required = false) String propertyValue, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        synchronized (bean) {
            updatePropertyLocked(request, response, bean, elementId, propertyValue);
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private void updatePropertyLocked(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean, String elem, String val) throws IOException {
        if (elem == null || val == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        val = elem.startsWith("instructions_") ? val.replace("\r\n", "\n").replace('\r', '\n') : val.trim();
        String[] strArr = elem.split("_");
        if (strArr.length > 1) {
            String num = strArr[1];
            num = num.trim();
            RxPrescriptionData.Prescription current = RxStagedCards.stagedCard(bean, num);
            String revision = request.getParameter("draftRevision");
            String acknowledgement = request.getParameter("calculationAck");
            if (current == null || current.getPendingSubmission() != null
                    || !current.getDraftRevision().equals(revision)
                    || acknowledgement == null || !acknowledgement.matches(RxStagedCards.UP_TO_NINE_DIGITS)
                    || Integer.parseInt(acknowledgement) != current.getCalculationSequence()) {
                RxSaveRefusals.refuseStaleStash(response);
                return;
            }
            RxPrescriptionData.Prescription rx = current.copyForCalculation();
            boolean clinicalFieldUpdated = false;
            boolean maximumUpdated = false;
            boolean durationUnitDefaulted = false;
            if (elem.equals("method_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(response, current.getMethod());
                } else {
                    rx.setMethod(val);
                    clinicalFieldUpdated = !val.equals(StringUtils.trimToNull(current.getMethod()));
                }
            } else if (elem.equals("route_" + num)) {
                String route = val.isEmpty() || Strings.CI.equals(val, "null") ? null : val;
                rx.setRoute(route);
                clinicalFieldUpdated = !Objects.equals(route, StringUtils.trimToNull(current.getRoute()));
            } else if (elem.equals("frequency_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(response, current.getFrequencyCode());
                } else {
                    rx.setFrequencyCode(val);
                    clinicalFieldUpdated = !val.equals(StringUtils.trimToNull(current.getFrequencyCode()));
                }
            } else if (elem.equals("minimum_" + num)) {
                String trimmed = val.trim();
                if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) {
                    writeRestoredPropertyValue(response,
                            current.getTakeMin() > 0f ? DoseText.of(current.getTakeMin()) : "");
                } else {
                    Float dose = parseDoseAmount(trimmed, current.getTakeMin(), current.getTakeMax());
                    if (dose == null) {
                        refuse(response, "INVALID_RX_DOSE");
                        return;
                    }
                    clinicalFieldUpdated = Float.compare(dose, current.getTakeMin()) != 0;
                    if (clinicalFieldUpdated) rx.setTakeMin(dose);
                    if (clinicalFieldUpdated && current.getTakeMax() > 0f && dose > current.getTakeMax()) {
                        rx.setTakeMax(dose);
                        maximumUpdated = true;
                    }
                }
            } else if (elem.equals("maximum_" + num)) {
                String trimmed = val.trim();
                if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) {
                    writeRestoredPropertyValue(response,
                            current.getTakeMax() > 0f ? DoseText.of(current.getTakeMax()) : "");
                } else {
                    Float dose = parseDoseAmount(trimmed, current.getTakeMax(), current.getTakeMin());
                    if (dose == null) {
                        refuse(response, "INVALID_RX_DOSE");
                        return;
                    }
                    clinicalFieldUpdated = Float.compare(dose, current.getTakeMax()) != 0;
                    if (clinicalFieldUpdated && dose < rx.getTakeMin()) {
                        RxSaveRefusals.reportInvalidDoseRange(response);
                        return;
                    }
                    if (clinicalFieldUpdated) rx.setTakeMax(dose);
                }
            } else if (elem.equals("duration_" + num)) {
                String trimmed = val.trim();
                // A textarea normalizes line endings when it echoes a stored free-text course.
                String displayedCourse = Objects.toString(current.getDuration(), "").replace("\r\n", "\n").replace('\r', '\n').trim();
                if (trimmed.isEmpty() || Strings.CI.equals(trimmed, "null")) {
                    writeRestoredPropertyValue(response, current.getDuration());
                } else if (!trimmed.equals(displayedCourse)) {
                    if (!trimmed.matches(RxStagedCards.UP_TO_NINE_DIGITS)) {
                        refuse(response, "INVALID_RX_DURATION");
                        return;
                    }
                    int parsedDuration = Integer.parseInt(trimmed);
                    rx.setDuration(trimmed);
                    rx.setDurationSpecifiedByUser(parsedDuration > 0);
                    String submittedUnit = StringUtils.trimToNull(request.getParameter("durationUnit"));
                    if (submittedUnit != null && !Strings.CI.equals(submittedUnit, "null")) {
                        String normalizedUnit = normalizeDurationUnit(submittedUnit);
                        if (normalizedUnit == null) {
                            refuse(response, "INVALID_RX_DURATION");
                            return;
                        }
                        rx.setDurationUnit(normalizedUnit);
                    }
                    // S24: A positive numeric duration with a blank unit would compute endDate = startDate; default to Days.
                    if (parsedDuration > 0 && (StringUtils.isBlank(rx.getDurationUnit())
                            || Strings.CI.equals(rx.getDurationUnit().trim(), "null"))) {
                        rx.setDurationUnit("D");
                        durationUnitDefaulted = true;
                    }
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("durationUnit_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(response, current.getDurationUnit());
                } else if (!val.equals(RxStagedCards.formText(current.getDurationUnit()))) {
                    // Blur posts even an untouched historical unit. Only validate and normalize a new value.
                    String normalizedUnit = normalizeDurationUnit(val);
                    if (normalizedUnit == null) {
                        refuse(response, "INVALID_RX_DURATION");
                        return;
                    }
                    rx.setDurationUnit(normalizedUnit);
                    clinicalFieldUpdated = !normalizedUnit.equals(StringUtils.trimToNull(current.getDurationUnit()));

                    if (clinicalFieldUpdated) rx.setDurationSpecifiedByUser(true);
                }
            } else if (elem.equals("repeats_" + num)) {
                String trimmed = val.trim();
                if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) {
                    writeRestoredPropertyValue(response, Objects.toString(current.getRecordedRepeat(), ""));
                } else {
                    if (!trimmed.matches(RxStagedCards.UP_TO_NINE_DIGITS)) {
                        refuse(response, "INVALID_RX_REPEATS");
                        return;
                    }
                    int updatedRepeat = Integer.parseInt(trimmed);
                    if (!Objects.equals(updatedRepeat, current.getRecordedRepeat())) {
                        rx.setRepeat(updatedRepeat);
                        clinicalFieldUpdated = true;
                    }
                }
            } else if (elem.equals("instructions_" + num)) {
                // A Limited Use annotation must not reparse the dose or replace a reviewed quantity.
                // Ordinary directions changes still go through parseInstructions.
                String previous = Objects.toString(current.editableDirections(), "").replace("\r\n", "\n").replace('\r', '\n');
                if (!previous.equals(val)) {
                    String prefix = previous + " LU Code: ";
                    if (!val.startsWith(prefix) || val.substring(prefix.length()).isBlank()) {
                        RxSaveRefusals.refuseStaleStash(response);
                        return;
                    }
                    rx.setSpecial(val);
                    rx.retainStructuredDirections();
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("siInput_" + num)) {
                String instruction = RxStagedCards.specialInstructionValue(val);
                if (!Objects.equals(instruction, current.getSpecialInstruction())) {
                    rx.setSpecialInstruction(instruction);
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("prnVal_" + num)) {
                boolean prn = Boolean.parseBoolean(val);
                rx.setPrn(prn);
                clinicalFieldUpdated = prn != current.getPrn();
            }
            if (clinicalFieldUpdated && rx.isEndBeyondCalendar()) {
                // Such a course would be stored without an end date, and nothing would say so.
                if ("duration".equals(strArr[0]) || "durationUnit".equals(strArr[0])) {
                    refuse(response, "INVALID_RX_DURATION");
                    return;
                }
                if ("repeats".equals(strArr[0]) && !current.isEndBeyondCalendar()) {
                    refuse(response, "INVALID_RX_REPEATS");
                    return;
                }
            }
            if (clinicalFieldUpdated) {
                int sequence = rx.advanceCalculationSequence();
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put(FIELD_CALCULATION_SEQUENCE, sequence);
                if (!rx.isDurationSpecifiedByUser() && Set.of("frequency", FIELD_MINIMUM, FIELD_MAXIMUM, "prnVal").contains(strArr[0])) {
                    StagedSigCalculator.deriveDurationKeepingRecordedCourse(rx, rx.hasRecordedDispenseFields());
                    payload.put("duration", Objects.toString(rx.getDuration(), ""));
                    payload.put("durationUnit", Objects.toString(rx.getDurationUnit(), ""));
                } else if (durationUnitDefaulted) {
                    payload.put("durationUnit", Objects.toString(rx.getDurationUnit(), ""));
                }
                if (rx.isFavoriteCourse()) payload.put("favoriteEndDateRequired", rx.isFavoriteEndDateRequired());
                if (Set.of("frequency", FIELD_MINIMUM, FIELD_MAXIMUM, "duration", "durationUnit", "prnVal").contains(strArr[0])) {
                    rx.markDosingFieldEdited();
                }
                if (Set.of("method", "route", "frequency", FIELD_MINIMUM, FIELD_MAXIMUM,
                        "duration", "durationUnit", "prnVal").contains(strArr[0])) {
                    rx.markStructuredDirectionsEdited();
                }
                payload.put("policyViolations", StagedSigNoticeFormatter.localizedPolicyViolations(rx, request));
                payload.put(FIELD_QUANTITY_NOTICE, StagedSigNoticeFormatter.notice(rx, request));
                if (FIELD_MINIMUM.equals(strArr[0])) payload.put(FIELD_TAKE_MIN, DoseText.of(rx.getTakeMin()));
                if (maximumUpdated || FIELD_MAXIMUM.equals(strArr[0])) payload.put(FIELD_TAKE_MAX, DoseText.of(rx.getTakeMax()));
                JsonResponseWriter.write(response, payload);
                current.applyCalculation(rx, rx.getCalculationSequence());
                if (elem.equals("repeats_" + num)) current.setRepeat(rx.getRepeat());
                if (elem.equals("siInput_" + num)) current.setSpecialInstruction(rx.getSpecialInstruction());
            }
        }
    }

    private static String normalizeDurationUnit(String raw) {
        String upper = raw.toUpperCase(Locale.ROOT);
        return VALID_DURATION_UNITS.contains(upper) ? upper : null;
    }

    /** Renames the custom drug or the note of a card. An empty name is allowed until the card is saved. */
    @PostMapping({"/rx/writeScriptSaveCustomName", "/carlosrx/writeScriptSaveCustomName"})
    public void saveCustomName(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return;
        }
        synchronized (bean) {
            saveCustomNameLocked(request, response, bean);
        }
    }

    private void saveCustomNameLocked(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean) throws IOException {
        int cardId;
        try {
            cardId = Integer.parseInt(request.getParameter("randomId"));
        } catch (NumberFormatException invalid) {
            refuse(response, "INVALID_RX_DRAFT");
            return;
        }
        RxPrescriptionData.Prescription rx = bean.getStashItem2(cardId);
        if (!currentCardForRename(request, rx)) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }
        if (!rx.usesCustomNameEditor()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return;
        }
        String customName = request.getParameter("customName");
        // Clearing a name is a valid draft edit. Issuing a custom medication still requires a name.
        if (customName == null || !validCustomName(customName, true)) {
            refuse(response, "INVALID_RX_DRAFT");
            return;
        }
        if (customName.isBlank()) customName = null;
        boolean changed = !Objects.equals(StringUtils.trimToNull(rx.getCustomName()),
                StringUtils.trimToNull(customName));
        var result = changed ? StagedSigCalculator.applyProductChange(rx, customName) : rx;
        if (changed && customName != null && bean.hasOtherSameCard(result)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return;
        }
        if (result.isCustomNote()) {
            JsonResponseWriter.write(response, Map.of(FIELD_CALCULATION_SEQUENCE, result.getCalculationSequence()));
        } else {
            JsonResponseWriter.write(response, calculationResult(request,
                    result, true, result.getCalculationSequence()));
        }
        if (changed) {
            result.copyDraftFieldsTo(rx);
            bean.setStashItem(bean.getIndexFromRx(cardId), rx);
        }
    }

    /** Makes a drug of the drug database a custom one with the name that the prescriber gives it. */
    @PostMapping("/rx/writeScriptChangeToCustomDrug")
    public String changeToCustomDrug(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!changeToCustom(request, response)) {
            return null;
        }
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/writeScriptChangeToCustomDrug")
    public String changeToCustomDrugInCarlosRx(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!changeToCustom(request, response)) {
            return null;
        }
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    private boolean changeToCustom(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = openPage(request, response);
        if (bean == null) {
            return false;
        }
        synchronized (bean) {
            return changeToCustomDrugLocked(request, response, bean);
        }
    }

    private boolean changeToCustomDrugLocked(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean) throws IOException {
        String randomId = request.getParameter("randomId");
        String customDrugName = request.getParameter("customDrugName");
        logger.debug("randomId={}", LogSafe.sanitize(randomId));
        if (randomId != null && customDrugName != null) {
            RxPrescriptionData.Prescription normalRx = RxStagedCards.stagedCard(bean, randomId);
            if (!currentCardForRename(request, normalRx)) {
                RxSaveRefusals.refuseStaleStash(response);
                return false;
            }
            if (!validCustomName(customDrugName, false)) {
                refuse(response, "INVALID_RX_DRAFT");
                return false;
            }
            var customRx = StagedSigCalculator.applyProductChange(normalRx, customDrugName);
            if (bean.hasOtherSameCard(customRx)) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return false;
            }
            int stashIndex = bean.getIndexFromRx((int) normalRx.getRandomId());
            if (stashIndex < 0) {
                RxSaveRefusals.refuseStaleStash(response);
                return false;
            }
            customRx.copyDraftFieldsTo(normalRx);
            bean.setStashItem(stashIndex, normalRx);
            RxStagedCards.setRenderedCards(request, bean, List.of(normalRx));
            return true;
        }
        refuse(response, "INVALID_RX_DRAFT");
        return false;
    }

    private static boolean currentCardForRename(HttpServletRequest request, RxPrescriptionData.Prescription rx) {
        return rx != null && rx.getPendingSubmission() == null
                && rx.getDraftRevision().equals(request.getParameter("draftRevision"))
                && Long.toString(rx.getCalculationSequence()).equals(request.getParameter("calculationAck"));
    }

    private static boolean validCustomName(String name, boolean note) {
        if (StringUtils.isBlank(name)) return note;
        return !Ascii.equalsIgnoreCase("null", name.strip()) && name.codePointCount(0, name.length()) <= 120;
    }

    /** The open page of the patient that the request names, or {@code null} after the refusal. */
    private RxSessionBean openPage(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
        }
        return bean;
    }

    /** Accepts an unchanged legacy bound or a positive dose that round-trips through storage. */
    static Float parseDoseAmount(String value) {
        return parseDoseAmount(value, Float.NaN);
    }

    static Float parseDoseAmount(String value, float stored) {
        return parseDoseAmount(value, stored, Float.NaN);
    }

    /**
     * Reads an inline Min/Max dose: a plain positive decimal such as {@code 1}, {@code 0.5},
     * {@code .25} or the {@code 0.33333334} a computed dose is displayed as. Text, signs,
     * exponents, NaN and Infinity are refused; Float.parseFloat accepted some of these and threw
     * on the rest, which surfaced as an HTTP 500 (#5003).
     *
     * A previously stored bound can have a longer plain-decimal representation. Its exact
     * displayed text can round-trip without extending the permitted range of new entries.
     *
     * @param value the trimmed property value
     * @param stored the existing bound on this staged card
     * @param opposite the other stored bound, used to recognize an existing unspecified bound
     * @return the dose, or {@code null} when the value is not a dose amount
     */
    static Float parseDoseAmount(String value, float stored, float opposite) {
        if (stored == -1f && "-1".equals(value) && RxUtil.isOnlyRecordedDoseBound(opposite, stored)) return stored;
        if (Float.isFinite(stored) && stored >= 0 && DoseText.of(stored).equals(value)) return stored;
        if (value == null || !value.matches("\\d{1,9}(\\.\\d{1,9})?|\\.\\d{1,9}")) {
            return null;
        }
        float parsed = Float.parseFloat(value);
        return parsed > 0 && new java.math.BigDecimal(value).compareTo(new java.math.BigDecimal(Float.toString(parsed))) == 0
                ? parsed : null;
    }

    private static void refuse(HttpServletResponse response, String error) throws IOException {
        RxSaveRefusals.reportInvalid(response, error);
    }

    /** Gives the value that the card keeps back to the page when the prescriber has emptied its field. */
    private static void writeRestoredPropertyValue(HttpServletResponse response, String retainedValue)
            throws IOException {
        JsonResponseWriter.write(response, Map.of("restoredValue", Objects.toString(retainedValue, "")));
    }
}
