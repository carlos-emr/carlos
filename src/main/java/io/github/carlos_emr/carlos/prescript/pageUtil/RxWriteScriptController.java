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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData.DrugMonograph.DrugComponent;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.StagedSig;
import io.github.carlos_emr.carlos.prescript.util.DrugPriceEstimate;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.commons.lang3.Strings;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.DoseText;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Vector;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public final class RxWriteScriptController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    private static final String PRIVILEGE_READ = "r";
    private static final String PRIVILEGE_WRITE = "w";

    private static final Logger logger = MiscUtils.getLogger();
    private static final String DEFAULT_QUANTITY = "30";
    private static final Set<String> VALID_DURATION_UNITS = Set.of("D", "W", "M");

    /**
     * Request attribute holding the bundle key of the notice left in the staging pane when the picked item could not
     * be staged. prescribe.jsp shows it in the user's language.
     */
    static final String STAGE_ERROR_KEY_ATTRIBUTE = "rxStageErrorKey";
    static final String STAGE_NOT_PRESCRIBABLE_KEY = "SearchDrug.msgStageNotPrescribable";
    static final String STAGE_ALREADY_STAGED_KEY = "SearchDrug.msgStageAlreadyStaged";
    static final String STAGE_LOAD_FAILED_KEY = "SearchDrug.msgStageLoadFailed";
    /** Prefix of every {@code action} that rewrites or saves the staged item. */
    private static final String ACTION_UPDATE_PREFIX = "update";
    /**
     * Request fields that may differ between two posts of an unchanged form: cache busting, the
     * session's CSRF token, the Save / Save And Print cleanup flag and the drug search box. None
     * is stored by a save, so none belongs to the evidence of what a save stored.
     */
    private static final Set<String> RECEIPT_TRANSPORT_FIELDS = Set.of("rand", "CSRF-TOKEN", "clearSaved", "searchString");
    /**
     * SearchDrug3's search-filter radios, posted with its cards but never read by its save. The
     * legacy form's {@code method} is the drug's own method, so there it stays part of the content.
     */
    private static final Set<String> SEARCH_FILTER_FIELDS = Set.of("method", "wildcard");
    private static final String HEADER_ALLOW = "Allow";
    private static final String POST_REQUIRED = "POST required";
    /** One to nine digits: an id or count that fits an int. */
    private static final String UP_TO_NINE_DIGITS = "\\d{1,9}";
    /** Medication audit-log content prefix, followed by the drug id. */
    private static final String AUDIT_DRUG_ID = "drugid=";
    private static final String FIELD_TAKE_MIN = "takeMin";
    private static final String FIELD_TAKE_MAX = "takeMax";
    private static final String FIELD_QUANTITY_NOTICE = "quantityNotice";
    private static final String FIELD_CALCULATION_SEQUENCE = "calculationSequence";
    private static final String FIELD_MINIMUM = "minimum";
    private static final String FIELD_MAXIMUM = "maximum";

    /** The only {@code action} values {@link #updateReRxDrug()} will act on. */
    private static final Set<String> RE_RX_ACTIONS =
            Set.of("addToReRxDrugIdList", "removeFromReRxDrugIdList", "clearReRxDrugIdList");

    private final DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);
    private final RxManager rxManager = SpringUtils.getBean(RxManager.class);
    private final PrescriptionSignatureStampService signatureStampService;

    /** Struts-created router: resolves collaborators from the Spring context. */
    public RxWriteScriptController() {
        this(SpringUtils.getBean(PrescriptionSignatureStampService.class));
    }

    RxWriteScriptController(PrescriptionSignatureStampService signatureStampService) {
        this.signatureStampService = signatureStampService;
    }

    String removeExtraChars(String s) {
        return s.replace("" + ((char) 130), "").replace("" + ((char) 194), "").replace("" + ((char) 195), "").replace("" + ((char) 172), "");
    }


    /** Only these two current operations also post an action selector. */
    private static boolean isCardAction(String method, String selector) {
        return ("updateDrug".equals(method) && ("parseInstructions".equals(selector) || "updateQty".equals(selector)))
                || ("updateReRxDrug".equals(method) && RE_RX_ACTIONS.contains(selector));
    }

    @RequestMapping(path = "/carlosrx/WriteScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "newRx", view = "/WEB-INF/jsp/carlosrx/prescribe.jsp")
    @Outcome(name = "refresh", view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "addAnother", view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/carlosrx/ViewScript2.jsp")
    public String writeScript() throws IOException, ServletException, Exception {
        return execute();
    }

    @RequestMapping(path = "/carlosrx/writeScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "refresh", view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "addAnother", view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/carlosrx/ViewScript2.jsp")
    public String carlosrxWriteScript() throws IOException, ServletException, Exception {
        return execute();
    }

    @RequestMapping(path = {"/carlosrx/UpdateScript", "/carlosrx/search", "/rx/UpdateScript", "/rx/search"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String updateScript() throws IOException, ServletException, Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/WriteScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "newRx", view = "/WEB-INF/jsp/rx/prescribe.jsp")
    @Outcome(name = "refresh", view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "addAnother", view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/rx/ViewScript2.jsp")
    public String rxWriteScript() throws IOException, ServletException, Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/writeScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "refresh", view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "addAnother", view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/rx/ViewScript2.jsp")
    public String rxWriteScriptPage() throws IOException, ServletException, Exception {
        return execute();
    }

    /**
     * Dispatches to the Rx write operation named by the {@code parameterValue} request parameter.
     *
     * <p>On the save-and-print path the script is persisted, the patient's stale reprint state
     * ({@link RxReprintWorkspace}) is cleared so a subsequent view is not mistaken for a reprint,
     * and the prescriber's signature stamp is applied when one is configured. (Reuse of an already-persisted script
     * number happens in {@link RxViewScriptController}, not here.)</p>
     *
     * @return the Struts result for the dispatched operation
     */
    public String execute() throws IOException, ServletException, Exception {
        String method = request.getParameter("parameterValue");
        // A stale full-page form cannot submit the other open cards' fields. Reject it before
        // dispatch, even if the request also names a valid operation on the current page.
        String[] selectors = request.getParameterValues("action");
        if (selectors != null && (selectors.length != 1 || !isCardAction(method, selectors[0]))) {
            LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
            checkPrivilege(info, PRIVILEGE_WRITE);
            if (refuseUnlessPost()) return NONE;
            if (selectors.length == 1 && "updateAndPrint".equals(selectors[0]) && StringUtils.isNullOrEmpty(method)) {
                return reconcileRetiredSave(info);
            }
            return reportLegacyRecovery("SearchDrug.js.saveRefused");
        }

        String dispatchResult = switch (method != null ? method : "") {
            case "updateReRxDrug" -> updateReRxDrug();
            case "saveCustomName" -> saveCustomName();
            case "newCustomNote" -> newCustomNote();
            case "listPreviousInstructions" -> listPreviousInstructions();
            case "newCustomDrug" -> newCustomDrug();
            case "normalDrugSetCustom" -> normalDrugSetCustom();
            case "createNewRx" -> createNewRx();
            case "updateDrug" -> updateDrug();
            case "previewLegacyQuantity" -> previewLegacyQuantity();
            case "iterateStash" -> iterateStash();
            case "updateSpecialInstruction" -> updateSpecialInstruction();
            case "updateProperty" -> updateProperty();
            case "updateSaveAllDrugs" -> updateSaveAllDrugs();
            case "updateLongTermStatus" -> updateLongTermStatus();
            case "checkNoStashItem" -> checkNoStashItem();
            case "searchSpecialInstructions" -> {
                searchSpecialInstructions();
                yield null;
            }
            case "getInstructionsAutocomplete" -> {
                getInstructionsAutocomplete();
                yield null;
            }
            default -> null;
        };

        if (dispatchResult != null || (method != null && !method.isEmpty())) {
            return dispatchResult;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // update* rewrites the staged item and updateAndPrint saves the script, so, like every other
        // Rx write, it is POST-only: CSRFGuard does not check GET, so a cross-origin GET could
        // otherwise drive the write. Checked before the stash is resolved or touched. The staging
        // page (WriteScript.jsp) posts its form.
        if (this.getAction() != null && this.getAction().startsWith(ACTION_UPDATE_PREFIX)
                && !"POST".equals(request.getMethod())) {
            response.setHeader(HEADER_ALLOW, "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, POST_REQUIRED);
            return NONE;
        }

        //RxWriteScriptForm frm = (RxWriteScriptForm) form;
        String fwd;
        // update* actions rewrite the current stash item (and updateAndPrint saves it), so they
        // need the explicitly named patient's bean, never the fallback; other actions only
        // re-render (#3875).
        boolean updateRequested = this.getAction() != null && this.getAction().startsWith(ACTION_UPDATE_PREFIX);
        if ("updateAndPrint".equals(this.getAction())) {
            int patient = RxSessionBeanResolver.requestedDemographicNo(request);
            String token = submittedReceiptToken();
            request.setAttribute("rxSubmittedReceiptToken", token);
            if (patient > 0 && token != null) {
                RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, patient, "_rx", "w");
                var receipt = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class)
                        .find(loggedInInfo.getLoggedInProviderNo(), patient, token);
                if (receipt != null) {
                    if ("SAVED".equals(receipt.outcome())) {
                        var savedBean = RxSessionBeanResolver.resolve(request);
                        if (savedBean != null && savedBean.getDemographicNo() == patient) savedBean.retirePendingCards(token);
                    }
                    return reportReceipt(receipt,
                            storedSubmittedContent(loggedInInfo.getLoggedInProviderNo(), patient, receipt, token), null);
                }
            }
        }
        RxSessionBean bean = updateRequested
                ? RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w")
                : RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");

        if (bean == null) {
            if (updateRequested) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            response.sendRedirect("error.html");
            return null;
        }

        RxReprintWorkspace.Entry previousReprint = RxReprintWorkspace.find(request.getSession(), bean.getDemographicNo());
        try {
            synchronized (bean) {
                fwd = updateSelectedCardLocked(bean, loggedInInfo);
            }
        } catch (PrescriptionSaveException e) {
            return reportIncompleteSave();
        }
        if ("viewScript".equals(fwd)) {
            RxReprintWorkspace.pinForRequest(request, null);
            RxReprintWorkspace.clearIfSame(request.getSession(), bean.getDemographicNo(), previousReprint);
        }
        return fwd;
    }

    /** Updates the selected card and optionally saves it while its position is stable. */
    private String updateSelectedCardLocked(RxSessionBean bean, LoggedInInfo loggedInInfo) throws IOException {
        String fwd = "refresh";
        // A request without an action parameter is a plain (re)render, not an update.
        if (this.getAction() != null && this.getAction().startsWith(ACTION_UPDATE_PREFIX)) {

            RxDrugData drugData = new RxDrugData();
            // The cursor selects the item being edited; with nothing (valid) selected there is
            // nothing to update, so refuse rather than fail on an out-of-range index.
            RxPrescriptionData.Prescription rx = stagedCard(bean, request.getParameter("randomId"));
            String[] revisions = request.getParameterValues("draftRevision");
            if (rx == null || revisions == null || revisions.length != 1
                    || !Objects.equals(rx.getDraftRevision(), revisions[0])
                    || !matchesCalculationAcknowledgement(rx, Long.toString(rx.getRandomId()))) {
                refuseStaleStash();
                return NONE;
            }
            if ("updateAndPrint".equals(this.getAction()) && !validateRenderedStash(bean)) {
                return NONE;
            }
            Date submittedRxDate;
            Date submittedWrittenDate;
            try {
                // rx_date/end_date are required database dates. Refuse a blank or malformed
                // legacy form before changing the shared draft or inserting a prescription header.
                submittedRxDate = parseLegacyDate(this.getRxDate(), true);
                submittedWrittenDate = parseLegacyDate(this.getWrittenDate(), false);
            } catch (IllegalArgumentException e) {
                return reportInvalidDraft();
            }
            if (!validLegacyDose(this.getTakeMin(), rx.getTakeMin()) || !validLegacyDose(this.getTakeMax(), rx.getTakeMax())) {
                return reportInvalidDose();
            }
            float submittedMinimum = org.apache.commons.lang3.StringUtils.isBlank(this.getTakeMin()) ? rx.getTakeMin() : this.getTakeMinFloat();
            float submittedMaximum = org.apache.commons.lang3.StringUtils.isBlank(this.getTakeMax()) ? rx.getTakeMax() : this.getTakeMaxFloat();
            try {
                Drug.requireOrderableDose(submittedMinimum, submittedMaximum);
                if (submittedMinimum > 0 && submittedMaximum == 0
                        && !(rx.getTakeMin() > 0 && rx.getTakeMax() == 0)) return reportInvalidDoseRange();
            } catch (Drug.InvalidDoseRangeException invalid) {
                return reportInvalidDoseRange();
            }
            RxPrescriptionData.Prescription current = rx;
            rx = current.copyForCalculation();
            if (!applyLegacyCourse(rx)) {
                var messages = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, messages.getString("WriteScript.invalidCourseDuration"));
                return NONE;
            }

            if (org.apache.commons.lang3.StringUtils.isNotBlank(this.getBrandName())) {
                if (!Objects.equals(current.getBrandName(), this.getBrandName())
                        || !Objects.equals(current.getGCN_SEQNO(), this.getGCN_SEQNO())) {
                    rx.clearProductSpecificDetails();
                    rx.setCatalogRoute("");
                }
                rx.setBrandName(this.getBrandName());
                rx.setGCN_SEQNO(this.getGCN_SEQNO());
            } else if (current.usesCustomNameEditor() || "0".equals(this.getGCN_SEQNO())
                    && org.apache.commons.lang3.StringUtils.isNotBlank(this.getCustomName())) {
                String name = this.getCustomName() == null ? current.getCustomName() : this.getCustomName();
                if (!validCustomName(name, current.isCustomNote())) return reportInvalidDraft();
                if (!Objects.equals(current.getPrescribingName(), name)) {
                    rx.clearProductSpecificDetails();
                    rx.setCatalogRoute("");
                }
                rx.setBrandName(null);
                rx.setGCN_SEQNO("0");
                rx.setCustomName(org.apache.commons.lang3.StringUtils.isBlank(name) ? null : name);
            }

            rx.setRxDate(submittedRxDate);
            rx.setWrittenDate(submittedWrittenDate);
            if (Float.compare(submittedMinimum, rx.getTakeMin()) != 0) rx.setTakeMin(submittedMinimum);
            if (Float.compare(submittedMaximum, rx.getTakeMax()) != 0) {
                rx.setTakeMax(submittedMaximum);
            }
            rx.setFrequencyCode(this.getFrequencyCode());
            String submittedQuantity = this.getQuantity();
            if (!(org.apache.commons.lang3.StringUtils.isBlank(submittedQuantity) && rx.getRecordedQuantity() == null)
                    && !Objects.equals(submittedQuantity, rx.getRecordedQuantity())) {
                rx.setQuantity(DoseText.ofNumericText(submittedQuantity));
            }
            if (rx.getRecordedRepeat() != null || org.apache.commons.lang3.StringUtils.isNotBlank(request.getParameter("repeat"))) {
                rx.setRepeat(this.getRepeat());
            }
            String submittedUnitName = this.getUnitName();
            if (!Objects.toString(submittedUnitName, "").equals(Objects.toString(rx.getUnitName(), ""))) {
                rx.setUnitName(submittedUnitName);
            }
            if (rx.isFavoriteCourse()) RxUtil.applyMitteDuration(rx);
            if (rx.isFavoriteEndDateRequired()) {
                try {
                    rx.setEndDate(parseLegacyDate(getEndDate(), true));
                } catch (IllegalArgumentException invalid) {
                    return reportLegacyFavoriteEndDate();
                }
                if (!rx.hasValidFavoriteEndDate()) return reportLegacyFavoriteEndDate();
            }
            rx.setLastRefillDate(RxUtil.StringToDate(this.getLastRefillDate(), "yyyy-MM-dd"));
            rx.setNosubs(this.getNosubs());
            rx.setPrn(this.getPrn());
            rx.setSpecial(this.getSpecial());
            rx.setAtcCode(this.getAtcCode());
            rx.setRegionalIdentifier(this.getRegionalIdentifier());
            if (this.getUnit() != null) rx.setUnit(removeExtraChars(this.getUnit()));
            rx.setMethod(this.getMethod());
            rx.setRoute(this.getRoute());
            rx.setCustomInstr(this.getCustomInstr());
            String submittedDosage = this.getDosage();
            if (!Objects.toString(submittedDosage, "").equals(Objects.toString(rx.getDosage(), ""))) {
                rx.setDosage(submittedDosage);
                rx.clearProductSpecificDetails();
            }
            rx.setOutsideProviderName(this.getOutsideProviderName());
            rx.setOutsideProviderOhip(this.getOutsideProviderOhip());
            rx.setLongTerm(this.getLongTerm());
            rx.setShortTerm(this.getShortTerm());
            rx.setPastMed(this.getPastMed());
            rx.setPatientCompliance(this.getPatientCompliance());

            try {
                String form = drugData.getDrugForm(rx.getGCN_SEQNO());
                if (org.apache.commons.lang3.StringUtils.isNotBlank(form)
                        && (org.apache.commons.lang3.StringUtils.isBlank(rx.getDrugForm())
                                || !Objects.equals(current.getGCN_SEQNO(), rx.getGCN_SEQNO()))) {
                    String firstForm = firstDrugForm(form);
                    rx.setDrugForm(firstForm);
                    rx.recordCatalogRouteIfOrgan(firstForm);
                }
            } catch (Exception _) {
                logger.error("Unable to get DrugForm from drugref");
            }

            if (!rx.isCustomNote() && !Objects.equals(current.getPrescribingName(), rx.getPrescribingName())) {
                if (rx.isCustom()) {
                    // The legacy form echoes catalogue fields in hidden inputs, even after a custom rename.
                    StagedSigCalculator.clearSelectedProduct(rx);
                    if (this.getUnit() != null) rx.setUnit(removeExtraChars(this.getUnit()));
                    rx.clearProductSpecificDetails();
                }
                StagedSigCalculator.recordProductChange(current, rx);
                if (legacyNeedsProductReview(current, rx)) return reportLegacyRecovery("oscarRx.draftReviewRequired");
            }

            if (rx.getSpecial() == null) {
                logger.error("Prescription drug instructions are missing");
            } else if (rx.getSpecial().length() < 6) {
                logger.warn("Prescription drug instructions are empty");
            }

            try {
                if (!rx.isCustomNote()) {
                    rx.requireOrderedDose();
                    PrescriptionDispensingFooter.requireConsistentDispensing(rx.getSpecial(), rx.getRecordedQuantity(),
                            rx.getRecordedUnitName(), rx.getRecordedRepeat());
                    if (!isUnchangedRenewalSubmission(current, rx, null)) {
                        // Only the directions, without the legacy heading and footer, go to the parser.
                        String blocker = StagedSigNoticeFormatter.saveBlockerMessage(RxUtil.trimSpecial(rx), rx, request);
                        if (blocker != null) return reportLegacyHtmlError(HttpServletResponse.SC_BAD_REQUEST, blocker);
                    }
                }
                if ("updateAndPrint".equals(getAction())) {
                    for (int index = 0; index < bean.getStashSize(); index++) {
                        var other = bean.getStashItem(index);
                        if (other != current && !other.isCustomNote()) {
                            if (org.apache.commons.lang3.StringUtils.isBlank(other.getPrescribingName())
                                    || org.apache.commons.lang3.StringUtils.isBlank(other.getSpecial())) return reportInvalidDraft();
                            if (other.isFavoriteEndDateRequired() && !other.hasValidFavoriteEndDate()) {
                                return reportLegacyFavoriteEndDate();
                            }
                            other.requireOrderedDose();
                            PrescriptionDispensingFooter.requireConsistentDispensing(other.getSpecial(), other.getRecordedQuantity(),
                                    other.getRecordedUnitName(), other.getRecordedRepeat());
                            if (!other.isUnchangedIssuedRenewal()) {
                                String blocker = StagedSigNoticeFormatter.saveBlockerMessage(
                                        RxUtil.trimSpecial(other), other, request);
                                if (blocker != null) return reportLegacyHtmlError(HttpServletResponse.SC_BAD_REQUEST, blocker);
                            }
                        }
                    }
                }
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                return reportDispensingConflict(conflict);
            } catch (Drug.InvalidDoseRangeException invalid) {
                return reportInvalidDoseRange("updateAndPrint".equals(getAction()));
            }
            rx.clearStaleFeedbackForStructuredUpdate();
            rx.markStructuredDirectionsEdited();
            rx.advanceCalculationSequence();
            rx.copyDraftFieldsTo(current);
            bean.setStashIndex(bean.getIndexFromRx((int) current.getRandomId()));

            if (this.getAction().equals(ACTION_UPDATE_PREFIX)) {
                fwd = "refresh";
            }
            if (this.getAction().equals("updateAddAnother")) {
                fwd = "addAnother";
            }
            if (this.getAction().equals("updateAndPrint")) {
                if (!RxSessionBeanResolver.isRequestForBeanPatient(request, bean)) {
                    logger.warn("Refused prescription save: request does not name the prescribing window's patient");
                    response.sendError(HttpServletResponse.SC_CONFLICT);
                    return NONE;
                }
                // SAVE THE DRUG through the shared persistence, which records the script on each
                // stash item (ViewScript2 builds the preview URL and the pad's signature-override
                // POST from it) and archives the re-prescribed sources; this path used to save the
                // replacement and leave the source active (#3908).
                String scriptId = persistStash(loggedInInfo, bean);
                fwd = "viewScript";
                // Same stamp-on-write as RxViewScriptController: a stamp on file signs the freshly
                // written script so it can be faxed without the pad. This action already runs under
                // _rx write (checkPrivilege above). Eligibility is decided inside the service from
                // the persisted row, so no reprint-state guard is needed here.
                if (signatureStampService.applyStampToScript(loggedInInfo, bean, scriptId) != null) {
                    request.setAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED, Boolean.TRUE);
                }
            }
        }
        return fwd;
    }

    /**
     * Both forms can submit edits before a calculation advances the sequence. Check the edited
     * product and dispensing fields as well as the full written text, which can carry a package
     * size in the legacy footer that would disappear when stripping the directions for parsing.
     * After Save and Print the retained card holds the issued text, while the browser still posts
     * only the directions. Compare the complete recomposed prescription in that case. The legacy
     * form always submits the full text itself.
     */
    private static boolean isUnchangedRenewalSubmission(RxPrescriptionData.Prescription current,
                                                        RxPrescriptionData.Prescription edited,
                                                        String recomposedCardText) {
        String original = formText(current.getSpecial());
        return edited.isUnchangedIssuedRenewal()
                && Objects.equals(current.getRecordedQuantity(), edited.getRecordedQuantity())
                && Objects.equals(current.getRecordedUnitName(), edited.getRecordedUnitName())
                && Objects.equals(current.getRecordedRepeat(), edited.getRecordedRepeat())
                // The card's More section posts these limits only on save, without a calculation.
                && Objects.equals(current.getRefillQuantity(), edited.getRefillQuantity())
                && Objects.equals(current.getRefillDuration(), edited.getRefillDuration())
                && formText(current.getDispenseInterval()).equals(formText(edited.getDispenseInterval()))
                && current.getNosubs() == edited.getNosubs()
                && formText(current.getSpecialInstruction()).equals(formText(edited.getSpecialInstruction()))
                && (original.equals(formText(edited.getSpecial()))
                        || current.getDrugId() > 0 && recomposedCardText != null
                                && original.equals(formText(recomposedCardText)));
    }

    /** Match the card form's trimming and browser textarea line-ending normalization. */
    private static String formText(String text) {
        return Objects.toString(text, "").trim().replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String firstDrugForm(String forms) {
        return forms == null ? "" : org.apache.commons.lang3.StringUtils.substringBefore(forms, ",").strip();
    }

    private static boolean validCustomName(String name, boolean note) {
        if (org.apache.commons.lang3.StringUtils.isBlank(name)) return note;
        return !Ascii.equalsIgnoreCase("null", name.strip()) && name.codePointCount(0, name.length()) <= 120;
    }

    private String reportLegacyFavoriteEndDate() throws IOException {
        var messages = java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, messages.getString("WriteScript.favoriteCourseEndDate"));
        return NONE;
    }

    private boolean applyLegacyCourse(RxPrescriptionData.Prescription card) {
        // The HTML select posts an empty string for a missing unit. Preserve the original course
        // when both controls echo the favorite, including its exact spelling and absent unit.
        if (card.isFavoriteCourse() && Objects.equals(card.getDuration(), getDuration())
                && Objects.toString(card.getDurationUnit(), "").equals(Objects.toString(getDurationUnit(), ""))) {
            return true;
        }
        LegacyCourse course = submittedLegacyCourse();
        if (course == null) return false;
        card.setDuration(Objects.toString(course.amount(), null));
        card.setDurationUnit(course.unit());
        card.setDurationSpecifiedByUser(course.amount() != null && course.amount() > 0);
        return true;
    }

    private record LegacyCourse(Integer amount, String unit) {}

    /** Keep whole units as entered, or use exact days when the legacy duration is fractional. */
    private LegacyCourse submittedLegacyCourse() {
        String value = getDuration();
        String courseUnit = getDurationUnit();
        if (value == null || value.isBlank()) return new LegacyCourse(null, courseUnit);
        String trimmed = value.trim();
        if (trimmed.length() > 32 || !trimmed.matches("(?:\\d+(?:\\.\\d+)?|\\.\\d+)")) return null;
        try {
            var amount = new java.math.BigDecimal(trimmed);
            if (amount.signum() == 0) return new LegacyCourse(0, courseUnit);
            int daysPerUnit = (int) RxUtil.findNDays(Objects.toString(courseUnit, ""));
            if (amount.signum() < 0 || daysPerUnit == 0) return null;
            int days = amount.multiply(java.math.BigDecimal.valueOf(daysPerUnit)).intValueExact();
            // The database DATE ends in year 9999. Include every authorized fill before accepting the course.
            long available = java.time.temporal.ChronoUnit.DAYS.between(
                    java.time.LocalDate.parse(getRxDate().trim()), java.time.LocalDate.of(9999, java.time.Month.DECEMBER, 31));
            if (days > available / (1L + Math.max(0, getRepeat()))) return null;
            return days % daysPerUnit == 0 ? new LegacyCourse(days / daysPerUnit, courseUnit) : new LegacyCourse(days, "D");
        } catch (NumberFormatException | ArithmeticException _) {
            return null;
        }
    }

    private static Date parseLegacyDate(String value, boolean required) {
        if (value == null || value.isBlank()) {
            if (required) throw new IllegalArgumentException("Prescription date is required");
            return null;
        }
        String normalized = value.trim();
        if (!normalized.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("Invalid prescription date");
        }
        try {
            java.time.LocalDate.parse(normalized); // Reject impossible dates; legacy parsing is lenient.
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
     * Whether an ingredient's name already states its strength ("AMOXICILLIN 250MG" and "250mg"),
     * in which case the generic name does not repeat it. The amount and unit must match in full.
     *
     * @param name the ingredient's name, in lower case; a missing name states no strength
     * @param strength the strength with its unit, as the generic name writes it, in lower case
     * @return true when nothing needs to be added for the strength
     */
    static boolean namesStrength(String name, String strength) {
        if (strength.isEmpty()) {
            return true;
        }
        // The strength is written without a trailing zero; a name that says "250.0mg" states it too.
        String stated = DoseText.withPlainNumbers(name);
        if (stated == null) {
            return false;
        }
        String expected = DoseText.withPlainNumbers(strength);
        for (int at = stated.indexOf(expected); at >= 0; at = stated.indexOf(expected, at + 1)) {
            int before = at == 0 ? ' ' : stated.codePointBefore(at);
            int end = at + expected.length();
            int after = end == stated.length() ? ' ' : stated.codePointAt(end);
            boolean followedByFraction = after == '.' && end + 1 < stated.length()
                    && Character.isDigit(stated.codePointAt(end + 1));
            if (!Character.isDigit(before) && before != '.' && !Character.isLetterOrDigit(after)
                    && after != '/' && !followedByFraction) {
                return true;
            }
        }
        return false;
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

    /**
     * Adds, removes, or clears the drug ids staged in the Rx session for re-prescribing. Called by
     * the prescription UI as an AJAX POST; nothing is persisted here, and the staged ids are only
     * acted on later by {@link #archiveReRxDrugs}.
     *
     * <p>The {@code action} parameter must be one of {@link #RE_RX_ACTIONS}; anything else is
     * rejected with {@code 403}. Staging additionally requires that {@code reRxDrugId} belongs to
     * the demographic this Rx session is scoped to, so a caller in one chart cannot queue another
     * patient's medication for archival.</p>
     *
     * <p>A request that names a valid action but is a no-op against the current list state (adding
     * an already-staged id, removing one that is not staged) is accepted, so double-submits from
     * the UI stay harmless.</p>
     *
     * <p>POST is required; anything else is rejected with {@code 405} before the Rx session is
     * touched. A missing patient workspace returns {@code 409}, so AJAX clients cannot mistake
     * a followed error-page redirect for a successful mutation.</p>
     *
     * @return {@link #NONE} when the request is rejected and an error status has been written,
     *         otherwise {@code null} so the dispatcher completes without rendering a view
     * @throws IOException if writing the error status fails
     * @since 2010-03-17
     */
    public String updateReRxDrug() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);

        // Staging mutates session state, and CSRFGuard only protects POST/PUT/DELETE/PATCH, so a
        // cross-origin GET could queue a drug for archival. The UI already POSTs.
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            return updateReRxDrugLocked(bean);
        }
    }

    private String updateReRxDrugLocked(RxSessionBean bean) throws IOException {
        List<String> reRxDrugIdList = bean.getReRxDrugIdList();
        String action = request.getParameter("action");
        String drugId = request.getParameter("reRxDrugId");
        // Gate on the action name only: the else below also catches benign list-state no-ops, and
        // 403-ing those would break idempotent double-submits. Set.of(...).contains(null) throws.
        if (action == null || !RE_RX_ACTIONS.contains(action)) {
            // The value is untrusted request input, so it is deliberately not echoed to the log.
            logger.warn("Rejected re-Rx update: missing or unrecognized action");
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        if (action.equals("addToReRxDrugIdList") && !reRxDrugIdList.contains(drugId)) {
            // drugId is client-supplied. Nothing is persisted at staging time, so reject outright
            // rather than let saveDrug() archive another patient's medication.
            if (!isDrugOwnedByDemographic(drugId, bean.getDemographicNo())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            reRxDrugIdList.add(drugId);
        } else if (action.equals("removeFromReRxDrugIdList") && reRxDrugIdList.contains(drugId)) {
            reRxDrugIdList.remove(drugId);
            removeStagedCopy(bean, drugId);
        } else if (action.equals("clearReRxDrugIdList")) {
            bean.clearReRxDrugIdList();
        } else {
            // Valid action, but a no-op against the current list (repeat add, remove of an unstaged
            // id). Harmless once the name is gated above, so it is a debug note, not a warning.
            logger.debug("No change to staged re-Rx drug ids: action is a no-op for the current list");
        }

        return null;

    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Renames a staged custom drug card.
     *
     * @return {@code NONE} after writing the success or refusal response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String saveCustomName() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            return saveCustomNameLocked(bean);
        }
    }

    private boolean currentCardForRename(RxPrescriptionData.Prescription rx) {
        return rx != null && rx.getPendingSubmission() == null
                && rx.getDraftRevision().equals(request.getParameter("draftRevision"))
                && Long.toString(rx.getCalculationSequence()).equals(request.getParameter("calculationAck"));
    }

    private String saveCustomNameLocked(RxSessionBean bean) throws IOException {
        int cardId;
        try {
            cardId = Integer.parseInt(request.getParameter("randomId"));
        } catch (NumberFormatException invalid) {
            return reportInvalidDraft();
        }
        RxPrescriptionData.Prescription rx = bean.getStashItem2(cardId);
        if (!currentCardForRename(rx)) {
            refuseStaleStash();
            return NONE;
        }
        if (!rx.usesCustomNameEditor()) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        String customName = request.getParameter("customName");
        // Clearing a name is a valid draft edit. Issuing a custom medication still requires a name.
        if (customName == null || !validCustomName(customName, true)) return reportInvalidDraft();
        if (customName.isBlank()) customName = null;
        boolean changed = !Objects.equals(org.apache.commons.lang3.StringUtils.trimToNull(rx.getCustomName()),
                org.apache.commons.lang3.StringUtils.trimToNull(customName));
        var result = changed ? StagedSigCalculator.applyProductChange(rx, customName) : rx;
        if (changed && customName != null && bean.hasOtherSameCard(result)) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        if (result.isCustomNote()) {
            JsonResponseWriter.write(response, Map.of(FIELD_CALCULATION_SEQUENCE, result.getCalculationSequence()));
        } else {
            JsonResponseWriter.write(response, calculationResult(result, true, result.getCalculationSequence()));
        }
        if (changed) {
            result.copyDraftFieldsTo(rx);
            bean.setStashItem(bean.getIndexFromRx(cardId), rx);
        }
        return NONE;
    }

    /** The full-page form posts its structured fields directly. Never accept a stale generated value as an override. */
    private boolean legacyNeedsProductReview(RxPrescriptionData.Prescription current, RxPrescriptionData.Prescription edited) {
        String written = Objects.toString(edited.getSpecial(), "").replace("\r\n", "\n");
        if (!current.getPrescribingName().isBlank() && written.startsWith(current.getPrescribingName() + "\n")) return true;
        if (!current.hasParsedDose() && !current.isQuantitySuggested()) return false;
        var expected = edited.copyForCalculation();
        calculateDirections(current, expected, StagedSigCalculator.productDirections(current), true);
        boolean doseKept = current.hasParsedDose() && (unchangedStaleDose(current.getTakeMin(), edited.getTakeMin(), expected.getTakeMin())
                || unchangedStaleDose(current.getTakeMax(), edited.getTakeMax(), expected.getTakeMax()));
        boolean amountKept = current.isQuantitySuggested() && !current.getDispenseQuantityText().isEmpty()
                && Objects.equals(current.getRecordedQuantity(), edited.getRecordedQuantity())
                && !Objects.equals(edited.getRecordedQuantity(), expected.getRecordedQuantity());
        return doseKept || amountKept;
    }

    private static boolean unchangedStaleDose(float previous, float submitted, float expected) {
        return Float.compare(previous, submitted) == 0 && Float.compare(submitted, expected) != 0;
    }


    /**
     * The signed-in prescriber's default quantity for a new card. It belongs to this request only and is
     * handed to the code that fills the card, so another prescriber's request cannot replace it.
     */
    private String defaultQuantity() {
        String quantity = null;
        try {
            String provider = (String) request.getSession().getAttribute("user"); // NOSONAR javabugs:S2259 - getSession() never returns null
            if (provider != null) {
                UserProperty prop = SpringUtils.getBean(UserPropertyDAO.class)
                        .getProp(provider, UserProperty.RX_DEFAULT_QUANTITY);
                quantity = prop == null ? null : prop.getValue();
            } else {
                logger.error("Provider is null", new NullPointerException());
            }
        } catch (Exception e) {
            logger.error("Error ({})", e.getClass().getSimpleName());
        }
        // Preferences stores an empty row when the box is empty: the prescriber set no quantity.
        return org.apache.commons.lang3.StringUtils.defaultIfBlank(quantity, DEFAULT_QUANTITY).trim();
    }

    private RxPrescriptionData.Prescription setCustomRxDurationQuantity(RxPrescriptionData.Prescription rx) {
        RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
        String initialQuantity = rx.getQuantity().strip();
        boolean none = initialQuantity.isEmpty() || "0".equals(initialQuantity);
        if (!RxUtil.applyMitteDuration(rx)) {
            rx.setDuration(RxUtil.findDuration(rx));
        }
        if (none && "0".equals(rx.getQuantity())) {
            boolean automatic = initialQuantity.isEmpty() || rx.isQuantitySuggested();
            rx.leaveQuantityBlank();
            if (automatic) {
                // Neither an absent previous amount nor a zero default is a manual edit on this new card.
                rx.restoreQuantityOriginAndDefault(StagedSig.QuantityOrigin.CLEARED, null);
            } else {
                rx.claimQuantity();
            }
        }
        return rx;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Stages a free-text note card.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String newCustomNote() throws IOException {
        logger.debug("=============Start newCustomNote RxWriteScriptController.java===============");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        synchronized (bean) {
            return newCustomNoteLocked(bean, loggedInInfo);
        }
    }

    private String newCustomNoteLocked(RxSessionBean bean, LoggedInInfo loggedInInfo) {
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();

            // create Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo());
            // The page names the card's key; it must be unused in this stash (#3908).
            rx.setRandomId(RxStashIds.acceptOrNext(bean, request.getParameter("randomId"), RxStashIds.DEFAULT_BOUND));
            rx.setCustomNote(true);
            rx.setGenericName(null);
            rx.setBrandName(null);
            rx.setDrugForm("");
            rx.setRoute("");
            rx.setDosage("");
            rx.setUnit("");
			rx.setGCN_SEQNO("0");
            rx.setRegionalIdentifier("");
            rx.setAtcCode("");
            RxUtil.setDefaultSpecialQuantityRepeat(rx, DEFAULT_QUANTITY);
            rx = setCustomRxDurationQuantity(rx);

            List<RxPrescriptionData.Prescription> listRxDrugs = stageNewCard(request, loggedInInfo, bean, rx);

            String today = null;
            Calendar calendar = Calendar.getInstance();
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
            try {
                today = dateFormat.format(calendar.getTime());
                // p("today's date", today);
            } catch (Exception e) {
                logger.error("Error ({})", e.getClass().getSimpleName());
            }
            Date tod = RxUtil.StringToDate(today, "yyyy-MM-dd");
            rx.setRxDate(tod);
            rx.setWrittenDate(tod);

            setRenderedCards(request, bean, listRxDrugs);
        } catch (Exception e) {
            logger.error("Error ({})", e.getClass().getSimpleName());
        }
        logger.debug("=============END newCustomNote RxWriteScriptController.java===============");
        return "newRx";
    }

    /**
     * Reads earlier instructions for a staged card ({@code _rx} read) and stores the lookup in the
     * patient's session bean. POST-only (405 + {@code Allow: POST} otherwise).
     *
     * @return {@code NONE} on non-POST refusal, or {@code null} after updating session history
     */
    public String listPreviousInstructions() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        if (refuseUnlessPost()) {
            return NONE;
        }

        logger.debug("=============Start listPreviousInstructions RxWriteScriptController.java===============");
        String randomId = request.getParameter("randomId");
        // get prescript from randomId.
        // if prescript is normal drug, if din is not null, use din to find it
        // if din is null, use BN to find it
        // if prescript is custom drug, use customName to find it.
        // append results to a list.
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            response.sendRedirect("error.html");
            return null;
        }
        randomId = randomId != null ? randomId.trim() : null;
        if (randomId == null || !randomId.matches("\\d+")) {
            logger.warn("listPreviousInstructions: invalid randomId");
            synchronized (bean) {
                bean.setListMedHistory(new ArrayList<>());
            }
            return null;
        }

        final int randomIdInt;
        try {
            randomIdInt = Integer.parseInt(randomId);
        } catch (NumberFormatException _) {
            logger.warn("listPreviousInstructions: randomId is out of range");
            synchronized (bean) {
                bean.setListMedHistory(new ArrayList<>());
            }
            return null;
        }

        RxPrescriptionData.Prescription rx;
        int demographicNo;
        synchronized (bean) {
            rx = bean.getStashItem2(randomIdInt);
            if (rx == null) {
                logger.warn("listPreviousInstructions: no stash item found");
                bean.setListMedHistory(new ArrayList<>());
                return null;
            }
            demographicNo = bean.getDemographicNo();
        }
        List<HashMap<String, String>> retList = RxUtil.getPreviousInstructions(
                rx, demographicNo, loggedInInfo.getLoggedInProviderNo());
        synchronized (bean) {
            bean.setListMedHistory(retList);
        }
        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Stages a custom drug card.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String newCustomDrug() throws IOException {
        logger.debug("=============Start newCustomDrug RxWriteScriptController.java===============");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        String defaultQuantity = defaultQuantity();

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        synchronized (bean) {
            return newCustomDrugLocked(bean, loggedInInfo, defaultQuantity);
        }
    }

    private String newCustomDrugLocked(RxSessionBean bean, LoggedInInfo loggedInInfo, String defaultQuantity) {
        String customDrugName = request.getParameter("name");
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();

            // create Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo());
            if (customDrugName != null && !customDrugName.isEmpty()) {
                rx.setCustomName(customDrugName);
            }
            // The page names the card's key; it must be unused in this stash (#3908).
            rx.setRandomId(RxStashIds.acceptOrNext(bean, request.getParameter("randomId"), RxStashIds.DEFAULT_BOUND));
            rx.setGenericName(null);
            rx.setBrandName(null);
            rx.setDrugForm("");
            rx.setRoute("");
            rx.setDosage("");
            rx.setUnit("");
			rx.setGCN_SEQNO("0");
            rx.setRegionalIdentifier("");
            rx.setAtcCode("");
            RxUtil.setDefaultSpecialQuantityRepeat(rx, defaultQuantity);
            rx = setCustomRxDurationQuantity(rx);

            List<RxPrescriptionData.Prescription> listRxDrugs = stageNewCard(request, loggedInInfo, bean, rx);

            String today = null;
            Calendar calendar = Calendar.getInstance();
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
            try {
                today = dateFormat.format(calendar.getTime());
                // p("today's date", today);
            } catch (Exception e) {
                logger.error("Error ({})", e.getClass().getSimpleName());
            }
            Date tod = RxUtil.StringToDate(today, "yyyy-MM-dd");
            rx.setRxDate(tod);
            rx.setWrittenDate(tod);

            setRenderedCards(request, bean, listRxDrugs);
        } catch (Exception e) {
            logger.error("Error ({})", e.getClass().getSimpleName());
        }
        return "newRx";
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Turns a staged catalogue drug into a custom one.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String normalDrugSetCustom() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            return normalDrugSetCustomLocked(bean);
        }
    }

    private String normalDrugSetCustomLocked(RxSessionBean bean) throws IOException {
        String randomId = request.getParameter("randomId");
        String customDrugName = request.getParameter("customDrugName");
        logger.debug("randomId={}", LogSafe.sanitize(randomId));
        if (randomId != null && customDrugName != null) {
            RxPrescriptionData.Prescription normalRx = stagedCard(bean, randomId);
            if (!currentCardForRename(normalRx)) {
                refuseStaleStash();
                return NONE;
            }
            if (!validCustomName(customDrugName, false)) return reportInvalidDraft();
            var customRx = StagedSigCalculator.applyProductChange(normalRx, customDrugName);
            if (bean.hasOtherSameCard(customRx)) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            int stashIndex = bean.getIndexFromRx((int) normalRx.getRandomId());
            if (stashIndex < 0) {
                refuseStaleStash();
                return NONE;
            }
            customRx.copyDraftFieldsTo(normalRx);
            bean.setStashItem(stashIndex, normalRx);
            setRenderedCards(request, bean, List.of(normalRx));
            return "newRx";
        }
        return reportInvalidDraft();
    }

    /**
     * The JSP runs after the action releases the workspace lock. Capture the displayed values,
     * draft revision and calculation sequence together so another window's edit cannot give
     * an older set of directions a current acknowledgement. Renewal batches also enter here.
     */
    @SuppressWarnings("java:S2445") // Same workspace monitor used by calculation and save.
    static void setRenderedCards(HttpServletRequest request, RxSessionBean bean,
                                 List<RxPrescriptionData.Prescription> cards) {
        if (CarlosRxFilter.isWorkspace(request)) {
            synchronized (bean) {
                cards = cards.stream().map(RxPrescriptionData.Prescription::copyForCalculation).toList();
            }
        }
        request.setAttribute("listRxDrugs", cards);
    }

    /**
     * Adds a new card to the draft and says what prescribe.jsp shows for it. The caller holds the bean's
     * monitor.
     *
     * <p>The card is drawn exactly when the draft gained it. {@link RxSessionBean#addStashItem} decides
     * what counts as the same card (a renewal copy and a new card of one product are two cards); a second,
     * different rule here left cards in the draft that the page never showed, and Save then refused the
     * page's cards as stale (#6915). When the draft already had the card, the page says so.
     *
     * @return the cards to draw: the new one, or none
     */
    static List<RxPrescriptionData.Prescription> stageNewCard(HttpServletRequest request, LoggedInInfo loggedInInfo,
                                                              RxSessionBean bean, RxPrescriptionData.Prescription rx) {
        int index = bean.addStashItem(loggedInInfo, rx);
        bean.setStashIndex(index);
        if (bean.getStashItem(index) == rx) {
            return List.of(rx);
        }
        request.setAttribute(STAGE_ERROR_KEY_ATTRIBUTE, STAGE_ALREADY_STAGED_KEY);
        return List.of();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Stages a new card for a catalogue drug.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String createNewRx() throws IOException {
        logger.debug("=============Start createNewRx RxWriteScriptController.java===============");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }
        String defaultQuantity = defaultQuantity();
        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        synchronized (bean) {
            return createNewRxLocked(bean, loggedInInfo, defaultQuantity);
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private String createNewRxLocked(RxSessionBean bean, LoggedInInfo loggedInInfo, String defaultQuantity) {
        String success = "newRx";
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();
            RxDrugData drugData = new RxDrugData();

            // create Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo());

            // The page names the card's key; it must be unused in this stash (#3908).
            rx.setRandomId(RxStashIds.acceptOrNext(bean, request.getParameter("randomId"), RxStashIds.DEFAULT_BOUND));
            // Kept raw: the chosen name is clinical text that is saved and printed, and every page that shows it
            // encodes it for its own context. Escaping it here (Encode.forJava) stored backslashes before quotes,
            // which the card and the printed prescription then showed (#3952).
            String drugId = request.getParameter("drugId");
            String text = request.getParameter("text");

            logger.debug("requesting drug from drugref id={}", LogSafe.sanitize(drugId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            RxDrugData.DrugMonograph dmono = drugData.getDrug2(drugId);

            // A DrugRef id that resolves to no product surfaces here as an empty
            // monograph (name/product null): typically an autocomplete row that is a
            // drug class or ingredient rather than a prescribable product, or an id
            // absent from a partially-populated drugref2. Previously this either NPEd
            // (components) or staged a nameless entry, and createNewRx's blanket catch
            // returned an empty pane with no message. Tell the clinician instead.
            if (dmono == null
                    || (dmono.name == null
                        && (dmono.getProduct() == null || dmono.getProduct().isEmpty()))) {
                logger.warn("createNewRx: no prescribable DrugRef product for drug id {}", LogSafe.sanitize(drugId)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                request.setAttribute(STAGE_ERROR_KEY_ATTRIBUTE, STAGE_NOT_PRESCRIBABLE_KEY);
                return success;
            }

			// this is the drug name the user selected from the autocomplete interface
			rx.setDrugPrescribed(text);

            ArrayList<DrugComponent> drugComponents = dmono.getDrugComponentList();
            if (drugComponents != null && drugComponents.size() > 0) {

                StringBuilder stringBuilder = new StringBuilder();
                int count = 0;
                for (RxDrugData.DrugMonograph.DrugComponent drugComponent : drugComponents) {

					String strength = drugComponent.getStrength();
					String unit = drugComponent.getUnit();
					String drugName = drugComponent.getName();
					String drugForm = dmono.drugForm;

					if (strength == null) {
						strength = "";
					}

					if (unit == null) {
						unit = "";
					}

					if (drugName == null) {
						drugName = "";
					}

					if (drugForm == null) {
						drugForm = "";
					}

					if (! strength.contains("/")) {
						strength = strength.toLowerCase().replace(unit.toLowerCase(), "");
						strength += unit.toLowerCase();
					}

					stringBuilder.append(drugName.trim());

					// The strength is left out only when this ingredient's own name already states
					// it. Looking for it anywhere in the text built so far dropped the strength
					// of a later ingredient whenever an earlier one contained it: "5mg" is inside
					// "12.5mg", and two ingredients can have the same strength (#6185).
					if (!namesStrength(drugName.toLowerCase(), strength.toLowerCase())) {
						stringBuilder.append( " " + strength.toLowerCase() );
					}

					if (! stringBuilder.toString().toLowerCase().endsWith(drugForm.toLowerCase())) {
						stringBuilder.append(" " + drugForm.toLowerCase());
					}

                    count++;
                    if (count > 0 && count != drugComponents.size()) {
                        stringBuilder.append(" / ");
                    }
                }

				rx.setGenericName(stringBuilder.toString().trim());
            } else {
                rx.setGenericName(dmono.name);
            }

			if (dmono.getProduct() != null && ! dmono.getProduct().isEmpty()) {
				rx.setBrandName(dmono.getProduct());
			} else {
				rx.setBrandName(text);
			}

            //there's a change there's multiple forms. Select the first one by default
            //save the list in a separate variable to make a drop down in the interface.
            StagedSigCalculator.applyMonographFormAndRoute(rx, dmono);
            // if user specified route in instructions, it'll be changed to the one specified.
            String dosage = "";
            String unit = "";
            Vector comps = dmono.components;
            List<io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.Component> components = new ArrayList<>();
            if (comps != null) {
                for (int i = 0; i < comps.size(); i++) {
                RxDrugData.DrugMonograph.DrugComponent drugComp = (RxDrugData.DrugMonograph.DrugComponent) comps.get(i);
                components.add(new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.Component(
                        drugComp.getName(), drugComp.strength, drugComp.unit));
                String strength = drugComp.strength;
                unit = drugComp.unit;

				if (strength == null) {
					strength = "";
				}

				if (unit == null) {
					unit = "";
				}

				// covers all cases when unit is missing -or- included with the strength.
				if (! strength.contains("/")) {
					strength = strength.toLowerCase().trim().replace(unit.toLowerCase().trim(), "");
					strength += unit.toLowerCase().trim();
				}

				dosage += (" " + strength.toLowerCase());
                }
            }
            rx.setDosage(removeExtraChars(dosage));
            if (!components.isEmpty()) {
                var details = new io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails();
                details.setComponents(components);
                rx.setMedicationComponents(details.encodeComponents());
            }
            rx.setUnit(removeExtraChars(unit));
            rx.setGCN_SEQNO(drugId+"");
            rx.setRegionalIdentifier(dmono.regionalIdentifier);
            String atcCode = dmono.atc;
            rx.setAtcCode(atcCode);
            RxUtil.setSpecialQuantityRepeat(rx, defaultQuantity);
            rx = setCustomRxDurationQuantity(rx);
            String today = null;
            Calendar calendar = Calendar.getInstance();
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
            try {
                today = dateFormat.format(calendar.getTime());
            } catch (Exception e) {
                logger.error("Error ({})", e.getClass().getSimpleName());
            }
            Date tod = RxUtil.StringToDate(today, "yyyy-MM-dd");
            rx.setRxDate(tod);
            rx.setWrittenDate(tod);
			rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx)); // check and set if rx was discontinued before.
            // Last, so that a failure above leaves no card in the draft that the page does not show.
            setRenderedCards(request, bean, stageNewCard(request, loggedInInfo, bean, rx));
        } catch (Exception e) {
            logger.error("Error ({})", e.getClass().getSimpleName());
            // Fail loud: prescribe.jsp renders this notice in the staging pane rather
            // than returning an empty 200 that looks like "nothing happened" to the user.
            request.setAttribute(STAGE_ERROR_KEY_ATTRIBUTE, STAGE_LOAD_FAILED_KEY);
        }
        logger.debug("=============END createNewRx RxWriteScriptController.java===============");

        return success;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Rewrites a field of a staged card.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @SuppressWarnings("unused")
    public String updateDrug() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            refuseStaleStash();
            return NONE;
        }

        synchronized (bean) {
            return updateDrugLocked(bean);
        }
    }

    private String updateDrugLocked(RxSessionBean bean) throws IOException {
        String action = request.getParameter("action");
        boolean parseInstructions = "parseInstructions".equals(action);
        if (!parseInstructions && !"updateQty".equals(action)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        RxPrescriptionData.Prescription current = stagedCard(bean, request.getParameter("randomId"));
        if (current == null || current.getPendingSubmission() != null) {
            refuseStaleStash();
            return NONE;
        }
        String revision = request.getParameter("draftRevision");
        if (revision == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!current.getDraftRevision().equals(revision)) {
            refuseStaleStash();
            return NONE;
        }
        // Older requests without a sequence may only update an untouched draft.
        int sequence = 1;
        String requestedSequence = request.getParameter(FIELD_CALCULATION_SEQUENCE);
        String calculationWindow = null;
        int acknowledged = 0;
        if (requestedSequence != null) {
            String acknowledgement = request.getParameter("calculationAck");
            calculationWindow = request.getParameter("calculationWindow");
            if (!requestedSequence.matches(UP_TO_NINE_DIGITS)
                    || acknowledgement == null || !acknowledgement.matches(UP_TO_NINE_DIGITS)
                    || (calculationWindow != null && !calculationWindow.matches("[0-9a-f]{32}"))) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            sequence = Integer.parseInt(requestedSequence);
            acknowledged = Integer.parseInt(acknowledgement);
        }
        if (!current.canCalculateFrom(acknowledged, calculationWindow)
                || sequence <= current.getCalculationSequence()) {
            refuseStaleStash();
            return NONE;
        }
        String input = request.getParameter(parseInstructions ? "instruction" : "quantity");
        if (input == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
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
                calculateStagedQuantity(staged, pendingQuantity);
            }
            var calculated = staged.copyForCalculation();
            if (parseInstructions) {
                calculateDirections(staged, calculated, input, false);
            } else {
                calculateStagedQuantity(calculated, input);
                StagedSigCalculator.compareEditedQuantity(current, calculated);
            }
            if (!Float.isFinite(calculated.getTakeMin()) || !Float.isFinite(calculated.getTakeMax())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            Map<String, Object> fields = calculationResult(calculated, parseInstructions, sequence);
            byte[] result = OBJECT_MAPPER.writeValueAsBytes(fields);
            response.setContentType("application/json");
            response.getOutputStream().write(result);
            current.applyWindowCalculation(calculated, sequence, acknowledged, calculationWindow);
            // Re-rendering a staged card must preserve the acknowledged quantity and directions.
            current.retainStructuredDirections();
            return null;
        } catch (RuntimeException | IOException failure) {
            logger.error("Staged prescription calculation failed ({})", failure.getClass().getSimpleName());
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return NONE;
        }
    }

    private void calculateDirections(RxPrescriptionData.Prescription before, RxPrescriptionData.Prescription calculated,
                                     String instructions, boolean productEdit) {
        calculateStagedInstructions(calculated, instructions);
        StagedSigCalculator.finishDirectionsEdit(before, calculated, productEdit);
    }

    void calculateStagedInstructions(RxPrescriptionData.Prescription rx, String instructions) {
        StagedSigCalculator.applyStagedInstructions(rx, instructions);
    }

    /** The amount the card's quantity field shows, which is empty while no quantity has been entered or calculated. */
    private static String cardQuantity(RxPrescriptionData.Prescription rx) {
        return rx.getDispenseQuantityText().isEmpty() ? "" : rx.getQuantity();
    }

    void calculateStagedQuantity(RxPrescriptionData.Prescription rx, String submittedQuantity) {
        StagedSigCalculator.applyQuantityEdit(rx, submittedQuantity);
    }

    private Map<String, Object> calculationResult(RxPrescriptionData.Prescription rx, boolean directions, int sequence) {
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
        result.put("policyViolations", rx.getStagedSig().isUnchangedIssuedRenewal(sequence)
                ? List.of() : StagedSigNoticeFormatter.localizedPolicyViolations(rx, request));
        result.put(FIELD_QUANTITY_NOTICE, StagedSigNoticeFormatter.notice(rx, request));
        return result;
    }

    /**
     * Computes a non-mutating suggested dispense quantity range and redraw metadata for
     * {@code WriteScript.jsp} via {@link LegacySigPreviewService#previewLegacyQuantity}.
     *
     * <p>Enforces global and patient-level {@code _rx} write privilege, POST-only transport
     * (405 + {@code Allow: POST} otherwise), and explicit patient workspace scoping (409 when
     * unresolved or stale). Never mutates the staged prescription or workspace.</p>
     *
     * @return {@code NONE} after writing the JSON preview or an error status
     * @throws IOException when writing the JSON response fails
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String previewLegacyQuantity() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            refuseStaleStash();
            return NONE;
        }

        synchronized (bean) {
            RxPrescriptionData.Prescription current = stagedCard(bean, request.getParameter("randomId"));
            String revision = request.getParameter("draftRevision");
            if (current == null || current.getPendingSubmission() != null
                    || revision == null || revision.isBlank()
                    || !Objects.equals(current.getDraftRevision(), revision)) {
                refuseStaleStash();
                return NONE;
            }
            LegacySigPreviewService.LegacyQuantityPreview preview;
            try {
                LegacySigPreviewService.LegacyQuantityRequest previewRequest = new LegacySigPreviewService.LegacyQuantityRequest(
                        request.getParameter(FIELD_TAKE_MIN),
                        request.getParameter(FIELD_TAKE_MAX),
                        Boolean.parseBoolean(request.getParameter("useExactMin")),
                        Boolean.parseBoolean(request.getParameter("useExactMax")),
                        request.getParameter("frequencyCode"),
                        request.getParameter("dailyMin"),
                        request.getParameter("dailyMax"),
                        request.getParameter("duration"),
                        request.getParameter("durationUnit"),
                        request.getParameter("doseUnit"),
                        request.getParameter("unitName"),
                        request.getParameter("quantity"),
                        parseOptionalSiteOverride(request.getParameter("sites")),
                        parseOptionalBoolean(request.getParameter("calendarDependent")).orElse(null),
                        Boolean.parseBoolean(request.getParameter("autoQty")),
                        Boolean.parseBoolean(request.getParameter("doseUnitUserSelected")));
                preview = LegacySigPreviewService.previewLegacyQuantity(current, previewRequest, request);
            } catch (RuntimeException unexpected) {
                logger.warn("Legacy quantity preview failed closed ({})", unexpected.getClass().getSimpleName());
                preview = new LegacySigPreviewService.LegacyQuantityPreview(false, null, null, "", false, "");
            }
            Map<String, Object> payload = new java.util.LinkedHashMap<>();
            payload.put("available", preview.available());
            payload.put("suggestedMin", preview.suggestedMinAmount());
            payload.put("suggestedMax", preview.suggestedMaxAmount());
            payload.put("suggestedMinText", preview.suggestedMinText());
            payload.put("suggestedMaxText", preview.suggestedMaxText());
            payload.put("quantityUnit", preview.quantityUnit());
            payload.put("administrationUnit", preview.administrationUnit());
            payload.put("canRedrawFromFields", preview.canRedrawFromFields());
            payload.put(FIELD_QUANTITY_NOTICE, preview.quantityNotice());
            byte[] body = OBJECT_MAPPER.writeValueAsBytes(payload);
            response.setContentType("application/json; charset=UTF-8");
            response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON numeric/boolean/bundle preview payload; no request text is emitted
            return NONE;
        }
    }

    private static Integer parseOptionalSiteOverride(String value) {
        if (org.apache.commons.lang3.StringUtils.isBlank(value)) {
            return null;
        }
        return switch (value.trim()) {
            case "0" -> 0;
            case "1" -> 1;
            case "2" -> 2;
            default -> 0;
        };
    }

    private static Optional<Boolean> parseOptionalBoolean(String value) {
        if (org.apache.commons.lang3.StringUtils.isBlank(value)) {
            return Optional.empty();
        }
        return Optional.of(Boolean.parseBoolean(value.trim()));
    }

    /**
     * Renders the staged cards of the resolved patient (read-only); nothing is staged when the patient has
     * no open Rx.
     *
     * @return the staged-card view, or {@code null} when nothing is staged
     */
    public String iterateStash() {
        // Dispatched before execute()'s common privilege check: check _rx read here, globally and
        // (through resolveForRead) for the patient whose stash is rendered (#3908).
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_READ);
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        // No Rx session for this request's patient means nothing is staged.
        if (bean == null) {
            return null;
        }
        synchronized (bean) {
            var cards = Arrays.asList(bean.getStash());
            if (cards.isEmpty()) return null;
            setRenderedCards(request, bean, cards);
        }
        return "newRx";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Sets the special instructions of a staged card; 409 when the request names no open patient.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String updateSpecialInstruction() throws Exception {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            String id = request.getParameter("randomId");
            return updatePropertyLocked(bean, id == null ? null : "siInput_" + id, request.getParameter("specialInstruction"));
        }
    }

    private static String specialInstructionValue(String value) {
        return value.isBlank() || Strings.CI.equals(value, "Enter Special Instruction") ? null : value;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Sets a property of a staged card; 409 when the request names no open patient.
     *
     * @return the operation's view result, {@code null} when no view is needed, or {@code NONE} after an error response
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String updateProperty() throws Exception {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            return updatePropertyLocked(bean, request.getParameter("elementId"), request.getParameter("propertyValue"));
        }
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private String updatePropertyLocked(RxSessionBean bean, String elem, String val) throws IOException {
        if (elem == null || val == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        val = elem.startsWith("instructions_") ? val.replace("\r\n", "\n").replace('\r', '\n') : val.trim();
        String[] strArr = elem.split("_");
        if (strArr.length > 1) {
            String num = strArr[1];
            num = num.trim();
            RxPrescriptionData.Prescription current = stagedCard(bean, num);
            String revision = request.getParameter("draftRevision");
            String acknowledgement = request.getParameter("calculationAck");
            if (current == null || current.getPendingSubmission() != null
                    || !current.getDraftRevision().equals(revision)
                    || acknowledgement == null || !acknowledgement.matches(UP_TO_NINE_DIGITS)
                    || Integer.parseInt(acknowledgement) != current.getCalculationSequence()) {
                refuseStaleStash();
                return NONE;
            }
            RxPrescriptionData.Prescription rx = current.copyForCalculation();
            boolean clinicalFieldUpdated = false;
            boolean maximumUpdated = false;
            boolean durationUnitDefaulted = false;
            if (elem.equals("method_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(current.getMethod());
                } else {
                    rx.setMethod(val);
                    clinicalFieldUpdated = !val.equals(org.apache.commons.lang3.StringUtils.trimToNull(current.getMethod()));
                }
            } else if (elem.equals("route_" + num)) {
                String route = val.isEmpty() || Strings.CI.equals(val, "null") ? null : val;
                rx.setRoute(route);
                clinicalFieldUpdated = !Objects.equals(route, org.apache.commons.lang3.StringUtils.trimToNull(current.getRoute()));
            } else if (elem.equals("frequency_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(current.getFrequencyCode());
                } else {
                    rx.setFrequencyCode(val);
                    clinicalFieldUpdated = !val.equals(org.apache.commons.lang3.StringUtils.trimToNull(current.getFrequencyCode()));
                }
            } else if (elem.equals("minimum_" + num)) {
                String trimmed = val.trim();
                if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) {
                    writeRestoredPropertyValue(current.getTakeMin() > 0f ? DoseText.of(current.getTakeMin()) : "");
                } else {
                    Float dose = parseDoseAmount(trimmed, current.getTakeMin(), current.getTakeMax());
                    if (dose == null) return reportInvalidDose();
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
                    writeRestoredPropertyValue(current.getTakeMax() > 0f ? DoseText.of(current.getTakeMax()) : "");
                } else {
                    Float dose = parseDoseAmount(trimmed, current.getTakeMax(), current.getTakeMin());
                    if (dose == null) return reportInvalidDose();
                    clinicalFieldUpdated = Float.compare(dose, current.getTakeMax()) != 0;
                    if (clinicalFieldUpdated && dose < rx.getTakeMin()) return reportInvalidDoseRange();
                    if (clinicalFieldUpdated) rx.setTakeMax(dose);
                }
            } else if (elem.equals("duration_" + num)) {
                String trimmed = val.trim();
                // A textarea normalizes line endings when it echoes a stored free-text course.
                String displayedCourse = Objects.toString(current.getDuration(), "").replace("\r\n", "\n").replace('\r', '\n').trim();
                if (trimmed.isEmpty() || Strings.CI.equals(trimmed, "null")) {
                    writeRestoredPropertyValue(current.getDuration());
                } else if (!trimmed.equals(displayedCourse)) {
                    if (!trimmed.matches(UP_TO_NINE_DIGITS)) return reportInvalidDuration();
                    int parsedDuration = Integer.parseInt(trimmed);
                    rx.setDuration(trimmed);
                    rx.setDurationSpecifiedByUser(parsedDuration > 0);
                    String submittedUnit = org.apache.commons.lang3.StringUtils.trimToNull(request.getParameter("durationUnit"));
                    if (submittedUnit != null && !Strings.CI.equals(submittedUnit, "null")) {
                        String normalizedUnit = normalizeDurationUnit(submittedUnit);
                        if (normalizedUnit == null) return reportInvalidDuration();
                        rx.setDurationUnit(normalizedUnit);
                    }
                    // S24: A positive numeric duration with a blank unit would compute endDate = startDate; default to Days.
                    if (parsedDuration > 0 && (org.apache.commons.lang3.StringUtils.isBlank(rx.getDurationUnit())
                            || Strings.CI.equals(rx.getDurationUnit().trim(), "null"))) {
                        rx.setDurationUnit("D");
                        durationUnitDefaulted = true;
                    }
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("durationUnit_" + num)) {
                if (val.isEmpty() || Strings.CI.equals(val, "null")) {
                    writeRestoredPropertyValue(current.getDurationUnit());
                } else if (!val.equals(formText(current.getDurationUnit()))) {
                    // Blur posts even an untouched historical unit. Only validate and normalize a new value.
                    String normalizedUnit = normalizeDurationUnit(val);
                    if (normalizedUnit == null) return reportInvalidDuration();
                    rx.setDurationUnit(normalizedUnit);
                    clinicalFieldUpdated = !normalizedUnit.equals(org.apache.commons.lang3.StringUtils.trimToNull(current.getDurationUnit()));

                    if (clinicalFieldUpdated) rx.setDurationSpecifiedByUser(true);
                }
            } else if (elem.equals("repeats_" + num)) {
                String trimmed = val.trim();
                if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("null")) {
                    writeRestoredPropertyValue(Objects.toString(current.getRecordedRepeat(), ""));
                } else {
                    if (!trimmed.matches(UP_TO_NINE_DIGITS)) return reportInvalidRepeats();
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
                        refuseStaleStash();
                        return NONE;
                    }
                    rx.setSpecial(val);
                    rx.retainStructuredDirections();
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("siInput_" + num)) {
                String instruction = specialInstructionValue(val);
                if (!Objects.equals(instruction, current.getSpecialInstruction())) {
                    rx.setSpecialInstruction(instruction);
                    clinicalFieldUpdated = true;
                }
            } else if (elem.equals("prnVal_" + num)) {
                boolean prn = Boolean.parseBoolean(val);
                rx.setPrn(prn);
                clinicalFieldUpdated = prn != current.getPrn();
            }
            if (clinicalFieldUpdated) {
                int sequence = rx.advanceCalculationSequence();
                Map<String, Object> payload = new java.util.LinkedHashMap<>();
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
                byte[] body = OBJECT_MAPPER.writeValueAsBytes(payload);
                response.setContentType("application/json; charset=UTF-8");
                // Only server-generated numeric values are serialized, with an explicit JSON content type.
                response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- JSON sequence acknowledgement and server-formatted numeric doses; no request text is emitted
                current.applyCalculation(rx, rx.getCalculationSequence());
                if (elem.equals("repeats_" + num)) current.setRepeat(rx.getRepeat());
                if (elem.equals("siInput_" + num)) current.setSpecialInstruction(rx.getSpecialInstruction());
            }
        }
        return null;
    }

    private static String normalizeDurationUnit(String raw) {
        String upper = raw.toUpperCase(java.util.Locale.ROOT);
        return VALID_DURATION_UNITS.contains(upper) ? upper : null;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Saves the staged prescription. POST-only; the request must name the window's patient, whose bean is
     * saved (409 otherwise), and the caller needs {@code _rx} write globally and for that patient with record
     * access, checked before anything is changed or saved. A save that names no staged card is refused (400);
     * one omitting a current card is stale and refused (409), before changing any draft. Re-prescribed
     * sources are archived only when their replacement is saved.
     *
     * @return {@code NONE} after an error or successful JSON response containing the saved script ID;
     *         otherwise {@code refresh} for the legacy form
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String updateSaveAllDrugs() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_WRITE);

        // Saves the prescription, its drugs and any ReRx archival: POST-only, checked before the
        // stash is resolved or changed (CSRFGuard does not check GET). SearchDrug3 posts it.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader(HEADER_ALLOW, "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, POST_REQUIRED);
            return NONE;
        }

        // A committed receipt remains authoritative after session expiry or a newer draft.
        // Authorize the explicitly submitted patient before looking up any durable result.
        int receiptPatient = RxSessionBeanResolver.requestedDemographicNo(request);
        String receiptToken = submittedReceiptToken();
        request.setAttribute("rxSubmittedReceiptToken", receiptToken);
        if (receiptPatient > 0 && receiptToken != null) {
            LoggedInInfo receiptInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            RxRequestedPatientAccess.requirePatient(securityInfoManager, receiptInfo, receiptPatient, "_rx", PRIVILEGE_WRITE);
            var saved = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class)
                    .find(receiptInfo.getLoggedInProviderNo(), receiptPatient, receiptToken);
            if (saved != null) {
                // The receipt names the rendered cards, not what was typed into them: only a
                // request carrying the fields that save stored is its replay.
                boolean sameContent = storedSubmittedContent(receiptInfo.getLoggedInProviderNo(), receiptPatient, saved, receiptToken);
                Map<String, String> acknowledged = null;
                if ("SAVED".equals(saved.outcome())) {
                    RxSessionBean savedBean = RxSessionBeanResolver.resolve(request);
                    if (savedBean != null && savedBean.getDemographicNo() == receiptPatient) {
                        savedBean.retirePendingCards(receiptToken);
                        if (sameContent) {
                            // The workspace is shared by every window of this session's patient.
                            synchronized (savedBean) {
                                acknowledged = acknowledgeSavedCards(savedBean, saved.scriptId());
                            }
                        }
                    }
                }
                return reportReceipt(saved, sameContent, acknowledged);
            }
        }
        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        // A save must name the patient of the window it came from, and that patient's bean must be
        // the one being saved (#3875). Never save on the no-patient fallback: with two charts open
        // it is whichever patient's Rx page was opened last.
        if (!RxSessionBeanResolver.isRequestForBeanPatient(request, bean)) {
            logger.warn("Refused prescription save: request does not name the prescribing window's patient");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // Before changing or saving anything: patient-level _rx write and record access for the
        // patient being saved, not only the global _rx write checked above (#3908).
        RxRequestedPatientAccess.requirePatient(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                bean.getDemographicNo(), "_rx", PRIVILEGE_WRITE);
        RxReprintWorkspace.Entry previousReprint = RxReprintWorkspace.find(request.getSession(), bean.getDemographicNo());
        String result;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Keep card-set validation, form updates and persistence together. A close from another
        // window must not shift a cached index onto another drug partway through this save.
        try {
            synchronized (bean) {
                result = updateSaveAllDrugsLocked(bean, loggedInInfo);
                if ("refresh".equals(result)) {
                    Map<String, String> revisions = new HashMap<>();
                    for (RxPrescriptionData.Prescription card : bean.getStash()) {
                        revisions.put(Long.toString(card.getRandomId()), card.getDraftRevision());
                    }
                    request.setAttribute("draftRevisions", revisions);
                    if ("true".equals(request.getParameter("clearSaved"))) {
                        // Save-only cleanup is part of the save critical section. A later browser
                        // clear request could otherwise discard another window's new draft.
                        bean.clearStash();
                    }
                }
            }
        } catch (PrescriptionSaveException e) {
            return reportIncompleteSave();
        }
        if ("refresh".equals(result)) {
            // Acquire the session mutex only after releasing the bean monitor: opening Rx takes
            // these locks in the opposite order while removing persisted drafts.
            RxReprintWorkspace.clearIfSame(request.getSession(), bean.getDemographicNo(), previousReprint);
            String accept = request.getHeader("Accept");
            if (accept != null && accept.contains("application/json")) {
                // The separate print request must carry the script saved by THIS request. Reading
                // the live stash or latest reprint afterward can select another window's script.
                response.setContentType("application/json");
                OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("scriptId", request.getAttribute("scriptId"),
                        "draftRevisions", request.getAttribute("draftRevisions")));
                return NONE;
            }
        }
        return result;
    }

    /** Mirror the card's selected display alias without rewriting the catalogue identity. */
    private static boolean matchesCardName(RxPrescriptionData.Prescription card, String name) {
        String rendered = card.usesCustomNameEditor() ? card.getCustomName()
                : org.apache.commons.lang3.StringUtils.defaultIfEmpty(card.getDrugPrescribed(), card.getPrescribingName());
        // A text field drops the line breaks that names from an older page can hold.
        return Objects.equals(org.apache.commons.lang3.StringUtils.trimToNull(rendered == null ? null : rendered.replaceAll("\\R", "")),
                org.apache.commons.lang3.StringUtils.trimToNull(name == null ? null : name.replaceAll("\\R", "")));
    }

    private boolean matchesProductCalculation(RxPrescriptionData.Prescription card, String key, String name) {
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
                || submitted.equals(org.apache.commons.lang3.StringUtils.defaultString(card.getSpecial())
                        .replace("\r\n", "\n").replace('\r', '\n').strip());
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of internal domain values")
    private String updateSaveAllDrugsLocked(RxSessionBean bean, LoggedInInfo loggedInInfo) throws IOException {
        Map<RxPrescriptionData.Prescription, String> draftInstructions = new java.util.IdentityHashMap<>();
        Map<RxPrescriptionData.Prescription, RxPrescriptionData.Prescription> validatedCards = new java.util.IdentityHashMap<>();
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

        if (!validateSubmittedStash(bean, randNum, renderedDraftKeys().size())) {
            return NONE;
        }
        // Reject malformed numeric fields before changing any card. Previously a parse failure
        // was swallowed and the partially updated prescription was still saved successfully.
        try {
            for (String key : randNum) {
                RxPrescriptionData.Prescription card = stagedCard(bean, key);
                if (card == null) continue;
                card.requireOrderedDose();
                String submittedName = request.getParameter("drugName_" + key);
                String recordedName = card.getPrescribingName();
                if ((!card.isCustomNote() && org.apache.commons.lang3.StringUtils.isBlank(submittedName))
                        || (submittedName == null && org.apache.commons.lang3.StringUtils.isNotBlank(recordedName))) {
                    return reportInvalidDraft();
                }
                // A rename is a separate, acknowledged calculation. Never issue stale generated fields
                // alongside an unacknowledged product, or silently replace them during a save.
                if (!card.isCustomNote() && (card.hasParsedDose() || card.isQuantitySuggested() || card.hasCarriedDirections())
                        && !matchesProductCalculation(card, key, submittedName)) {
                    refuseStaleStash();
                    return NONE;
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
                        return reportInvalidDate();
                    }
                }
                // Browser checks are feedback only. Direct submissions must not normalize an impossible
                // day/time, or silently drop a malformed pick-up value while saving the prescription.
                String pickupDate = request.getParameter("pickupDate_" + key);
                String pickupTime = request.getParameter("pickupTime_" + key);
                if (pickupDate != null && !pickupDate.isBlank() && RxUtil.parsePickupDate(pickupDate) == null) {
                    return reportInvalidPickup("DATE");
                }
                if (pickupTime != null && !pickupTime.isBlank() && RxUtil.parsePickupTime(pickupTime) == null) {
                    return reportInvalidPickup("TIME");
                }
                String reason = request.getParameter("reasonCode_" + key);
                String codingSystem = request.getParameter("codingSystem_" + key);
                reason = reason == null ? card.getDrugReasonCode() : reason.trim();
                codingSystem = codingSystem == null ? card.getDrugReasonCodeSystem() : codingSystem.trim();
                if (!StringUtils.isNullOrEmpty(reason)
                        && !new CodingSystemManager().isCodeAvailable(codingSystem, reason)) {
                    return reportInvalidDraft();
                }
            }
            String pharmacy = request.getParameter("rxPharmacyId");
            if (pharmacy != null && !pharmacy.isBlank()) Integer.parseInt(pharmacy.trim());
        } catch (Drug.InvalidDoseRangeException invalid) {
            return reportInvalidDoseRange();
        } catch (NumberFormatException e) {
            return reportInvalidDraft();
        } catch (RuntimeException e) {
            logger.error("Prescription draft validation unavailable ({})", e.getClass().getSimpleName());
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"RX_DRAFT_VALIDATION_FAILED\"}");
            return NONE;
        }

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
                    RxPrescriptionData.Prescription current = bean.getStashItem(stashIndex);
                    RxPrescriptionData.Prescription rx = current.copyForCalculation();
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
                                if (!rx.usesCustomNameEditor() && !StringUtils.isNullOrEmpty(rx.getDrugPrescribed())) {
                                    rx.setBrandName(val);
                                }
                                continue;
                            }
                            rx.clearProductSpecificDetails();
                            rx.setCatalogRoute("");
                            if (rx.usesCustomNameEditor()) {
                                rx.setCustomName(org.apache.commons.lang3.StringUtils.trimToNull(val));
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
                            rx.setSpecialInstruction(specialInstructionValue(val));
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
                                rx.setRxDateFormat(getPartialDateDao().getFormat(val));
                                rx.setRxDate(getPartialDateDao().StringToDate(val));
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
                                rx.setWrittenDateFormat(getPartialDateDao().getFormat(val));
                                rx.setWrittenDate(getPartialDateDao().StringToDate(val));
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
                        calculateStagedQuantity(rx, submittedQuantity);
                    }
                    if (rx.isFavoriteEndDateRequired()) {
                        String[] submittedEnds = request.getParameterValues("favoriteEndDate_" + num);
                        try {
                            if (submittedEnds == null || submittedEnds.length != 1) return reportInvalidFavoriteEnd(rx);
                            rx.setEndDate(parseLegacyDate(submittedEnds[0], true));
                        } catch (IllegalArgumentException invalidDate) {
                            return reportInvalidFavoriteEnd(rx);
                        }
                        if (!rx.hasValidFavoriteEndDate()) return reportInvalidFavoriteEnd(rx);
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
                        String dispenseAmount = org.apache.commons.lang3.StringUtils.isBlank(rx.getRecordedQuantity()) ? null : rx.getQuantity();
                        String directions = PrescriptionDispensingFooter.directionsForIssue(rx.getSpecial(), dispenseAmount, rx.getUnitName(), rx.getRecordedRepeat());
                        special = name + newline + directions;
                        if (rx.getSpecialInstruction() != null && !rx.getSpecialInstruction().equalsIgnoreCase("null")
                                && !rx.getSpecialInstruction().isBlank()) {
                            special += newline + rx.getSpecialInstruction();
                        }
                        String footer = PrescriptionDispensingFooter.forIssue(
                                rx.getSpecial(), rx.isMitte(), dispenseAmount, rx.getUnitName(), rx.getRecordedRepeat(), rx.getCarriedPackageUnit());
                        if (!footer.isEmpty()) special += newline + footer;
                        if (!isUnchangedRenewalSubmission(current, rx, special)) {
                            String blocker = StagedSigNoticeFormatter.saveBlockerMessage(rx.getSpecial(), rx, request);
                            if (blocker != null) return reportDirectionClarification(blocker);
                        }
                    }

                    // A correction can arrive with Save itself. The blocker above checked the
                    // submitted directions. Drop feedback for the old text without replacing
                    // the reviewed dose, quantity or duration with new parser suggestions.
                    if (!formText(current.editableDirections()).equals(formText(rx.getSpecial()))) {
                        rx.clearStaleFeedbackForStructuredUpdate();
                    }
                    rx.retainStructuredDirections();
                    draftInstructions.put(current, rx.getSpecial());
                    rx.useIssuedText(special.trim(), editorText);
                    validatedCards.put(current, rx);
                }
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                return reportDispensingConflict(conflict);
            } catch (Drug.InvalidDoseRangeException invalid) {
                return reportInvalidDoseRange();
            } catch (Exception e) {
                logger.error("Prescription draft validation failed ({})", e.getClass().getSimpleName());
                return reportInvalidDraft();
            }
        }
        validatedCards.forEach((current, validated) -> validated.copyDraftFieldsTo(current));
        // The patient and permission were checked before taking the bean monitor. Re-resolving
        // through saveDrug here would acquire the session mutex while holding the bean lock.
        try {
            request.setAttribute("scriptId", persistStash(loggedInInfo, bean));
        } catch (RuntimeException failure) {
            // JPA rollback does not restore session objects. Keep the editable SIG raw
            // so reopening this retained draft cannot compose Qty/Repeats a second time.
            draftInstructions.forEach(RxPrescriptionData.Prescription::setSpecial);
            throw failure;
        }
        return "refresh";
    }

    /** A pre-upgrade save may have committed before its reply was lost. Never dispatch the submitted edits. */
    private String reconcileRetiredSave(LoggedInInfo info) throws IOException {
        int patient = RxSessionBeanResolver.requestedDemographicNo(request);
        String token = submittedReceiptToken();
        if (patient <= 0 || token == null) return reportLegacyRecovery("SearchDrug.js.saveUncertain");
        RxRequestedPatientAccess.requirePatient(securityInfoManager, info, patient, "_rx", PRIVILEGE_WRITE);
        String provider = info.getLoggedInProviderNo();
        var receipts = SpringUtils.getBean(RxSubmissionReceiptService.class);
        var receipt = receipts.find(provider, patient, token);
        if (receipt == null) return reportLegacyRecovery("SearchDrug.js.saveRefused");
        if (!"SAVED".equals(receipt.outcome())) return reportLegacyRecovery("oscarRx.pendingSubmission");
        boolean exact = receipts.storedContent(provider, patient, receipt, submittedContentToken(token, true));
        // A lost commit acknowledgement can leave the saved cards marked unresolved.
        // Only this provider's confirmed receipt can retire its own pending cards.
        RxSessionBean workspace = RxSessionBeanResolver.resolve(request);
        if (workspace != null && workspace.getDemographicNo() == patient && provider.equals(workspace.getProviderNo())) {
            workspace.retirePendingCards(token);
        }
        return reportLegacyRecovery(exact ? "oscarRx.saveAlreadySaved" : "oscarRx.saveEarlierVersionSaved");
    }

    private String submittedReceiptToken() {
        Map<String, String> versions = new java.util.TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.startsWith("draftRevision_")) continue;
            String[] values = request.getParameterValues(name);
            if (values == null || values.length != 1 || versions.size() >= 1000) return null;
            versions.put(name.substring("draftRevision_".length()), values[0]);
        }
        return io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.fingerprint(versions);
    }

    /**
     * Evidence of what this request asks to store, for the draft it names.
     * {@link #submittedReceiptToken} identifies the rendered cards only: a card edited after a lost
     * reply is posted with the same revisions as the save that consumed them, and must not be
     * answered as a replay of that save.
     *
     * @param draftToken the submitted draft's receipt token, possibly {@code null}
     * @return the content token, or {@code null} without a draft token
     */
    private String submittedContentToken(String draftToken) {
        return submittedContentToken(draftToken, "updateAndPrint".equals(getAction()));
    }

    private String submittedContentToken(String draftToken, boolean legacyForm) {
        if (draftToken == null) return null;
        Map<String, String[]> fields = new java.util.TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (RECEIPT_TRANSPORT_FIELDS.contains(name) || !legacyForm && SEARCH_FILTER_FIELDS.contains(name)) continue;
            fields.put(name, request.getParameterValues(name));
        }
        return io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.contentFingerprint(draftToken, fields);
    }

    /** Whether the saved draft stored exactly the fields this request carries. */
    private boolean storedSubmittedContent(String provider, int patient,
            io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.Receipt receipt, String draftToken) {
        return "SAVED".equals(receipt.outcome())
                && SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class)
                        .storedContent(provider, patient, receipt, submittedContentToken(draftToken));
    }

    /**
     * Brings the workspace in line with a save whose reply was lost, once an exact replay shows
     * the browser still holds that save's cards. Save And Print keeps its saved cards staged under
     * new revisions, which the lost reply was carrying: without them every later save or removal
     * from that page is refused as stale. Save alone clears them, as its own cleanup would have.
     * Unless every submitted card is still staged exactly as this script saved it, nothing is
     * changed or returned and the page drops its spent cards instead.
     *
     * <p>The caller holds the workspace's monitor, as every other read and change of the stash in
     * this action does.</p>
     *
     * @param bean     the requested patient's workspace, locked by the caller
     * @param scriptId the script the receipt names
     * @return the staged cards' current revisions by card key, or {@code null} when the page keeps none
     */
    private Map<String, String> acknowledgeSavedCards(RxSessionBean bean, Integer scriptId) {
        Map<String, String> revisions = new java.util.TreeMap<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (!name.startsWith("draftRevision_")) continue;
            String key = name.substring("draftRevision_".length());
            RxPrescriptionData.Prescription card = stagedCard(bean, key);
            if (card == null || card.getDrugId() <= 0 || card.getPendingSubmission() != null
                    || card.getCalculationSequence() != 0
                    || !String.valueOf(scriptId).equals(card.getScript_no())) {
                return null;
            }
            revisions.put(key, card.getDraftRevision());
        }
        if ("true".equals(request.getParameter("clearSaved"))) {
            // Another window's draft in the same workspace is not this save's to discard.
            if (revisions.size() == bean.getStashSize()) bean.clearStash();
            return null;
        }
        return revisions;
    }

    /** Answers a submission that is waiting on a save whose outcome is not yet known. */
    private String reportReceipt(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.Receipt receipt) throws IOException {
        return reportReceipt(receipt, false, null);
    }

    /**
     * Answers a request whose rendered draft already has a durable receipt. Nothing is written.
     * A saved draft is reported as already saved only to a request carrying the very fields that
     * save stored. The same draft with other fields is an edit the earlier save never saw: telling
     * the prescriber it is saved would drop the correction, so it gets its own refusal, which says
     * that the earlier version was saved and the changes were not.
     *
     * @param receipt      the draft's receipt
     * @param sameContent  whether the saved draft stored exactly what this request carries
     * @param acknowledged the saved cards' current revisions when the page keeps them, else {@code null}
     */
    private String reportReceipt(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.Receipt receipt,
            boolean sameContent, Map<String, String> acknowledged) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        boolean saved = "SAVED".equals(receipt.outcome());
        if ("updateAndPrint".equals(getAction())) {
            return reportLegacyRecovery(!saved ? "oscarRx.pendingSubmission"
                    : sameContent ? "oscarRx.saveAlreadySaved" : "oscarRx.saveEarlierVersionSaved");
        }
        Map<String, Object> answer = new java.util.LinkedHashMap<>();
        answer.put("error", !saved ? "RX_SAVE_OUTCOME_UNKNOWN" : sameContent ? "RX_ALREADY_SAVED" : "RX_SAVED_EARLIER_VERSION");
        if (saved) answer.put("scriptId", receipt.scriptId());
        if (saved && sameContent && acknowledged != null && !acknowledged.isEmpty()) answer.put("draftRevisions", acknowledged);
        response.setContentType("application/json");
        OBJECT_MAPPER.writeValue(response.getWriter(), answer);
        return NONE;
    }

    private String reportLegacyRecovery(String messageKey) throws IOException {
        var messages = java.util.ResourceBundle.getBundle("oscarResources",
                io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));
        return reportLegacyHtmlError(HttpServletResponse.SC_CONFLICT, messages.getString(messageKey));
    }

    private String reportLegacyHtmlError(int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("text/html;charset=UTF-8");
        var messages = java.util.ResourceBundle.getBundle("oscarResources",
                io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));
        int patient = RxSessionBeanResolver.requestedDemographicNo(request);
        // A missing or conflicting identifier cannot safely lead back to a patient pad.
        String back = "";
        if (patient > 0) {
            String link = request.getContextPath() + CarlosRxFilter.route(request, "/rx/choosePatient", "/carlosrx/prescribe") + "?demographicNo=" + patient;
            back = "<a href=\"" + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(link) + "\">"
                    + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(messages.getString("oscarRx.groups.back"))
                    + "</a>";
        }
        response.getWriter().write("<!doctype html><html><meta charset=\"UTF-8\"><body><p role=\"alert\">" // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss -- SafeEncode applies null-safe OWASP encoding to every dynamic value in its HTML context.
                + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(message)
                + "</p>" + back + "</body></html>");
        return NONE;
    }

    /** Validates the complete workspace rendered by a legacy save or preview form. Call under its lock. */
    boolean validateRenderedStash(RxSessionBean bean) throws IOException {
        List<String> keys = renderedDraftKeys();
        if (keys.isEmpty()) return refuseStaleStash();
        return validateSubmittedStash(bean, keys, keys.size());
    }

    private List<String> renderedDraftKeys() {
        List<String> keys = new ArrayList<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.startsWith("draftRevision_")) {
                keys.add(name.substring("draftRevision_".length()));
            }
        }
        return keys;
    }

    /**
     * Validates both workspace revision/acknowledgement and clinical direction save blockers
     * before direct persistence paths ({@link RxViewScriptController} and {@link #saveDrug}) write
     * the staged cards without re-parsing submitted form text.
     *
     * @param bean RxSessionBean the locked patient workspace
     * @return boolean {@code true} when every staged card is safe to persist
     * @throws IOException if writing an error response fails
     */
    boolean validateStashForDirectPersist(RxSessionBean bean) throws IOException {
        return validateStashForDirectPersist(bean, false);
    }

    /**
     * Validates both workspace revision/acknowledgement and clinical direction save blockers,
     * formatting direction blocker refusals as HTML alerts for browser page views or JSON for AJAX callers.
     *
     * @param bean         RxSessionBean the locked patient workspace
     * @param htmlResponse boolean {@code true} for HTML page/form responses, {@code false} for JSON responses
     * @return boolean {@code true} when every staged card is safe to persist
     * @throws IOException if writing an error response fails
     */
    boolean validateStashForDirectPersist(RxSessionBean bean, boolean htmlResponse) throws IOException {
        if (!validateRenderedStash(bean)) return false;
        for (int i = 0; i < bean.getStashSize(); i++) {
            RxPrescriptionData.Prescription card = bean.getStashItem(i);
            if (card == null || card.isCustomNote()) continue;
            try {
                card.requireOrderedDose();
                PrescriptionDispensingFooter.requireConsistentDispensing(card.getSpecial(), card.getRecordedQuantity(),
                        card.getRecordedUnitName(), card.getRecordedRepeat());
            } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
                reportDispensingConflict(conflict);
                return false;
            } catch (Drug.InvalidDoseRangeException invalid) {
                reportInvalidDoseRange(htmlResponse);
                return false;
            }
            if (card.isUnchangedIssuedRenewal()) continue;
            String blocker = StagedSigNoticeFormatter.saveBlockerMessage(RxUtil.trimSpecial(card), card, request);
            if (blocker != null) {
                if (htmlResponse) {
                    reportLegacyHtmlError(HttpServletResponse.SC_BAD_REQUEST, blocker);
                } else {
                    reportDirectionClarification(blocker);
                }
                return false;
            }
        }
        return true;
    }

    /**
     * Checks the whole submitted card set before any draft is changed. A missing form field is
     * not a close: another window may have staged that card after this form was rendered.
     * Explicit close requests remove cards from the shared stash before acknowledging the UI.
     * Called while holding the bean monitor, together with the subsequent updates and save.
     */
    private boolean validateSubmittedStash(RxSessionBean bean, List<String> submittedKeys, int renderedCount)
            throws IOException {
        for (var card : bean.getStash()) {
            String pending = card.getPendingSubmission();
            if (pending == null) continue;
            LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (info == null) throw new SecurityException("missing required sec object (_rx)");
            var receipt = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class)
                    .find(info.getLoggedInProviderNo(), bean.getDemographicNo(), pending);
            if (receipt != null && "SAVED".equals(receipt.outcome())) {
                // Retire consumed cards permanently, preserving another window's new drafts.
                bean.retirePendingCards(pending);
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                if ("updateAndPrint".equals(getAction())) { reportLegacyRecovery("oscarRx.draftReviewRequired"); return false; }
                response.setContentType("application/json");
                OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("error", "RX_DRAFT_REVIEW_REQUIRED"));
                return false;
            }
            reportReceipt(receipt == null
                    ? new io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.Receipt(null, "PENDING") : receipt);
            return false;
        }
        Set<Integer> submittedIndexes = new HashSet<>();
        for (String key : submittedKeys) {
            try {
                int index = bean.getIndexFromRx(Integer.parseInt(key));
                if (index >= 0) {
                    RxPrescriptionData.Prescription card = bean.getStashItem(index);
                    String[] revisions = request.getParameterValues("draftRevision_" + key);
                    if (revisions == null || revisions.length != 1
                            || !card.getDraftRevision().equals(revisions[0])) {
                        return refuseStaleStash();
                    }
                    if (!matchesCalculationAcknowledgement(card, key)) {
                        return refuseStaleStash();
                    }
                    submittedIndexes.add(index);
                }
            } catch (NumberFormatException _) {
                // A closed or malformed drug-name key does not name a current staged card.
                // The original request token is retained for the exact replay identity.
            }
        }
        if (submittedIndexes.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        // Each match above consumed one distinct draftRevision field. Check both directions:
        // a card closed in another tab still appears in the submitting tab's rendered set.
        // Legacy forms can also include leftover drugName fields without a card revision.
        if (submittedIndexes.size() != bean.getStashSize() || submittedIndexes.size() != renderedCount) {
            return refuseStaleStash();
        }
        return true;
    }

    private boolean matchesCalculationAcknowledgement(RxPrescriptionData.Prescription card, String key) {
        String[] acknowledgements = request.getParameterValues("calculationAck_" + key);
        int sequence = card.getCalculationSequence();
        return acknowledgements == null ? sequence == 0
                : acknowledgements.length == 1 && Integer.toString(sequence).equals(acknowledgements[0]);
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
        java.util.regex.Matcher full = java.util.regex.Pattern
                .compile("(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})").matcher(value.trim());
        if (!full.matches()) {
            return true;
        }
        int month = Integer.parseInt(full.group(2));
        return month >= 1 && month <= 12
                && java.time.YearMonth.of(Integer.parseInt(full.group(1)), month).isValidDay(Integer.parseInt(full.group(3)));
    }

    private String reportInvalidFavoriteEnd(RxPrescriptionData.Prescription card) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("error", "INVALID_FAVORITE_END_DATE", "cardId", card.getRandomId()));
        return NONE;
    }

    private String reportInvalidDate() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DATE\"}");
        return NONE;
    }

    // FindSecBugs XSS_SERVLET: an application/json error body; field is only the literal "DATE" or "TIME" from the callers.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "application/json error body; field is a caller literal (DATE or TIME), never request data")
    private String reportInvalidPickup(String field) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_PICKUP_" + field + "\"}");
        return NONE;
    }

    /** Accepts an unchanged legacy bound or a positive dose that round-trips through storage. */
    private static boolean validLegacyDose(String raw, float previous) {
        // Old cards may echo an unspecified sentinel or a dose outside the editable decimal range.
        if (org.apache.commons.lang3.StringUtils.isBlank(raw) || DoseText.of(previous).equals(raw)) return true;
        return parseDoseAmount(raw) != null;
    }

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

    /**
     * Refuses an inline Min/Max update with 400 and a fixed JSON error the card reports to the
     * prescriber (#5003). The staged card is left unchanged.
     */
    private String reportInvalidDose() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DOSE\"}");
        return NONE;
    }

    private String reportInvalidDoseRange() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DOSE_RANGE\"}");
        return NONE;
    }

    private String reportInvalidDoseRange(boolean htmlResponse) throws IOException {
        if (htmlResponse) {
            var messages = java.util.ResourceBundle.getBundle("oscarResources",
                    io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request));
            return reportLegacyHtmlError(HttpServletResponse.SC_BAD_REQUEST,
                    messages.getString("SearchDrug.js.doseRangeInvalid"));
        }
        return reportInvalidDoseRange();
    }

    /** As {@link #reportInvalidDose()}, for an inline repeats value that is not a whole number. */
    private String reportInvalidRepeats() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_REPEATS\"}");
        return NONE;
    }

    /** As {@link #reportInvalidDose()}, for an inline duration value that is not a whole number. */
    private String reportInvalidDuration() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DURATION\"}");
        return NONE;
    }

    /** Returns the retained staged value when the user clears an inline field. */
    private void writeRestoredPropertyValue(String retainedValue) throws IOException {
        byte[] body = OBJECT_MAPPER.writeValueAsBytes(Map.of("restoredValue", Objects.toString(retainedValue, "")));
        response.setContentType("application/json");
        // Jackson encodes the retained card value as JSON. The client restores it using textContent.
        response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- Jackson-encoded JSON consumed as textContent
    }

    private String reportDispensingConflict(PrescriptionDispensingFooter.ConflictingInstructionsException conflict) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "dispensing");
        response.sendError(HttpServletResponse.SC_CONFLICT, conflict.getMessage());
        return NONE;
    }

    private String reportDirectionClarification(String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json; charset=UTF-8");
        OBJECT_MAPPER.writeValue(response.getWriter(), Map.of("error", "AMBIGUOUS_RX_DIRECTIONS", "message", message));
        return NONE;
    }

    private String reportInvalidDraft() throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"INVALID_RX_DRAFT\"}");
        return NONE;
    }

    String reportIncompleteSave() throws IOException {
        if (Boolean.TRUE.equals(request.getAttribute("RX_SOURCE_CHANGED"))) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"RX_SOURCE_CHANGED\"}");
            return NONE;
        }
        response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        response.setContentType("application/json");
        // Only a failed callback with confirmed rollback and a released durable intent is retryable.
        // COMMIT failures retain PENDING or SAVED evidence and always require profile reconciliation.
        response.getWriter().write(Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))
                ? "{\"error\":\"RX_SAVE_OUTCOME_UNKNOWN\"}"
                : "{\"error\":\"INCOMPLETE_RX_SAVE\"}");
        return NONE;
    }

    static final class PrescriptionSaveException extends RuntimeException {
        PrescriptionSaveException(Throwable cause) {
            super("Prescription save did not complete; review the chart before retrying", cause);
        }
    }

    private boolean refuseStaleStash() throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"STALE_RX_STASH\"}");
        return false;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only (405 + {@code Allow: POST} otherwise). Toggles a saved drug's long-term flag by saving a copy and
     * archiving the original; the drug must belong to the patient.
     *
     * @return {@code NONE}; the JSON result is written directly
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String updateLongTermStatus() throws IOException, Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);
        if (refuseUnlessPost()) {
            return NONE;
        }

        HashMap<String, Object> hm = new HashMap<>();
        String strId = request.getParameter("ltDrugId");
        boolean isLongTerm = Boolean.parseBoolean(request.getParameter("isLongTerm"));

        // A malformed id is answered like a missing one instead of a 500 from parseInt.
        if (Objects.isNull(strId) || !strId.matches(UP_TO_NINE_DIGITS)) {
	        hm.put("success", false);
		} else {
            int drugId = Integer.parseInt(strId);
            // Saves and archives a chart drug: only the named patient's bean, never the fallback (#3875).
            RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
            if (bean == null) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }

            RxPrescriptionData rxData = new RxPrescriptionData();
            RxPrescriptionData.Prescription oldRx = rxData.getPrescriptionIfPresent(drugId);
            if (oldRx == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            if (oldRx.getDemographicNo() != bean.getDemographicNo()) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            Long displayedVersion;
            try {
                displayedVersion = io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.originalVersion(request.getParameter("originalVersion"));
            } catch (IllegalArgumentException invalid) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if ((displayedVersion != null || oldRx.getCdsCurrentness() != null)
                    && !Objects.equals(displayedVersion, oldRx.getSourceRowVersion())) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            String treatment = Objects.toString(oldRx.getETreatmentType(), "");
            boolean shortTreatment = Set.of("ACU", "ONET", "PRNS", "PRN Short-term").contains(treatment);
            boolean longTreatment = Set.of("CHRON", "PRNL", "PRN Long-term").contains(treatment);
            if (oldRx.isArchived()) {
                hm.put("success", false);
            } else if ((isLongTerm && shortTreatment) || (!isLongTerm && longTreatment)) {
                hm.put("success", false);
                hm.put("error", "TREATMENT_TYPE_REQUIRES_REVIEW");
            } else {
                var transaction = new org.springframework.transaction.support.TransactionTemplate(
                        SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
                try {
                    boolean saveStatus = Boolean.TRUE.equals(transaction.execute(status -> {
                        if (oldRx.getCdsCurrentness() != null) {
                            SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class)
                                    .updateImportedLongTerm(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(),
                                            drugId, displayedVersion, isLongTerm);
                            return true;
                        }
                        SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class)
                                .checkSources(bean.getDemographicNo(), java.util.Collections.singletonMap(drugId, oldRx.getSourceRowVersion()));
                        oldRx.setLongTerm(isLongTerm);
                        if (isLongTerm) oldRx.setShortTerm(false);
                        if (!oldRx.saveRecordedCopy(oldRx.getScript_no())
                                || !this.rxManager.archiveDrug(loggedInInfo, drugId, bean.getDemographicNo(),
                                        isLongTerm ? Drug.ARCHIVED_REASON_LT_ENABLED : Drug.ARCHIVED_REASON_LT_DISABLED,
                                        // Same instant as the copy's create_date (#6480).
                                        oldRx.getSavedCreateDate())) {
                            status.setRollbackOnly();
                            return false;
                        }
                        SpringUtils.getBean(DrugDao.class).copyVersionDetails(drugId, oldRx.getDrugId(), true, true);
                        return true;
                    }));
                    hm.put("success", saveStatus);
                } catch (RuntimeException failure) {
                    if (!(failure instanceof io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict)
                            && !io.github.carlos_emr.carlos.utility.DatabaseWriteConflict.isConflict(failure)) throw failure;
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    hm.put("success", false);
                    hm.put("error", "RX_SOURCE_CHANGED");
                }
            }
        }
        response.setContentType("application/json");
        ObjectNode jsonObject = OBJECT_MAPPER.valueToTree(hm);
        response.getOutputStream().write(jsonObject.toString().getBytes());
        return NONE;
    }
  
    /**
     * Persists the staged cards of the request's patient and archives their re-prescribed sources. Skips
     * (without writing) a request that does not name the bean's patient or has nothing staged, and requires
     * {@code _rx} write for that patient with record access.
     *
     * @param request the current request
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public void saveDrug(final HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        RxSessionBean bean = RxSessionBeanResolver.resolve(request);
        if (!RxSessionBeanResolver.isRequestForBeanPatient(request, bean)) {
            logger.warn("Skipped prescription save: request does not name the prescribing window's patient");
            return;
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
                bean.getDemographicNo(), "_rx", PRIVILEGE_WRITE);

        String token = submittedReceiptToken();
        if (token != null) {
            var receipt = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class)
                    .find(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), token);
            if (receipt != null) {
                try {
                    reportReceipt(receipt, storedSubmittedContent(loggedInInfo.getLoggedInProviderNo(),
                            bean.getDemographicNo(), receipt, token), null);
                } catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
                return;
            }
        }

        // Nothing staged: do not write an empty script, and above all do not reach the re-Rx
        // archival below. A ReRx box that was ticked but never staged would otherwise archive
        // the patient's active medication with no replacement written (#3869). The prescribing
        // page blocks this too, but the server must not rely on it.
        if (bean.getStashSize() == 0) {
            logger.info("Skipped prescription save: no staged medications");
            return;
        }

        synchronized (bean) {
            try {
                if (!validateStashForDirectPersist(bean)) return;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            persistStash(loggedInInfo, bean);
        }
    }

    /**
     * Persists the stash as one prescription and settles its re-prescriptions: every staged item
     * is written under the new script, the sources whose replacement was just written are
     * archived as REPRESCRIBED, and the ReRx list is cleared so a later save cannot archive them
     * again. Every path that writes the stash (updateSaveAllDrugs, updateAndPrint and the
     * write-script fallback in RxViewScriptController) goes through here, so the ReRx invariant -- a
     * source is archived exactly when its replacement is saved -- holds on all of them (#3908).
     * Runs under the bean's monitor: a card closed from another window of the same patient
     * mid-save can neither shift the indexes being written nor be half-saved.
     *
     * @param loggedInInfo the prescriber
     * @param bean         the patient's Rx bean, already authorised for write and non-empty
     * @return the new script id, or null when no staged cards remain
     */
    // The shared session bean is the lock used by all synchronized stash accessors. A separate
    // action-local monitor would not serialize operations from two windows of the same patient.
    @SuppressWarnings("java:S2445")
    String persistStash(LoggedInInfo loggedInInfo, RxSessionBean bean) {
        synchronized (bean) {
            if (bean.getStashSize() == 0) {
                return null;
            }
            try {
                return persistStashTransaction(loggedInInfo, bean);
            } catch (RuntimeException e) {
                logger.error("Prescription save did not complete ({})", e.getClass().getSimpleName());
                throw new PrescriptionSaveException(e);
            }
        }
    }

    /** Every save, its reasons/dates and archival must commit together, including the staged identities. */
    private String persistStashTransaction(LoggedInInfo loggedInInfo, RxSessionBean bean) {
        record PreviousIdentity(RxPrescriptionData.Prescription card, int drugId, String scriptNo, String revision,
                int calculationSequence, Long sourceVersion, String pendingSubmission) {
            void restore() {
                card.restoreSavedIdentity(drugId, scriptNo, revision, calculationSequence);
                card.setSourceRowVersion(sourceVersion);
                card.setPendingSubmission(pendingSubmission);
            }
        }
        List<PreviousIdentity> previous = Arrays.stream(bean.getStash())
                .map(card -> new PreviousIdentity(card, card.getDrugId(), card.getScript_no(), card.getDraftRevision(),
                        card.getCalculationSequence(), card.getSourceRowVersion(), card.getPendingSubmission())).toList();
        if (previous.stream().anyMatch(old -> old.pendingSubmission() != null)) {
            request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            throw new IllegalStateException("Prescription submission requires reconciliation");
        }
        Map<String, String> receiptVersions = new java.util.TreeMap<>();
        for (var old : previous) receiptVersions.put(Long.toString(old.card().getRandomId()), old.revision());
        String receiptToken = request.getAttribute("rxSubmittedReceiptToken") instanceof String submittedToken
                ? submittedToken : io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.fingerprint(receiptVersions);
        // What this request stores, so the same draft posted later with other fields is not
        // mistaken for a replay of this save.
        String contentToken = submittedContentToken(receiptToken);
        String attempt = java.util.UUID.randomUUID().toString();
        HashMap previousPairs = new HashMap(bean.getRandomIdDrugIdPair());
        var previousReRx = new java.util.concurrent.CopyOnWriteArrayList<>(bean.getReRxDrugIdList());
        var completion = new java.util.concurrent.atomic.AtomicInteger(
                org.springframework.transaction.support.TransactionSynchronization.STATUS_UNKNOWN);
        var callbackStarted = new java.util.concurrent.atomic.AtomicBoolean();
        var callbackCompleted = new java.util.concurrent.atomic.AtomicBoolean();
        var receipts = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class);
        try {
            if (!receipts.start(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt, loggedInInfo.getIp())) {
                request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
                for (var card : bean.getStash()) card.setPendingSubmission(receiptToken);
                throw new IllegalStateException("Prescription submission already in progress or saved");
            }
        } catch (RuntimeException intentFailure) {
            // This invocation has not begun a clinical transaction. Release only its own
            // intent; never release an identical request currently owned by another process.
            if (!Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))) {
                try { receipts.failed(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt); }
                catch (RuntimeException releaseFailure) { intentFailure.addSuppressed(releaseFailure); }
            }
            throw intentFailure;
        }
        try {
            var transaction = new org.springframework.transaction.support.TransactionTemplate(
                    SpringUtils.getBean(org.springframework.transaction.PlatformTransactionManager.class));
            transaction.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            String result = transaction.execute(status -> {
                callbackStarted.set(true);
                org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                        new org.springframework.transaction.support.TransactionSynchronization() {
                            @Override
                            public void afterCompletion(int outcome) {
                                completion.set(outcome);
                            }
                        });
                Map<Integer, Long> sourceVersions = new java.util.TreeMap<>();
                for (var card : bean.getStash()) {
                    int source = card.sourceDrugId();
                    if (source > 0 && card.getSourceRowVersion() != null) {
                        Long earlier = sourceVersions.putIfAbsent(source, card.getSourceRowVersion());
                        if (earlier != null && !earlier.equals(card.getSourceRowVersion())) {
                            request.setAttribute("RX_SOURCE_CHANGED", Boolean.TRUE);
                            throw new io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict();
                        }
                    }
                }
                if (!sourceVersions.isEmpty()) {
                    try {
                        SpringUtils.getBean(io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.class)
                                .checkSources(bean.getDemographicNo(), sourceVersions);
                    } catch (io.github.carlos_emr.carlos.managers.RxSourceVersionValidator.Conflict conflict) {
                        request.setAttribute("RX_SOURCE_CHANGED", Boolean.TRUE);
                        throw conflict;
                    }
                }
                String savedScript = persistStashLocked(loggedInInfo, bean);
                receipts.record(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken,
                                Integer.parseInt(savedScript));
                if (contentToken != null) {
                    receipts.recordContent(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), contentToken,
                            Integer.parseInt(savedScript));
                }
                // Flush errors are definite failures before COMMIT. A later exception may
                // be a durable commit whose JDBC acknowledgement was lost.
                status.flush();
                callbackCompleted.set(true);
                return savedScript;
            });
            for (var card : bean.getStash()) card.setPendingSubmission(null);
            return result;
        } catch (RuntimeException e) {
            request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            if (!callbackStarted.get() || e instanceof org.springframework.transaction.UnexpectedRollbackException
                    || !callbackCompleted.get()
                    && completion.get() == org.springframework.transaction.support.TransactionSynchronization.STATUS_ROLLED_BACK) {
                // Only a confirmed rollback makes the old rendered version safe to retry. JPA does not
                // restore these session objects, so restore their IDs and revisions along with its rows.
                previous.forEach(PreviousIdentity::restore);
                bean.setRandomIdDrugIdPair(previousPairs);
                bean.setReRxDrugIdList(previousReRx);
                try {
                    receipts.failed(loggedInInfo.getLoggedInProviderNo(), bean.getDemographicNo(), receiptToken, attempt);
                    request.removeAttribute("RX_SAVE_OUTCOME_UNKNOWN");
                } catch (RuntimeException receiptFailure) {
                    // The clinical rollback is known, but the durable intent cannot safely be released.
                    request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
                    e.addSuppressed(receiptFailure);
                }
            }
            if (callbackCompleted.get() && !(e instanceof org.springframework.transaction.UnexpectedRollbackException)) {
                request.setAttribute("RX_SAVE_OUTCOME_UNKNOWN", Boolean.TRUE);
            }
            if (Boolean.TRUE.equals(request.getAttribute("RX_SAVE_OUTCOME_UNKNOWN"))) {
                for (var card : bean.getStash()) card.setPendingSubmission(receiptToken);
            }
            // An uncertain commit keeps both its consumed revision and its original pending identity.
            // Reopening must not discard this draft or turn its advanced revision into a fresh save.
            request.removeAttribute("scriptId");
            throw e;
        }
    }

    /** Resolves the current context's DAO without retaining it in the serializable action. */
    private static PartialDateDao getPartialDateDao() {
        return SpringUtils.getBean(PartialDateDao.class);
    }

    private String persistStashLocked(LoggedInInfo loggedInInfo, RxSessionBean bean) {
        // Consume every rendered card version before any database write. Committed or uncertain
        // saves cannot be replayed; persistStashTransaction restores these only on confirmed rollback.
        for (RxPrescriptionData.Prescription card : bean.getStash()) {
            card.advanceDraftRevision();
        }
        RxPrescriptionData.Prescription rx = null;
        RxPrescriptionData prescription = new RxPrescriptionData();
        String scriptId = prescription.saveScript(loggedInInfo, bean);
        if (scriptId == null || !scriptId.matches("[1-9][0-9]{0,9}")) {
            throw new IllegalStateException("Prescription header write did not return an identifier");
        }
        // What the audit rows of this save carry in `data`: the ids of the medication rows written,
        // never the drug names or instructions (clinical text; the rows themselves hold it).
        StringBuilder auditStr = new StringBuilder("drugIds=");
        // Source drug ids actually re-prescribed by this save. A staged re-prescription carries
        // its source drug id in drugReferenceId, set by the re-prescribe newPrescription overload,
        // and only those sources may be archived as REPRESCRIBED.
        Set<Integer> represcribedSourceIds = new HashSet<>();
        // Each replaced row is archived at its replacement's create_date, so CDS renewal history
        // can pair them by second however long the rest of the batch takes (#6480).
        Map<Integer, Date> replacedAt = new HashMap<>();
        // Rows an earlier save of these same cards wrote. Save And Print keeps its acknowledged
        // cards staged so the prescriber can correct them; saving a corrected card again writes a
        // new row, and the row it replaces must stop being an active medication (#5005).
        Set<Integer> supersededDrugIds = new LinkedHashSet<>();
        for (int i = 0; i < bean.getStashSize(); i++) {
            try {
                rx = bean.getStashItem(i);
                // drugId is 0 until Prescription.Save writes the card's row (see
                // RxSessionBean#removePersistedStashItems), so > 0 means "saved before".
                int earlierSave = rx.getDrugId();
                if (!rx.Save(scriptId)) {
                    throw new IllegalStateException("Prescription drug write was refused");
                } // new drug id available after this line
                rx.setScript_no(scriptId);
                Date created = rx.getSavedCreateDate();
                if (earlierSave > 0 && earlierSave != rx.getDrugId()) {
                    supersededDrugIds.add(earlierSave);
                    if (created != null) replacedAt.put(earlierSave, created);
                }
                if (rx.getDrugReferenceId() > 0) {
                    represcribedSourceIds.add(rx.getDrugReferenceId());
                    if (created != null) replacedAt.putIfAbsent(rx.getDrugReferenceId(), created);
                }
                bean.addRandomIdDrugIdPair(rx.getRandomId(), rx.getDrugId());
                auditStr.append(i == 0 ? "" : ",").append(rx.getDrugId());

                // save drug reason. Method borrowed from
                // RxReasonController.
                int reasonSource = earlierSave > 0 ? earlierSave : rx.getDrugReferenceId();
                if (reasonSource > 0) {
                    SpringUtils.getBean(DrugDao.class).copyVersionDetails(reasonSource, rx.getDrugId(), false, false);
                }
                if (!StringUtils.isNullOrEmpty(rx.getDrugReasonCode())) {
                    addDrugReason(rx.getDrugReasonCodeSystem(),
                            "false", "", rx.getDrugReasonCode(),
                            rx.getDrugId() + "", rx.getDemographicNo() + "",
                            rx.getProviderNo(), request);
                }

                //write partial date
                if (StringUtils.filled(rx.getWrittenDateFormat()))
                    getPartialDateDao().setPartialDate(PartialDate.DRUGS, rx.getDrugId(), PartialDate.DRUGS_WRITTENDATE, rx.getWrittenDateFormat());

                if (StringUtils.filled(rx.getRxDateFormat()))
                    getPartialDateDao().setPartialDate(PartialDate.DRUGS, rx.getDrugId(), PartialDate.DRUGS_STARTDATE, rx.getRxDateFormat());
            } catch (Exception e) {
                // Abort the entire batch, including its header and any earlier medications.
                // Never print or clear an unsuccessful prescription.
                throw new PrescriptionSaveException(e);
            }

            rx = null;
        }

        String ip = request.getRemoteAddr();
        request.setAttribute("scriptId", scriptId);

        // The stamp is NOT applied here. saveDrug is a separate AJAX request whose response is JSON,
        // so the RX_STAMP_SIGNATURE_APPLIED signal it would set could not reach the ViewScript2
        // render that follows (opened by popForm2 -> RxViewScriptController), and the pad would be
        // hidden. The stamp is applied by the CSRF-protected POST to RxViewScriptController,
        // which reuses this same script row and renders the page — keeping the pad available
        // to override the stamp. Ordinary GET/HEAD preview navigation never stamps or saves.

        // The rows of the medications this save replaces name the script that replaced them.
        String replacedBy = "scriptNo=" + scriptId;
        if (!archiveReRxDrugs(loggedInInfo, bean, represcribedSourceIds, replacedAt, ip, replacedBy)) {
            throw new PrescriptionSaveException(null);
        }
        // The sources are settled: a later save from this window (Edit Rx after Save & Print)
        // must not archive them again with a second audit trail.
        bean.clearReRxDrugIdList();
        if (!archiveSupersededSaves(loggedInInfo, bean, supersededDrugIds, replacedAt, ip, replacedBy)) {
            throw new PrescriptionSaveException(null);
        }

        LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD,
                LogConst.CON_PRESCRIPTION, scriptId, ip, "" + bean.getDemographicNo(), auditStr.toString());

        return scriptId;
    }

    /**
     * Returns a JSON list of instruction suggestions for the autocomplete on the instructions field.
     * Uses the same data source as displayMedHistory (RxUtil.getPreviousInstructions), filtered by
     * the typed term.
     *
     * @return null (writes JSON directly to response)
     * @throws IOException if response writing fails
     * @since 2026-03-22
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String getInstructionsAutocomplete() throws IOException {
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_READ);

        String randomId = request.getParameter("randomId");
        String term = request.getParameter("term");

        // Reject excessively long term values to prevent potential abuse
        if (term != null && term.length() > 100) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"results\":[]}");
            return NONE;
        }

        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null || randomId == null || randomId.isBlank()) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"results\":[]}");
            return NONE;
        }

        int randomIdInt;
        try {
            randomIdInt = Integer.parseInt(randomId.trim());
        } catch (NumberFormatException _) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"results\":[]}");
            return NONE;
        }
        RxPrescriptionData.Prescription rx = bean.getStashItem2(randomIdInt);
        if (rx == null) {
            response.setContentType("application/json");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"results\":[]}");
            return NONE;
        }
        List<HashMap<String, String>> history = RxUtil.getPreviousInstructions(rx, bean.getDemographicNo(),
                LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        if (history == null) {
            history = new ArrayList<>();
        }

        List<String> instructions = new ArrayList<>();
        for (HashMap<String, String> hm : history) {
            String ins = hm.get("instruction");
            if (ins != null && !ins.equalsIgnoreCase("null") && !ins.trim().isEmpty()) {
                String trimmed = ins.trim();
                // filter by typed term (case-insensitive), or include all if term is empty
                if (term == null || term.isEmpty() || trimmed.toLowerCase().contains(term.toLowerCase())) {
                    if (!instructions.contains(trimmed)) {
                        instructions.add(trimmed);
                    }
                }
            }
        }

        Map<String, Object> json = new HashMap<>();
        json.put("results", instructions);

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        OBJECT_MAPPER.writeValue(response.getWriter(), json);
        return NONE;
    }

    /**
     * Autocomplete for stored special instructions ({@code _rx} read); reads only.
     *
     * @return {@code NONE}; the JSON is written directly
     */
    public String searchSpecialInstructions() throws IOException {
        // Dispatched before execute()'s common privilege check; stored instructions are Rx data.
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_READ);
		String str = request.getParameter("query");
		Set<String> set = this.rxManager.getStoredInstructionsMatching(str);

		Map<String, Object> json = new HashMap<>();
        json.put("results", set);

		response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

		OBJECT_MAPPER.writeValue(response.getWriter(), json);

        // JSON is written directly: a named result would forward prescribe.jsp over it.
        return NONE;
	}

    /**
     * Reports how many cards the resolved patient has staged (0 without an open Rx); reads only.
     *
     * @return {@code NONE}; the JSON is written directly
     */
    public String checkNoStashItem() throws IOException, Exception {
        // Dispatched before execute()'s common privilege check: the staged count is Rx state, so
        // require global _rx read here and, through resolveForRead, for the patient (#3908).
        checkPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), PRIVILEGE_READ);
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        // No Rx session for this request's patient: report an empty stash rather than a 500.
        int n = bean == null ? 0 : bean.getStashSize();
        HashMap hm = new HashMap();
        hm.put("NoStashItem", n);
        ObjectNode jsonObject = OBJECT_MAPPER.valueToTree(hm);

        response.setContentType("application/json");

        response.getOutputStream().write(jsonObject.toString().getBytes());
        return NONE;
    }


    /**
     * Refuses a non-POST request to a dispatch that changes staged Rx state or the chart (stash
     * edits, custom drugs, new staged items, property and long-term updates): CSRFGuard does not
     * check GET, so a cross-origin GET could otherwise drive the write. Every UI caller POSTs.
     * Callers must return {@link #NONE} when this answers {@code true}; it runs after the privilege
     * check and before any state is resolved or changed.
     *
     * @return {@code true} when the request was refused with 405
     */
    private boolean refuseUnlessPost() throws IOException {
        if ("POST".equals(request.getMethod())) {
            return false;
        }
        response.setHeader(HEADER_ALLOW, "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, POST_REQUIRED);
        return true;
    }

    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", privilege, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
    }

    /**
     * Archives the source drugs of the re-prescriptions this save actually wrote. More than one
     * entry point appends to the staged list, so ownership is re-checked here rather than trusted
     * from staging time.
     *
     * <p>A staged re-Rx id is archived only when a saved stash item was re-prescribed from it
     * ({@code savedSourceIds}). Ticking a ReRx box records the id before any card is staged, and
     * the card can then be closed or never staged at all; archiving on the staged id alone
     * removed the patient's active medication with nothing written to replace it (#3869).</p>
     *
     * <p>Each source is checked independently, including unchecked failures from
     * {@link RxManager#archiveDrug}. A malformed, refused or failed source makes this method
     * return false, so the enclosing stash transaction rolls back the entire prescription.</p>
     *
     * <p>A source with no saved replacement is left active. One bad entry does not prevent
     * checking the remaining staged sources before reporting the batch outcome.</p>
     *
     * <p>Package-private for the re-prescribe regression tests.</p>
     *
     * @param loggedInInfo   the provider performing the re-prescribe, used for the archival
     *                       authorization check and the audit entries
     * @param bean           the Rx session supplying both the staged drug ids and the demographic
     *                       they are validated against
     * @param savedSourceIds source drug ids of the re-prescriptions persisted by this save
     * @param replacedAt     each source's replacement {@code create_date}, used as its archive
     *                       time; a source without one is archived at the current time
     * @param ip             caller address recorded on the re-prescribe audit entry
     * @param auditStr       audit detail string shared with the enclosing save
     * @since 2026-08-16
     */
    boolean archiveReRxDrugs(LoggedInInfo loggedInInfo, RxSessionBean bean, Set<Integer> savedSourceIds,
                          Map<Integer, Date> replacedAt, String ip, String auditStr) {
        // Drug ids and demographic numbers correlate to patient records (CLAUDE.md PHI policy), so
        // skipped entries are only counted by reason and summarised once below.
        int malformed = 0;
        int notReprescribed = 0;
        int failed = 0;
        int refused = 0;
        for (String item : bean.getReRxDrugIdList()) {
            switch (archiveReRxSource(item, loggedInInfo, bean, savedSourceIds, replacedAt, ip, auditStr)) {
                case MALFORMED -> malformed++;
                case NOT_REPRESCRIBED -> notReprescribed++;
                case FAILED -> failed++;
                case REFUSED -> refused++;
                default -> { /* ARCHIVED: nothing to count */ }
            }
        }
        if (malformed + failed + refused > 0) {
            logger.warn("Skipped re-Rx archival: {} malformed staged id(s), {} archive failure(s), "
                    + "{} not found or not owned by the Rx patient", malformed, failed, refused);
        }
        if (notReprescribed > 0) {
            logger.info("Skipped re-Rx archival: {} staged source(s) not re-prescribed in this save", notReprescribed);
        }
        return malformed + failed + refused == 0;
    }

    /**
     * Archives, as {@link Drug#REPRESCRIBED}, the rows that an earlier save of the same staged
     * cards wrote and that this save has just replaced (#5005). Save And Print leaves its cards
     * staged; correcting one and saving again used to leave the original and the corrected
     * medication both active. The original stays in the history, archived like any other
     * replaced prescription, and a separately staged new prescription is unaffected because its
     * card has never been saved.
     *
     * <p>A row that is gone, or that was already archived (deleted or discontinued from the
     * profile in the meantime), is left as it is: its own archive reason stands.</p>
     *
     * @return {@code false} when a row could not be archived, so the caller reports the save as
     *         incomplete instead of leaving two active copies silently
     */
    boolean archiveSupersededSaves(LoggedInInfo loggedInInfo, RxSessionBean bean, Set<Integer> supersededDrugIds,
                                   Map<Integer, Date> replacedAt, String ip, String auditStr) {
        if (supersededDrugIds.isEmpty()) {
            return true;
        }
        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        int failed = 0;
        for (int earlierId : supersededDrugIds) {
            // The primitive selects AbstractDao#find(int), the overload the other Rx actions use.
            Drug earlier = drugDao.find(earlierId);
            if (earlier != null && !earlier.isArchived()) {
                if (archiveReplacedRow(loggedInInfo, bean, earlierId, replacedAt.get(earlierId))) {
                    LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                            LogConst.CON_MEDICATION, AUDIT_DRUG_ID + earlierId, ip, "" + bean.getDemographicNo(), auditStr);
                } else {
                    failed++;
                }
            }
        }
        if (failed > 0) {
            // Drug ids correlate to patient records: count only.
            logger.warn("Could not archive {} medication(s) replaced by a corrected save", failed);
        }
        return failed == 0;
    }

    /** Archives one replaced row; {@code false} when it was refused or the archive failed. */
    private boolean archiveReplacedRow(LoggedInInfo loggedInInfo, RxSessionBean bean, int earlierId, Date replacedAt) {
        try {
            return rxManager.archiveDrug(loggedInInfo, earlierId, bean.getDemographicNo(), Drug.REPRESCRIBED, replacedAt);
        } catch (RuntimeException _) {
            return false;
        }
    }

    /** The staged card carrying the request's key, or {@code null} for a malformed or unknown key. */
    private static RxPrescriptionData.Prescription stagedCard(RxSessionBean bean, String rawKey) {
        if (rawKey == null || !rawKey.trim().matches(UP_TO_NINE_DIGITS)) {
            return null;
        }
        return bean.getStashItem2(Integer.parseInt(rawKey.trim()));
    }

    /** Why one staged re-Rx source was, or was not, archived by {@link #archiveReRxDrugs}. */
    private enum ArchiveOutcome { ARCHIVED, ALREADY_ARCHIVED, MALFORMED, NOT_REPRESCRIBED, FAILED, REFUSED }

    /**
     * Archives one staged re-Rx source as REPRESCRIBED and writes its audit entries, or says why
     * it was left alone. The caller counts the outcomes: ids correlate to patient records, so they
     * are not logged individually.
     */
    private ArchiveOutcome archiveReRxSource(String item, LoggedInInfo loggedInInfo, RxSessionBean bean,
                                             Set<Integer> savedSourceIds, Map<Integer, Date> replacedAt,
                                             String ip, String auditStr) {
        // The list permits nulls; classify them so every staged source is checked and the
        // enclosing transaction receives the failed batch outcome.
        if (item == null) {
            return ArchiveOutcome.MALFORMED;
        }
        int sourceId;
        try {
            sourceId = Integer.parseInt(item.trim());
        } catch (NumberFormatException _) {
            return ArchiveOutcome.MALFORMED;
        }
        if (!savedSourceIds.contains(sourceId)) {
            // Ticked but never staged (or its card was closed): the source medication stays
            // active because no replacement was written.
            return ArchiveOutcome.NOT_REPRESCRIBED;
        }
        boolean archived;
        try {
            archived = this.rxManager.archiveDrug(loggedInInfo, sourceId, bean.getDemographicNo(), Drug.REPRESCRIBED,
                    replacedAt.get(sourceId));
        } catch (RuntimeException _) {
            return ArchiveOutcome.FAILED;
        }
        if (!archived) {
            DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
            Drug source = drugDao != null ? drugDao.find(sourceId) : null;
            if (source != null && Integer.valueOf(bean.getDemographicNo()).equals(source.getDemographicId())
                    && source.isArchived()) {
                // Already-archived source (e.g., renewed from history): keep its original archive
                // reason and date, record the renewal link, and let the save succeed.
                LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                        LogConst.CON_MEDICATION, AUDIT_DRUG_ID + sourceId, ip, "" + bean.getDemographicNo(), auditStr);
                return ArchiveOutcome.ALREADY_ARCHIVED;
            }
            // Missing row, cross-patient drug id, or active row whose archival was refused.
            return ArchiveOutcome.REFUSED;
        }
        //log that this med is being re-prescribed
        LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.REPRESCRIBE,
                LogConst.CON_MEDICATION, AUDIT_DRUG_ID + sourceId, ip, "" + bean.getDemographicNo(), auditStr);
        //log that the med is being discontinued buy the system
        LogAction.addLogStrict("-1", LogConst.DISCONTINUE, LogConst.CON_MEDICATION,
                AUDIT_DRUG_ID + sourceId, "", "" + bean.getDemographicNo(), auditStr);
        return ArchiveOutcome.ARCHIVED;
    }

    /**
     * Removes every staged card re-prescribed from {@code drugId}, if any. Through removeStashItem,
     * which keeps the cursor on the same card; an iterator removal left it pointing one card too
     * far (#3908).
     */
    // The shared session bean is the lock used by all synchronized stash accessors. A separate
    // action-local monitor would not serialize operations from two windows of the same patient.
    @SuppressWarnings("java:S2445")
    private static void removeStagedCopy(RxSessionBean bean, String drugId) {
        int sourceId;
        try {
            sourceId = Integer.parseInt(drugId);
        } catch (NumberFormatException e) {
            logger.error("Prescription update failed ({})", e.getClass().getSimpleName());
            return;
        }
        synchronized (bean) {
            for (int i = bean.getStashSize() - 1; i >= 0; i--) {
                if (bean.getStashItem(i).getDrugReferenceId() == sourceId) {
                    bean.removeStashItem(i);
                }
            }
        }
    }

    /**
     * Confirms a client-supplied drug id belongs to the demographic the Rx session is scoped to.
     *
     * <p>The {@code _rx} write privilege says the caller may prescribe, not that this drug row is
     * theirs to touch. Without this, a caller in one chart can stage another patient's drug id and
     * have it archived.</p>
     */
    private boolean isDrugOwnedByDemographic(String drugIdParam, int sessionDemographicNo) {
        if (drugIdParam == null || drugIdParam.trim().isEmpty()) {
            logger.warn("Blocked re-Rx staging: no drug id supplied");
            return false;
        }

        int parsedDrugId;
        try {
            parsedDrugId = Integer.parseInt(drugIdParam.trim());
        } catch (NumberFormatException _) {
            logger.warn("Blocked re-Rx staging: malformed drug id");
            return false;
        }

        DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
        Drug drug = drugDao.find(parsedDrugId);
        if (drug == null) {
            logger.warn("Blocked re-Rx staging: drug not found");
            return false;
        }

        // getDemographicId() is a nullable Integer -- '!=' would unbox to an NPE on a null demographic_no.
        if (!Objects.equals(drug.getDemographicId(), sessionDemographicNo)) {
            // No ids: drug and demographic numbers correlate to patient records.
            logger.warn("Blocked cross-patient re-Rx staging: drug does not belong to the Rx session's patient");
            return false;
        }

        return true;
    }

    private void addDrugReason(String codingSystem,
                               String primaryReasonFlagStr, String comments,
                               String code, String drugIdStr, String demographicNo,
                               String providerNo, HttpServletRequest request) {
        DrugReasonDao drugReasonDao = (DrugReasonDao) SpringUtils.getBean(DrugReasonDao.class);
        Integer drugId = Integer.parseInt(drugIdStr);

        // should this be instantiated with the Spring Utilities?
        CodingSystemManager codingSystemManager = new CodingSystemManager();

        if (!codingSystemManager.isCodeAvailable(codingSystem, code)) {
            // Recheck after validation: the code catalogue may have changed during the save.
            // A request-only message would be invisible to the AJAX client and omit the reason.
            throw new IllegalArgumentException("Prescription reason code is unavailable");
        }

        if (drugReasonDao.hasReason(drugId, codingSystem, code, true)) {
            request.setAttribute("message", getText("SelectReason.error.duplicateCode"));
            return;
        }

        boolean primaryReasonFlag = true;
        if (!"true".equals(primaryReasonFlagStr)) {
            primaryReasonFlag = false;
        }

        DrugReason dr = new DrugReason();

        dr.setDrugId(drugId);
        dr.setProviderNo(providerNo);
        dr.setDemographicNo(Integer.parseInt(demographicNo));

        dr.setCodingSystem(codingSystem);
        dr.setCode(code);
        dr.setComments(comments);
        dr.setPrimaryReasonFlag(primaryReasonFlag);
        dr.setArchivedFlag(false);
        dr.setDateCoded(new Date());

        if (!drugReasonDao.addNewDrugReason(dr)) {
            throw new IllegalStateException("Prescription reason write was refused");
        }

        String ip = request.getRemoteAddr();
        LogAction.addLogStrict(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(),
                LogConst.ADD, LogConst.CON_DRUGREASON, "" + dr.getId(), ip, demographicNo, "drugId=" + dr.getDrugId());

    }

    private String action = "";
    @FormField
    int drugId = 0;
    int demographicNo = 0;
    @FormField
    String rxDate = null;       //cnv to Date
    @FormField
    String endDate = null;      //cnv to Date
    @FormField
    String writtenDate = null;    //cnv to Date
    @FormField
    String GN = null;
    @FormField
    String BN = null;
    @FormField
    String GCN_SEQNO = "0";
    @FormField
    String customName = null;
    @FormField
    String takeMin = null;
    @FormField
    String takeMax = null;
    @FormField
    String frequencyCode = null;
    @FormField
    String duration = null;
    @FormField
    String durationUnit = null;
    @FormField
    String quantity = null;
    @FormField
    int repeat = 0;
    @FormField
    String lastRefillDate = null;
    @FormField
    boolean nosubs = false;
    @FormField
    boolean prn = false;
    @FormField
    boolean customInstr = false;
    @FormField
    Boolean longTerm = null;
    @FormField
    boolean shortTerm = false;
    @FormField
    Boolean pastMed = null;
    @FormField
    boolean dispenseInternal = false;
    @FormField
    Boolean patientCompliance = null;
    @FormField
    String special = null;
    @FormField
    String atcCode = null;
    @FormField
    String regionalIdentifier = null;
    @FormField
    String method = null;
    @FormField
    String unit = null;
    @FormField
    String unitName = null;
    @FormField
    String route = null;
    @FormField
    String dosage = null;
    @FormField
    String outsideProviderName = null;
    @FormField
    String outsideProviderOhip = null;


    public String getAction() {
        return this.action;
    }

    // The retired full-page editor must never bind its update/print selector from a request.
    void setAction(String RHS) {
        this.action = RHS;
    }

    public int getDrugId() {
        return this.drugId;
    }

    public void setDrugID(@FormField int RHS) {
        this.drugId = RHS;
    }

    public int getDemographicNo() {
        return this.demographicNo;
    }

    /**
     * Not a Struts parameter. The patient is resolved from the request by
     * {@link RxSessionBeanResolver}, which accepts the same demographicNo repeated in the URL and
     * the form body. Binding it here turned that repeat into an int conversion error, and the
     * workflow interceptor answered every such save with the unmapped {@code input} result
     * (HTTP 404, the prescription was not saved).
     */
    public void setDemographicNo(int RHS) {
        this.demographicNo = RHS;
    }

    public String getRxDate() {
        return this.rxDate;
    }

    public void setRxDate(String RHS) {
        this.rxDate = RHS;
    }

    public String getEndDate() {
        return this.endDate;
    }

    public void setEndDate(String RHS) {
        this.endDate = RHS;
    }

    public String getWrittenDate() {
        return this.writtenDate;
    }

    public void setWrittenDate(String RHS) {
        this.writtenDate = RHS;
    }

    public String getGenericName() {
        return this.GN;
    }

    public void setGenericName(@FormField String RHS) {
        this.GN = RHS;
    }

    public String getBrandName() {
        return this.BN;
    }

    public void setBrandName(@FormField String RHS) {
        this.BN = RHS;
    }

    public String getGCN_SEQNO() {
        return this.GCN_SEQNO;
    }

    public void setGCN_SEQNO(String RHS) {
        this.GCN_SEQNO = RHS;
    }

    public String getCustomName() {
        return this.customName;
    }

    public void setCustomName(String RHS) {
        this.customName = RHS;
    }

    public String getTakeMin() {
        return this.takeMin;
    }

    public void setTakeMin(String RHS) {
        this.takeMin = RHS;
    }

    public float getTakeMinFloat() {
        try {
            return Float.parseFloat(this.takeMin);
        } catch (NumberFormatException | NullPointerException _) {
            // -1 is the legacy "unspecified" sentinel. Absent/empty input maps to it as intended; a
            // non-empty value that fails to parse is a data-quality problem, so surface it (previously
            // swallowed silently) rather than corrupting the dose to -1 with no signal.
            if (this.takeMin != null && !this.takeMin.trim().isEmpty()) {
                logger.warn("Unparseable takeMin dose value; defaulting to the -1 unspecified sentinel");
            }
            return -1;
        }
    }

    public String getTakeMax() {
        return this.takeMax;
    }

    public void setTakeMax(String RHS) {
        this.takeMax = RHS;
    }

    public float getTakeMaxFloat() {
        try {
            return Float.parseFloat(this.takeMax);
        } catch (NumberFormatException | NullPointerException _) {
            if (this.takeMax != null && !this.takeMax.trim().isEmpty()) {
                logger.warn("Unparseable takeMax dose value; defaulting to the -1 unspecified sentinel");
            }
            return -1;
        }
    }

    public String getFrequencyCode() {
        return this.frequencyCode;
    }

    public void setFrequencyCode(String RHS) {
        this.frequencyCode = RHS;
    }

    public String getDuration() {
        return this.duration;
    }

    public void setDuration(String RHS) {
        this.duration = RHS;
    }

    public String getDurationUnit() {
        return this.durationUnit;
    }

    public void setDurationUnit(String RHS) {
        this.durationUnit = RHS;
    }

    public String getQuantity() {
        return this.quantity;
    }

    public void setQuantity(String RHS) {
        this.quantity = RHS;
    }

    public int getRepeat() {
        return this.repeat;
    }

    public void setRepeat(int RHS) {
        this.repeat = RHS;
    }

    public String getLastRefillDate() {
        return this.lastRefillDate;
    }

    public void setLastRefillDate(String RHS) {
        this.lastRefillDate = RHS;
    }

    public boolean getNosubs() {
        return this.nosubs;
    }

    public void setNosubs(boolean RHS) {
        this.nosubs = RHS;
    }

    public boolean getPrn() {
        return this.prn;
    }

    public void setPrn(boolean RHS) {
        this.prn = RHS;
    }

    public String getSpecial() {
        return this.special;
    }

    public void setSpecial(String RHS) {

        if (RHS == null || RHS.length() < 6)
            MiscUtils.getLogger().error("Prescription drug instructions are missing or empty");

        this.special = RHS;
    }

    public boolean getCustomInstr() {
        return this.customInstr;
    }

    public void setCustomInstr(boolean c) {
        this.customInstr = c;
    }

    public Boolean getLongTerm() {
        return this.longTerm;
    }

    public void setLongTerm(Boolean trueFalseNull) {
        this.longTerm = trueFalseNull;
    }

    public boolean getShortTerm() {
        return this.shortTerm;
    }

    public void setShortTerm(boolean st) {
        this.shortTerm = st;
    }

    public Boolean getPastMed() {
        return this.pastMed;
    }

    public void setPastMed(Boolean trueFalseNull) {
        this.pastMed = trueFalseNull;
    }

    public boolean getDispenseInternal() {
        return dispenseInternal;
    }

    public boolean isDispenseInternal() {
        return dispenseInternal;
    }

    public void setDispenseInternal(boolean dispenseInternal) {
        this.dispenseInternal = dispenseInternal;
    }

    public Boolean getPatientCompliance() {
        return this.patientCompliance;
    }

    public void setPatientCompliance(Boolean trueFalseNull) {
        this.patientCompliance = trueFalseNull;
    }

    /**
     * Setter accepts String to handle both numeric IDs and composite IDs.
     * Only sets the int property if the input is a pure integer.
     */
    public void setDrugId(String drugId) {
        if (drugId != null) {
            try {
                this.drugId = Integer.parseInt(drugId);
            } catch (NumberFormatException _) {
                // Non-integer drugIds (like Vigilance composite IDs) are handled via request.getParameter()
            }
        }
    }

    public String getGN() {
        return GN;
    }

    public void setGN(String GN) {
        this.GN = GN;
    }

    public String getBN() {
        return BN;
    }

    public void setBN(String BN) {
        this.BN = BN;
    }

    public boolean isNosubs() {
        return nosubs;
    }

    public boolean isPrn() {
        return prn;
    }

    public boolean isCustomInstr() {
        return customInstr;
    }

    public boolean isShortTerm() {
        return shortTerm;
    }

    public String getAtcCode() {
        return atcCode;
    }

    public void setAtcCode(String atcCode) {
        this.atcCode = atcCode;
    }

    public String getRegionalIdentifier() {
        return regionalIdentifier;
    }

    public void setRegionalIdentifier(String regionalIdentifier) {
        this.regionalIdentifier = regionalIdentifier;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getUnitName() {
        return unitName;
    }

    public void setUnitName(String unitName) {
        this.unitName = unitName;
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public String getOutsideProviderName() {
        return outsideProviderName;
    }

    public void setOutsideProviderName(String outsideProviderName) {
        this.outsideProviderName = outsideProviderName;
    }

    public String getOutsideProviderOhip() {
        return outsideProviderOhip;
    }

    public void setOutsideProviderOhip(String outsideProviderOhip) {
        this.outsideProviderOhip = outsideProviderOhip;
    }
}
