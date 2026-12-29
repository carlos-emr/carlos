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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for deleting a private billing service code. Replaces the
 * scriptlet previously in {@code billing/CA/BC/deletePrivateCode.jsp}.
 * <p>
 * The JSP was reachable at the public path with only a taglib privilege check.
 * This action enforces POST-only AND {@code _admin.billing} or {@code _admin}
 * write privilege (OR, matching the legacy taglib {@code
 * objectName="_admin.billing,_admin"}) before invoking
 * {@link BillingCodeData#deleteBillingCode(String)}, then redirects to the
 * private code admin page via the Struts {@code success} result.
 *
 * @since 2026-04-13
 */
@PageController
public final class DeletePrivateCodeController extends PageSupport {

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @PostMapping("/billing/CA/BC/DeletePrivateCode")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    @Outcome(redirect = "/billing/CA/BC/ViewBillingPrivateCodeAdjust")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String serviceCode = request.getParameter("code");
        if (serviceCode == null || serviceCode.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "code is required");
            return NONE;
        }

        final String normalizedServiceCode = serviceCode.trim();
        final int billingServiceId;
        try {
            billingServiceId = Integer.parseInt(normalizedServiceCode);
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "code must be numeric");
            return NONE;
        }

        new BillingCodeData().deleteBillingCode(billingServiceId);

        return SUCCESS;
    }
}
