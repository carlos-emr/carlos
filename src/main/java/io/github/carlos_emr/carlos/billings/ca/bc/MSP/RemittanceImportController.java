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
 * Modifications by CARLOS Contributors, 2026: rewritten from GenTa2Action.java.
 * Modifications by CARLOS Contributors, 2027: populate billStatus and reconcileReports view models.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanRemittanceLocks;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanReportFileService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Takes in the remittances of MSP: one that a user uploads, and one that CARLOS has fetched from Teleplan.
 *
 * @since 2026-12-31
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
public class RemittanceImportController {

    private final TeleplanReportFileService files;
    private final TeleplanRemittanceImportService remittances;
    private final RemittanceViewModelAssembler remittanceViews;
    private final BillStatusViewModelAssembler billStatusViews;

    /**
     * Constructs the controller with file storage, import service, and view model assemblers.
     *
     * @param files           TeleplanReportFileService remittance file storage service
     * @param remittances     TeleplanRemittanceImportService remittance import service
     * @param remittanceViews RemittanceViewModelAssembler reconciliation list view model builder
     * @param billStatusViews BillStatusViewModelAssembler bill status view model builder
     */
    public RemittanceImportController(TeleplanReportFileService files, TeleplanRemittanceImportService remittances,
                                      RemittanceViewModelAssembler remittanceViews,
                                      BillStatusViewModelAssembler billStatusViews) {
        this.files = files;
        this.remittances = remittances;
        this.remittanceViews = remittanceViews;
        this.billStatusViews = billStatusViews;
    }

    @PostMapping("/billing/CA/BC/TeleplanReportUpload")
    public String upload(@RequestParam(name = "file1", required = false) List<MultipartFile> chosen,
                         HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!files.isConfigured()) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Teleplan upload is not configured.");
            return null;
        }
        if (chosen == null || chosen.size() != 1) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.teleplanSelection", "Choose one nonempty Teleplan file.");
            return null;
        }
        MultipartFile report = chosen.getFirst();
        String name;
        try (InputStream content = report.getInputStream()) {
            name = files.store(report.getOriginalFilename(), content);
        } catch (SecurityException _) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.teleplanFileName", "Invalid Teleplan filename.");
            return null;
        } catch (FileAlreadyExistsException _) {
            RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT,
                    "error.refusal.teleplanDuplicate", "A file with this name already exists. No file was imported.");
            return null;
        }
        return importFile(name, request, response);
    }

    /** The page that has fetched a remittance from Teleplan forwards here and leaves the name of the file. */
    @PostMapping("/billing/CA/BC/ProcessRemittance")
    public String importFetched(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!(request.getAttribute("filename") instanceof String name)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        return importFile(name, request, response);
    }

    /** @return the list of the remittances, or the state of the bills if the file has claims that MSP refused */
    private String importFile(String name, HttpServletRequest request, HttpServletResponse response) throws IOException {
        try {
            if (remittances.importFile(name)) {
                LoggedInInfo user = request.getSession(false) == null ? null
                        : LoggedInInfo.getLoggedInInfoFromSession(request);
                request.setAttribute("billStatus", billStatusViews.assemble(request, user));
                return "billing/CA/BC/billStatus";
            }
            request.setAttribute("reconcileReports", remittanceViews.reconcileReports());
            return "billing/CA/BC/viewReconcileReports";
        } catch (TeleplanRemittanceFields.IncompleteSplitException _) {
            return refuse(request, response, "error.refusal.teleplanSplit",
                    "No records from this file were imported. A stored payment has fewer summaries than this file. "
                    + "Review the split summaries and adjustments before retrying.");
        } catch (TeleplanS23Dao.DuplicateAdjustmentException _) {
            return refuse(request, response, "error.refusal.teleplanAdjustment",
                    "No records from this file were imported. An adjustment is already recorded. "
                    + "Compare the adjustments with the original remittance before retrying.");
        } catch (TeleplanS00Dao.DuplicateDetailException _) {
            return refuse(request, response, "error.refusal.teleplanPayment",
                    "No records from this file were imported. A payment detail is already recorded. "
                    + "Review the remittance and claim history before retrying.");
        } catch (TeleplanRemittanceLocks.BusyException _) {
            return refuse(request, response, "error.refusal.teleplanBusy",
                    "No records from this file were imported. Another import is in progress. "
                    + "Check payments and refusals after it finishes. Do not retry posted payments.");
        } catch (TeleplanC12Dao.UnconfirmedRefusalException _) {
            return refuse(request, response, "error.refusal.teleplanReview",
                    "No records from this file were imported. A C12 cannot be matched to one submission. "
                    + "Review the claim history before retrying.");
        }
    }

    private static String refuse(HttpServletRequest request, HttpServletResponse response, String key, String text)
            throws IOException {
        RefusalNotice.send(request, response, HttpServletResponse.SC_CONFLICT, key, text);
        return null;
    }
}
