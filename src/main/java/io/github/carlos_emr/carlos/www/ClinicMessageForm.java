/**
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.www;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.ClinicMessageRefusedException;

/**
 * What the form for a clinic message shows and sends.
 *
 * @param id     the message that is changed, null for a new one
 * @param siteId the site it is for, null for all clinics
 * @param expiryDate the day as the date field sends it, {@code yyyy-MM-dd}
 * @param expiryTime the time as the time field sends it, {@code HH:mm}
 * @since 2026-12-13
 */
public record ClinicMessageForm(Integer id, String message, Integer siteId, String expiryDate, String expiryTime) {

    private static final int DAYS_SHOWN = 7;
    private static final String END_OF_DAY = "23:59";

    /** A new message is shown for a week, unless the user enters something else. */
    static ClinicMessageForm empty() {
        return expiringInAWeek(null, null, null);
    }

    static ClinicMessageForm of(SystemMessage stored) {
        if (stored.getExpiryDate() == null) {                   // the database driver reads a zero date as null
            return expiringInAWeek(stored.getId(), stored.getMessage(), stored.getSiteId());
        }
        var expiry = stored.getExpiryDate().toInstant().atZone(ZoneId.systemDefault());
        return new ClinicMessageForm(stored.getId(), stored.getMessage(), stored.getSiteId(),
                expiry.toLocalDate().toString(), expiry.format(DateTimeFormatter.ofPattern("HH:mm")));
    }

    private static ClinicMessageForm expiringInAWeek(Integer id, String message, Integer siteId) {
        return new ClinicMessageForm(id, message, siteId, LocalDate.now().plusDays(DAYS_SHOWN).toString(), END_OF_DAY);
    }

    /** @throws ClinicMessageRefusedException if the day or the time is missing or unreadable */
    Date expiry() {
        if (StringUtils.isAnyBlank(expiryDate, expiryTime)) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgExpiryRequired");
        }
        try {
            return Date.from(LocalDate.parse(expiryDate.trim()).atTime(LocalTime.parse(expiryTime.trim()))
                    .atZone(ZoneId.systemDefault()).toInstant());
        } catch (DateTimeException unreadable) {
            throw new ClinicMessageRefusedException("admin.clinicMessages.msgExpiryFormat");
        }
    }
}
