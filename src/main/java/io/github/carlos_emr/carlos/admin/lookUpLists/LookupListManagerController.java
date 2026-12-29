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

package io.github.carlos_emr.carlos.admin.lookUpLists;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class LookupListManagerController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private final LookupListManager lookupListManager;


    public LookupListManagerController(SecurityInfoManager securityInfoManager, LookupListManager lookupListManager) {
        super();
        this.securityInfoManager = securityInfoManager;
        this.lookupListManager = lookupListManager;
    }

    @RequestMapping(path = "/lookupListManagerAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/lookUpLists/index.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        String method = request.getParameter("method");
        if ("manage".equals(method)) {
            return manage(request);
        } else if ("order".equals(method)) {
            return order(request, response);
        } else if ("add".equals(method)) {
            return add(request, response);
        } else if ("remove".equals(method)) {
            return remove(request, response);
        }
        return manageSingle(request);
    }

    @SuppressWarnings("unused")
    public String manageSingle(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String listName = request.getParameter("listName");
        if (listName != null && !listName.isEmpty()) {
            request.setAttribute("lookupListSingle", lookupListManager.findLookupListByName(loggedInInfo, listName));
        }

        return SUCCESS;
    }

    @SuppressWarnings("unused")
    public String manage(HttpServletRequest request) {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        request.setAttribute("lookupLists", lookupListManager.findAllActiveLookupLists(loggedInInfo));

        return SUCCESS;
    }

    @SuppressWarnings("unused")
    public String order(HttpServletRequest request, HttpServletResponse response) {
        if (rejectNonPost(request, response)) return NONE;

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String lookupListItemId = request.getParameter("lookupListItemId");
        String lookupListItemDisplayOrder = request.getParameter("lookupListItemDisplayOrder");

        if (lookupListItemId != null && !lookupListItemId.isEmpty() &&
                lookupListItemDisplayOrder != null && !lookupListItemDisplayOrder.isEmpty()) {

            lookupListManager.updateLookupListItemDisplayOrder(loggedInInfo, Integer.parseInt(lookupListItemId),
                    Integer.parseInt(lookupListItemDisplayOrder));

        }

        return SUCCESS;
    }

    @SuppressWarnings("unused")
    public String add(HttpServletRequest request, HttpServletResponse response) {
        if (rejectNonPost(request, response)) return NONE;

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String lookupListItemLabel = request.getParameter("lookupListItemLabel");
        String lookupListId = request.getParameter("lookupListId");
        String user = (String) request.getSession().getAttribute("user");
        LookupListItem lookupListItem;
        int lookupListIdInteger;
        List<LookupListItem> lookupListItems;

        if (user == null) {
            user = "";
        }

        if (lookupListItemLabel != null && !lookupListItemLabel.isEmpty() &&
                lookupListId != null && !lookupListId.isEmpty()) {

            lookupListIdInteger = Integer.parseInt(lookupListId);
            lookupListItems = lookupListManager.findLookupListItemsByLookupListId(loggedInInfo, lookupListIdInteger);
            lookupListItem = new LookupListItem();
            lookupListItem.setActive(true);
            lookupListItem.setCreatedBy(user);

            lookupListItem.setDisplayOrder(1);

            if (!lookupListItems.isEmpty()) {
                lookupListItem.setDisplayOrder(lookupListItems.get(lookupListItems.size() - 1).getDisplayOrder() + 1);
            }

            lookupListItem.setLabel(lookupListItemLabel);
            lookupListItem.setLookupListId(lookupListIdInteger);
            lookupListItem.setValue(UUID.randomUUID().toString());

            lookupListManager.addLookupListItem(loggedInInfo, lookupListItem);
        }

        request.setAttribute("lookupLists", lookupListManager.findAllActiveLookupLists(loggedInInfo));

        return SUCCESS;
    }

    @SuppressWarnings("unused")
    public String remove(HttpServletRequest request, HttpServletResponse response) {
        if (rejectNonPost(request, response)) return NONE;

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String lookupListItemId = request.getParameter("lookupListItemId");
        int id = 0;

        if (lookupListItemId != null && !lookupListItemId.isEmpty()) {
            id = Integer.parseInt(lookupListItemId);
        }

        if (id > 0) {
            lookupListManager.removeLookupListItem(loggedInInfo, id);
        }

        request.setAttribute("lookupLists", lookupListManager.findAllActiveLookupLists(loggedInInfo));

        return SUCCESS;
    }

    private boolean rejectNonPost(HttpServletRequest request, HttpServletResponse response) {
        if ("POST".equals(request.getMethod())) return false;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return true;
    }
}
