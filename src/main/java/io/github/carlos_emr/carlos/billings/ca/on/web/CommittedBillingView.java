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

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Gives the biller a safe route back to an invoice after a committed write. */
final class CommittedBillingView {
    private CommittedBillingView() { }

    static String render(BillingOnCorrectionViewModelAssembler assembler, HttpServletRequest request,
                         HttpServletResponse response, LoggedInInfo actor, String invoiceNo, String result) {
        try {
            request.setAttribute("correctionModel", assembler.assemble(request, actor));
            return result;
        } catch (RuntimeException unavailable) {
            // The write and its validation are already complete. Do not send a biller back to the POST.
            MiscUtils.getLogger().warn("Committed bill could not be reloaded ({})", unavailable.getClass().getSimpleName());
            response.setHeader("Cache-Control", "no-store");
            request.setAttribute("correctionBillingNo", Integer.valueOf(invoiceNo));
            return "billing/CA/ON/billingCorrectionSaved";
        }
    }
}
