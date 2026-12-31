/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.fax.action;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCapacityResponse;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.fax.core.FaxCoverForm;
import io.github.carlos_emr.carlos.fax.core.FaxPreviewService;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.FaxManager.TransactionType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Faxes a saved eForm or a stored document: prepares the PDF, shows it with the cover page, sends or drops it.
 * Consultation requests are faxed by {@code ConsultationFaxSubmitController}.
 *
 * @since 2020-11-30
 */
@Controller
public class FaxController {

    private static final String COVER_PAGE = "fax/CoverPage";
    private static final String NOT_AVAILABLE_PAGE = "documentManager/faxNotAvailable";
    private static final String FILE = "faxFilePath";
    private static final String TYPE = "transactionType";
    private static final String NUMBER = "transactionId";
    private static final String PATIENT = "demographicNo";

    private final FaxManager faxes;
    private final FaxPreparationService preparation;
    private final FaxCoverPageService coverPage;
    private final FaxPreviewService previews;
    private final EFormRenderApprovalService approvals;

    public FaxController(FaxManager faxes, FaxPreparationService preparation, FaxCoverPageService coverPage,
            FaxPreviewService previews, EFormRenderApprovalService approvals) {
        this.faxes = faxes;
        this.preparation = preparation;
        this.coverPage = coverPage;
        this.previews = previews;
        this.approvals = approvals;
    }

    /**
     * Makes the PDF and shows the cover page. The right to the eForm of the patient, or to the document, is checked
     * where it is read.
     */
    @PostMapping("/fax/PrepareFax")
    @RequiresPrivilege("_fax")
    public String prepare(@Valid @ModelAttribute FaxPreparationForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        List<FaxConfig> accounts = faxes.getFaxGatewayAccounts(user);
        if (accounts.isEmpty()) {
            return notAvailable(HttpStatus.SERVICE_UNAVAILABLE, response, model,
                    "No active fax accounts are configured. Configure one under Administration > Faxes.");
        }
        FaxPreparation prepared;
        try {
            prepared = preparation.prepare(user, form, request, response);
        } catch (FaxRefusedException refused) {
            throw explained(refused, request);
        } catch (IOException failure) {
            MiscUtils.getLogger().error("A document could not be copied for a fax:{}", LogSafe.exceptionTrace(failure));
            return notAvailable(HttpStatus.INTERNAL_SERVER_ERROR, response, model,
                    EFormRenderMessage.FAX_DOCUMENT_NOT_PREPARED.text(request));
        }
        return switch (prepared) {
            case FaxPreparation.Ready(String file, int patient) -> {
                record(model, file, form.transactionType(), form.transactionId(), patient);
                model.addAttribute("accounts", accounts);
                model.addAttribute("letterheadFax", form.letterheadFax());
                model.addAttribute("professionalSpecialistName", form.recipient());
                model.addAttribute("fax", form.recipientFaxNumber());
                yield COVER_PAGE;
            }
            case FaxPreparation.Incomplete incomplete -> {
                model.addAttribute("missingContentMessage", EFormRenderMessage.NOT_FAXED.text(request));
                yield missingContent(form, incomplete, model);
            }
            case FaxPreparation.Busy(var fields) -> {
                EFormRenderCapacityResponse.offer(request, response, EFormRenderApprovalService.Operation.FAX,
                        fields);
                yield "eform/EFormRenderCapacity";
            }
            case FaxPreparation.Failed(String message) -> {
                model.addAttribute("errorMessage", message);
                yield "fax/EFormFaxError";
            }
        };
    }

    private static String notAvailable(HttpStatus status, HttpServletResponse response, Model model, String message) {
        response.setStatus(status.value());
        model.addAttribute("message", message);
        return NOT_AVAILABLE_PAGE;
    }

    /** The page for a refusal shows these texts. */
    private static FaxRefusedException explained(FaxRefusedException refused, HttpServletRequest request) {
        request.setAttribute("actionErrors", List.of(refused.getMessage()));
        return refused;
    }

    private static void record(Model model, String file, TransactionType type, Integer number, Integer patient) {
        model.addAttribute(FILE, file);
        model.addAttribute(TYPE, type.name());
        model.addAttribute(NUMBER, number);
        model.addAttribute(PATIENT, patient);
    }

    private static String missingContent(FaxPreparationForm form, FaxPreparation.Incomplete incomplete, Model model) {
        model.addAttribute("renderApproval", incomplete.approval());
        model.addAttribute(TYPE, form.transactionType().name());
        model.addAttribute(NUMBER, form.transactionId());
        model.addAttribute(PATIENT, form.demographicNo());
        model.addAttribute("recipient", form.recipient());
        model.addAttribute("recipientFaxNumber", form.recipientFaxNumber());
        model.addAttribute("letterheadFax", form.letterheadFax());
        EFormRenderCompletenessReport found = incomplete.packet().completeness();
        model.addAttribute("failedContentResources", found.failedContentResources());
        model.addAttribute("excludedContentElements", found.excludedContentElements());
        model.addAttribute("signatureMissing", found.signatureMissing());
        model.addAttribute("providerStampMissing", found.providerStampMissing());
        model.addAttribute("timerCompatibilityFailure", found.timerCompatibilityFailure());
        model.addAttribute("severeConsoleErrors", found.severeConsoleErrors());
        model.addAttribute("severeConsoleErrorDetails", incomplete.packet().severeConsoleDetails());
        model.addAttribute("containedInteractions", found.containedInteractions());
        model.addAttribute("decorativeExcludedElements", found.decorativeExcludedElements());
        model.addAttribute("stabilizationCapped", found.stabilizationCapped());
        model.addAttribute("labDecisionSupportStubbed", found.labDecisionSupportStubbed());
        return "fax/EFormMissingContent";
    }

