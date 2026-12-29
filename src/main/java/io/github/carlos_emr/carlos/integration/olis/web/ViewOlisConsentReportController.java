/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET/POST admin/olis/consentReport}: renders the paginated PHIPA consent-override audit
 * report ({@code /WEB-INF/jsp/admin/olis/consentReport.jsp}, {@code _admin.olis r}).
 *
 * <p>Accepts {@code POST} (in addition to {@code GET}) so patient last-name filters are carried
 * strictly in the POST request body and never appear in URL query strings or proxy access logs.
 * Rejects all other HTTP methods with {@code 405 Method Not Allowed}.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class ViewOlisConsentReportController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 200;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConsentOverrideLogDao> consentOverrideLogDao;
    private final transient DemographicDao demographicDao;

    /**
     * Constructs the OLIS consent override report action.
     *
     * @param securityInfoManager   SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability   OlisFeatureAvailability Ontario-region guard
     * @param consentOverrideLogDao OlisConsentOverrideLogDao consent override audit DAO
     * @param demographicDao        DemographicDao demographic DAO for POST last-name filtering
     */
    public ViewOlisConsentReportController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConsentOverrideLogDao> consentOverrideLogDao,
            DemographicDao demographicDao) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.consentOverrideLogDao = Objects.requireNonNull(consentOverrideLogDao, "consentOverrideLogDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
    }

    /**
     * Loads PHIPA consent-override audit rows (filtering by POSTed last name or demographic ID)
     * and forwards to the report JSP.
     *
     * @return String Struts result
     * @throws IOException if writing an HTTP error fails
     */
    @RequestMapping(path = "/admin/olis/consentReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/olis/consentReport.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "r", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        String method = request.getMethod();
        if (!"GET".equals(method) && !"POST".equals(method)) {
            response.setHeader("Allow", "GET, POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        Integer limitParam = OlisWebReplies.parsePositiveInt(request.getParameter("limit"));
        int limit = limitParam == null ? DEFAULT_PAGE_SIZE : Math.min(limitParam, MAX_PAGE_SIZE);
        Integer demoFilter = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));

        // Patient last name filter is read exclusively from POST bodies so PHI never travels in URLs
        String lastNameFilter = "POST".equals(method) ? trimToNull(request.getParameter("patientLastName")) : null;

        List<OlisConsentOverrideLog> entries;
        if (demoFilter != null) {
            if (lastNameFilter != null) {
                Demographic demo = demographicDao.getDemographicById(demoFilter);
                String needle = lastNameFilter.toLowerCase(Locale.ROOT);
                if (demo != null && demo.getLastName() != null
                        && demo.getLastName().toLowerCase(Locale.ROOT).contains(needle)) {
                    entries = consentOverrideLogDao.getObject().findByDemographicNo(demoFilter, limit);
                } else {
                    entries = List.of();
                }
            } else {
                entries = consentOverrideLogDao.getObject().findByDemographicNo(demoFilter, limit);
            }
        } else if (lastNameFilter != null) {
            String needle = lastNameFilter.toLowerCase(Locale.ROOT);
            List<Demographic> matchedDemos = demographicDao.searchDemographic(lastNameFilter);
            List<Integer> matchedIds = new ArrayList<>();
            if (matchedDemos != null) {
                for (Demographic demo : matchedDemos) {
                    if (demo != null && demo.getDemographicNo() != null && demo.getLastName() != null
                            && demo.getLastName().toLowerCase(Locale.ROOT).contains(needle)) {
                        matchedIds.add(demo.getDemographicNo());
                    }
                }
            }
            entries = matchedIds.isEmpty()
                    ? List.of()
                    : consentOverrideLogDao.getObject().findByDemographicNos(matchedIds, limit);
        } else {
            entries = consentOverrideLogDao.getObject().findRecent(limit);
        }

        // The entry says that the report was read, never the filters: they can be a patient's name.
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_OLIS, "consentReport", null,
                demoFilter != null || lastNameFilter != null ? "consentReport filtered" : "consentReport");
        OlisWebReplies.applySensitiveHeaders(response);
        request.setAttribute("olisConsentRows", entries);
        request.setAttribute("olisLimit", limit);
        request.setAttribute("olisDemoFilter", demoFilter);
        request.setAttribute("olisLastNameFilter", lastNameFilter == null ? "" : lastNameFilter);
        return SUCCESS;
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
