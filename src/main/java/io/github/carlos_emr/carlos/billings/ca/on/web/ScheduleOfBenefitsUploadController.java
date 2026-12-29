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

import java.io.File;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.MiscUtils;


import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportResult;
import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleValidationError;
import io.github.carlos_emr.carlos.billings.ca.on.service.FeeScheduleImportService;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
/**
 * Admin upload gate for an OHIP Schedule of Benefits fee-schedule file.
 * Validates the upload through {@link PathValidationUtils} and delegates
 * preview rendering to {@link FeeScheduleImportService} ({@link
 * FeeScheduleImportRequest} in, {@link FeeScheduleImportResult} out).
 * The actual apply step is the sibling {@code ScheduleOfBenefitsUpdateController}.
 * Requires {@code _admin.billing w}.
 */
@PageController
public class ScheduleOfBenefitsUploadController extends PageSupport implements UploadReceiver {
    private final SecurityInfoManager securityInfoManager;
    private final FeeScheduleImportService feeScheduleImportService;

    public ScheduleOfBenefitsUploadController(SecurityInfoManager securityInfoManager,
                                           FeeScheduleImportService feeScheduleImportService) {
        this.securityInfoManager = securityInfoManager;
        this.feeScheduleImportService = feeScheduleImportService;
    }

    Logger _logger = MiscUtils.getLogger();

    boolean checkBox(String str) {
        boolean check = false;
        if (str != null && str.equals("on")) {
            check = true;
        }
        return check;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/ON/benefitScheduleUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp")
    @Outcome(name = "view", redirect = "/billing/CA/ON/ViewBenefitScheduleUpload")
    @Outcome(name = "forceUpdate", forward = "/billing/CA/ON/benefitScheduleChange")
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp")
    @Outcome(name = "exception", view = "/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws java.io.IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.billing)");
        }

        // POST-only for multipart file upload + fee preview. Legacy GET
        // bookmarks for this URL are read-only form requests; route those to
        // the sibling view action instead of returning 405.
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return "view";
        }

        List warnings = new ArrayList();
        String outcome = "";

        boolean forceUpdate = false;
        try {
            boolean updateAssistantFees = checkBox(request.getParameter("updateAssistantFees"));
            boolean updateAnaesthetistFees = checkBox(request.getParameter("updateAnaesthetistFees"));
            BigDecimal updateAssistantFeesValue = updateAssistantFees ? getBDValue(request.getParameter("updateAssistantFeesValue")) : null;
            BigDecimal updateAnaesthetistFeesValue = updateAnaesthetistFees ? getBDValue(request.getParameter("updateAnaesthetistFeesValue")) : null;

            importFile = PathValidationUtils.validateUpload(importFile);
            String codeChanges = request.getParameter("showChangedCodes");
            String newCodes = request.getParameter("showNewCodes");

            boolean showNewCodes = checkBox(newCodes);
            boolean showChangedCodes = checkBox(codeChanges);
            forceUpdate = checkBox(request.getParameter("forceUpdate"));

            FeeScheduleImportRequest importRequest = new FeeScheduleImportRequest(showNewCodes, showChangedCodes,
                    forceUpdate, updateAssistantFeesValue, updateAnaesthetistFeesValue);
            try (InputStream is = new java.io.FileInputStream(importFile)) { // codeql[java/path-injection] -- importFile is reassigned from PathValidationUtils.validateUpload(importFile) immediately before this open
                FeeScheduleImportResult result = feeScheduleImportService.preview(is, importRequest);
                warnings = result.warningMaps();
                request.setAttribute("feeScheduleChanges", result.changes());
                request.setAttribute("validationErrors", result.validationErrors());
                request.setAttribute("previewLineErrors", lineErrorViews(result.validationErrors()));
                outcome = result.validationErrors().isEmpty() ? "success" : "exception";
                // All or nothing (#7154 D3): "Force update" applies the preview without a review
                // step, so a file with any unreadable line applies nothing. The page names the
                // lines instead, as the selected-change apply does for refused rows.
                forceUpdate = result.forceUpdate() && result.validationErrors().isEmpty();
            }

        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to preview Schedule of Benefits upload {}",
                    LogSafe.sanitize(importFileFileName), e);
            outcome = "exception";
            forceUpdate = false;
        }
        MiscUtils.getLogger().debug("warnings " + warnings.size());
        request.setAttribute("warnings", warnings);
        request.setAttribute("outcome", outcome);
        request.setAttribute("forceUpdate", forceUpdate);
        if (forceUpdate) {
            return "forceUpdate";
        }
        return "exception".equals(outcome) ? "exception" : SUCCESS;
    }

    /**
     * The preview's line errors as the page shows them: the 1-based file line number as text
     * (so the message format does not group it as "1,186") and the reason. Errors not tied to a
     * line (an unreadable file) are covered by the page's generic upload-error banner.
     */
    static List<Map<String, String>> lineErrorViews(List<FeeScheduleValidationError> errors) {
        List<Map<String, String>> views = new ArrayList<>();
        for (FeeScheduleValidationError error : errors) {
            if (error.lineNumber() > 0) {
                views.add(Map.of("line", String.valueOf(error.lineNumber()),
                        "reason", Objects.toString(error.message(), "")));
            }
        }
        return views;
    }

    private BigDecimal getBDValue(String value) {
        if (value == null || value.trim().equals("")) {
            return BigDecimal.ZERO;
        }
        return BillingMoney.amount(value);
    }


    private File importFile;          // 上传的文件
    private String importFileFileName; // 上传文件的名称
    @FormField
    private boolean updateAssistantFees;
    @FormField
    private boolean updateAnaesthetistFees;
    @FormField
    private BigDecimal updateAssistantFeesValue;
    @FormField
    private BigDecimal updateAnaesthetistFeesValue;

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null && !uploadedFiles.isEmpty()) {
            UploadedFile uploaded = uploadedFiles.get(0);
            this.importFile = PathValidationUtils.validateUpload(new File(uploaded.getAbsolutePath()));
            this.importFileFileName = PathValidationUtils.validateStrictFileName(uploaded.getOriginalName());
        }
    }

    public File getImportFile() {
        return importFile;
    }

    public String getImportFileFileName() {
        return importFileFileName;
    }

    public boolean isUpdateAssistantFees() {
        return updateAssistantFees;
    }

    public void setUpdateAssistantFees(boolean updateAssistantFees) {
        this.updateAssistantFees = updateAssistantFees;
    }

    public boolean isUpdateAnaesthetistFees() {
        return updateAnaesthetistFees;
    }

    public void setUpdateAnaesthetistFees(boolean updateAnaesthetistFees) {
        this.updateAnaesthetistFees = updateAnaesthetistFees;
    }

    public BigDecimal getUpdateAssistantFeesValue() {
        return updateAssistantFeesValue;
    }

    public void setUpdateAssistantFeesValue(BigDecimal updateAssistantFeesValue) {
        this.updateAssistantFeesValue = updateAssistantFeesValue;
    }

    public BigDecimal getUpdateAnaesthetistFeesValue() {
        return updateAnaesthetistFeesValue;
    }

    public void setUpdateAnaesthetistFeesValue(BigDecimal updateAnaesthetistFeesValue) {
        this.updateAnaesthetistFeesValue = updateAnaesthetistFeesValue;
    }
}
