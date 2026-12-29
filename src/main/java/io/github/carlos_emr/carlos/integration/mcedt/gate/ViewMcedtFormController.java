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
 */
package io.github.carlos_emr.carlos.integration.mcedt.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only view gate for MCEDT form JSPs that previously rendered by direct
 * JSP URL (e.g. {@code updateUpload.jsp}, {@code mailbox/addUpload.jsp}) but
 * now live under {@code /WEB-INF/jsp/}. Enforces the shared MCEDT privilege
 * check before the container forwards to the JSP result.
 *
 * @since 2026-03-20
 */
@PageController
public final class ViewMcedtFormController extends PageSupport {

    @RequestMapping(path = "/mcedt/openUpdateUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/updateUpload.jsp")
    public String openUpdateUpload() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/mcedt/openAddUploadMailbox", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/mcedt/mailbox/addUpload.jsp")
    public String openAddUploadMailbox() throws Exception {
        return execute();
    }

    /**
     * Execute the privilege check and return success to forward to the JSP.
     *
     * @return String SUCCESS when the request is authorized
     * @throws Exception if the action fails during execution
     */
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        McedtSecurity.requireRead(request);
        return SUCCESS;
    }
}
