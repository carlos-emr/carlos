/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.web;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Clean-room Struts 7 Pattern 2 POST-only JSON MVC action for {@code hospitalReportManager/Modify}.
 *
 * <p>Enforces POST-only HTTP method gating prior to privilege checks, requires {@code _hrm w},
 * enforces {@link HRMReportAccess} across every referenced report ID (including resolving
 * {@code providerMappingId} and {@code commentId} to their owning report IDs before dispatch),
 * and writes {@code application/json;charset=UTF-8} responses returning {@link #NONE}.</p>
 *
 * @since 2026-12-18
 */
public final class HrmReportMutation2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MSG_ERROR = "Error encountered";
    private static final String MSG_UNSUPPORTED = "Unsupported HRM modify method";

    private static final Set<String> SUPPORTED_METHODS = Set.of(
            "makeindependent",
            "signoff",
            "assignprovider",
            "removedemographic",
            "assigndemographic",
            "makeactivesubclass",
            "removeprovider",
            "addcomment",
            "deletecomment",
            "setdescription",
            "updatecategory");

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final transient HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final transient HRMDocumentCommentDao hrmDocumentCommentDao;
    private final transient HrmReportMutationService mutationService;

    public HrmReportMutation2Action(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            HrmDocumentSubClassDao hrmDocumentSubClassDao,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmProviderRoutingService hrmProviderRoutingService,
            MrpRoutingService mrpRoutingService,
            PlatformTransactionManager transactionManager) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.hrmDocumentCommentDao = hrmDocumentCommentDao;
        this.mutationService = new HrmReportMutationService(
                securityInfoManager,
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentCommentDao,
                hrmDocumentSubClassDao,
                demographicDao,
                providerDao,
                hrmProviderRoutingService,
                mrpRoutingService,
                transactionManager);
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeResult(response, HrmReportMutationService.MutationResult.error(
                    HttpServletResponse.SC_METHOD_NOT_ALLOWED, MSG_ERROR));
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        String rawMethod = request.getParameter("method");
        String normalizedMethod = rawMethod == null ? "" : rawMethod.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_METHODS.contains(normalizedMethod)) {
            writeResult(response, HrmReportMutationService.MutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, MSG_UNSUPPORTED));
            return NONE;
        }

        // Enforce HRMReportAccess across all referenced report IDs BEFORE dispatching any mutation.
        HrmReportMutationService.MutationResult accessCheckFailure =
                authorizeNamedReports(loggedInInfo, request, normalizedMethod);
        if (accessCheckFailure != null) {
            writeResult(response, accessCheckFailure);
            return NONE;
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        HrmReportMutationService.MutationResult result = switch (normalizedMethod) {
            case "makeindependent" -> mutationService.makeIndependent(request.getParameter("reportId"));
            case "signoff" -> mutationService.signOff(
                    request.getParameterValues("reportId"),
                    request.getParameterValues("signedOff"),
                    providerNo);
            case "assignprovider" -> mutationService.assignProvider(
                    request.getParameter("reportId"),
                    request.getParameter("providerNo"));
            case "removedemographic" -> mutationService.removeDemographic(
                    loggedInInfo,
                    request.getParameter("reportId"));
            case "assigndemographic" -> mutationService.assignDemographic(
                    loggedInInfo,
                    request.getParameter("reportId"),
                    request.getParameter("demographicNo"));
            case "makeactivesubclass" -> mutationService.makeActiveSubClass(
                    request.getParameter("reportId"),
                    request.getParameter("subClassId"));
            case "removeprovider" -> mutationService.removeProvider(
                    request.getParameter("providerMappingId"));
            case "addcomment" -> mutationService.addComment(
                    request.getParameter("reportId"),
                    providerNo,
                    request.getParameter("comment"));
            case "deletecomment" -> mutationService.deleteComment(
                    request.getParameter("commentId"));
            case "setdescription" -> mutationService.setDescription(
                    request.getParameter("reportId"),
                    request.getParameter("description"),
                    request.getLocale());
            case "updatecategory" -> mutationService.updateCategory(
                    request.getParameter("reportId"),
                    request.getParameter("categoryId"));
            default -> HrmReportMutationService.MutationResult.error(
                    HttpServletResponse.SC_BAD_REQUEST, MSG_UNSUPPORTED);
        };

        writeResult(response, result);
        return NONE;
    }

    private HrmReportMutationService.MutationResult authorizeNamedReports(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            String normalizedMethod) {
        try {
            Set<Integer> reportIds = new LinkedHashSet<>();
            String[] rawReportIds = request.getParameterValues("reportId");
            if (rawReportIds != null) {
                for (String raw : rawReportIds) {
                    Integer parsed = HRMReportAccess.number(raw);
                    if (parsed != null && parsed > 0) {
                        reportIds.add(parsed);
                    }
                }
            }
            if ("removeprovider".equals(normalizedMethod)) {
                Integer mappingId = HRMReportAccess.number(request.getParameter("providerMappingId"));
                if (mappingId != null && mappingId > 0) {
                    HRMDocumentToProvider mapping = hrmDocumentToProviderDao.find(mappingId.intValue());
                    if (mapping != null && mapping.getHrmDocumentId() != null) {
                        reportIds.add(mapping.getHrmDocumentId());
                    }
                }
            } else if ("deletecomment".equals(normalizedMethod)) {
                Integer commentId = HRMReportAccess.number(request.getParameter("commentId"));
                if (commentId != null && commentId > 0) {
                    HRMDocumentComment comment = hrmDocumentCommentDao.find(commentId.intValue());
                    if (comment != null && comment.getHrmDocumentId() != null) {
                        reportIds.add(comment.getHrmDocumentId());
                    }
                }
            }

            for (Integer reportId : reportIds) {
                if (!HRMReportAccess.mayReadReport(
                        securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, reportId)) {
                    return HrmReportMutationService.MutationResult.error(
                            HttpServletResponse.SC_FORBIDDEN, MSG_ERROR);
                }
            }
            return null;
        } catch (RuntimeException lookupFailure) {
            logger.error("Failed resolving HRM report access prior to mutation ({})",
                    lookupFailure.getClass().getSimpleName());
            return HrmReportMutationService.MutationResult.error(
                    HttpServletResponse.SC_INTERNAL_SERVER_ERROR, MSG_ERROR);
        }
    }

    private static void writeResult(
            HttpServletResponse response,
            HrmReportMutationService.MutationResult result) throws IOException {
        response.setStatus(result.httpStatus());
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getWriter(), result.body());
    }
}
