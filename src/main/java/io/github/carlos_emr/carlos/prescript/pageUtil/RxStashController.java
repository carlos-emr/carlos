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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * The cards of the prescribing page: prescriptions of one patient that are staged and not saved yet. A drug, a custom
 * drug or a note becomes a new card, a card is taken off the page, and all of them are cleared.
 *
 * <p>Every change works on the page of the patient that the request names ({@code demographicNo}), never on the one
 * that was opened last (#3875), and asks for {@code _rx} write for that patient.</p>
 *
 * @since 2004-02-05
 */
@Controller
public class RxStashController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final RxCardComposer cards;
    private final RxPrescribeViewModelAssembler prescribeCards;
    private final RxSearchDrugViewModelAssembler searchDrugViewAssembler;

    RxStashController(SecurityInfoManager securityInfoManager, RxCardComposer cards,
            RxPrescribeViewModelAssembler prescribeCards, RxSearchDrugViewModelAssembler searchDrugViewAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.cards = cards;
        this.prescribeCards = prescribeCards;
        this.searchDrugViewAssembler = searchDrugViewAssembler;
    }

    /** Fills a card; nothing if the chosen row of the drug database is no product. */
    @FunctionalInterface
    private interface NewCard {
        Optional<Prescription> compose(RxSessionBean bean) throws Exception;
    }

    /** A drug of the drug database becomes a card. */
    @PostMapping("/rx/writeScriptNewDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addDrug(@RequestParam(required = false) String randomId, @RequestParam(required = false) String drugId,
            @RequestParam(required = false) String text, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!stageDrug(randomId, drugId, text, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/writeScriptNewDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addDrugInCarlosRx(@RequestParam(required = false) String randomId,
            @RequestParam(required = false) String drugId, @RequestParam(required = false) String text,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageDrug(randomId, drugId, text, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    private boolean stageDrug(String randomId, String drugId, String text, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        return stage(request, response, user,
                bean -> cards.composeDrug(bean, randomId, drugId, text, cards.defaultQuantity(user)));
    }

    /** The drug that the prescriber chose on the page with the search results becomes a card. */
    @PostMapping("/rx/chooseDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addChosenDrug(@RequestParam(required = false) String drugId, LoggedInInfo user,
            HttpServletRequest request) {
        return stageChosenDrug(drugId, user, request)
                ? searchDrugViewAssembler.prepareView(user, request, false) : "redirect:/rx/error.html";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/chooseDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addChosenDrugInCarlosRx(@RequestParam(required = false) String drugId, LoggedInInfo user,
            HttpServletRequest request) {
        return stageChosenDrug(drugId, user, request)
                ? searchDrugViewAssembler.prepareView(user, request, true) : "redirect:/carlosrx/error.html";
    }

    private boolean stageChosenDrug(String drugId, LoggedInInfo user, HttpServletRequest request) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            return false;
        }
        addCard(request, user, bean, open -> Optional.of(cards.composeChosenDrug(open, drugId)));
        return true;
    }

    /** A drug that the prescriber names becomes a card. */
    @PostMapping("/rx/writeScriptNewCustomDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addCustomDrug(@RequestParam(required = false) String randomId,
            @RequestParam(required = false) String name, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!stageCustomDrug(randomId, name, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/writeScriptNewCustomDrug")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addCustomDrugInCarlosRx(@RequestParam(required = false) String randomId,
            @RequestParam(required = false) String name, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (!stageCustomDrug(randomId, name, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    private boolean stageCustomDrug(String randomId, String name, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return stage(request, response, user,
                bean -> Optional.of(cards.composeCustomDrug(bean, randomId, name, cards.defaultQuantity(user))));
    }

    /** A note in free text becomes a card. */
    @PostMapping("/rx/writeScriptNewCustomNote")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addNote(@RequestParam(required = false) String randomId, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageNote(randomId, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/writeScriptNewCustomNote")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String addNoteInCarlosRx(@RequestParam(required = false) String randomId, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!stageNote(randomId, user, request, response)) {
            return null;
        }
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    private boolean stageNote(String randomId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        return stage(request, response, user, bean -> Optional.of(cards.composeNote(bean, randomId)));
    }

    /**
     * Puts a new card on the page of the patient, or says there why it could not be done.
     *
     * @return {@code false} if the patient has no open page and the request was refused
     */
    private boolean stage(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, NewCard card)
            throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }
        addCard(request, user, bean, card);
        return true;
    }

    @SuppressWarnings("java:S2445") // The workspace of the patient is the lock of all its windows.
    private static void addCard(HttpServletRequest request, LoggedInInfo user, RxSessionBean bean, NewCard card) {
        synchronized (bean) {
            try {
                Optional<Prescription> composed = card.compose(bean);
                if (composed.isEmpty()) {
                    request.setAttribute(RxStagedCards.STAGE_ERROR_KEY_ATTRIBUTE, RxStagedCards.STAGE_NOT_PRESCRIBABLE_KEY);
                } else {
                    // Last, so that a failure above leaves no card in the draft that the page does not show.
                    RxStagedCards.setRenderedCards(request, bean,
                            RxStagedCards.stageNewCard(request, user, bean, composed.get()));
                }
            } catch (Exception failure) {
                logger.error("New prescription card failed ({})", LogSafe.exceptionTrace(failure));
                // An empty pane would look as if nothing had happened: prescribe.jsp shows this notice in it.
                request.setAttribute(RxStagedCards.STAGE_ERROR_KEY_ATTRIBUTE, RxStagedCards.STAGE_LOAD_FAILED_KEY);
            }
        }
    }

    /** Draws the cards of the patient again, and nothing if there are none. */
    @GetOrPostMapping("/rx/writeScriptShowStash")
    @RequiresPrivilege("_rx")
    public String showCards(HttpServletRequest request, HttpServletResponse response) {
        if (!hasCards(request)) {
            return null;
        }
        prescribeCards.populate(request, false);
        return "rx/prescribe";
    }

    /** The same for the pages of CARLOS Rx. */
    @GetOrPostMapping("/carlosrx/writeScriptShowStash")
    @RequiresPrivilege("_rx")
    public String showCardsInCarlosRx(HttpServletRequest request, HttpServletResponse response) {
        if (!hasCards(request)) {
            return null;
        }
        prescribeCards.populate(request, true);
        return "carlosrx/prescribe";
    }

    private boolean hasCards(HttpServletRequest request) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            return false;
        }
        synchronized (bean) {
            List<Prescription> staged = List.of(bean.getStash());
            if (staged.isEmpty()) {
                return false;
            }
            RxStagedCards.setRenderedCards(request, bean, staged);
        }
        return true;
    }

    /** Takes one card off the page. */
    @PostMapping("/rx/deleteStashCard")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String deleteCard(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        return removeCard(request, response) ? searchDrugViewAssembler.prepareView(user, request, false) : null;
    }

    /** The same for the pages of CARLOS Rx. */
    @PostMapping("/carlosrx/deleteStashCard")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String deleteCardInCarlosRx(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        return removeCard(request, response) ? searchDrugViewAssembler.prepareView(user, request, true) : null;
    }

    /**
     * Removes exactly one staged card by its key ({@code randomId}) and the {@code draftRevision} it was drawn with.
     * The source of a card that prescribes a drug again leaves the list of renewals with it, unless another card
     * still uses that source.
     *
     * @return {@code false} after a refusal: 409 without an open page of the patient or for a missing, ambiguous or
     *         changed card, 400 for a key that is not a number
     */
    @SuppressWarnings("java:S2445") // The workspace of the patient is the lock of all its windows.
    private boolean removeCard(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");

        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }

        // randomId is the card's stash key (the <rand> in set_<rand>), never a drug id.
        int randomId;
        try {
            randomId = Integer.parseInt(request.getParameter("randomId"));
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        String[] keys = request.getParameterValues("randomId");
        String[] revisions = request.getParameterValues("draftRevision");
        // Looking up the key, validating its revision and removing its positional entry must be atomic. Another
        // window can close a preceding card between accessor calls and otherwise shift this
        // index onto a different medication. Keep ReRx cleanup in the same critical section.
        synchronized (bean) {
            int stashId = bean.getIndexFromRx(randomId);
            Prescription card = stashId < 0 ? null : bean.getStashItem(stashId);
            // A delayed duplicate close must never remove a newer draft that reused the numeric key.
            if (keys == null || keys.length != 1 || card == null || revisions == null || revisions.length != 1
                    || card.getDraftRevision() == null || !card.getDraftRevision().equals(revisions[0])) {
                RxSaveRefusals.refuseStaleStash(response);
                return false;
            }
            // A clinical edit in another workspace window advances the sequence without
            // replacing the draft. Do not let the older window discard the edited card.
            if (CarlosRxFilter.isWorkspace(request)
                    && !Integer.toString(card.getCalculationSequence()).equals(request.getParameter("calculationAck"))) {
                RxSaveRefusals.refuseStaleStash(response);
                return false;
            }
            int sourceDrugId = card.getDrugReferenceId();
            bean.removeStashItem(stashId);
            // Closing a re-prescribed card also un-ticks its source for ReRx. The X of a card makes this
            // request only: a second one to the list of renewals removes the first card of that source
            // and could drop a different draft (#3908). The source stays listed while another
            // staged card still re-prescribes it.
            if (sourceDrugId > 0 && !stagesSource(bean, sourceDrugId)) {
                bean.getReRxDrugIdList().remove(String.valueOf(sourceDrugId));
            }
            if (bean.getStashIndex() >= bean.getStashSize()) {
                bean.setStashIndex(bean.getStashSize() - 1);
            }
        }

        return true;
    }

    private static boolean stagesSource(RxSessionBean bean, int sourceDrugId) {
        for (int i = 0; i < bean.getStashSize(); i++) {
            Prescription item = bean.getStashItem(i);
            if (item != null && item.getDrugReferenceId() == sourceDrugId) {
                return true;
            }
        }
        return false;
    }

    /**
     * Clears the cards of the patient and the list of renewals, for the reset of the prescribing page. Saved
     * prescriptions stay. A window of CARLOS Rx names the cards that it shows, and is refused with 409 if they are
     * not the ones of the patient any more: the reset must not discard a card that the user has not seen.
     */
    @PostMapping({"/rx/clearStash", "/carlosrx/clearStash"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.UPDATE)
    public void clearShownCards(HttpServletRequest request, HttpServletResponse response) {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "u");
        if (bean == null || !bean.clearStashIf(() -> !CarlosRxFilter.isWorkspace(request) || showsAllCards(request, bean))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private static boolean showsAllCards(HttpServletRequest request, RxSessionBean bean) {
        return Integer.toString(bean.getStashSize()).equals(request.getParameter("draftCount"))
                && bean.getStashList().stream().allMatch(card -> card.getDraftRevision() != null
                        && card.getDraftRevision().equals(request.getParameter("draftRevision_" + card.getRandomId()))
                        && Integer.toString(card.getCalculationSequence()).equals(
                                request.getParameter("calculationAck_" + card.getRandomId())));
    }

    /**
     * Clears the cards of the patient and the list of renewals. Saved prescriptions stay. The window of the printed
     * prescription asks for it before it closes.
     */
    @PostMapping("/rx/clearPending")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String clearCards(HttpServletRequest request, HttpServletResponse response) throws IOException {
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return null;
        }
        RxReprintWorkspace.Entry previousReprint = RxReprintWorkspace.find(request.getSession(), bean.getDemographicNo());
        bean.clearStash();
        // End the reprint that belonged to the discarded work, preserving a newer reprint
        // opened during this reset. Session workspace access stays outside the bean monitor.
        RxReprintWorkspace.clearIfSame(request.getSession(), bean.getDemographicNo(), previousReprint);
        return "forward:/rx/close.html";
    }
}
