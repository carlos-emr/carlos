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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingBillingManager.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Line;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;

/**
 * The services of a stored bill in British Columbia.
 *
 * @since 2026-12-31
 */
@Service
public class BcBillLineLoader {

    private final BillingDao invoices;
    private final BillingmasterDAO claims;
    private final BillingServiceDao feeList;

    /** @param claims is qualified, because the context has a second one under another name */
    public BcBillLineLoader(BillingDao invoices, @Qualifier("billingmasterDAO") BillingmasterDAO claims,
                            BillingServiceDao feeList) {
        this.invoices = invoices;
        this.claims = claims;
        this.feeList = feeList;
    }

    /** The lines of the invoice, none for an unknown one. */
    public List<Line> ofInvoice(int number) {
        String feeItem = feeItemOfReport(number);
        return claims.getBillingmasterByBillingNo(number).stream().map(claim -> line(claim, feeItem)).toList();
    }

    /** WorkSafeBC pays the fee item of the report that belongs to the bill, once. Empty for any other bill. */
    private String feeItemOfReport(int number) {
        Billing invoice = invoices.find(number);
        if (invoice == null || !"WCB".equals(invoice.getBillingtype())) {
            return "";
        }
        WCB report = claims.getWcbByBillingNo(number);
        return report == null ? "" : StringUtils.defaultString(report.getW_feeitem());
    }

    private Line line(Billingmaster claim, String feeItem) {
        boolean ofReport = !feeItem.isEmpty();
        String code = ofReport ? feeItem : claim.getBillingCode();
        double units = ofReport ? 1 : NumberUtils.toDouble(claim.getBillingUnit(), 0);
        return new Line(claim.getBillingmasterNo(), claim.getBillingNo(), code, description(code), units,
                claim.getBillAmountAsDouble());
    }

    private String description(String code) {
        List<BillingService> known = feeList.findByServiceCode(code);
        return known.isEmpty() ? "" : StringUtils.defaultString(known.getFirst().getDescription());
    }
}
