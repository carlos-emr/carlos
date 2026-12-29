/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET olis/codes?table=REQUEST|RESULT&query=...}: looks up active test codes by part of their
 * name or code for the filters of the OLIS search page, which can list only the first of them
 * ({@code _lab r} and {@code _olis r}). Reads the loaded code lists only, never patient data.
 *
 * @since 2026-12-24
 */
@PageController
public class SearchOlisCodesController extends PageSupport {

    /** The most codes that one list shows; the code list DAOs answer no more than this. */
    static final int MAX_LISTED_CODES = 200;

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisConfigDao> configDao;
    private final ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService;

    /**
     * Constructs the OLIS code lookup action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param configDao           OlisConfigDao singleton OLIS config DAO
     * @param nomenclatureService OlisNomenclatureLoaderService loaded code lists
     */
    public SearchOlisCodesController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisConfigDao> configDao,
            ObjectProvider<OlisNomenclatureLoaderService> nomenclatureService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.nomenclatureService = Objects.requireNonNull(nomenclatureService, "nomenclatureService");
    }

    /**
     * Answers {@code {"ok":true,"codes":[{"code":...,"name":...}],"shortened":false}}.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing the JSON response fails
     */
    @RequestMapping(path = "/olis/codes", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        OlisPrivileges.requireClinicalAccess(securityInfoManager, loggedInInfo, "r", null);
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        OlisConfig config = featureAvailability.isAvailable() ? configDao.getObject().findSingleton().orElse(null) : null;
        if (config == null || !config.isEnabled()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String query = Objects.requireNonNullElse(request.getParameter("query"), "");
        String table = request.getParameter("table");
        List<Map<String, String>> codes;
        if ("REQUEST".equals(table)) {
            codes = nomenclatureService.getObject().searchRequestCodes(query, MAX_LISTED_CODES).stream()
                    .map(entry -> Map.of("code", entry.getCode(), "name", entry.getName())).toList();
        } else if ("RESULT".equals(table)) {
            codes = nomenclatureService.getObject().searchResultCodes(query, MAX_LISTED_CODES).stream()
                    .map(entry -> Map.of("code", entry.getCode(), "name", entry.getName())).toList();
        } else {
            OlisWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("ok", false, "errorCode", "UNKNOWN_TABLE"));
            return NONE;
        }
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                Map.of("ok", true, "codes", codes, "shortened", codes.size() >= MAX_LISTED_CODES));
        return NONE;
    }
}
