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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLSetupDisplayWaitingList2Action.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The row of the waiting list that was changed on its page.
 *
 * @param index which row of the page it was, from 0
 * @param note  as typed; an empty note is a change, too
 * @param since the date of the request as typed, never blank
 * @since 2026-12-31
 */
record WaitingListRowForm(int index, int patient, String note, String since) {

    private static final Pattern PATIENT_FIELD = Pattern.compile("waitingListBean\\[(\\d{1,6})]\\.demographicNo");

    /**
     * The page sends every row in fields such as {@code waitingListBean[3].note}. Which row is meant stands in
     * {@code demographicNumSelected}, {@code wlNoteSelected} and {@code onListSinceSelected}: each holds the name of one
     * field of it. These names come with the request. If they could name any field, the note of one patient, or a field of
     * another kind, would be stored for another patient; so all three have to be the names of one row.
     *
     * @return nothing if the request names no row
     * @throws ResponseStatusException with status 400 if the names do not fit, or if the row has no patient, note or date
     */
    static Optional<WaitingListRowForm> read(HttpServletRequest request) {
        String patientField = request.getParameter("demographicNumSelected");
        String noteField = request.getParameter("wlNoteSelected");
        String sinceField = request.getParameter("onListSinceSelected");
        if (StringUtils.isAllBlank(patientField, noteField, sinceField)) {
            return Optional.empty();
        }
        Matcher row = PATIENT_FIELD.matcher(StringUtils.defaultString(patientField));
        if (!row.matches()
                || !("waitingListBean[" + row.group(1) + "].note").equals(noteField)
                || !("waitingListBean[" + row.group(1) + "].onListSince").equals(sinceField)) {
            throw notUsable();
        }
        String note = request.getParameter(noteField);
        String since = request.getParameter(sinceField);
        if (note == null || StringUtils.isBlank(since)) {
            throw notUsable();
        }
        return Optional.of(new WaitingListRowForm(Integer.parseInt(row.group(1)),
                numberIn(request.getParameter(patientField)), note, since));
    }

    private static int numberIn(String sent) {
        try {
            return Integer.parseInt(StringUtils.trimToEmpty(sent));
        } catch (NumberFormatException _) {
            throw notUsable();
        }
    }

    private static ResponseStatusException notUsable() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }
}
