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
package io.github.carlos_emr.carlos.login;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Optional;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.Property;
import org.apache.commons.lang3.math.NumberUtils;

/**
 * For how long an accepted agreement counts: for a number of years, months, weeks or days, or for good when it was accepted after a
 * date.
 *
 * @param validDurationNumber 1 to 18
 * @param validDurationPeriod {@code year}, {@code month}, {@code weeks} or {@code days}
 * @param validForever        {@code forever}, or nothing when the duration counts
 * @param foreverFrom         the date with its time, as {@code 2026-09-19 00:00:00}
 * @since 2026-12-31
 */
public record LoginAgreementForm(String validDurationNumber, String validDurationPeriod, String validForever, String foreverFrom) {

    private static final Set<String> PERIODS = Set.of("year", "month", "weeks", "days");
    private static final int LONGEST = 18;
    private static final DateTimeFormatter DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    /** The choice as it is stored, or nothing when it is none of those that the page offers. */
    Optional<Property> validity() {
        if ("forever".equals(validForever)) {
            return isDate(foreverFrom) ? Optional.of(property("aua_valid_from", foreverFrom)) : Optional.empty();
        }
        int duration = NumberUtils.toInt(validDurationNumber);
        boolean offered = validForever == null && duration >= 1 && duration <= LONGEST
                && validDurationPeriod != null && PERIODS.contains(validDurationPeriod);
        return offered ? Optional.of(property("aua_valid_duration", duration + " " + validDurationPeriod)) : Optional.empty();
    }

    private static boolean isDate(String text) {
        try {
            return text != null && LocalDateTime.parse(text, DATE) != null;
        } catch (DateTimeException unreadable) {
            return false;
        }
    }

    private static Property property(String name, String value) {
        Property property = new Property(name);
        property.setValue(value);
        return property;
    }
}
