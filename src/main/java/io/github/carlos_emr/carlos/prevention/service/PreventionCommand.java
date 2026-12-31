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
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.prevention.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A prevention as somebody has entered it.
 *
 * @param patient      the canonical number of the patient
 * @param recordId     the record to change or to delete; {@code null} for a new one
 * @param date         a day, a month or a year
 * @param providerNo   {@code -1} for somebody who is not a user, who is named by {@code providerName}
 * @param neverRemind  whether there shall be no reminder
 * @param snomedId     the vaccine without a brand
 * @param brand        the vaccine of a brand; {@code null} if none was chosen
 * @param lot          the lot, which is one of the details too
 * @param details      what is stored beside the record, by its name
 */
public record PreventionCommand(String patient, String recordId, String type, String date, String providerNo,
        String providerName, String given, String nextDate, boolean neverRemind, String snomedId, String brand, String lot,
        Map<String, String> details) {

    /** The prevention was given here. */
    public static final String GIVEN = "given";
    /** The prevention was given by somebody else. */
    public static final String GIVEN_ELSEWHERE = "given_ext";

    /**
     * The type of the injections that the RH form records. It is no type of the page with the preventions, so
     * {@code PreventionItems.xml} does not list it.
     */
    public static final String INJECTION = "RH";

    public PreventionCommand {
        details = Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public boolean isInjection() {
        return INJECTION.equals(type);
    }
}
