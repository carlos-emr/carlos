/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.prescript.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.FavoritesDao;
import io.github.carlos_emr.carlos.commn.dao.FavoritesPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Favorites;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.RxFavoriteCopyService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 *
 * @author toby
 */
@PageController
public class CopyFavoritesController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private static final Logger logger = MiscUtils.getLogger();
    private final FavoritesPrivilegeDao favoritesPrivilegeDao;
    private final FavoritesDao favoritesDao;
    private final RxFavoriteCopyService rxFavoriteCopyService;

    public CopyFavoritesController(SecurityInfoManager securityInfoManager, FavoritesPrivilegeDao favoritesPrivilegeDao,
            FavoritesDao favoritesDao, RxFavoriteCopyService rxFavoriteCopyService) {
        this.securityInfoManager = securityInfoManager;
        this.favoritesPrivilegeDao = favoritesPrivilegeDao;
        this.favoritesDao = favoritesDao;
        this.rxFavoriteCopyService = rxFavoriteCopyService;
    }
    
    @RequestMapping(path = {"/carlosrx/copyFavorite", "/carlosrx/copyFavorite2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/CopyFavorites2.jsp")
    public String copyFavorite(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/copyFavorite", "/rx/copyFavorite2"}, method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/CopyFavorites2.jsp")
    public String rxCopyFavorite(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        request.setAttribute("providerNo", providerNo);
        String method = request.getParameter("dispatch");
        // Targeted conditional guard from Copilot's PR #2478: the sharing editor remains
        // readable by GET, but changing sharing permissions or copying favourites requires POST.
        if (("update".equals(method) || "copy".equals(method))
                && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!validDestination(request, response, providerNo)) return NONE;
        if ("update".equals(method)) return update(request, response);
        if ("copy".equals(method)) return copy(request, response);
        return refresh(request, response);
    }

    /** Legacy hidden destinations may only identify the authenticated provider. */
    private boolean validDestination(HttpServletRequest request, HttpServletResponse response,
            String providerNo) throws IOException {
        for (String name : List.of("providerNo", "userProviderNo")) {
            String[] submitted = request.getParameterValues(name);
            if (submitted == null) continue;
            for (String target : submitted) {
                if (!providerNo.equals(target)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return false;
                }
            }
        }
        return true;
    }

    public String update(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String share = request.getParameter("rb_share");
        if (!"0".equals(share) && !"1".equals(share)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        try {
            favoritesPrivilegeDao.setFavoritesPrivilege(currentProvider(request), "1".equals(share), false);
        } catch (RuntimeException e) {
            return failedOperation(response, e, "Favorite sharing was not confirmed. Reload before retrying.");
        }
        request.setAttribute("favoriteSharingUpdated", Boolean.TRUE);
        return refresh(request, response);
    }

    /** Loads only the public source selected for this request, or the caller's own favourites. */
    public String refresh(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String source = requestedSource(request);
        try {
            if (!source.isEmpty() && !mayReadSource(request, response, source)) return NONE;
            request.setAttribute("copyProviderNo", source);
            request.setAttribute("copyFavorites", source.isEmpty() ? List.of() : favoritesDao.findByProviderNo(source));
            request.setAttribute("sharedProviders", favoritesPrivilegeDao.getProviders());
            var ownPrivilege = favoritesPrivilegeDao.findByProviderNo(currentProvider(request));
            request.setAttribute("shareFavorites", ownPrivilege != null && ownPrivilege.isOpenToPublic());
            return SUCCESS;
        } catch (RuntimeException e) {
            if (request.getAttribute("copiedFavoritesCount") != null) {
                return failedOperation(response,
                        e, "Favorites were copied, but the page could not be loaded. Review your favorites before copying again.");
            }
            if (Boolean.TRUE.equals(request.getAttribute("favoriteSharingUpdated"))) {
                return failedOperation(response,
                        e, "Favorite sharing was saved, but the page could not be loaded. Reload to review the saved preference.");
            }
            return failedOperation(response, e, "Favorites could not be loaded. Reload before retrying.");
        }
    }

    private String currentProvider(HttpServletRequest request) {
        return (String) request.getAttribute("providerNo");
    }

    private String requestedSource(HttpServletRequest request) {
        String source = request.getParameter("ddl_provider");
        return source == null ? "" : source.trim();
    }

    private boolean mayReadSource(HttpServletRequest request, HttpServletResponse response,
            String source) throws IOException {
        if (source.equals(currentProvider(request))) return true;
        var privilege = favoritesPrivilegeDao.findByProviderNo(source);
        if (privilege == null || !privilege.isOpenToPublic()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        return true;
    }

    // FindSecBugs BEAN_PROPERTY_INJECTION: fixed JavaBean descriptors between authorised model types.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Copies fixed JavaBean properties from an ownership-checked favourite")
    public String copy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String source = requestedSource(request);
        if (source.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        List<Favorites> selected = new ArrayList<>();
        try {
            if (!mayReadSource(request, response, source)) return NONE;
            String rawCount = request.getParameter("countFavorites");
            int count = rawCount != null && rawCount.matches("[0-9]{1,5}")
                    ? Integer.parseInt(rawCount) : -1;
            if (count < 0 || count > 10_000) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            java.util.Set<Integer> ids = new java.util.LinkedHashSet<>();
            for (int i = 0; i < count; i++) {
                if (request.getParameter("selected" + i) == null) continue;
                int id;
                try {
                    id = Integer.parseInt(request.getParameter("fldFavoriteId" + i));
                } catch (NumberFormatException e) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                if (id <= 0) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                ids.add(id);
            }
            if (ids.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            // Validate the complete batch before any write: a later private/missing favourite
            // must not leave the earlier rows copied or disclose another provider's templates.
            for (Integer id : ids) {
                Favorites favorite = favoritesDao.find(id);
                if (favorite == null) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return NONE;
                }
                if (!source.equals(favorite.getProviderNo())) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return NONE;
                }
                selected.add(favorite);
            }
        } catch (RuntimeException e) {
            return failedOperation(response, e, "Favorites could not be validated. Nothing was copied.");
        }
        try {
            rxFavoriteCopyService.copy(source, currentProvider(request), selected);
        } catch (SecurityException denied) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        } catch (RuntimeException e) {
            return failedOperation(response,
                    e, "Favorite copy could not be confirmed. Review your favorites before retrying.");
        }
        request.setAttribute("copiedFavoritesCount", selected.size());
        return refresh(request, response);
    }

    private String failedOperation(HttpServletResponse response,
            RuntimeException failure, String message) throws IOException {
        logger.error("Favorite operation failed ({})", failure.getClass().getSimpleName());
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, message);
        return NONE;
    }
}
