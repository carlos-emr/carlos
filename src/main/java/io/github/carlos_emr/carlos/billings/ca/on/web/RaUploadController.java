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
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore.InboxCopy;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaUploadImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Takes a file with a remittance advice (RA) of OHIP, stores and imports it, and shows the list of the advices with what
 * became of the file.
 *
 * <p>The right to administer the billing is needed for the files of the Ministry, and the right to bill for the payments
 * that the import writes. Both are asked before a file is stored.</p>
 */
@Controller
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class RaUploadController {

    private final RaUploadImportService uploads;
    private final OnRaViewModelAssembler advices;
    private final SecurityInfoManager rights;

    public RaUploadController(RaUploadImportService uploads, OnRaViewModelAssembler advices, SecurityInfoManager rights) {
        this.uploads = uploads;
        this.advices = advices;
        this.rights = rights;
    }

    @PostMapping("/billing/CA/ON/RaUpload")
    public String upload(@RequestParam(name = "file1", required = false) List<MultipartFile> files,
                         HttpServletRequest request, LoggedInInfo user, Model model) {
        requireBilling(user);
        addResult(uploads.importUploaded(files == null ? List.of() : files), model);
        return showList(request, user, model);
    }

    /** Imports a file that the page of the Ministry files lists. */
    @PostMapping("/billing/CA/ON/RaImportFromInbox")
    public String importFromInbox(@RequestParam("filename") String filename, HttpServletRequest request, LoggedInInfo user,
                                  Model model) {
        requireBilling(user);
        addResult(uploads.importFromInbox(filename), model);
        return showList(request, user, model);
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, HttpServletRequest request, LoggedInInfo user,
                          PageMessages messages, Model model) {
        if (!mayBill(user)) {
            // The answer to every refused form, which does not show the list.
            throw refused;
        }
        messages.addErrors(refused);
        return showList(request, user, model);
    }

    private void requireBilling(LoggedInInfo user) {
        if (!mayBill(user)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
    }

    private boolean mayBill(LoggedInInfo user) {
        return rights.hasPrivilege(user, "_billing", SecurityInfoManager.WRITE, null);
    }

    private String showList(HttpServletRequest request, LoggedInInfo user, Model model) {
        model.addAttribute("onGenRAModel", advices.assemble(request, user));
        return "billing/CA/ON/onGenRA";
    }

    private static void addResult(RaUploadImportService.Result result, Model model) {
        OnRaImportService.ImportOutcome outcome = result.imported().outcome();
        model.addAttribute("raImportFailed", !result.isEveryFileStored() || !outcome.ok());
        model.addAttribute("raImportOutcome", outcome.name());
        model.addAttribute("raInboxNameTaken", result.inboxCopies().contains(InboxCopy.NAME_TAKEN));
        model.addAttribute("raInboxCopyFailed", result.inboxCopies().contains(InboxCopy.FAILED));
        OnRaImportService.Duplicate original = result.imported().duplicate();
        if (original != null) {
            model.addAttribute("raAlreadyImported", true);
            model.addAttribute("raPossiblyAlreadyImported", !original.isConfirmed());
            model.addAttribute("raAlreadyImportedFile", original.storedFilename());
            model.addAttribute("raAlreadyImportedPaymentDate", original.paymentDate());
            model.addAttribute("raAlreadyImportedTotal", original.total());
        }
    }
}
