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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.lab.ca.all.util;

/**
 * Reads the reference range that a laboratory prints beside a result into the limits a measurement stores.
 *
 * <p>Kept free of Spring and DAO dependencies: every kind of report files its measurements with this rule,
 * because the measurement graph draws a normal range only from separate limits.</p>
 *
 * @since 2026-12-25
 */
public final class ReferenceRange {

    private ReferenceRange() {
    }

    /**
     * Splits a printed range.
     *
     * @param refRangeTxt String the range as the report states it
     * @return String[] the text of a range that is not purely numeric, the lower and the upper limit; empty where
     *         the range has none
     */
    public static String[] split(String refRangeTxt) {
        String[] refRange = {"", "", ""};
        if (refRangeTxt == null) {
            return refRange;
        }
        refRangeTxt = refRangeTxt.trim();
        String numeric = "-. 0123456789";
        boolean textual = false;
        if (refRangeTxt.isEmpty()) return refRange;

        for (int i = 0; i < refRangeTxt.length(); i++) {
            if (!numeric.contains(refRangeTxt.subSequence(i, i + 1))) {
                if (i > 0 || (refRangeTxt.charAt(i) != '>' && refRangeTxt.charAt(i) != '<')) {
                    textual = true;
                    break;
                }
            }
        }
        if (textual) {
            refRange[0] = refRangeTxt;
        } else {
            if (refRangeTxt.charAt(0) == '>') {
                refRange[1] = refRangeTxt.substring(1).trim();
            } else if (refRangeTxt.charAt(0) == '<') {
                refRange[2] = refRangeTxt.substring(1).trim();
            } else {
                String[] tmp = refRangeTxt.split("-");
                if (tmp.length == 2) {
                    refRange[1] = tmp[0].trim();
                    refRange[2] = tmp[1].trim();
                } else {
                    refRange[0] = refRangeTxt;
                }
            }
        }
        return refRange;
    }
}
