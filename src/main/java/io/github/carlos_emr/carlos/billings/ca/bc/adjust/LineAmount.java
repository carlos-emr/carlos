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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.apache.commons.lang3.StringUtils;

/**
 * The amount of a claim. It is an ordinary decimal number; one with an exponent is refused.
 *
 * @since 2003-03-14
 */
final class LineAmount {

    /** What a form can send as an amount; an empty text stands for none. */
    static final String DECIMAL = "(?:\\s*+[+-]?(?:[0-9]{1,15}(?:\\.[0-9]{0,15})?|\\.[0-9]{1,15})\\s*+)?";
    private static final String NOT_CHARGED = "0.00";

    private LineAmount() {
    }

    /**
     * The total of the page. It holds the tax and the units already.
     *
     * @param paymentMode {@code E} stores no amount
     * @throws NumberFormatException if the total is not a decimal number
     */
    static String entered(String paymentMode, String total) {
        return isFree(paymentMode) || StringUtils.isEmpty(total) ? NOT_CHARGED : inCents(decimal(total));
    }

    /**
     * The total for a patient who pays: the page worked it out from the fee of MSP. It is the private fee times the
     * units, and the tax on top.
     *
     * @param units   the billed units; an empty text counts as one
     * @param percent the tax, or {@code null} for a service without it
     * @throws NumberFormatException if the fee or the units are not a decimal number
     */
    static String ofPrivateFee(String paymentMode, String fee, String units, BigDecimal percent) {
        if (isFree(paymentMode)) {
            return NOT_CHARGED;
        }
        BigDecimal total = decimal(fee).multiply(StringUtils.isEmpty(units) ? BigDecimal.ONE : decimal(units));
        if (percent != null && percent.signum() > 0) {
            total = total.add(total.multiply(percent).movePointLeft(2));
        }
        return inCents(total);
    }

    private static boolean isFree(String paymentMode) {
        return "E".equals(paymentMode);
    }

    private static String inCents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static BigDecimal decimal(String text) {
        if (StringUtils.containsAny(text, 'E', 'e')) {
            throw new NumberFormatException("Expected a decimal billing amount");
        }
        return new BigDecimal(text.trim());
    }
}
