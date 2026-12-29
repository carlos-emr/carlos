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


package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxDeleteFavoriteController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public RxDeleteFavoriteController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    @RequestMapping(path = {"/carlosrx/deleteFavorite2", "/carlosrx/deleteFavorite"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/EditFavorites2.jsp")
    public String deleteFavorite2(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/deleteFavorite2", "/rx/deleteFavorite"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/EditFavorites2.jsp")
    public String rxDeleteFavorite2(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Deletes a favourite of the logged-in provider. POST-only (405 otherwise), needs global
     * {@code _rx} update, and refuses a malformed id (400), a missing favourite (404) or another
     * provider's (403) before deleting (#3908).
     *
     * @return {@code success}, or {@code NONE} after an error response
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "u", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        RxPrescriptionData.Favorite favorite = RxFavoriteAccess.loadOwned(request, response, this.getFavoriteId());
        if (favorite == null) {
            return NONE;
        }
        new RxPrescriptionData().deleteFavorite(favorite.getFavoriteId());

        return SUCCESS;
    }

    @FormField
    private String favoriteId = null;

    public String getFavoriteId() {
        return (this.favoriteId);
    }

    public void setFavoriteId(String favoriteId) {
        this.favoriteId = favoriteId;
    }
}
