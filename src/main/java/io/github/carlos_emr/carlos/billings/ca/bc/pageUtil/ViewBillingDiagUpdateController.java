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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/BC/billingDigUpdate.jsp}. The JSP performs
 * diagnosticCodeDao.merge() with description from request param whenever {@code update} param is present in a scriptlet. Enforces {@code _billing} w privilege AND
 * POST-only before forwarding to the JSP. GET requests return 405.
 * <p>
 * Class name retains the {@code View...} prefix for consistency with
 * sibling gate actions in the BC billing module; behavior is mutation-gate.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewBillingDiagUpdateController extends PageSupport {

    /**
     * Enforces the gate contract (privilege and POST-only where applicable) and
     * forwards to the JSP configured as the Struts {@code success} result. See the
     * class-level Javadoc for the exact privilege requirement.
     *
     * @return the Struts result string
     * @throws Exception if the underlying Struts framework signals an error
     * @since 2026-04-13
     */
    @PostMapping("/billing/CA/BC/ViewBillingDigUpdate")
    @RequiresPrivilege(value = {"_admin.billing", "_admin"}, level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingDigUpdate.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
