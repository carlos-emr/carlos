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
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET olis/search}: renders the clinician OLIS Patient Lab Search page
 * ({@code /WEB-INF/jsp/olis/search.jsp}) with patient context, bounded nomenclature filter
 * options, and pinned {@link PcoiFramePolicyResolver} CSP {@code frame-src} headers.
 *
 * <p>Requires {@code _lab r}, Ontario region ({@code billregion=ON}), and OLIS enabled.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class ViewOlisSearchController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final transient DemographicDao demographicDao;
    private final ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService;
    private final ObjectProvider<PcoiFramePolicyResolver> framePolicyResolver;

    /**
     * Constructs the OLIS search page action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS configuration DAO
     * @param demographicDao      DemographicDao patient chart DAO
     * @param nomenclatureService OlisNomenclatureLoaderService nomenclature lookup service
     * @param framePolicyResolver PcoiFramePolicyResolver CSP frame-src policy resolver
     */
    public ViewOlisSearchController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            DemographicDao demographicDao,
            ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService,
            @Qualifier("pcoiFramePolicyResolver") ObjectProvider<PcoiFramePolicyResolver> framePolicyResolver) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.nomenclatureService = Objects.requireNonNull(nomenclatureService, "nomenclatureService");
        this.framePolicyResolver = Objects.requireNonNull(framePolicyResolver, "framePolicyResolver");
    }

    /**
     * Validates privilege, HTTP GET method, Ontario + enabled status, emits CSP headers, and
     * prepares the search view model.
     *
     * @return String Struts result ({@link #SUCCESS} or {@link #NONE})
     * @throws IOException if writing an HTTP error fails
     */
    @RequestMapping(path = "/olis/search", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/olis/search.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicNo = OlisWebReplies.parsePositiveInt(request.getParameter("demographicNo"));
        String demoParam = demographicNo == null ? null : String.valueOf(demographicNo);
        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", demographicNo);
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisConfig config = configDao.getObject().findSingleton().orElse(null);
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        Demographic patient = null;
        if (demographicNo != null) {
            patient = demographicDao.getDemographicById(demographicNo);
        }

        List<String> frameOrigins = framePolicyResolver.getObject().frameOrigins();
        OlisWebReplies.applySensitiveHeaders(response);
        OlisWebReplies.applyPagePolicy(request, response, frameOrigins);

        boolean canImport = securityInfoManager.hasPrivilege(
                loggedInInfo, OlisPrivileges.LAB, "w", demoParam);
        List<OlisRequestNomenclature> requestCodes =
                nomenclatureService.getObject().searchRequestCodes("", SearchOlisCodesController.MAX_LISTED_CODES);
        List<OlisResultNomenclature> resultCodes =
                nomenclatureService.getObject().searchResultCodes("", SearchOlisCodesController.MAX_LISTED_CODES);

        request.setAttribute("olisFhirEnabled", config.isFhirEnabled());
        request.setAttribute("olisHl7SoapEnabled",
                featureAvailability.isHl7TransportOffered() && config.isHl7SoapEnabled());
        request.setAttribute("olisPatient", patient);
        request.setAttribute("olisPatientBirthDate", formatIsoBirthDate(patient));
        request.setAttribute("olisDemographicNo", demographicNo);
        request.setAttribute("olisCanImport", canImport);
        request.setAttribute("olisRequestCodes", requestCodes);
        request.setAttribute("olisResultCodes", resultCodes);
        request.setAttribute("olisRequestCodesShortened",
                requestCodes.size() >= SearchOlisCodesController.MAX_LISTED_CODES);
        request.setAttribute("olisResultCodesShortened",
                resultCodes.size() >= SearchOlisCodesController.MAX_LISTED_CODES);
        request.setAttribute("olisFrameOrigins", frameOrigins);
        return SUCCESS;
    }

    private static String formatIsoBirthDate(Demographic patient) {
        if (patient == null || patient.getYearOfBirth() == null
                || patient.getMonthOfBirth() == null || patient.getDateOfBirth() == null) {
            return "";
        }
        String year = patient.getYearOfBirth().trim();
        String month = patient.getMonthOfBirth().trim();
        String day = patient.getDateOfBirth().trim();
        if (year.length() != 4 || month.isEmpty() || day.isEmpty()) {
            return "";
        }
        String paddedMonth = month.length() == 1 ? "0" + month : month;
        String paddedDay = day.length() == 1 ? "0" + day : day;
        return year + "-" + paddedMonth + "-" + paddedDay;
    }
}
