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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.text.ParseException;
import java.util.Calendar;
import java.util.Date;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;

/**
 * The dates and the hour of the appointment that the form of a consultation request sent.
 *
 * <p>Reading is strict: a lenient parser turns an impossible date such as {@code 2026-02-30} into
 * {@code 2026-03-02}, which would be stored as if the clinician had typed it (issue #5272). The dates are
 * read before the first write, so that a refusal leaves nothing behind.</p>
 *
 * @param referral {@code null} if none was entered, as for the other dates
 * @param appointmentHour the hour of a day of 24 hours, empty if none was entered
 * @since 2026-12-31
 */
record ConsultationPostedDates(Date referral, Date appointment, String appointmentHour, Date followUp) {

    private static final String[] FORMATS = {"yyyy-MM-dd", "yyyy/MM/dd"};

    /**
     * The years a MariaDB DATE column supports (1000-9999). A date input accepts a five-digit year,
     * so a posted date outside them is refused rather than stored mangled or failing the save.
     */
    private static final int FIRST_STORABLE_YEAR = 1000;
    private static final int LAST_STORABLE_YEAR = 9999;

    /** @return empty if one of the dates is not a real calendar date */
    static Optional<ConsultationPostedDates> read(ConsultationRequestForm form) {
        try {
            return Optional.of(new ConsultationPostedDates(date(form.referalDate()), date(form.appointmentDate()),
                    hour(form.appointmentHour(), form.appointmentPm()), date(form.followUpDate())));
        } catch (ParseException | NumberFormatException _) {
            return Optional.empty();
        }
    }

    /** Blanks alone are no date. */
    private static Date date(String text) throws ParseException {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        Calendar date = Calendar.getInstance();
        date.setTime(DateUtils.parseDateStrictly(text, FORMATS));
        int year = date.get(Calendar.YEAR);
        if (year < FIRST_STORABLE_YEAR || year > LAST_STORABLE_YEAR) {
            throw new ParseException("No year that can be stored", 0);
        }
        return date.getTime();
    }

    private static String hour(String hour, String half) {
        if (!hour.isEmpty() && "PM".equals(half) && Integer.parseInt(hour) < 12) {
            return Integer.toString(Integer.parseInt(hour) + 12);
        }
        return "12".equals(hour) && "AM".equals(half) ? "0" : hour;
    }
}
