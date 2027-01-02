/*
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
package io.github.carlos_emr.carlos.prevention.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

/**
 * What the settings page says about the notification of one prevention.
 *
 * @param prevention the name of the prevention
 * @param value      {@code 0} if it keeps its notification, else its name again; {@code null} if the page has not sent it
 */
record PreventionNotificationAnswer(String prevention, String value) {

    private static final String NOTIFY = "0";

    /**
     * Reads the fields {@code onOff0}, {@code onOff1}, ... in which the number is the place of the prevention in the
     * configuration.
     *
     * @param configured the configured preventions, each with its {@code name}
     */
    static List<PreventionNotificationAnswer> read(HttpServletRequest request, List<? extends Map<String, String>> configured) {
        List<PreventionNotificationAnswer> answers = new ArrayList<>();
        for (Map<String, String> prevention : configured) {
            answers.add(new PreventionNotificationAnswer(prevention.get("name"), request.getParameter("onOff" + answers.size())));
        }
        return answers;
    }

    boolean notifies() {
        return NOTIFY.equals(value);
    }

    /** The numbers mean other preventions if the configuration has changed since the page was shown. */
    boolean isValid() {
        return notifies() || value != null && value.equals(prevention);
    }
}
