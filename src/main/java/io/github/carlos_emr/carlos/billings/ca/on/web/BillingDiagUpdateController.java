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
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeUpdateViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/billingDigUpdate.jsp}, the
 * diagnostic-code description-update popup.
 *
 * <p>Enforces {@code _billing w} privilege AND POST-only. The
 * {@link DiagCodeDescriptionPersister} performs the
 * {@code DiagnosticCodeDao.merge} mutation before the assembler builds the
 * success/error banner model.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class BillingDiagUpdateController extends PageSupport {

    /** Request parameter prefix for the edited description: {@code desc_<dxCode>}. */
    static final String DESCRIPTION_PARAM_PREFIX = "desc_";

    private final BillingDiagCodeViewModelAssembler billingDxCodeAssembler;
    private final DiagCodeDescriptionPersister diagCodeDescriptionPersister;

    public BillingDiagUpdateController(BillingDiagCodeViewModelAssembler billingDxCodeAssembler,
                                    DiagCodeDescriptionPersister diagCodeDescriptionPersister) {
        this.billingDxCodeAssembler = billingDxCodeAssembler;
        this.diagCodeDescriptionPersister = diagCodeDescriptionPersister;
    }
    @PostMapping("/billing/CA/ON/BillingDigUpdate")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingDigUpdate.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        // The code is read from the "Update <code>" submit value the same way
        // the persister reads it, so both name the same row (four-character
        // codes included). The new description is the input named desc_<code>.
        // The search page used to name it with the bare code, which broke
        // CSRFGuard's client-side token injection (issue #4130); the bare name
        // is still accepted so a page rendered before an upgrade works.
        String submitValue = request.getParameter("update");
        String code = DiagCodeDescriptionPersister.codeFromSubmitValue(submitValue);
        if (code == null) {
            code = "";
        }
        String newDescription = request.getParameter(DESCRIPTION_PARAM_PREFIX + code);
        if (newDescription == null) {
            newDescription = request.getParameter(code);
        }

        boolean updated = diagCodeDescriptionPersister.updateDescription(submitValue, newDescription);
        BillingDiagCodeUpdateViewModel model = billingDxCodeAssembler.assembleUpdate(!updated);
        request.setAttribute("digUpdateModel", model);

        return SUCCESS;
    }
}
