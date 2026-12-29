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
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeUpdateViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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

    private final SecurityInfoManager securityInfoManager;

    private final BillingDiagCodeViewModelAssembler billingDxCodeAssembler;
    private final DiagCodeDescriptionPersister diagCodeDescriptionPersister;

    public BillingDiagUpdateController(SecurityInfoManager securityInfoManager,
                                    BillingDiagCodeViewModelAssembler billingDxCodeAssembler,
                                    DiagCodeDescriptionPersister diagCodeDescriptionPersister) {
        this.securityInfoManager = securityInfoManager;
        this.billingDxCodeAssembler = billingDxCodeAssembler;
        this.diagCodeDescriptionPersister = diagCodeDescriptionPersister;
    }
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/billing/CA/ON/BillingDigUpdate", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingDigUpdate.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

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
