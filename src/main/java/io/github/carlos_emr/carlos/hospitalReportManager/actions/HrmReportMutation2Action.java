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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import java.io.IOException;
import java.util.Locale;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.actions.HrmReportMutationService.MutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.actions.HrmReportMutationService.ProviderAssignmentDto;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * POST-only JSON Struts 7 MVC action mapped to {@code hospitalReportManager/Modify}.
 *
 * <p>Enforces HTTP POST before privilege checks (405 + {@code Allow: POST}), enforces
 * {@code _hrm} write privilege, dispatches all 11 inline HRM report-viewer mutations
 * case-insensitively with {@link Locale#ROOT}, and writes {@code application/json;charset=UTF-8}
 * directly returning {@link ActionSupport#NONE}.</p>
 *
 * @since 2026-12-18
 */
@Component("hrmReportMutation2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class HrmReportMutation2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmReportMutationService mutationService;

    /**
     * Public no-arg fallback constructor for Struts harnesses and standalone instantiation.
     */
    public HrmReportMutation2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                new HrmReportMutationService(
                        SpringUtils.getBean(SecurityInfoManager.class),
                        SpringUtils.getBean(HRMDocumentDao.class),
                        SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                        SpringUtils.getBean(HRMDocumentToProviderDao.class),
                        SpringUtils.getBean(HRMDocumentCommentDao.class),
                        SpringUtils.getBean(HRMCategoryDao.class),
                        optionalBean(HrmReportSubClassAssignmentRepository.class),
                        optionalBean(DemographicDao.class),
                        optionalBean(ProviderDao.class),
                        optionalBean(HrmProviderRoutingService.class),
                        optionalBean(MrpRoutingService.class),
                        SpringUtils.getBean(PlatformTransactionManager.class)));
    }

    /**
     * Dependency-injection constructor for Spring 7 + Struts 7 and unit tests.
     */
    @Autowired
    public HrmReportMutation2Action(
            SecurityInfoManager securityInfoManager,
            HrmReportMutationService mutationService) {
        this.securityInfoManager = securityInfoManager;
        this.mutationService = mutationService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // Step 1: POST-only gate BEFORE privilege checks or DAO calls (Locale.ROOT safe).
        String httpMethod = request.getMethod();
        if (httpMethod == null || !"POST".equals(httpMethod.toUpperCase(Locale.ROOT))) {
            response.setHeader("Allow", "POST");
            writeJson(response, MutationOutcome.fail(
                    HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed; POST is required."));
            return NONE;
        }

        // Step 2: Enforce _hrm write privilege.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        // Step 3: Dispatch method normalized case-insensitively with Locale.ROOT.
        String rawMethod = request.getParameter("method");
        String normalized = rawMethod == null ? "" : rawMethod.trim().toLowerCase(Locale.ROOT);

        MutationOutcome outcome = switch (normalized) {
            case "makeindependent" -> mutationService.makeIndependent(
                    loggedInInfo, singlePositiveInt(request, "reportId"));
            case "signoff" -> mutationService.signOff(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    singleSignOffFlag(request, "signedOff"));
            case "assignprovider" -> mutationService.assignProvider(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    request.getParameter("providerNo"));
            case "removeprovider" -> mutationService.removeProvider(
                    loggedInInfo, singlePositiveInt(request, "providerMappingId"));
            case "assigndemographic" -> mutationService.assignDemographic(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    singlePositiveInt(request, "demographicNo"));
            case "removedemographic" -> mutationService.removeDemographic(
                    loggedInInfo, singlePositiveInt(request, "reportId"));
            case "makeactivesubclass" -> mutationService.makeActiveSubClass(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    singlePositiveInt(request, "subClassId"));
            case "addcomment" -> mutationService.addComment(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    request.getParameter("comment"));
            case "deletecomment" -> mutationService.deleteComment(
                    loggedInInfo, singlePositiveInt(request, "commentId"));
            case "setdescription" -> mutationService.setDescription(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    request.getParameter("description"),
                    request.getLocale());
            case "updatecategory" -> mutationService.updateCategory(
                    loggedInInfo,
                    singlePositiveInt(request, "reportId"),
                    singlePositiveInt(request, "categoryId"));
            default -> MutationOutcome.fail(
                    HttpServletResponse.SC_BAD_REQUEST, "Unsupported HRM modification method.");
        };

        writeJson(response, outcome);
        return NONE;
    }

    private static Integer singlePositiveInt(HttpServletRequest request, String paramName) {
        String[] values = request.getParameterValues(paramName);
        if (values == null || values.length != 1) {
            return null;
        }
        Integer parsed = HRMReportAccess.number(values[0]);
        return (parsed != null && parsed > 0) ? parsed : null;
    }

    private static Integer singleSignOffFlag(HttpServletRequest request, String paramName) {
        String[] values = request.getParameterValues(paramName);
        if (values == null || values.length != 1 || values[0] == null) {
            return null;
        }
        Integer parsed = HRMReportAccess.number(values[0]);
        return (parsed != null && (parsed == 0 || parsed == 1)) ? parsed : null;
    }

    private static void writeJson(HttpServletResponse response, MutationOutcome outcome) throws IOException {
        response.setStatus(outcome.httpStatus());
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");

        ObjectNode body = OBJECT_MAPPER.createObjectNode();
        body.put("success", outcome.success());
        body.put("message", outcome.message() == null || outcome.message().isBlank()
                ? (outcome.success() ? "Success." : "Request failed.")
                : outcome.message());
        if (outcome.clearedCount() != null) {
            body.put("clearedCount", outcome.clearedCount());
        }
        if (outcome.mrpRouted() != null) {
            body.put("mrpRouted", outcome.mrpRouted());
        }
        if (outcome.providers() != null) {
            ArrayNode providersArray = OBJECT_MAPPER.createArrayNode();
            for (ProviderAssignmentDto p : outcome.providers()) {
                ObjectNode node = OBJECT_MAPPER.createObjectNode();
                if (p.id() != null) {
                    node.put("id", p.id());
                } else {
                    node.putNull("id");
                }
                node.put("name", p.name());
                node.put("signedOff", p.signedOff());
                node.put("signedOffTimestamp", p.signedOffTimestamp());
                providersArray.add(node);
            }
            body.set("providers", providersArray);
        }

        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(body));
        response.getWriter().flush();
    }

    private static <T> T optionalBean(Class<T> beanClass) {
        try {
            return SpringUtils.getBean(beanClass);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
