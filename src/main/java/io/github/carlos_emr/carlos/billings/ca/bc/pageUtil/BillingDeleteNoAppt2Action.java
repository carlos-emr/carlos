/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingStatus;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.billings.ca.on.web.BillingRequestGuards;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import java.util.List;

/**
 * Struts 2Action for BC billing deletion by billing number (no appointment).
 * Soft-deletes both the billing record and the associated Teleplan Billingmaster record.
 *
 * <p>Whether a claim may still be deleted is decided from the statuses <em>stored</em> on the
 * claim and on each of its Teleplan lines, never from the request: a claim that is submitted to
 * MSP (B) or settled (S) is refused with the {@code cannotDelete} result. The flu billing report
 * posts the claim's status as {@code billCode}, and OSCAR 19 refused only when that posted value
 * began with B, so a hand-built POST, or a stale page, could delete a submitted or settled claim
 * (#6880). This action ignores {@code billCode}, as its Ontario twin does (#4538).</p>
 *
 * <p>Migrated from {@code billing/CA/BC/billingDeleteNoAppt.jsp}.
 *
 * @since 2026
 */
public final class BillingDeleteNoAppt2Action extends ActionSupport {

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private BillingDao billingDao = SpringUtils.getBean(BillingDao.class);
    private BillingmasterDAO billingMasterDao = SpringUtils.getBean(BillingmasterDAO.class);

    @Override
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        // The delete is a write: like its Ontario twin, it takes only the form post its pages send.
        if (!BillingRequestGuards.requirePost(request, response)) {
            return NONE;
        }

        String billingNoStr = request.getParameter("billing_no");
        int billingNo;
        try {
            billingNo = Integer.parseInt(billingNoStr);
        } catch (NumberFormatException _) {
            // Not the exception: its message repeats the raw parameter, which LogSafe keeps out.
            MiscUtils.getLogger().error("Invalid billing_no: {}", LogSafe.sanitize(billingNoStr));
            return ERROR;
        }

        Billing b = billingDao.find(billingNo);
        List<Billingmaster> lines = billingMasterDao.getBillingmasterByBillingNo(billingNo);
        if (b == null && lines.isEmpty()) {
            return ERROR;
        }

        // Every stored status is read before anything changes: a claim whose header or any line
        // MSP already has must keep all of them.
        if (b != null && BillingStatus.isSubmittedOrSettled(b.getStatus())) {
            return refuse();
        }
        for (Billingmaster m : lines) {
            if (BillingStatus.isSubmittedOrSettled(m.getBillingstatus())) {
                return refuse();
            }
        }

        if (b != null) {
            b.setStatus("D");
            billingDao.merge(b);
        }
        for (Billingmaster m : lines) {
            m.setBillingstatus("D");
            billingMasterDao.update(m);
        }

        return SUCCESS;
    }

    /** The cannot-delete result, with the attribute its page reads to say why. */
    private String refuse() {
        request.setAttribute("cannotDelete", Boolean.TRUE);
        return "cannotDelete";
    }
}
