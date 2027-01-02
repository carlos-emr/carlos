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
package io.github.carlos_emr.carlos.fax.admin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.fax.core.FaxPreviewService;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The page "Manage Faxes": the search for sent and received faxes, their pages as pictures, and what can be done with a
 * fax that waits, failed or whose delivery is not known.
 */
@Controller
public class ManageFaxesController {

    private final ManageFaxesViewModelAssembler pages;
    private final FaxQueueViewModelAssembler queue;
    private final FaxPreviewService previews;
    private final FaxCancellationService cancellations;
    private final FaxJobPersister persister;
    private final FaxManager faxes;

    public ManageFaxesController(ManageFaxesViewModelAssembler pages, FaxQueueViewModelAssembler queue,
            FaxPreviewService previews, FaxCancellationService cancellations, FaxJobPersister persister, FaxManager faxes) {
        this.pages = pages;
        this.queue = queue;
        this.previews = previews;
        this.cancellations = cancellations;
        this.persister = persister;
        this.faxes = faxes;
    }

    @GetMapping("/admin/ViewManageFaxes")
    @RequiresPrivilege({"_admin", "_admin.fax"})
    public String show(Model model) {
        model.addAttribute("page", pages.assemble());
        return "admin/manageFaxes";
    }

    /** Answers with the table of the faxes that were found. The script of the page puts it below the form. */
    @PostMapping("/admin/ManageFaxesSearch")
    @RequiresPrivilege({"_admin.fax", "_admin"})
    public String search(@ModelAttribute FaxQueueSearchForm form, LoggedInInfo user, Model model) {
        model.addAttribute("page", queue.assemble(user, form));
        return "admin/faxStatusResults";
    }

    /** One page of a fax as a picture. It also needs {@code _fax}, and access to the patient of the fax. */
    @GetMapping("/admin/ManageFaxesView")
    @RequiresPrivilege("_edoc")
    public void picture(@RequestParam int jobId, @RequestParam(defaultValue = "1") int pageNumber, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        FaxJob fax = find(user, jobId);
        Path picture = previews.picture(user, fax.getFile_name(), pageNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        FaxPreviewService.write(response, picture, "image/png");
    }

    @GetMapping("/admin/ManageFaxesPageCount")
    @RequiresPrivilege("_fax")
    public void pageCount(@RequestParam int jobId, LoggedInInfo user, HttpServletResponse response) throws IOException {
        find(user, jobId);
        response.setHeader("Cache-Control", "no-store");
        JsonResponseWriter.write(response, new PageCount(jobId, faxes.getPageCount(user, jobId)));
    }

    private FaxJob find(LoggedInInfo user, int jobId) {
        return previews.find(user, jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** Takes a fax back: one that still waits here, or one that the provider has, if the provider still can. */
    @PostMapping("/admin/ManageFaxesCancel")
    @RequiresPrivilege(value = {"_admin.fax", "_admin"}, level = SecurityInfoManager.WRITE)
    public void cancel(@RequestParam int jobId, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, cancellations.cancel(jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST)));
    }

    /** Takes a fax back that waits on the line of a retired account. The provider is never asked. */
    @PostMapping("/admin/ManageFaxesCancelLocally")
    @RequiresPrivilege(value = {"_admin.fax", "_admin"}, level = SecurityInfoManager.WRITE)
    public void cancelLocally(@RequestParam int jobId, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, cancellations.cancelLocally(jobId));
    }

    /**
     * Queues a fax again. {@link FaxManager#resendFax} also asks for {@code _fax}.
     *
     * @param faxNumber another number than that of the fax, if the user typed one
     */
    @PostMapping("/admin/ManageFaxesResend")
    @RequiresPrivilege(value = {"_admin.fax", "_admin"}, level = SecurityInfoManager.WRITE)
    public void resend(@RequestParam int jobId, @RequestParam(required = false) String faxNumber, LoggedInInfo user,
            Locale language, HttpServletResponse response) throws IOException {
        FaxQueueAnswerDto answer;
        try {
            answer = new FaxQueueAnswerDto(
                    FaxManager.isEnabled() && faxes.resendFax(user, String.valueOf(jobId), faxNumber), null, null);
        } catch (FaxNumberRefusedException refused) {
            answer = new FaxQueueAnswerDto(false, refused.userMessage(language), refused.getMessage());
        }
        JsonResponseWriter.write(response, answer);
    }

    /** Marks a failed fax as dealt with. */
    @PostMapping("/admin/ManageFaxesResolve")
    @RequiresPrivilege(value = {"_admin.fax", "_admin"}, level = SecurityInfoManager.WRITE)
    public void resolve(@RequestParam int jobId, HttpServletResponse response) {
        HttpStatus answer = switch (persister.resolve(jobId)) {
            case RESOLVED -> HttpStatus.OK;
            case NOT_FAILED -> HttpStatus.CONFLICT;
            case UNKNOWN_FAX -> HttpStatus.BAD_REQUEST;
        };
        if (answer != HttpStatus.OK) {
            throw new ResponseStatusException(answer);
        }
        response.setStatus(answer.value());
    }

    /** Records what the user found out from the provider about a fax of which CARLOS does not know what became. */
    @PostMapping("/admin/ManageFaxesVerifyDelivery")
    @RequiresPrivilege(value = {"_admin.fax", "_admin"}, level = SecurityInfoManager.WRITE)
    public void verifyDelivery(@RequestParam int jobId, @RequestParam DeliveryOutcome outcome, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        boolean recorded = faxes.verifyOutboundFax(user, jobId, outcome == DeliveryOutcome.DELIVERED);
        JsonResponseWriter.write(response, new FaxQueueAnswerDto(recorded, null, null));
    }

    /** {@code NOT_DELIVERED}: the provider did not deliver the fax and does not have it any more either. */
    enum DeliveryOutcome { DELIVERED, NOT_DELIVERED }

    private record PageCount(int jobId, int pageCount) {
    }
}
