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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.Hashtable;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * What the session keeps for the prescriber while the prescribing pages are used. CARLOS Rx has a session of its own
 * for these values ({@code CarlosRxSession}).
 *
 * @since 2026-12-31
 */
@Controller
@ResponseStatus(HttpStatus.NO_CONTENT)
public class PrescriberSettingController {

    private final UserPropertyDAO userPropertyDao;

    PrescriberSettingController(UserPropertyDAO userPropertyDao) {
        this.userPropertyDao = userPropertyDao;
    }

    /** The prescribing page asks for it when it opens: the size of the paper on which the prescriber prints. */
    @PostMapping({"/rx/GetRxPageSizeInfo", "/carlosrx/GetRxPageSizeInfo"})
    @RequiresPrivilege("_rx")
    public void loadPageSize(LoggedInInfo user, HttpServletRequest request) {
        UserProperty size = userPropertyDao.getProp(user.getLoggedInProviderNo(), UserProperty.RX_PAGE_SIZE);
        request.getSession().setAttribute("rxPageSize", size == null ? null : size.getValue());
    }

    /** The address of the clinic that the prescriber chose by hand for a print is offered for the next ones. */
    @PostMapping({"/rx/ViewSetDefaultAddr", "/carlosrx/ViewSetDefaultAddr"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public void rememberAddress(@RequestParam(name = "addr", required = false) String address,
            HttpServletRequest request) {
        // nosemgrep: tainted-session-from-http-request -- an index into the list of addresses, compared and encoded by the page
        request.getSession().setAttribute("RX_ADDR", address);
    }

    /** Without a list nothing is hidden any more. */
    @PostMapping({"/rx/ViewUpdateHiddenResources", "/carlosrx/ViewUpdateHiddenResources"})
    @RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
    public void showAllResources(@RequestParam(required = false) String hiddenResources, HttpServletRequest request) {
        if (StringUtils.isEmpty(hiddenResources)) {
            request.getSession().setAttribute("hideResources", new Hashtable<>());
        }
    }
}
