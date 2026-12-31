/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * Modifications by CARLOS Contributors, 2026: rewritten from CreateBillingReport2Action.java and CreateBillingReportForm.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

/**
 * The report that somebody asks for on the pages Accounting Reports and Reconciliation Reports. The page sends the name
 * of a box only if it is ticked.
 *
 * @param docFormat {@code pdf} or {@code csv}
 * @param repType one of the {@code REP_} names of {@link io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingConstants}
 * @param selAccount provider whose account the bills are in, or {@code ALL}
 * @param selPayee billing number that was paid, or {@code ALL}
 * @param selProv provider who gave the service, or {@code ALL}
 * @param xml_vdate first day, may be empty
 * @param xml_appointment_date last day, may be empty
 * @param rano number of the remittance; only for the two reports of one remittance
 * @since 2005-03-01
 */
public record AccountReportForm(String docFormat, String repType, String selAccount, String selPayee, String selProv,
        String xml_vdate, String xml_appointment_date, boolean showICBC, boolean showMSP, boolean showPRIV,
        boolean showWCB, String rano) {
}
