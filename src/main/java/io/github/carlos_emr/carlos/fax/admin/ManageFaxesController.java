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

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;
import io.github.carlos_emr.carlos.fax.provider.FaxNumberRefusedException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.commons.lang3.time.DateUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.form.JSONUtil;
import io.github.carlos_emr.carlos.fax.action.FaxController;
import io.github.carlos_emr.carlos.fax.action.FaxForm;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class ManageFaxesController extends FaxController {
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final Logger log = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final FaxProviderClientFactory faxProviderClientFactory;

    private final FaxManager faxManager;
    private final FaxJobDao faxJobDao;
    private final FaxConfigDao faxConfigDao;
    private final FaxClientLogDao faxClientLogDao;

    public ManageFaxesController(SecurityInfoManager securityInfoManager,
            FaxProviderClientFactory faxProviderClientFactory, FaxManager faxManager, FaxJobDao faxJobDao,
            FaxConfigDao faxConfigDao, FaxClientLogDao faxClientLogDao,
            DocumentAttachmentManager documentAttachmentManager, NioFileManager nioFileManager,
            EFormRenderApprovalService renderApprovalService, EFormDataDao eFormDataDao,
            CtlDocumentDao ctlDocumentDao) {
        super(faxManager, documentAttachmentManager, securityInfoManager, nioFileManager, renderApprovalService,
                eFormDataDao, faxConfigDao, ctlDocumentDao);
        this.securityInfoManager = securityInfoManager;
        this.faxProviderClientFactory = faxProviderClientFactory;
        this.faxManager = faxManager;
        this.faxJobDao = faxJobDao;
        this.faxConfigDao = faxConfigDao;
        this.faxClientLogDao = faxClientLogDao;
    }

    @GetOrPostMapping("/admin/ManageFaxes")
    @RequiresSignIn("which right it needs depends on the request: _admin.fax, _admin, _edoc or _fax")
    @Outcome(name = "faxstatus", view = "/WEB-INF/jsp/admin/faxStatusResults.jspf")
    @Override
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute FaxForm form,
            Model model,
            PageMessages messages) {
        String method = request.getParameter("method");
        // Fax actions mutate jobs (and CancelFax reaches the provider);
        // they require exact POST. This gate has to run HERE because these methods
        // dispatch before the parent's verb gate in super.execute() is ever reached.
        boolean mutator = "CancelFax".equals(method) || "ResendFax".equals(method) || "SetCompleted".equals(method)
                || "VerifyDelivery".equals(method);
        String httpMethod = request.getMethod();
        if (mutator && !"POST".equals(httpMethod)) {
            response.setHeader("Allow", "POST");
            sendErrorQuietly(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
            return NONE;
        }
        if ("CancelFax".equals(method)) {
            return CancelFax(request, response);
        } else if ("VerifyDelivery".equals(method)) {
            return verifyDelivery(request, response);
        } else if ("ResendFax".equals(method)) {
            return ResendFax(request, response);
        } else if ("viewFax".equals(method)) {
            viewFax(request, response);
            // Direct-response paths return NONE so Struts never attempts result
            // resolution after the response has been written (direct-response contract).
            return NONE;
        } else if ("fetchFaxStatus".equals(method)) {
            return fetchFaxStatus(request);
        } else if ("SetCompleted".equals(method)) {
            SetCompleted(request, response);
            return NONE;
        }

        // Delegate to parent for getPageCount, getPreview, etc.
        return super.execute(request, response, form, model, messages);

    }


    /**
     * Cancels an outbound fax through the provider-abstracted {@code cancelFax} operation.
     *
     * <p>Behavior change from the legacy implementation: a SENT (in-progress at provider) job
     * with a provider job id is now cancelled at SRFax via {@code Stop_Fax} instead of being silently marked cancelled locally, and the
     * provider's own outcome — including "already transmitted, could not cancel" — is
     * reflected back. A WAITING job that never reached the provider is cancelled locally.</p>
     */
    @SuppressWarnings("unused")
    public String CancelFax(HttpServletRequest request, HttpServletResponse response) {

        requireFaxAdminPrivilege(request, "w");

        ObjectNode result = objectMapper.createObjectNode();
        result.put("success", false);

        String jobIdParam = request.getParameter("jobId");
        Integer faxJobRowId = null;
        if (jobIdParam != null) {
            try {
                faxJobRowId = Integer.valueOf(jobIdParam.trim());
            } catch (NumberFormatException _) {
                // fall through to the bad-request response below
            }
        }
        if (faxJobRowId == null) {
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid jobId");
            return NONE;
        }

        String localOnly = request.getParameter("localOnly");
        if (localOnly != null) {
            // A stale migration screen must never fall through to a remote cancellation.
            boolean cancelled = "true".equals(localOnly) && faxJobDao.cancelBlockedWaitingJob(faxJobRowId);
            result.put("success", cancelled);
            if (cancelled) result.put("message", FaxJobDao.LOCAL_CANCELLATION_MESSAGE);
            log.info("Local cancellation for blocked fax row {} succeeded={}",
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(faxJobRowId),
                    io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(cancelled));
            JSONUtil.jsonResponse(response, result);
            return NONE;
        }
        FaxJob faxJob = faxJobDao.find(faxJobRowId);
        if (faxJob == null) {
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown fax job");
            return NONE;
        }

        FaxConfig faxConfig = faxConfigDao.getConfigByNumber(faxJob.getFax_line());
        log.info("Cancel requested for fax row id {} (provider job id {})", io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(faxJob.getId()), io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(faxJob.getJobId()));

        if (faxConfig == null) {
            // FaxJob.getId() returns an Integer, not request text.
            // nosemgrep: carlos.crlf-injection-logs
            log.error("Could not find faxConfig while processing fax id: {} Has the fax number changed?", faxJob.getId());
        } else if (!FaxRouting.supported(faxConfig)) {
            result.put("message", "Fax account disabled. Verify delivery and cancellation manually before migration.");
        } else if (faxConfig.isActive()) {

            boolean cancellableStatus = FaxJob.STATUS.WAITING.equals(faxJob.getStatus())
                    || FaxJob.STATUS.SENT.equals(faxJob.getStatus());

            if (faxJob.getJobId() == null && FaxJob.STATUS.WAITING.equals(faxJob.getStatus())) {
                // The sender may already have claimed this job since the initial lookup.
                result.put("success", faxJobDao.cancelWaiting(faxJobRowId, faxJob.getFax_line()));
            } else if (faxJob.getJobId() == null || !cancellableStatus) {
                log.info("Fax row id {} not in a cancellable state ({})", io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(faxJob.getId()), io.github.carlos_emr.carlos.utility.LogSafe.sanitizeObject(faxJob.getStatus()));
            } else if (!FaxRouting.matchesSender(faxConfig.getFaxUser(), faxJob)) {
                result.put("message", "Sending account changed or missing. Verify cancellation with the original account.");
            } else {
                try {
                    FaxProviderClient providerClient = faxProviderClientFactory.getClient(faxConfig);
                    FaxJob cancelled = providerClient.cancelFax(faxConfig, faxJob);
                    faxJob.setStatus(cancelled.getStatus());
                    if (cancelled.getStatusString() != null) {
                        faxJob.setStatusString(cancelled.getStatusString());
                    }
                    faxJobDao.merge(faxJob);
                    result.put("success", FaxJob.STATUS.CANCELLED.equals(faxJob.getStatus()));
                    if (faxJob.getStatusString() != null) {
                        result.put("message", faxJob.getStatusString());
                    }
                } catch (FaxProviderException e) {
                    // Even credential-scrubbed transport errors can contain clinical filenames
                    // or provider response text. Do not expose them in the admin response/log.
                    // only numeric IDs/status and an exception class name are logged, not its message.
                    // nosemgrep: carlos.crlf-injection-logs
                    log.error("Provider cancel could not be confirmed for fax row id {} (HTTP {}, type={})",
                            faxJob.getId(), e.getHttpStatus(), e.getClass().getSimpleName());
                    result.put("message", "Unable to confirm fax cancellation. Check the fax status before retrying.");
                }
            }
        }

        JSONUtil.jsonResponse(response, result);

        return NONE;

    }

    /**
     * Requires fax queue admin rights, accepting either {@code _admin.fax} or the broader
     * {@code _admin} — mirroring the {@code ViewManageFaxes} gate and manageFaxes.jsp, so a
     * user who can open the Manage Faxes page can also drive its endpoints.
     *
     * @param rights privilege letter required ("r" or "w")
     * @throws SecurityException when the session holds neither security object
     */
    private void requireFaxAdminPrivilege(HttpServletRequest request, String rights) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin.fax", rights, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin", rights, null)) {
            throw new SecurityException("missing required sec object (_admin.fax)");
        }
    }

    private String verifyDelivery(HttpServletRequest request, HttpServletResponse response) {
        requireFaxAdminPrivilege(request, "w");
        String outcome = request.getParameter("outcome");
        if (!"delivered".equals(outcome) && !"notDelivered".equals(outcome)) {
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Choose a verified fax outcome");
            return NONE;
        }
        int jobId;
        try {
            jobId = Integer.parseInt(request.getParameter("jobId"));
        } catch (NumberFormatException _) {
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid jobId");
            return NONE;
        }
        boolean recorded = faxManager.verifyOutboundFax(LoggedInInfo.getLoggedInInfoFromSession(request),
                jobId, "delivered".equals(outcome));
        JSONUtil.jsonResponse(response, objectMapper.createObjectNode().put("success", recorded));
        return NONE;
    }

    @SuppressWarnings("unused")
    public String ResendFax(HttpServletRequest request, HttpServletResponse response) {

        String JobId = request.getParameter("jobId");
        String faxNumber = request.getParameter("faxNumber");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        requireFaxAdminPrivilege(request, "w");

        ObjectNode jsonObjectResponse = objectMapper.createObjectNode();
        try {
            jsonObjectResponse.put("success", FaxManager.isEnabled() && faxManager.resendFax(loggedInInfo, JobId, faxNumber));
        } catch (FaxNumberRefusedException refused) {
            jsonObjectResponse.put("success", false);
            jsonObjectResponse.put("messageKey", refused.getMessage());
            jsonObjectResponse.put("message", refused.userMessage(request));
        }

        JSONUtil.jsonResponse(response, jsonObjectResponse);

        return NONE;
    }

    @SuppressWarnings("unused")
    public void viewFax(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        getPreview(request, response);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @SuppressWarnings("unused")
    public String fetchFaxStatus(HttpServletRequest request) {

        // Returns fax rows carrying demographic and destination identifiers plus audit log
        // entries — must be gated like the rest of the fax admin surface.
        requireFaxAdminPrivilege(request, "r");

        String statusStr = request.getParameter("status");
        String teamStr = request.getParameter("team");
        String dateBeginStr = request.getParameter("dateBegin");
        String dateEndStr = request.getParameter("dateEnd");
        String provider_no = request.getParameter("oscarUser");
        String demographic_no = request.getParameter("demographic_no");

        // Constant-first comparisons: absent request params are null filters, not NPEs.
        if ("-1".equalsIgnoreCase(provider_no)) {
            provider_no = null;
        }

        if ("-1".equalsIgnoreCase(statusStr)) {
            statusStr = null;
        }

        if ("-1".equalsIgnoreCase(teamStr)) {
            teamStr = null;
        }

        if ("null".equalsIgnoreCase(demographic_no) || "".equals(demographic_no)) {
            demographic_no = null;
        }

        Calendar calendar = GregorianCalendar.getInstance();
        Date dateBegin = null, dateEnd = null;
        String datePattern[] = new String[]{"yyyy-MM-dd"};

        if (dateBeginStr != null && !dateBeginStr.isEmpty()) {
            try {
                dateBegin = DateUtils.parseDate(dateBeginStr, datePattern);
                calendar.setTime(dateBegin);
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                dateBegin = calendar.getTime();
            } catch (ParseException _) {
                dateBegin = null;
                MiscUtils.getLogger().error("Unparseable fax status start date");
            }
        }
        if (dateEndStr != null && !dateEndStr.isEmpty()) {
            try {
                dateEnd = DateUtils.parseDate(dateEndStr, datePattern);
                calendar.setTime(dateEnd);
                calendar.set(Calendar.HOUR_OF_DAY, 23);
                calendar.set(Calendar.MINUTE, 59);
                calendar.set(Calendar.SECOND, 59);
                calendar.set(Calendar.MILLISECOND, 999);
                dateEnd = calendar.getTime();

            } catch (ParseException _) {
                dateEnd = null;
                MiscUtils.getLogger().error("Unparseable fax status end date");
            }
        }


        List<FaxJob> faxJobList = faxJobDao.getFaxStatusByDateDemographicProviderStatusTeam(demographic_no, provider_no, statusStr, teamStr, dateBegin, dateEnd);

        List<Integer> faxIds = new ArrayList<>();
        for (FaxJob faxJob : faxJobList) {
            faxIds.add(faxJob.getId());
        }
        List<FaxClientLog> faxClientLogs = faxClientLogDao.findClientLogbyFaxIds(faxIds);

        request.setAttribute("faxes", faxJobList);
        request.setAttribute("faxClientLogs", faxClientLogs);

        return "faxstatus";
    }

    @SuppressWarnings("unused")
    public void SetCompleted(HttpServletRequest request, HttpServletResponse response) {

        requireFaxAdminPrivilege(request, "w");


        String id = request.getParameter("jobId");

        FaxJob faxJob;
        try {
            faxJob = id == null ? null : faxJobDao.find(Integer.parseInt(id.trim()));
        } catch (NumberFormatException _) {
            // Same malformed-input contract as the sibling CancelFax: a non-numeric id is a bad
            // request, not a 500 through the global error page.
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid jobId");
            return;
        }
        if (faxJob == null) {
            sendErrorQuietly(response, HttpServletResponse.SC_BAD_REQUEST, "Unknown fax job");
            return;
        }
        if (faxJob.getStatus() != FaxJob.STATUS.ERROR) {
            sendErrorQuietly(response, HttpServletResponse.SC_CONFLICT, "Only a fax error can be resolved");
            return;
        }
        faxJob.setStatus(FaxJob.STATUS.RESOLVED);
        faxJobDao.merge(faxJob);
    }

}
