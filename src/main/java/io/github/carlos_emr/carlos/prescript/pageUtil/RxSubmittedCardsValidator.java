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

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the fields that the page has sent for its cards. All cards are checked before any of them changes, and a
 * refusal is written as the answer, with the code that the page shows its own text for.
 *
 * @since 2026-12-31
 */
@Component
class RxSubmittedCardsValidator {

    private static final Logger logger = MiscUtils.getLogger();

    private final PartialDateDao partialDateDao;
    private final RxStashSaveService stashSaves;

    RxSubmittedCardsValidator(PartialDateDao partialDateDao, RxStashSaveService stashSaves) {
        this.partialDateDao = partialDateDao;
        this.stashSaves = stashSaves;
    }

    /**
     * Compares the cards of the request with the staged ones and reads their fields. The caller holds the monitor of
     * the workspace.
     *
     * @return {@code null} if the save is refused; the answer is written then
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    RxSubmittedCards check(HttpServletRequest request, HttpServletResponse response, RxSessionBean bean)
            throws IOException {
        Enumeration em = request.getParameterNames();
        List<String> randNum = new ArrayList<String>();
        while (em.hasMoreElements()) {
            String ele = em.nextElement().toString();
            if (ele.startsWith("drugName_")) {
                String rNum = ele.substring(9);
                if (!randNum.contains(rNum)) {
                    randNum.add(rNum);
                }
            }
        }

        if (!stashSaves.validateSubmittedStash(request, response, bean, randNum,
                RxStashSaveService.renderedDraftKeys(request).size())) {
            return null;
        }
        if (!isReadable(request, response, bean, randNum)) {
            return null;
        }
        Map<Prescription, String> draftInstructions = new IdentityHashMap<>();
        Map<Prescription, Prescription> validatedCards = new IdentityHashMap<>();
        for (String num : randNum) {
            int randomId;
            try {
                randomId = Integer.parseInt(num);
            } catch (NumberFormatException _) {
                // A malformed card key names no staged item; skip it like a stale one.
                continue;
            }
            int stashIndex = bean.getIndexFromRx(randomId);
            try {
                if (stashIndex == -1) {
                    continue;
                } else {
                    Prescription current = bean.getStashItem(stashIndex);
                    Prescription rx = current.copyForCalculation();
                    // If this save omits the textarea, compose from the draft, never an earlier issued copy.
                    String editorText = request.getParameter("instructions_" + num);
                    if (editorText == null) rx.setSpecial(current.editableDirections());

                    Boolean patientCompliance = null;
                    boolean isOutsideProvider = false;
                    Boolean isLongTerm = null;
                    boolean isShortTerm = false;
                    Boolean isPastMed = null;
                    boolean isDispenseInternal = rx.getDispenseInternal();
                    boolean isStartDateUnknown = false;
                    boolean isNonAuthoritative = false;
                    boolean nosubs = false;
                    Date pickupDate = null;
                    Date pickupTime = null;

                    em = request.getParameterNames();
                    while (em.hasMoreElements()) {
                        String elem = (String) em.nextElement();
                        String submittedValue = request.getParameter(elem);
                        String val = submittedValue.trim();
                        if (elem.equals("drugName_" + num)) {
                            if (matchesCardName(rx, val)) {
                                // S1: The name the prescriber picked and saw is the one that is recorded and printed.
                                if (!rx.usesCustomNameEditor() && !isEmptyInAForm(rx.getDrugPrescribed())) {
                                    rx.setBrandName(val);
                                }
                                continue;
                            }
                            rx.clearProductSpecificDetails();
                            rx.setCatalogRoute("");
                            if (rx.usesCustomNameEditor()) {
                                rx.setCustomName(StringUtils.trimToNull(val));
                            } else {
                                rx.setBrandName(val);
                            }
                        } else if ("rxPharmacyId".equals(elem)) {
                            if (val != null && !val.isEmpty()) {
                                rx.setPharmacyId(Integer.parseInt(val));
                            }
                        } else if (elem.equals("repeats_" + num)) {
                            if (!val.isEmpty() || rx.getRecordedRepeat() != null) {
                                rx.setRepeat(val.isEmpty() ? 0 : Integer.parseInt(val));
                            }

                        } else if (elem.equals("codingSystem_" + num)) {
                            if (val != null) {
                                rx.setDrugReasonCodeSystem(val);
                            }

                        } else if (elem.equals("reasonCode_" + num)) {
                            if (val != null) {
                                rx.setDrugReasonCode(val);
                            }
                        } else if (elem.equals("specialInstruction_" + num)) {
                            rx.setSpecialInstruction(RxStagedCards.specialInstructionValue(val));
                        } else if (elem.equals("instructions_" + num)) {
                            // A textarea posts its line breaks as CRLF; store them as the "\n"
                            // the rest of the prescription text uses (#4996).
                            rx.setSpecial(val.replace("\r\n", "\n").replace('\r', '\n'));
                        } else if (elem.equals("longTerm_" + num)) {
                            if ("yes".equals(val)) {
                                isLongTerm = true;
                            } else if ("no".equals(val)) {
                                isLongTerm = false;
                            }
                        } else if (elem.equals("shortTerm_" + num)) {
                            if (val.equals("on")) {
                                isShortTerm = true;
                            } else {
                                isShortTerm = false;
                            }
                        } else if (elem.equals("nonAuthoritativeN_" + num)) {
                            if (val.equals("on")) {
                                isNonAuthoritative = true;
                            } else {
                                isNonAuthoritative = false;
                            }
                        } else if (elem.equals("nosubs_" + num)) {
                            nosubs = "on".equals(val);
                        } else if (elem.equals("refillDuration_" + num)) {
                            // Only a posted empty field clears a limit. An omitted field retains the staged value.
                            if (!val.equalsIgnoreCase("null")) rx.setRefillDuration(val.isEmpty() ? 0 : Integer.parseInt(val));
                        } else if (elem.equals("refillQuantity_" + num)) {
                            rx.setRefillQuantity(val.isEmpty() ? 0 : Integer.parseInt(val));
                        } else if (elem.equals("dispenseInterval_" + num)) {
                            rx.setDispenseInterval(val);
                        } else if (elem.equals("protocol_" + num)) {
                            rx.setProtocol(val);
                        } else if (elem.equals("priorRxProtocol_" + num)) {
                            rx.setPriorRxProtocol(val);
                        } else if (elem.equals("lastRefillDate_" + num)) {
                            rx.setLastRefillDate(RxUtil.StringToDate(val, "yyyy-MM-dd"));
                        } else if (elem.equals("rxDate_" + num)) {
                            if ((val == null) || (val.equals(""))) {
                                rx.setRxDate(RxUtil.StringToDate("0000-00-00", "yyyy-MM-dd"));
                            } else {
                                rx.setRxDateFormat(partialDateDao.getFormat(val));
                                rx.setRxDate(partialDateDao.StringToDate(val));
                            }
                        } else if (elem.equals("pickupDate_" + num)) {
                            if ((val != null) && (!val.equals(""))) {
                                pickupDate = RxUtil.parsePickupDate(val);
                            }
                        } else if (elem.equals("pickupTime_" + num)) {
                            if ((val != null) && (!val.equals(""))) {
                                pickupTime = RxUtil.parsePickupTime(val);
                            }
                        } else if (elem.equals("writtenDate_" + num)) {
                            if (val == null || (val.equals(""))) {
                                rx.setWrittenDate(RxUtil.StringToDate("0000-00-00", "yyyy-MM-dd"));
                            } else {
                                rx.setWrittenDateFormat(partialDateDao.getFormat(val));
                                rx.setWrittenDate(partialDateDao.StringToDate(val));
                            }

                        } else if (elem.equals("outsideProviderName_" + num)) {
                            rx.setOutsideProviderName(val);
                        } else if (elem.equals("outsideProviderOhip_" + num)) {
                            if (val.equals("") || val == null) {
                                rx.setOutsideProviderOhip("0");
                            } else {
                                rx.setOutsideProviderOhip(val);
                            }
                        } else if (elem.equals("ocheck_" + num)) {
                            if (val.equals("on")) {
                                isOutsideProvider = true;
                            } else {
                                isOutsideProvider = false;
                            }
                        } else if (elem.equals("pastMed_" + num)) {
                            if ("yes".equals(val)) {
                                isPastMed = true;
                            } else if ("no".equals(val)) {
                                isPastMed = false;
                            }
                        } else if (elem.equals("dispenseInternal_" + num)) {
                            if (val.equals("on")) {
                                isDispenseInternal = true;
                            } else {
                                isDispenseInternal = false;
                            }
                        } else if (elem.equals("startDateUnknown_" + num)) {
                            if (val.equals("on")) {
                                isStartDateUnknown = true;
                            } else {
                                isStartDateUnknown = false;
                            }
                        } else if (elem.equals("rxComment_" + num)
                                || (elem.equals("comment_" + num) && request.getParameter("rxComment_" + num) == null)) {
                            // Keep older open Rx forms readable, but prefer the Rx-specific
                            // name (including an intentional empty comment) regardless of order.
                            rx.setComment(val);
                        } else if (elem.equals("patientCompliance_" + num)) {
                            if ("yes".equals(val)) {
                                patientCompliance = true;
                            } else if ("no".equals(val)) {
                                patientCompliance = false;
                            }
                        } else if (elem.equals("eTreatmentType_" + num)) {
                            if ("--".equals(val)) {
                                rx.setETreatmentType(null);
                            } else {
                                rx.setETreatmentType(val);
                            }
                        } else if (elem.equals("rxStatus_" + num)) {
                            if ("--".equals(val)) {
                                rx.setRxStatus(null);
                            } else {
                                rx.setRxStatus(val);
                            }
                        } else if (elem.equals("drugForm_" + num)) {
                            rx.setDrugForm(val);
                        }

                    }

                    String submittedQuantity = request.getParameter("quantity_" + num);
                    if (submittedQuantity != null) {
                        StagedSigCalculator.applyQuantityEdit(rx, submittedQuantity);
                    }
                    if (rx.isFavoriteEndDateRequired()) {
                        String[] submittedEnds = request.getParameterValues("favoriteEndDate_" + num);
                        try {
                            if (submittedEnds == null || submittedEnds.length != 1) return refusedFavoriteEnd(response,
                                    rx);
                            rx.setEndDate(parseFullDate(submittedEnds[0], true));
                        } catch (IllegalArgumentException invalidDate) {
                            return refusedFavoriteEnd(response, rx);
                        }
                        if (!rx.hasValidFavoriteEndDate()) return refusedFavoriteEnd(response, rx);
                    }
                    if (!isOutsideProvider) {
                        rx.setOutsideProviderName("");
                        rx.setOutsideProviderOhip("");
                    }
                    rx.setPastMed(isPastMed);
                    rx.setDispenseInternal(isDispenseInternal);
                    rx.setPatientCompliance(patientCompliance);
                    rx.setStartDateUnknown(isStartDateUnknown);
                    rx.setLongTerm(isLongTerm);
                    rx.setShortTerm(isShortTerm);
                    rx.setNonAuthoritative(isNonAuthoritative);
                    rx.setNosubs(nosubs);
                    String newline = System.getProperty("line.separator");

                    if (pickupDate != null && pickupTime != null) {
                        rx.setPickupDate(RxUtil.combineDateTime(pickupDate, pickupTime));
                    } else if (pickupTime != null) {
                        rx.setPickupDate(RxUtil.combineDateTime(new Date(), pickupTime));
                    } else {
                        rx.setPickupDate(pickupDate);
                    }

                    String special;
                    if (rx.isCustomNote()) {
                        rx.leaveQuantityBlank();                                  // S23: "Dispense 30 tabs" contradicts 0, not nothing
                        rx.setUnitName(null);
                        rx.setRepeat(0);
                        special = customNoteText(rx.getCustomName(), rx.getSpecial(), newline);
                        if (rx.getSpecialInstruction() != null && !rx.getSpecialInstruction().equalsIgnoreCase("null") && !rx.getSpecialInstruction().isBlank())
                            special += newline + rx.getSpecialInstruction();
                    } else {
                        rx.requireOrderedDose();
                        String name = rx.getPrescribingName();
                        String dispenseAmount = StringUtils.isBlank(rx.getRecordedQuantity()) ? null : rx.getQuantity();
                        String directions = PrescriptionDispensingFooter.directionsForIssue(rx.getSpecial(), dispenseAmount, rx.getUnitName(), rx.getRecordedRepeat());
                        special = name + newline + directions;
                        if (rx.getSpecialInstruction() != null && !rx.getSpecialInstruction().equalsIgnoreCase("null")
                                && !rx.getSpecialInstruction().isBlank()) {
                            special += newline + rx.getSpecialInstruction();
                        }
                        String footer = PrescriptionDispensingFooter.forIssue(
                                rx.getSpecial(), rx.isMitte(), dispenseAmount, rx.getUnitName(), rx.getRecordedRepeat(), rx.getCarriedPackageUnit());
                        if (!footer.isEmpty()) special += newline + footer;
                        String blocker = isUnchangedRenewalSubmission(current, rx, special)
                                ? StagedSigNoticeFormatter.missingEndDate(rx, StagedSigNoticeFormatter.resolveLocale(request))
                                : StagedSigNoticeFormatter.saveBlockerMessage(rx.getSpecial(), rx, request);
                        if (blocker != null) {
                            RxSaveRefusals.reportDirectionClarification(response, blocker);
                            return null;
                        }
                    }

                    // A correction can arrive with Save itself. The blocker above checked the
                    // submitted directions. Drop feedback for the old text without replacing
                    // the reviewed dose, quantity or duration with new parser suggestions.
                    if (!RxStagedCards.formText(current.editableDirections()).equals(RxStagedCards.formText(rx.getSpecial()))) {
                        rx.clearStaleFeedbackForStructuredUpdate();
                    }
                    rx.retainStructuredDirections();
                    draftInstructions.put(current, rx.getSpecial());
                    rx.useIssuedText(special.trim(), editorText);
                    validatedCards.put(current, rx);
                }
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                RxSaveRefusals.reportDispensingConflict(response, conflict);
                return null;
            } catch (Drug.InvalidDoseRangeException invalid) {
                RxSaveRefusals.reportInvalidDoseRange(response);
                return null;
            } catch (Exception e) {
                logger.error("Prescription draft validation failed ({})", LogSafe.exceptionTrace(e));
                return refused(response, "INVALID_RX_DRAFT");
            }
        }
        return new RxSubmittedCards(draftInstructions, validatedCards);
    }

    /**
     * Refuses malformed fields before any card changes: a parse failure in the middle would leave a partly updated
     * prescription.
     */
    private static boolean isReadable(HttpServletRequest request, HttpServletResponse response, RxSessionBean bean,
            List<String> randNum) throws IOException {
        try {
            for (String key : randNum) {
                Prescription card = RxStagedCards.stagedCard(bean, key);
                if (card == null) continue;
                card.requireOrderedDose();
                String submittedName = request.getParameter("drugName_" + key);
                String recordedName = card.getPrescribingName();
                if ((!card.isCustomNote() && StringUtils.isBlank(submittedName))
                        || (submittedName == null && StringUtils.isNotBlank(recordedName))) {
                    return refuse(response, "INVALID_RX_DRAFT");
                }
                // A rename is a separate, acknowledged calculation. Never issue stale generated fields
                // alongside an unacknowledged product, or silently replace them during a save.
                if (!card.isCustomNote() && (card.hasParsedDose() || card.isQuantitySuggested() || card.hasCarriedDirections())
                        && !matchesProductCalculation(request, card, key, submittedName)) {
                    RxSaveRefusals.refuseStaleStash(response);
                    return false;
                }
                for (String field : List.of("repeats_", "refillDuration_", "refillQuantity_")) {
                    String value = request.getParameter(field + key);
                    if (value != null && !value.isBlank()
                            && !("refillDuration_".equals(field) && "null".equalsIgnoreCase(value.trim()))) {
                        Integer.parseInt(value.trim());
                    }
                }
                // Date parsing below is lenient: 2026-02-31 became 2026-03-03 and was saved as a
                // date the prescriber never entered (#5003). Refuse it before any card changes.
                for (String field : List.of("writtenDate_", "rxDate_")) {
                    if (!isCalendarDateOrPartial(request.getParameter(field + key))) {
                        return refuse(response, "INVALID_RX_DATE");
                    }
                }
                // Browser checks are feedback only. Direct submissions must not normalize an impossible
                // day/time, or silently drop a malformed pick-up value while saving the prescription.
                String pickupDate = request.getParameter("pickupDate_" + key);
                String pickupTime = request.getParameter("pickupTime_" + key);
                if (pickupDate != null && !pickupDate.isBlank() && RxUtil.parsePickupDate(pickupDate) == null) {
                    return refuse(response, "INVALID_RX_PICKUP_DATE");
                }
                if (pickupTime != null && !pickupTime.isBlank() && RxUtil.parsePickupTime(pickupTime) == null) {
                    return refuse(response, "INVALID_RX_PICKUP_TIME");
                }
                String reason = request.getParameter("reasonCode_" + key);
                String codingSystem = request.getParameter("codingSystem_" + key);
                reason = reason == null ? card.getDrugReasonCode() : reason.trim();
                codingSystem = codingSystem == null ? card.getDrugReasonCodeSystem() : codingSystem.trim();
                if (!isEmptyInAForm(reason)
                        && !new CodingSystemManager().isCodeAvailable(codingSystem, reason)) {
                    return refuse(response, "INVALID_RX_DRAFT");
                }
            }
            String pharmacy = request.getParameter("rxPharmacyId");
            if (pharmacy != null && !pharmacy.isBlank()) Integer.parseInt(pharmacy.trim());
        } catch (Drug.InvalidDoseRangeException invalid) {
            RxSaveRefusals.reportInvalidDoseRange(response);
            return false;
        } catch (NumberFormatException e) {
            return refuse(response, "INVALID_RX_DRAFT");
        } catch (RuntimeException e) {
            logger.error("Prescription draft validation unavailable ({})", LogSafe.exceptionTrace(e));
            JsonResponseWriter.write(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    Map.of("error", "RX_DRAFT_VALIDATION_FAILED"));
            return false;
        }
        return true;
    }

