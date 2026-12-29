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

import io.github.carlos_emr.carlos.app.mvc.access.SignedInUser;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnReviewViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code billing/CA/ON/billingONReview.jsp}. The JSP
 * historically performed a {@code dxresearchDao.save(dx)} side-effect inside
 * its top scriptlet when {@code addToPatientDx=yes} was posted; that write is
 * now done by {@link BillingOnReviewDiagPersister}, which this action invokes
 * <em>before</em> assembling the view model so audit failures (non-numeric
 * demoNo, DAO outage) propagate through the standard error path rather than
 * rendering a misleadingly successful review page. The JSP remains a
 * presentation layer over the resulting view model.
 *
 * <p>Enforces {@code _billing} w privilege AND POST-only before forwarding to
 * the JSP. GET requests return 405 with {@code Allow: POST}. The class name
 * retains the {@code View...} prefix for consistency with sibling gate actions
 * in this migration, even though the behavior is mutation-gate.</p>
 * @since 2026-04-13
 */
@PageController
public class ViewBillingOnReviewController extends PageSupport {
    private final BillingOnReviewDiagPersister dxPersister;
    private final BillingOnReviewViewModelAssembler assembler;

    private BillingOnReviewViewModel reviewModel;

    public ViewBillingOnReviewController(BillingOnReviewDiagPersister dxPersister,
                               BillingOnReviewViewModelAssembler assembler) {
        this.dxPersister = dxPersister;
        this.assembler = assembler;
    }

    @PostMapping("/billing/CA/ON/ViewBillingONReview")
    @RequiresPrivilege(value = "_billing", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingONReview.jsp")
    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = SignedInUser.require(request);

        // The optional addToPatientDx persist needs a real provider id so the
        // dxresearch row has a valid audit-trail attribution. Refuse the
        // request before the persister runs if we can't attach to a provider.
        String userNo = loggedInInfo.getLoggedInProviderNo();
        // Run the optional clinical write FIRST so any failure (audit gap on
        // non-numeric demoNo, DAO outage) propagates through the action's
        // standard error path rather than producing a misleadingly successful
        // review render with the patient unchanged in the registry.
        dxPersister.persistIfRequested(request, userNo);
        this.reviewModel = assembler.assemble(request, loggedInInfo);
        request.setAttribute("reviewModel", this.reviewModel);
        // Each rendering of the review saves one claim (issue #4225): BillingOnSaveController claims
        // this token, so a repeated Save of this page cannot write a second bill for the patient.
        request.setAttribute("formSubmissionToken", FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.BILLING_ON_SAVE, request.getParameter("demographic_no")));

        return SUCCESS;
    }

    public BillingOnReviewViewModel getReviewModel() {
        return reviewModel;
    }
}
