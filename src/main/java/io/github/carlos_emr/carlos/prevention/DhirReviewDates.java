/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The date rule comes from review.jsp of the immunization review.
 */
package io.github.carlos_emr.carlos.prevention;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Date;

/** Date rules for Ontario's immunization review. */
public final class DhirReviewDates {

    private DhirReviewDates() {
    }

    /** Current doses include the fourteenth calendar day before the message. */
    public static boolean isHistorical(Date administered, Date messageTime) {
        if (administered == null || messageTime == null) return false;
        ZoneId zone = ZoneId.systemDefault();
        return ChronoUnit.DAYS.between(localDate(administered, zone), localDate(messageTime, zone)) > 14;
    }

    private static LocalDate localDate(Date date, ZoneId zone) {
        // JDBC dates have epoch milliseconds but do not implement Date.toInstant().
        return Instant.ofEpochMilli(date.getTime()).atZone(zone).toLocalDate();
    }
}
