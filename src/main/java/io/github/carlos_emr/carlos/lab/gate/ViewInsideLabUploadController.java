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
package io.github.carlos_emr.carlos.lab.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.GetMapping;

/**
 * View gate for {@code lab/CA/ALL/testUploader.jsp} (the HL7 Lab Upload
 * page). Enforces {@code _lab w} privilege and forwards to the JSP on
 * GET/HEAD.
 *
 * <p>Separates the page-display path from the multipart upload submit
 * path handled by {@link io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController}
 * at {@code lab/CA/ALL/insideLabUpload}. Routing plain page loads through
 * the upload action caused intermittent failures because every GET fell
 * through that action's "no files uploaded" branch and was forwarded as
 * an INPUT result of a multipart-stack action — same separation pattern
 * applied for the Create Lab page in PR #2037 (issue #2008).
 *
 * @since 2026-05-03
 */
@PageController
public final class ViewInsideLabUploadController extends PageSupport {

    /**
     * Enforces the HL7 lab upload view gate and forwards to the configured
     * success result.
     *
     * @return {@link #SUCCESS} when the caller is authenticated and has
     *         {@code _lab w}; {@link #NONE} after setting {@code 405} when
     *         the request is not GET/HEAD
     * @throws Exception when action processing fails
     */
    @GetMapping("/lab/CA/ALL/ViewInsideLabUpload")
    @RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
