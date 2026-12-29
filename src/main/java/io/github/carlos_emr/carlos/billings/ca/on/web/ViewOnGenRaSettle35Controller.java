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

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/onGenRAsettle35.jsp}, the I2/35
 * RA settlement popup variant (also settles bills whose I2/35 errors are
 * all Q-codes; marks RA header status = "F").
 *
 * <p>Enforces {@code _billing w} privilege AND POST-only.
 * {@link OnRaSettlementService#settle} runs the mutation; the JSP just
 * emits the close-popup script.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewOnGenRaSettle35Controller extends PageSupport {

    private final OnRaSettlementService settlementService;

    public ViewOnGenRaSettle35Controller(OnRaSettlementService settlementService) {
        this.settlementService = settlementService;
    }
    @PostMapping("/billing/CA/ON/ViewOnGenRAsettle35")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/onGenRAsettle35.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        settlementService.settle(request.getParameter("rano"), OnRaSettlementService.Mode.I2_35_WITH_QCODES);

        return SUCCESS;
    }
}
