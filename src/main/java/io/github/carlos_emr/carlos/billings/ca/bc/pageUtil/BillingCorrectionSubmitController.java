/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2Action for BC billing correction submission.
 * Archives old billing content, soft-deletes old billing details, updates the
 * billing header, and inserts corrected service line items.
 *
 * <p>Notable difference from the ON version: total is stored directly without
 * {@code movePointLeft(2)}.
 *
 * <p>Applies exactly the correction its review page shows (issue #7114): the page posts the
 * correction's {@link BcCorrectionStaging} key and a {@link FormSubmissionGuard} token bound to it.
 * The correction is refused, and nothing written, when it was sent by anything but POST, when its
 * key names no staged correction (another window's correction is never taken in its place), or
 * when the invoice changed after the correction was started. A repeat of a submitted review (a
 * double click, Back and Submit again) writes nothing and ends on the success page.
 *
 * <p>Migrated from {@code billing/CA/BC/billingCorrectionSubmit.jsp}.
 *
 * @since 2026
 */
@PageController
public final class BillingCorrectionSubmitController extends PageSupport {

    /** Request attribute telling the result page that the correction was no longer staged. */
    static final String EXPIRED_ATTRIBUTE = "correctionExpired";

    /** Request attribute telling the result page that the invoice changed after the correction started. */
    static final String STALE_ATTRIBUTE = "correctionStale";

    private final SecurityInfoManager securityInfoManager;
    private final BillingCorrectionSubmitService submitService;

    public BillingCorrectionSubmitController(SecurityInfoManager securityInfoManager,
            BillingCorrectionSubmitService submitService) {
        this.securityInfoManager = securityInfoManager;
        this.submitService = submitService;
    }

    @RequestMapping(path = "/billing/CA/BC/BillingCorrectionSubmit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/BC/billingCorrectionSubmit.jsp")
    @Outcome(name = "error", view = "/WEB-INF/jsp/billing/CA/BC/billingCorrectionSubmit.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        // Before anything else: a GET or HEAD (a link, a prefetch, a cross-site image) must not
        // apply a staged correction.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }

        String key = request.getParameter(BcCorrectionStaging.KEY_PARAMETER);
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), FormSubmissionGuard.Scope.BILLING_BC_CORRECTION,
                key, FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case PROCEED -> { }
            // The first submit of this review applied it; end as that one did.
            case ALREADY_SAVED -> {
                return SUCCESS;
            }
            // Every review page issues a token, so a post without one came from no review page.
            case ABSENT -> {
                return FormSubmissionGuard.refuse(request, response, FormSubmissionGuard.Verdict.STALE);
            }
            default -> {
                return FormSubmissionGuard.refuse(request, response, attempt.verdict());
            }
        }

        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            BcCorrectionStaging.StagedCorrection correction = BcCorrectionStaging.find(request);
            if (correction == null) {
                MiscUtils.getLogger().warn("BC billing correction submitted with no staged correction");
                request.setAttribute(EXPIRED_ATTRIBUTE, Boolean.TRUE);
                request.setAttribute("correctionError", Boolean.TRUE);
                return ERROR;
            }
            try {
                submitService.submit(loggedInInfo.getLoggedInProviderNo(), correction.data(), correction.billing(),
                        correction.rowState(), claim);
            } catch (BillingCorrectionSubmitService.StaleCorrectionException e) {
                // Rolled back; this correction can never apply, so it is dropped.
                MiscUtils.getLogger().warn("BC billing correction refused: the invoice changed after the correction was started");
                BcCorrectionStaging.remove(request);
                request.setAttribute(STALE_ATTRIBUTE, Boolean.TRUE);
                request.setAttribute("correctionError", Boolean.TRUE);
                return ERROR;
            } catch (ArrayIndexOutOfBoundsException e) {
                MiscUtils.getLogger().warn("ArrayIndexOutOfBoundsException during BC billing correction submit", e);
                request.setAttribute("correctionError", Boolean.TRUE);
                return ERROR;
            } catch (NumberFormatException e) {
                MiscUtils.getLogger().warn("Invalid billing number format during BC billing correction submit", e);
                request.setAttribute("correctionError", Boolean.TRUE);
                return ERROR;
            }
            claim.saved(correction.data().getBilling_no());
            BcCorrectionStaging.remove(request);
        }

        return SUCCESS;
    }
}
