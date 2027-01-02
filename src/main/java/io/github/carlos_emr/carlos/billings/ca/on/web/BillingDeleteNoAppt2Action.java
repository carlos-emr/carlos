/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Struts 2Action for Ontario billing deletion by billing number without appointment
 * (Billing History ▸ Unbill). Soft-deletes a billing record by setting its status to 'D'.
 *
 * <p>Whether a claim may still be unbilled is decided from the status <em>stored</em> on the
 * claim, never from the request: a claim that is billed (B) or settled (S) is refused with the
 * {@code cannotDelete} result. The history lists claims in both billing modes. Its invoice
 * number is never an id in the legacy billing table (issue #7950).</p>
 *
 * <p>Migrated from {@code billing/CA/ON/billingDeleteNoAppt.jsp}.
 *
 * @since 2026-04-08
 */
public class BillingDeleteNoAppt2Action extends ActionSupport {

    /** Struts result name, and the request attribute the cannot-delete JSP tests, for a refused unbill. */
    private static final String CANNOT_DELETE = "cannotDelete";

    private final SecurityInfoManager securityInfoManager;
    private final BillingCorrectionRecordService correctionPrep;

    public BillingDeleteNoAppt2Action(SecurityInfoManager securityInfoManager,
                                      BillingCorrectionRecordService correctionPrep) {
        this.securityInfoManager = securityInfoManager;
        this.correctionPrep = correctionPrep;
    }

    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        return new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class)).execute(
                tx -> unbillNamedClaim(request, request.getParameter("billing_no"),
                        loggedInInfo, securityInfoManager, correctionPrep));
    }

    /** Both history and replacement name a claim for the patient on the form. */
    static String unbillNamedClaim(HttpServletRequest request, String claimNo, LoggedInInfo loggedInInfo,
                                    SecurityInfoManager security, BillingCorrectionRecordService corrections) {
        int headerId;
        int demographicNo;
        try {
            headerId = Integer.parseInt(claimNo);
            demographicNo = Integer.parseInt(request.getParameter("demographic_no"));
        } catch (NumberFormatException _) {
            MiscUtils.getLogger().warn("Missing or invalid Ontario claim or patient number");
            return ERROR;
        }
        if (headerId <= 0 || demographicNo <= 0) {
            return ERROR;
        }

        PatientRecordAccess.require(security, loggedInInfo, String.valueOf(demographicNo), "_billing", "w");
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        var header = SpringUtils.getBean(BillingONCHeader1Dao.class).findForUpdate(headerId);
        if (header == null) return ERROR;
        SpringUtils.getBean(BillingCorrectionAccessService.class)
                .require(loggedInInfo, header, header.getProviderNo(), header.getClinic());
        return switch (corrections.unbillClaimOfPatient(headerId, demographicNo, providerNo)) {
            case DELETED, ALREADY_DELETED -> SUCCESS;
            case REFUSED_BILLED_OR_SETTLED -> {
                request.setAttribute(CANNOT_DELETE, Boolean.TRUE);
                yield CANNOT_DELETE;
            }
            case NOT_FOUND -> ERROR;
        };
    }
}
