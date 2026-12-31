/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

import java.util.List;
import java.util.stream.Stream;
import org.apache.commons.lang3.StringUtils;

/**
 * The five lines for new places on the page Add Billing Location. A line that is empty adds nothing.
 *
 * @since 2026-12-31
 */
public record NewBillingLocationsForm(String location1, String location1desc, String location2, String location2desc,
                                      String location3, String location3desc, String location4, String location4desc,
                                      String location5, String location5desc) {

    static final NewBillingLocationsForm EMPTY =
            new NewBillingLocationsForm(null, null, null, null, null, null, null, null, null, null);

    // The columns of the table clinic_location.
    private static final int MAX_NUMBER_LENGTH = 15;
    private static final int MAX_DESCRIPTION_LENGTH = 40;

    public record Line(String number, String description) {

        public Line {
            number = StringUtils.defaultString(number);
            description = StringUtils.defaultString(description);
        }

        private boolean isEmpty() {
            return number.isEmpty() && description.isEmpty();
        }
    }

    /** @return the five lines as they were typed */
    public List<Line> lines() {
        return List.of(new Line(location1, location1desc), new Line(location2, location2desc),
                new Line(location3, location3desc), new Line(location4, location4desc), new Line(location5, location5desc));
    }

    /** @return the lines that name a place */
    List<Line> places() {
        return lines().stream().filter(line -> !line.isEmpty()).toList();
    }

    /** @return the message keys of what is wrong; empty if every place can be stored */
    List<String> problems() {
        Stream<String> incomplete = places().stream().anyMatch(line -> line.number().isEmpty() || line.description().isEmpty())
                ? Stream.of("billing.manageBillingLocation.msgIncomplete") : Stream.empty();
        Stream<String> tooLong = places().stream().anyMatch(line -> line.number().length() > MAX_NUMBER_LENGTH
                || line.description().length() > MAX_DESCRIPTION_LENGTH)
                ? Stream.of("billing.manageBillingLocation.msgTooLong") : Stream.empty();
        return Stream.concat(incomplete, tooLong).toList();
    }
}
