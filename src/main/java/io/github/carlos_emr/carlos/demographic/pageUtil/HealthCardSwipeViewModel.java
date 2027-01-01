/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/addnewdemographicswipe.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Locale;

/**
 * Immutable parsed track-data model for {@code WEB-INF/jsp/demographic/addnewdemographicswipe.jsp}.
 *
 * @param hin       String health insurance number
 * @param lastName  String uppercase last name
 * @param firstName String uppercase first name
 * @param dobYear   String birth year (4 digits)
 * @param dobMonth  String birth month (2 digits)
 * @param dobDate   String birth day (2 digits)
 * @param verCode   String uppercase version code
 * @param sex       String normalized sex code ({@code F} or {@code M})
 * @param effYear   String effective year (4 digits)
 * @param effMonth  String effective month (2 digits)
 * @param effDate   String effective day (2 digits)
 * @param endYear   String expiry year (4 digits)
 * @param endMonth  String expiry month (2 digits)
 * @param endDate   String expiry day (2 digits)
 * @since 2027-01-01
 */
public record HealthCardSwipeViewModel(
        String hin,
        String lastName,
        String firstName,
        String dobYear,
        String dobMonth,
        String dobDate,
        String verCode,
        String sex,
        String effYear,
        String effMonth,
        String effDate,
        String endYear,
        String endMonth,
        String endDate) {

    private static final HealthCardSwipeViewModel BLANK =
            new HealthCardSwipeViewModel("", "", "", "", "", "", "", "", "", "", "", "", "", "");

    /**
     * Parses a raw health-card swipe track string using the legacy slice offsets. Returns an empty
     * model when the track string is absent or too short to parse.
     *
     * @param card String raw {@code card_no} swipe value, possibly {@code null}
     * @return HealthCardSwipeViewModel parsed card fields
     */
    public static HealthCardSwipeViewModel of(String card) {
        if (card == null) {
            return BLANK;
        }
        int caret = card.indexOf('^');
        int slash = card.indexOf('/');
        if (caret < 8 || slash <= caret) {
            return BLANK;
        }
        String subcard = card.substring(slash + 1);
        int subCaret = subcard.indexOf('^');
        if (subCaret < 0 || subcard.length() < subCaret + 30) {
            return BLANK;
        }
        try {
            String hin = card.substring(8, caret).trim();
            String lastName = card.substring(caret + 1, slash).trim().toUpperCase(Locale.ROOT);
            String firstName = subcard.substring(0, subCaret).trim().toUpperCase(Locale.ROOT);
            String dobYear = subcard.substring(subCaret + 9, subCaret + 13);
            String dobMonth = subcard.substring(subCaret + 13, subCaret + 15);
            String dobDate = subcard.substring(subCaret + 15, subCaret + 17);
            String verCode = subcard.substring(subCaret + 17, subCaret + 19).trim().toUpperCase(Locale.ROOT);

            String endYearTwo = subcard.substring(subCaret + 1, subCaret + 3);
            int endYearInt = Integer.parseInt(endYearTwo);
            String endYear = (endYearInt > 30 ? "19" : "20") + endYearTwo;
            String endMonth = subcard.substring(subCaret + 3, subCaret + 5);

            String effYearTwo = subcard.substring(subCaret + 24, subCaret + 26);
            int effYearInt = Integer.parseInt(effYearTwo);
            String effYear = (effYearInt > 30 ? "19" : "20") + effYearTwo;
            String effMonth = subcard.substring(subCaret + 26, subCaret + 28);
            String effDate = subcard.substring(subCaret + 28, subCaret + 30);

            String sexCode = subcard.substring(subCaret + 8, subCaret + 9);
            String sex = "2".equals(sexCode) ? "F" : "M";
            return new HealthCardSwipeViewModel(
                    hin, lastName, firstName,
                    dobYear, dobMonth, dobDate,
                    verCode, sex,
                    effYear, effMonth, effDate,
                    endYear, endMonth, dobDate);
        } catch (IllegalArgumentException | IndexOutOfBoundsException _) {
            return BLANK;
        }
    }
}