    /**
     * A save can carry edits that no calculation has seen yet. Check the edited
     * product and dispensing fields as well as the full written text, which can carry a package
     * size in the legacy footer that would disappear when stripping the directions for parsing.
     * After Save and Print the retained card holds the issued text, while the browser still posts
     * only the directions. Compare the complete recomposed prescription in that case.
     */
    private static boolean isUnchangedRenewalSubmission(Prescription current,
                                                        Prescription edited,
                                                        String recomposedCardText) {
        String original = RxStagedCards.formText(current.getSpecial());
        return edited.isUnchangedIssuedRenewal()
                && Objects.equals(current.getRecordedQuantity(), edited.getRecordedQuantity())
                && Objects.equals(current.getRecordedUnitName(), edited.getRecordedUnitName())
                && Objects.equals(current.getRecordedRepeat(), edited.getRecordedRepeat())
                // The card's More section posts these limits only on save, without a calculation.
                && Objects.equals(current.getRefillQuantity(), edited.getRefillQuantity())
                && Objects.equals(current.getRefillDuration(), edited.getRefillDuration())
                && RxStagedCards.formText(current.getDispenseInterval()).equals(RxStagedCards.formText(edited.getDispenseInterval()))
                && current.getNosubs() == edited.getNosubs()
                && RxStagedCards.formText(current.getSpecialInstruction()).equals(RxStagedCards.formText(edited.getSpecialInstruction()))
                && (original.equals(RxStagedCards.formText(edited.getSpecial()))
                        || current.getDrugId() > 0
                                && original.equals(RxStagedCards.formText(recomposedCardText)));
    }