    /** Takes back the approval of an incomplete eForm and removes its PDF. */
    @PostMapping("/fax/CancelStagedEFormFax")
    @RequiresPrivilege("_fax")
    public String cancelStagedEForm(@RequestParam int transactionId, @RequestParam int demographicNo,
            @RequestParam(required = false) String renderApproval, LoggedInInfo user, HttpServletRequest request) {
        // The answer is the same for an approval that never was: nobody can find out here which ones exist.
        approvals.cancelStagedFaxPreview(request, user, transactionId, String.valueOf(demographicNo), renderApproval);
        return savedEForm(transactionId);
    }

    private static String savedEForm(Integer number) {
        return "redirect:" + LocalAddress.of("/eform/efmshowform_data").with("fdid", number)
                .with("parentAjaxId", "eforms");
    }

    /** Sends what the cover page shows. The scheduler hands it to the provider. */
    @PostMapping("/fax/QueueFax")
    @RequiresPrivilege(value = "_fax", level = SecurityInfoManager.WRITE)
    public String queue(@ModelAttribute FaxForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) {
        FaxCoverPageService.Result result;
        try {
            result = coverPage.send(user, form, request);
        } catch (FaxRefusedException refused) {
            throw explained(refused, request);
        }
        return switch (result) {
            case FaxCoverPageService.Result.Queued(var jobs) -> {
                record(model, form.getFaxFilePath(), form.getTransactionType(), form.getTransactionId(),
                        form.getDemographicNo());
                model.addAttribute("faxSuccessful", true);
                model.addAttribute("faxJobList", jobs);
                yield COVER_PAGE;
            }
            case FaxCoverPageService.Result.Correction(String message, var copies) -> {
                record(model, form.getFaxFilePath(), form.getTransactionType(), form.getTransactionId(),
                        form.getDemographicNo());
                model.addAttribute("accounts", faxes.getFaxGatewayAccounts(user));
                FaxCoverForm.correction(request, message, form.getRecipient(),
                        form.getRecipientFaxNumber(), form.getSenderFaxNumber(), copies);
                yield COVER_PAGE;
            }
            case FaxCoverPageService.Result.Uncertain _ -> {
                response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
                yield "fax/FaxSubmissionUncertain";
            }
            case FaxCoverPageService.Result.Rejected _ -> notAvailable(HttpStatus.BAD_REQUEST, response, model,
                    "The fax was not queued. Open the document or eForm and prepare a new fax before trying again.");
        };
    }

    /** Drops a prepared fax and goes back to the eForm or document. */
    @PostMapping("/fax/CancelFax")
    @RequiresPrivilege("_fax")
    public String cancel(@ModelAttribute FaxForm form, LoggedInInfo user, HttpServletRequest request, Model model) {
        boolean dropped;
        try {
            dropped = coverPage.drop(user, form, request.getSession());
        } catch (FaxRefusedException refused) {
            throw explained(refused, request);
        }
        if (!dropped) {
            record(model, form.getFaxFilePath(), form.getTransactionType(), form.getTransactionId(),
                    form.getDemographicNo());
            model.addAttribute("faxCleanupFailed", true);
            return COVER_PAGE;
        }
        return switch (form.getTransactionType()) {
            case DOCUMENT -> "redirect:" + LocalAddress.of("/documentManager/ManageDocument").with("method", "display")
                    .with("doc_no", form.getTransactionId());
            case EFORM -> savedEForm(form.getTransactionId());
            case null, default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    /** The staged PDF. A fax that is queued is shown by {@code ManageFaxesController}. */
    @GetMapping("/fax/PreviewFax")
    @RequiresPrivilege("_fax")
    public void preview(@RequestParam String faxFilePath, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String staged = staged(faxFilePath, user, request, response);
        Path pdf;
        try {
            pdf = faxes.resolveAndValidateFilePath(staged);
        } catch (IOException _) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        FaxPreviewService.write(response, pdf, "application/pdf");
    }

    /** One page of the staged PDF as a picture, which needs the right to documents as well. */
    @GetMapping("/fax/PreviewFaxPage")
    @RequiresPrivilege("_fax")
    public void previewPage(@RequestParam String faxFilePath, @RequestParam int pageNumber, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        String staged = staged(faxFilePath, user, request, response);
        Path picture = previews.picture(user, staged, pageNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        FaxPreviewService.write(response, picture, "image/png");
    }

    @GetMapping("/fax/FaxPageCount")
    @RequiresPrivilege("_fax")
    public void pageCount(@RequestParam String faxFilePath, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String staged = staged(faxFilePath, user, request, response);
        int pages;
        try {
            pages = coverPage.countPages(staged);
        } catch (IOException _) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        JsonResponseWriter.write(response, new PageCount(pages));
    }

    /** The browser does not keep the answer, a refusal included: the user may drop the fax at any time. */
    private String staged(String file, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return coverPage.requireReadable(user, file, request.getSession());
    }

    private record PageCount(int pageCount) {
    }
}
