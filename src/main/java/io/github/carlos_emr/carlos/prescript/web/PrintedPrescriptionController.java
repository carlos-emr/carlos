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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.Arrays;
import java.util.Objects;
import java.util.OptionalInt;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.PrintedPrescriptionLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The window of a printed prescription, with its notes, the pad for the signature and the buttons to print and to fax,
 * and in a frame of that window the prescription itself.
 *
 * <p>Both show a saved prescription of the patient whom the request names, read for this request alone. What the same
 * user opens in another window meanwhile cannot change which prescription is shown, signed or faxed (#3908). Nothing
 * here saves a prescription: the prescribing page has done that before.</p>
 *
 * @since 2026-12-31
 */
@Controller
public class PrintedPrescriptionController {

    private static final String WINDOW = "rx/ViewScript2";
    private static final String CARLOS_RX_WINDOW = "carlosrx/ViewScript2";
    /** For a patient whose prescriptions are not open in this session. */
    private static final String NOT_OPEN = "redirect:/rx/error.html";
    private static final String CARLOS_RX_NOT_OPEN = "redirect:/carlosrx/error.html";

    private final SecurityInfoManager securityInfoManager;
    private final PrintedPrescriptionLoader prescriptions;
    private final PrescriptionSignatureStampService stamps;
    private final RxPreviewViewModelAssembler previewAssembler;
    private final RxViewScriptViewModelAssembler viewScriptAssembler;

    public PrintedPrescriptionController(SecurityInfoManager securityInfoManager,
            PrintedPrescriptionLoader prescriptions, PrescriptionSignatureStampService stamps,
            RxPreviewViewModelAssembler previewAssembler, RxViewScriptViewModelAssembler viewScriptAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptions = prescriptions;
        this.stamps = stamps;
        this.previewAssembler = previewAssembler;
        this.viewScriptAssembler = viewScriptAssembler;
    }

    /** Without the number of a prescription, the window shows what was reprinted last for the patient, or saved last. */
    @GetOrPostMapping(value = "/rx/viewScript", params = "!saveAndPrint")
    @RequiresPrivilege("_rx")
    public String show(@RequestParam(required = false) Integer scriptId, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        return showWindow(scriptId, user, request, model, false) ? WINDOW : NOT_OPEN;
    }

    @GetOrPostMapping(value = "/carlosrx/viewScript", params = "!saveAndPrint")
    @RequiresPrivilege("_rx")
    public String showInCarlosRx(@RequestParam(required = false) Integer scriptId, LoggedInInfo user,
            HttpServletRequest request, Model model) {
        return showWindow(scriptId, user, request, model, true) ? CARLOS_RX_WINDOW : CARLOS_RX_NOT_OPEN;
    }

    /**
     * Shows the window after "Save And Print". If the prescriber has a stamp and the prescription no signature yet, it
     * is signed with the stamp first. The pad stays on the page, to sign by hand instead.
     */
    @PostMapping("/rx/viewScriptWithStamp")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String showWithStamp(@RequestParam int scriptId, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        return showStampedWindow(scriptId, user, request, model, false) ? WINDOW : NOT_OPEN;
    }

    @PostMapping("/carlosrx/viewScriptWithStamp")
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public String showWithStampInCarlosRx(@RequestParam int scriptId, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        return showStampedWindow(scriptId, user, request, model, true) ? CARLOS_RX_WINDOW : CARLOS_RX_NOT_OPEN;
    }

    /** The prescription as it is printed, for the frame of the window. */
    @GetMapping("/rx/ViewPreview2")
    @RequiresPrivilege("_rx")
    public String showPreview(@RequestParam(required = false) Integer scriptId, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) throws java.io.IOException {
        return showPrescription(scriptId, user, request, response, model, false);
    }

    @GetMapping("/carlosrx/ViewPreview2")
    @RequiresPrivilege("_rx")
    public String showPreviewInCarlosRx(@RequestParam(required = false) Integer scriptId, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response, Model model) throws java.io.IOException {
        return showPrescription(scriptId, user, request, response, model, true);
    }

    /** @return whether the prescriptions of the patient are open in this session, so that the window can be shown */
    private boolean showWindow(Integer scriptId, LoggedInInfo user, HttpServletRequest request, Model model,
            boolean carlosRx) {
        RxSessionBean open = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (open == null || !open.isValid()) {
            if (open == null) {
                requireNamedPatient(request);
            }
            return false;
        }
        int patient = open.getDemographicNo();
        RxPreviewSnapshot prescription = null;
        if (scriptId != null) {
            prescription = requirePrescription(patient, scriptId);
            model.addAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, prescription);
            RxReprintWorkspace.pinForRequest(request,
                    new RxReprintWorkspace.Entry(prescription.bean(), prescription.comment()));
        } else {
            jakarta.servlet.http.HttpSession session = request.getSession(false);
            RxReprintWorkspace.Entry reprint = session == null ? null : RxReprintWorkspace.find(session, patient);
            RxReprintWorkspace.pinForRequest(request, reprint);
            RxPrescriptionData.Prescription[] cards = (reprint == null ? open : reprint.bean()).getStash();
            if (cards.length > 0) {
                // A card that is not saved yet has no prescription to show, only the number of the one it was copied from.
                int saved = prescriptionOf(cards).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
                prescription = requirePrescription(patient, saved);
                model.addAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, prescription);
            }
        }
        model.addAttribute("viewScript", viewScriptAssembler.assemble(
                request, user, open, prescription, false, carlosRx));
        return true;
    }

    /** @return as {@link #showWindow} */
    private boolean showStampedWindow(int scriptId, LoggedInInfo user, HttpServletRequest request, Model model,
            boolean carlosRx) {
        RxSessionBean open = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (open == null || !open.isValid()) {
            if (open == null) {
                requireNamedPatient(request);
            }
            return false;
        }
        // The prescription that this window has just saved, never the open cards or what another window reprints.
        RxPreviewSnapshot prescription = requirePrescription(open.getDemographicNo(), scriptId);
        boolean stampApplied = stamps.applyStampToScript(user, prescription.bean(), prescription.scriptId()) != null;
        if (stampApplied) {
            model.addAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED, Boolean.TRUE);
        }
        model.addAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, prescription);
        RxReprintWorkspace.pinForRequest(request, null);
        model.addAttribute("viewScript", viewScriptAssembler.assemble(
                request, user, open, prescription, stampApplied, carlosRx));
        return true;
    }

    /** @return view name to render, redirect when workspace invalid, or {@code null} when answered directly */
    private String showPrescription(Integer scriptId, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model, boolean carlosRx) throws java.io.IOException {
        RxRequestedPatientAccess.require(securityInfoManager, user, request, "_rx", "r");
        RxSessionBean open = RxSessionBeanResolver.resolve(request);
        if (scriptId == null) {
            if (request.getParameter("scriptId") != null) {
                // The page that asks has no number, and must not get what is open in the session instead.
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            if (open == null || !open.isValid()) {
                return carlosRx ? CARLOS_RX_NOT_OPEN : NOT_OPEN;
            }
            return assemblePreview(request, response, user, open, null, model, carlosRx);
        }
        if (open == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (!open.isValid()) {
            return carlosRx ? CARLOS_RX_NOT_OPEN : NOT_OPEN;
        }
        RxPreviewSnapshot prescription = requirePrescription(open.getDemographicNo(), scriptId);
        String shown = request.getHeader("X-Carlos-Rx-Print-Review");
        if (shown == null) {
            model.addAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, prescription);
            return assemblePreview(request, response, user, open, prescription, model, carlosRx);
        }
        // The browser prints the open frame. Its script asks just before that whether the frame is still up to date:
        // the prescription can have been voided, signed or annotated in another window.
        boolean current = prescription.matchesPrintReview(shown, request.getHeader("X-Carlos-Rx-Signature"),
                request.getHeader("X-Carlos-Rx-Comment-Hash"));
        response.setHeader("Cache-Control", "no-store");
        response.setStatus(current ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_CONFLICT);
        return null;
    }

    private String assemblePreview(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            RxSessionBean open, RxPreviewSnapshot prescription, Model model, boolean carlosRx)
            throws java.io.IOException {
        RxPreviewViewModelAssembler.AssemblyResult result = previewAssembler.assemble(
                request, user, open, prescription, carlosRx);
        if (result.errorStatus() != null) {
            response.sendError(result.errorStatus(), result.errorMessage());
            return null;
        }
        model.addAttribute("preview", result.viewModel());
        return carlosRx ? "carlosrx/Preview2" : "rx/Preview2";
    }

    private static void requireNamedPatient(HttpServletRequest request) {
        if (RxSessionBeanResolver.requestedDemographicNo(request) <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private RxPreviewSnapshot requirePrescription(int demographicNo, int scriptNo) {
        return prescriptions.load(demographicNo, scriptNo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /**
     * The prescription with which all these cards are saved, or nothing while one of them is not.
     *
     * <p>Only the number of its own row shows that a card is saved. A card that is prescribed again carries the number
     * of the old prescription from the beginning.</p>
     */
    private static OptionalInt prescriptionOf(RxPrescriptionData.Prescription[] cards) {
        String number = cards[0].getScript_no();
        boolean saved = Arrays.stream(cards)
                .allMatch(card -> card.getDrugId() > 0 && Objects.equals(number, card.getScript_no()));
        int prescription = NumberUtils.toInt(number);
        return saved && prescription > 0 ? OptionalInt.of(prescription) : OptionalInt.empty();
    }
}
