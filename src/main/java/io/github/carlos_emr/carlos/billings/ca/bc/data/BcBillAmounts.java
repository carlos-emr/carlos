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

package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Amounts of bills in British Columbia as text.
 *
 * @since 2026-12-31
 */
public final class BcBillAmounts {

    private BcBillAmounts() {
    }

    /**
     * Two decimals, half a cent rounded up. The exact value of the double decides, not its shortest text: 1.005 is a
     * little less than that and gives 1.00. A bill that is shown and saved again has to keep its cents.
     */
    public static String cents(double amount) {
        DecimalFormat twoDecimals = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.ROOT));
        twoDecimals.setRoundingMode(RoundingMode.HALF_UP);
        return twoDecimals.format(amount);
    }
}