    /** Mirror the card's selected display alias without rewriting the catalogue identity. */
    private static boolean matchesCardName(Prescription card, String name) {
        String rendered = card.usesCustomNameEditor() ? card.getCustomName()
                : StringUtils.defaultIfEmpty(card.getDrugPrescribed(), card.getPrescribingName());
        // A text field drops the line breaks that names from an older page can hold.
        return Objects.equals(StringUtils.trimToNull(rendered == null ? null : rendered.replaceAll("\\R", "")),
                StringUtils.trimToNull(name == null ? null : name.replaceAll("\\R", "")));
    }

    private static boolean matchesProductCalculation(HttpServletRequest request,
            Prescription card, String key, String name) {
        if (!matchesCardName(card, name)) return false;
        if (!card.hasChangedProduct()) return true;
        String submittedQuantity = request.getParameter("quantity_" + key);
        if (card.isQuantitySuggested() && submittedQuantity != null
                && !submittedQuantity.strip().equals(card.getDispenseQuantityText())) {
            return false;
        }
        String instructions = request.getParameter("instructions_" + key);
        if (instructions == null) return true;
        String submitted = instructions.replace("\r\n", "\n").replace('\r', '\n').strip();
        return submitted.equals(StagedSigCalculator.productDirections(card).replace("\r\n", "\n").replace('\r', '\n').strip())
                || submitted.equals(StringUtils.defaultString(card.getSpecial())
                        .replace("\r\n", "\n").replace('\r', '\n').strip());
    }

