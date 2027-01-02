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
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * What only the retired full-page editor of a prescription needs. No page opens it. A form of it that is still open in
 * a browser gets an answer, and its page (rx/WriteScript.jsp) stays for tests of the directions.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public class RxRetiredEditorController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RxSubmissionReceiptService rxSubmissionReceiptService;
    private final RxSearchDrugViewModelAssembler searchDrugViewAssembler;

    RxRetiredEditorController(SecurityInfoManager securityInfoManager,
            RxSubmissionReceiptService rxSubmissionReceiptService,
            RxSearchDrugViewModelAssembler searchDrugViewAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.rxSubmissionReceiptService = rxSubmissionReceiptService;
        this.searchDrugViewAssembler = searchDrugViewAssembler;
    }

    /**
     * Answers the form of the editor. It cannot send the fields of the other open cards, so nothing of it is applied.
     * When it wanted to save, the answer says whether an earlier save of the same prescription was stored: its reply
     * may have been lost.
     */
    @PostMapping(path = "/rx/writeScript", params = "!parameterValue")
    public void answerForm(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        String[] actions = request.getParameterValues("action");
        if (actions == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (actions.length != 1 || !"updateAndPrint".equals(actions[0])) {
            RxSaveRefusals.reportLegacyRecovery(request, response, "SearchDrug.js.saveRefused");
            return;
        }
        int patient = RxSessionBeanResolver.requestedDemographicNo(request);
        String token = RxStashSaveService.submittedDraftToken(request);
        if (patient <= 0 || token == null) {
            RxSaveRefusals.reportLegacyRecovery(request, response, "SearchDrug.js.saveUncertain");
            return;
        }
        RxRequestedPatientAccess.requirePatient(securityInfoManager, user, patient, "_rx", "w");
        String provider = user.getLoggedInProviderNo();
        var receipt = rxSubmissionReceiptService.find(provider, patient, token);
        if (receipt == null) {
            RxSaveRefusals.reportLegacyRecovery(request, response, "SearchDrug.js.saveRefused");
            return;
        }
        if (!"SAVED".equals(receipt.outcome())) {
            RxSaveRefusals.reportLegacyRecovery(request, response, "oscarRx.pendingSubmission");
            return;
        }
        boolean exact = rxSubmissionReceiptService.storedContent(provider, patient, receipt,
                RxStashSaveService.submittedContentToken(request, token, true));
        // A lost commit acknowledgement can leave the saved cards marked unresolved.
        // Only this provider's confirmed receipt can retire its own pending cards.
        RxSessionBean workspace = RxSessionBeanResolver.resolve(request);
        if (workspace != null && workspace.getDemographicNo() == patient && provider.equals(workspace.getProviderNo())) {
            workspace.retirePendingCards(token);
        }
        RxSaveRefusals.reportLegacyRecovery(request, response, exact ? "oscarRx.saveAlreadySaved" : "oscarRx.saveEarlierVersionSaved");
    }

    /**
     * Puts the cursor of the editor on one card. The card is found by its key and the revision it was drawn with, never
     * by its place among the cards, which another window may have changed.
     */
    @PostMapping("/rx/editStashCard")
    public String editCard(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            return "redirect:/rx/error.html";
        }
        String[] keys = request.getParameterValues("randomId");
        String[] revisions = request.getParameterValues("draftRevision");
        synchronized (bean) {
            RxPrescriptionData.Prescription card = keys == null || keys.length != 1 ? null
                    : RxStagedCards.stagedCard(bean, keys[0]);
            if (card == null || revisions == null || revisions.length != 1
                    || card.getDraftRevision() == null || !card.getDraftRevision().equals(revisions[0])) {
                RxSaveRefusals.refuseStaleStash(response);
                return null;
            }
            request.setAttribute("BoxNoFillFirstLoad", "true");
            bean.setStashIndex(bean.getIndexFromRx((int) card.getRandomId()));
        }
        return searchDrugViewAssembler.prepareView(user, request, false);
    }

    /**
     * Computes a non-mutating suggested dispense quantity range and redraw metadata for
     * {@code WriteScript.jsp} via {@link LegacySigPreviewService#previewLegacyQuantity}.
     *
     * <p>The request must name a card of the patient's open page (409 when it is missing or has changed). The card
     * and the page stay as they are.</p>
     */
    @PostMapping("/rx/writeScriptPreviewQuantity")
    public void previewQuantity(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            RxSaveRefusals.refuseStaleStash(response);
            return;
        }

        synchronized (bean) {
            RxPrescriptionData.Prescription current = RxStagedCards.stagedCard(bean, request.getParameter("randomId"));
            String revision = request.getParameter("draftRevision");
            if (current == null || current.getPendingSubmission() != null
                    || revision == null || revision.isBlank()
                    || !Objects.equals(current.getDraftRevision(), revision)) {
                RxSaveRefusals.refuseStaleStash(response);
                return;
            }
            LegacySigPreviewService.LegacyQuantityPreview preview;
            try {
                LegacySigPreviewService.LegacyQuantityRequest previewRequest = new LegacySigPreviewService.LegacyQuantityRequest(
                        request.getParameter("takeMin"),
                        request.getParameter("takeMax"),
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
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("available", preview.available());
            payload.put("suggestedMin", preview.suggestedMinAmount());
            payload.put("suggestedMax", preview.suggestedMaxAmount());
            payload.put("suggestedMinText", preview.suggestedMinText());
            payload.put("suggestedMaxText", preview.suggestedMaxText());
            payload.put("quantityUnit", preview.quantityUnit());
            payload.put("administrationUnit", preview.administrationUnit());
            payload.put("canRedrawFromFields", preview.canRedrawFromFields());
            payload.put("quantityNotice", preview.quantityNotice());
            JsonResponseWriter.write(response, payload);
        }
    }

    private static Integer parseOptionalSiteOverride(String value) {
        if (StringUtils.isBlank(value)) {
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
        if (StringUtils.isBlank(value)) {
            return Optional.empty();
        }
        return Optional.of(Boolean.parseBoolean(value.trim()));
    }
}
