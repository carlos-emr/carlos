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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Which message is opened, and from where.
 *
 * @param from           {@code encounter} if it is opened from the messages of a patient
 * @param demographic_no the patient whose messages it is opened from, or the one chosen to be linked
 * @param chartPatientNo the patient whose chart allows to read it
 * @param boxType        {@code 1} if it is opened from the messages that the user has sent
 */
public record MessageViewForm(Integer messageID, String from, String demographic_no, String chartPatientNo,
        String boxType) {

    boolean isFromChart() {
        return "encounter".equals(from);
    }

    boolean isFromSentBox() {
        return "1".equals(boxType);
    }

    /** The patient whose messages the user has open, 0 if there is none. */
    int listedPatient() {
        return isFromChart() ? ConversionUtils.fromIntString(demographic_no) : 0;
    }

    /** The patient whose chart may show the message to somebody who neither sent nor got it. */
    String chartPatient() {
        return isFromChart() ? demographic_no : chartPatientNo;
    }
}
