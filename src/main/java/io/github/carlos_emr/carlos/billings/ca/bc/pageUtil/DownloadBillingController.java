/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Downloads one Teleplan batch file, the MSP claim file or its HTML report, for the file links of
 * the Generate Teleplan File and Teleplan Group Report Activity Lists
 * ({@code billing/CA/BC/DownloadBilling?filename=...&type=msp|html}).
 *
 * <p>The files hold patients' PHNs and claims, so the route requires {@code _admin.billing r} or
 * {@code _billing r}, binds the download to a current {@code billactivity} row, enforces
 * provider/site scoping (every batch referencing the file must fall within the caller's permitted
 * scope), verifies the requested report type ({@code msp} or {@code html}) when supplied, and
 * serves only from canonical {@code HOME_DIR}. Every file goes out as an attachment of type
 * {@code application/octet-stream} with {@code nosniff}, and only after its {@link LogAction} audit entry
 * has been written; a download whose audit cannot be written is refused with 500.</p>
 *
 * @since 2026-10-22
 */
@PageController
public final class DownloadBillingController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient BillActivityDao billActivityDao;
    private final transient ProviderDataDao providerDataDao;
    private final transient SiteDao siteDao;
    private final transient ProviderDao providerDao;

    /**
     * Constructs the action with its Spring-injected collaborators.
     *
     * @param securityInfoManager SecurityInfoManager checks billing read and site/team scope privileges
     * @param billActivityDao BillActivityDao names the Teleplan batch files the route may serve
     * @param providerDataDao ProviderDataDao resolves provider/site membership for scoped callers
     * @param siteDao SiteDao enforces active-site filtering when site privacy is active
     * @param providerDao ProviderDao checks whether a practitioner number is shared outside scope
     */
    @Autowired
    public DownloadBillingController(SecurityInfoManager securityInfoManager, BillActivityDao billActivityDao,
                                  ProviderDataDao providerDataDao, SiteDao siteDao, ProviderDao providerDao) {
        this.securityInfoManager = securityInfoManager;
        this.billActivityDao = billActivityDao;
        this.providerDataDao = providerDataDao;
        this.siteDao = siteDao;
        this.providerDao = providerDao;
    }

    /**
     * Compatibility constructor for tests providing only core collaborators.
     *
     * @param securityInfoManager SecurityInfoManager checks billing read and site/team scope privileges
     * @param billActivityDao BillActivityDao names the Teleplan batch files the route may serve
     * @param providerDataDao ProviderDataDao resolves provider/site membership for scoped callers
     */
    public DownloadBillingController(SecurityInfoManager securityInfoManager, BillActivityDao billActivityDao,
                                  ProviderDataDao providerDataDao) {
        this(securityInfoManager, billActivityDao, providerDataDao, null, null);
    }

    /**
     * Streams the named batch file when authorized for the caller's provider/site scope and
     * requested report type, or answers 400 for invalid parameters, 403 when outside the caller's
     * permitted batch scope, and 404 when no matching batch or disk file exists.
     *
     * @return String {@link #NONE}; this action always writes its own response
     * @throws IOException if the response cannot be written
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the name is a single validated path component that a billactivity row names,
    // and the resolved file is checked to lie inside the canonical HOME_DIR before it is read.
    @RequestMapping(path = "/billing/CA/BC/DownloadBilling", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the name is a single validated path component that a billactivity row names, and the resolved file is checked to lie inside the canonical HOME_DIR before it is read")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !BcTeleplanAccessValidator.hasBillingReadPrivilege(securityInfoManager, loggedInInfo)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        Optional<BcTeleplanAccessValidator.ReportType> reportType = BcTeleplanAccessValidator
                .parseReportType(request.getParameter("type"));
        if (reportType.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String filename;
        try {
            filename = PathValidationUtils.validatePathComponent(request.getParameter("filename"), "Teleplan file name");
        } catch (FileValidationException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Only Teleplan batch files: HOME_DIR holds other billing output (Ontario claim files) too.
        List<BillActivity> batches = billActivityDao.findCurrentByFilename(filename);
        if (batches == null || batches.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        BcTeleplanAccessValidator.Scope scope = BcTeleplanAccessValidator.resolveReadScope(
                securityInfoManager, loggedInInfo, providerDataDao, siteDao, providerDao);
        for (BillActivity batch : batches) {
            if (!BcTeleplanAccessValidator.permitsFileInBatch(filename, batch, scope)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
        }
        if (!BcTeleplanAccessValidator.permitsDownload(filename, batches, reportType.get(), scope)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        byte[] contents;
        try {
            File homeDirectory = PathValidationUtils.getRequiredHomeDirectory();
            File file = PathValidationUtils.validateExistingPath(new File(homeDirectory, filename), homeDirectory);
            if (!file.isFile()) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            // Read whole before any header is set, so a failed read still gets a clean error status.
            contents = Files.readAllBytes(file.toPath());
        } catch (IOException | SecurityException e) {
            logger.warn("Teleplan batch file could not be read: {}", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // The audit record is written before any byte leaves: a file whose read cannot be recorded is not served.
        try {
            LogAction.addLogStrict(loggedInInfo.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_BILLING,
                    filename, request.getRemoteAddr(), null, null);
        } catch (RuntimeException auditFailure) {
            logger.error("Teleplan batch download refused: the audit record could not be written ({})",
                    auditFailure.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        response.setContentType("application/octet-stream");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(filename, "teleplan"));
        response.setContentLength(contents.length);
        response.getOutputStream().write(contents); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment download, octet-stream with nosniff
        return NONE;
    }
}
