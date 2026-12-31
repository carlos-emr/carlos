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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.math.BigDecimal;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billings.ca.on.dto.FeeScheduleImportRequest;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;

/** What is to be read from the Schedule of Benefits. A box that is ticked sends "on". */
public record ScheduleOfBenefitsUploadForm(String showChangedCodes, String showNewCodes, String forceUpdate,
                                           String updateAssistantFees, String updateAssistantFeesValue,
                                           String updateAnaesthetistFees, String updateAnaesthetistFeesValue) {

    /** A fee counts only if its box is ticked. */
    FeeScheduleImportRequest toRequest() {
        return new FeeScheduleImportRequest(isTicked(showNewCodes), isTicked(showChangedCodes), isTicked(forceUpdate),
                fee(updateAssistantFees, updateAssistantFeesValue), fee(updateAnaesthetistFees, updateAnaesthetistFeesValue));
    }

    private static BigDecimal fee(String box, String amount) {
        return isTicked(box) && StringUtils.isNotBlank(amount) ? BillingMoney.amount(amount) : BigDecimal.ZERO;
    }

    private static boolean isTicked(String box) {
        return "on".equals(box);
    }
}
