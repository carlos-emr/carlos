/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.BatchRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.Reason;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * The form of the batch billing page.
 *
 * @param providers    the billing provider whose entries the page shows, or {@code all}
 * @param service_code the fee code whose entries the page shows, or {@code all}
 * @param clinic_view  the location of the visits
 * @param BillDate     the service date
 * @param bill         the ticked entries
 * @since 2026-12-29
 */
public record BatchBillingForm(String providers, String service_code, String clinic_view, String BillDate,
                               List<String> bill) {

    public BatchBillingForm {
        bill = Objects.requireNonNullElse(bill, List.of());
    }

    /**
     * @return the start of the service date
     * @throws BatchRefusedException if the text is no date
     */
    Date serviceDate() {
        try {
            return Date.from(LocalDate.parse(BillingDates.normalizeIsoDateText(BillDate, "BillDate"))
                    .atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (IllegalArgumentException unreadable) {
            throw new BatchRefusedException(Reason.UNREADABLE_DATE, List.of(), bill.size(), unreadable);
        }
    }

    public List<BatchBillingRow> rows() {
        return bill.stream().map(BatchBillingRow::parse).toList();
    }
}
