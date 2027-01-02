/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.MohReportImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.MohReportImportService.Refusal;
import io.github.carlos_emr.carlos.billings.ca.on.service.MohReportImportService.Report;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shows a return file of the Ministry of Health, either one that is uploaded or one that lies in the MOH inbox or
 * archive already.
 *
 * <p>Both ways can write, also the opening of a stored file: a claims error report and an answer about eligibility are
 * imported. The right is {@code _billing w}, less than for the pages that lead here ({@code _admin.billing w}, because
 * they show other files too): those who bill reconcile with these reports.</p>
 */
@Controller
@RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
public class BillingDocumentErrorReportUploadController {

    private static final String REPORT = "billing/CA/ON/billingEAreport";
    /** The form for another file, with the reason why this one is not shown. */
    private static final String FORM = "billing/CA/ON/billingOBECEA";
    private static final String OUTSIDE_USE_REPORT = "forward:/billing/CA/ON/billingLreport";

    private final MohReportImportService reports;

    public BillingDocumentErrorReportUploadController(MohReportImportService reports) {
        this.reports = reports;
    }

    /** Stores the uploaded report in the document directory and in the MOH inbox, and shows it. */
    @PostMapping(value = "/oscarBilling/DocumentErrorReportUpload", params = "!filename")
    public String upload(@RequestParam(name = "file1", required = false) MultipartFile report, LoggedInInfo user,
            Model model, PageMessages messages) {
        if (report == null || StringUtils.isBlank(report.getOriginalFilename())) {
            messages.addErrorText("No report file was uploaded.");
            return FORM;
        }
        return show(reports.importUploaded(report, user), model, messages);
    }

    /**
     * Shows a report of the MOH inbox or, if no regular file with that name is found there, of the archive.
     *
     * @param filename the name of the file, never a path to one
     */
    @PostMapping("/oscarBilling/DocumentErrorReportOpen")
    public String open(@RequestParam String filename, LoggedInInfo user, Model model, PageMessages messages) {
        return show(reports.importStored(filename, user), model, messages);
    }

    /** An empty file, or a form whose files cannot be used. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return FORM;
    }

    private static String show(MohReportImportService.Result result, Model model, PageMessages messages) {
        return switch (result) {
            case Refusal refusal -> {
                if (refusal.reason() == null) {
                    messages.addError("errors.incorrectFileFormat");
                } else {
                    messages.addErrorText(refusal.reason());
                }
                model.addAttribute("obecApplyResult", refusal.appliedEligibility());
                yield FORM;
            }
            case Report report when report.isOutsideUseReport() -> {
                model.addAttribute("filename", report.fileName());
                yield OUTSIDE_USE_REPORT;
            }
            case Report report -> {
                addReport(report, model);
                yield REPORT;
            }
        };
    }

    private static void addReport(Report report, Model model) {
        model.addAttribute("ReportName", report.title());
        model.addAttribute("reportInboxNameTaken", report.isInboxNameTaken() ? report.fileName() : null);
        model.addAttribute("claimsErrors", report.claimsErrors());
        model.addAttribute("batchAcks", report.batchAcknowledgements());
        model.addAttribute("messages", report.rejectedClaimFile());
        model.addAttribute("outputSpecs", report.eligibility());
        model.addAttribute("obecApplyResult", report.appliedEligibility());
    }
}
