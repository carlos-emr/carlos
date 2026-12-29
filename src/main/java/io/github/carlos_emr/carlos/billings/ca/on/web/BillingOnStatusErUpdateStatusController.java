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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * AJAX endpoint for the MOH error-report status toggle on
 * {@code billingONStatus.jsp}. Replaces the former
 * {@code billingONStatusERUpdateStatus.jsp} controller-in-a-JSP.
 *
 * <p>POST-only. Reads {@code id} and {@code val} request parameters,
 * delegates to {@link BillingOnErrorReportService#updateErrorReportStatus},
 * and writes {@code checked} or {@code uncheck} as plain text — matching
 * the contract callers already parse against.</p>
 *
 * @since 2026-04-26
 */
@PageController
public class BillingOnStatusErUpdateStatusController extends PageSupport {

    private final BillingOnErrorReportService errorReportService;

    public BillingOnStatusErUpdateStatusController(BillingOnErrorReportService errorReportService) {
        this.errorReportService = errorReportService;
    }

    @PostMapping("/billing/CA/ON/BillingONStatusERUpdateStatus")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        String id = request.getParameter("id");
        String val = request.getParameter("val");
        if (id == null || id.isEmpty() || val == null || val.isEmpty()) {
            try {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                                   "id and val parameters are required");
            } catch (IOException ignore) {
                // Container is shutting down or response already committed.
            }
            return NONE;
        }

        boolean updated = errorReportService.updateErrorReportStatus(id, val);
        if (!updated) {
            try {
                response.sendError(HttpServletResponse.SC_NOT_FOUND,
                                   "error-report record not found");
            } catch (IOException ignore) {
                // Container is shutting down or response already committed.
            }
            return NONE;
        }

        response.setContentType("text/plain");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().print("Y".equals(val) ? "checked" : "uncheck");
        } catch (IOException e) {
            MiscUtils.getLogger().warn("Failed to write status response", e);
        }

        return NONE;
    }
}
