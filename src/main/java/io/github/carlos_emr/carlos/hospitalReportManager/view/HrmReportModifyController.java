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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome.AssignedProviderSummary;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 POST-only JSON action handling {@code /hospitalReportManager/Modify}.
 *
 * <p>Rejects non-POST verbs with HTTP {@code 405} and {@code Allow: POST} prior to
 * privilege checks, requires {@code _hrm w}, delegates all 12 operations to
 * {@link HrmReportMutationService}, writes {@code application/json;charset=UTF-8} directly,
 * and always returns {@link ActionSupport#NONE}.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class HrmReportModifyController extends PageSupport {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String JSON_CONTENT_TYPE = "application/json;charset=UTF-8";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmReportMutationService mutationService;

    /**
     * Spring DI constructor.
     */
    @Autowired
    public HrmReportModifyController(
            SecurityInfoManager securityInfoManager,
            HrmReportMutationService mutationService) {
        this.securityInfoManager = securityInfoManager;
        this.mutationService = mutationService;
    }

    /**
     * Public no-argument fallback constructor resolving Spring-managed collaborators lazily
     * for standalone or test-harness instantiation.
     */
    public HrmReportModifyController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), resolveMutationService());
    }

    @RequestMapping(path = "/hospitalReportManager/Modify", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String httpMethod = request.getMethod();
        if (httpMethod == null || !"POST".equals(httpMethod.toUpperCase(Locale.ROOT))) {
            response.setHeader("Allow", "POST");
            writeOutcome(response, HrmReportMutationOutcome.fail(
                    HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST method required"));
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        String rawMethod = request.getParameter("method");
        String normalizedMethod = rawMethod == null ? "" : rawMethod.trim().toLowerCase(Locale.ROOT);
        HrmReportMutationOutcome outcome = switch (normalizedMethod) {
            case "makeindependent" -> mutationService.makeIndependent(
                    loggedInInfo, request.getParameter("reportId"));
            case "signoff" -> mutationService.signOff(
                    loggedInInfo,
                    request.getParameterValues("reportId"),
                    request.getParameterValues("signedOff"));
            case "assignprovider" -> mutationService.assignProvider(
                    loggedInInfo, request.getParameter("reportId"), request.getParameter("providerNo"));
            case "dismissunknownrecipients" -> mutationService.dismissUnknownRecipients(
                    loggedInInfo, request.getParameter("reportId"));
            case "removedemographic" -> mutationService.removeDemographic(
                    loggedInInfo, request.getParameter("reportId"));
            case "assigndemographic" -> mutationService.assignDemographic(
                    loggedInInfo, request.getParameter("reportId"), request.getParameter("demographicNo"));
            case "makeactivesubclass" -> mutationService.makeActiveSubClass(
                    loggedInInfo, request.getParameter("reportId"), request.getParameter("subClassId"));
            case "removeprovider" -> mutationService.removeProvider(
                    loggedInInfo, request.getParameter("providerMappingId"));
            case "addcomment" -> mutationService.addComment(
                    loggedInInfo, request.getParameter("reportId"), request.getParameter("comment"));
            case "deletecomment" -> mutationService.deleteComment(
                    loggedInInfo, request.getParameter("commentId"));
            case "setdescription" -> mutationService.setDescription(
                    loggedInInfo,
                    request.getParameter("reportId"),
                    request.getParameter("description"),
                    request.getLocale());
            case "updatecategory" -> mutationService.updateCategory(
                    loggedInInfo, request.getParameter("reportId"), request.getParameter("categoryId"));
            default -> HrmReportMutationOutcome.fail(
                    HttpServletResponse.SC_BAD_REQUEST, "Unsupported HRM modification method");
        };

        writeOutcome(response, outcome);
        return NONE;
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "Response is Jackson-serialized JSON with explicit application/json;charset=UTF-8 Content-Type and X-Content-Type-Options: nosniff")
    private static void writeOutcome(HttpServletResponse response, HrmReportMutationOutcome outcome) throws IOException {
        response.setStatus(outcome.httpStatus());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(JSON_CONTENT_TYPE);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");

        ObjectNode json = OBJECT_MAPPER.createObjectNode();
        json.put("success", outcome.success());
        json.put("message", outcome.message() != null && !outcome.message().isBlank()
                ? outcome.message()
                : (outcome.success() ? "Success" : "Operation failed"));
        if (outcome.clearedCount() != null) {
            json.put("clearedCount", outcome.clearedCount().intValue());
        }
        if (outcome.mrpRouted() != null) {
            json.put("mrpRouted", outcome.mrpRouted().booleanValue());
        }
        if (outcome.providers() != null) {
            ArrayNode providerNodes = OBJECT_MAPPER.createArrayNode();
            for (AssignedProviderSummary summary : outcome.providers()) {
                ObjectNode pNode = OBJECT_MAPPER.createObjectNode();
                pNode.put("id", summary.id());
                pNode.put("name", summary.name());
                pNode.put("signedOff", summary.signedOff());
                pNode.put("signedOffTimestamp", summary.signedOffTimestamp());
                providerNodes.add(pNode);
            }
            json.set("providers", providerNodes);
        }
        if (outcome.unknownRecipients() != null) {
            json.put("unknownRecipients", outcome.unknownRecipients().booleanValue());
        }
        response.getWriter().write(json.toString());
    }

    private static HrmReportMutationService resolveMutationService() {
        HrmReportMutationService existing = optionalBean(HrmReportMutationService.class);
        if (existing != null) {
            return existing;
        }
        return new HrmReportMutationService(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                SpringUtils.getBean(HRMDocumentToProviderDao.class),
                SpringUtils.getBean(HRMDocumentCommentDao.class),
                optionalBean(HRMCategoryDao.class),
                optionalBean(HrmReportSubClassAssignmentRepository.class),
                optionalBean(HrmFacilitySubClassRuleRepository.class),
                optionalBean(DemographicDao.class),
                optionalBean(ProviderDao.class),
                SpringUtils.getBean(HrmProviderRoutingService.class),
                optionalBean(MrpRoutingService.class),
                SpringUtils.getBean(PlatformTransactionManager.class));
    }

    private static <T> T optionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
