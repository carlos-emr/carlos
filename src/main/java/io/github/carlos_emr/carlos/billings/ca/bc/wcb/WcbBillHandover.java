/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingBCSetupController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * What a new bill takes from a report to WorkSafeBC: its number, diagnosis, date of service and the codes that are not blank.
 *
 * @since 2026-12-31
 */
public final class WcbBillHandover {

    private WcbBillHandover() {
    }

    /** For the page {@code /billing} in the same request. */
    public static void give(HttpServletRequest request, WCB report) {
        request.setAttribute("WCBFormId", report.getId());
        request.setAttribute("icd9", report.getW_icd9());
        request.setAttribute("serviceDate", UtilDateUtilities.DateToString(report.getW_servicedate()));
        request.setAttribute("billingcodes",
                Stream.of(report.getW_feeitem(), report.getW_extrafeeitem()).filter(StringUtils::isNotBlank).toList());
    }
}