    /** A date of a card, which must be a real day in full ({@code yyyy-mm-dd}). */
    private static Date parseFullDate(String value, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) throw new IllegalArgumentException("Prescription date is required");
            return null;
        }
        String normalized = value.trim();
        if (!normalized.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("Invalid prescription date");
        }
        try {
            LocalDate.parse(normalized); // Reject impossible dates; legacy parsing is lenient.
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid prescription date", e);
        }
        Date date = RxUtil.StringToDate(normalized, "yyyy-MM-dd");
        // LocalDate uses the proleptic Gregorian calendar; the legacy Date parser does not.
        // Reject era/cutover normalization instead of silently changing the submitted date.
        if (date == null || !normalized.equals(RxUtil.DateToString(date, "yyyy-MM-dd"))) {
            throw new IllegalArgumentException("Invalid prescription date");
        }
        return date;
    }

    /**
     * Whether a submitted written/start date names a real day. Blank values and the partial forms
     * {@code yyyy} and {@code yyyy-mm} keep their existing meaning; a full {@code yyyy-mm-dd}
     * (or {@code yyyy/mm/dd}) must exist on the calendar, so 2026-02-31 is refused rather than
     * rolled over to 2026-03-03 (#5003). Other shapes are left to the existing parsing.
     *
     * @param value the raw request value, possibly {@code null}
     * @return {@code false} only for a full date that does not exist
     */
    static boolean isCalendarDateOrPartial(String value) {
        if (value == null) {
            return true;
        }
        Matcher full = Pattern
                .compile("(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})").matcher(value.trim());
        if (!full.matches()) {
            return true;
        }
        int month = Integer.parseInt(full.group(2));
        return month >= 1 && month <= 12
                && YearMonth.of(Integer.parseInt(full.group(1)), month).isValidDay(Integer.parseInt(full.group(3)));
    }

    /**
     * The first lines of a saved custom note's text: its name, when it has one, then its instructions.
     *
     * <p>A note's Name box may be left empty, which leaves its custom name null. Concatenating that
     * wrote the word "null" into the stored text, and from there onto the printed prescription and the
     * drug profile (#4873). An absent name now adds no line, and absent instructions add nothing.
     *
     * @param customName the note's name, possibly null or blank
     * @param instructions the note's instructions (the prescription's special), possibly null
     * @param newline the line separator the rest of the stored text uses
     * @return the note's name line (if any) followed by its instructions
     */
    static String customNoteText(String customName, String instructions, String newline) {
        String body = Objects.toString(instructions, "");
        return customName == null || customName.isBlank() ? body : customName + newline + body;
    }

    private static boolean refuse(HttpServletResponse response, String error) throws IOException {
        RxSaveRefusals.reportInvalid(response, error);
        return false;
    }

    private static RxSubmittedCards refused(HttpServletResponse response, String error) throws IOException {
        RxSaveRefusals.reportInvalid(response, error);
        return null;
    }

    private static RxSubmittedCards refusedFavoriteEnd(HttpServletResponse response, Prescription card)
            throws IOException {
        JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST,
                Map.of("error", "INVALID_FAVORITE_END_DATE", "cardId", card.getRandomId()));
        return null;
    }

    /** Whether a value is missing. Forms also send the text "null" for one. */
    private static boolean isEmptyInAForm(String value) {
        return io.github.carlos_emr.carlos.util.StringUtils.isNullOrEmpty(value);
    }
}
