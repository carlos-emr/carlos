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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Deletes an eForm template from the library.
 *
 * <p>Deletion requires eForm library write access via {@link EFormLibraryAccess}.</p>
 *
 * @since 2026-06-15
 */
@PageController
public class DelEFormController extends PageSupport {

    @PostMapping("/eform/delEForm")
    @RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
    // A redirect: a forward would keep the POST, which the library page refuses.
    @Outcome(redirect = "/eform/efmformmanager")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws java.io.IOException {
        String fid = request.getParameter("fid");
        if (StringUtils.isBlank(fid)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing or invalid fid");
            return NONE;
        }
        try {
            Integer.parseInt(fid);
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing or invalid fid");
            return NONE;
        }

        EFormUtil.delEForm(fid);
        return SUCCESS;
    }
}
