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

import java.util.Map;

import io.github.carlos_emr.carlos.prevention.service.PreventionCommand;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * The window of a prevention, or the window of an injection in the RH form. {@link PreventionDetailsForm} has the fields
 * that depend on the type of the prevention.
 *
 * @param id                         the record to change, empty for a new one
 * @param prevention                 the type
 * @param provider                   the number of the provider, {@code -1} for somebody who is not a user
 * @param given                      what has happened: given, refused, ineligible, ...
 * @param neverWarn                  {@code neverRemind} if there shall be no reminder
 * @param snomedId                   the vaccine without a brand
 * @param cvcName                    the brand, {@code -1} for one that the catalogue does not know
 * @param carlosPreventionSubmission names this rendering of the window
 */
// The names of the fields are the names in the pages.
@SuppressWarnings("java:S117")
record PreventionForm(String demographic_no, String id, String prevention, String prevDate, String provider,
        String providerName, String given, String nextDate, String neverWarn, String snomedId, String cvcName,
        String carlosPreventionSubmission) {

    /** @return without a patient if the form does not name one */
    PreventionCommand toCommand(PreventionDetailsForm details) {
        Map<String, String> stored = details.toStore();
        putIfSent(stored, "providerName", providerName);
        putIfSent(stored, "brandSnomedId", brand());
        return command(details.chosenLot(), stored);
    }

    /** A deletion needs no details. */
    PreventionCommand toDeletion() {
        return command(null, Map.of());
    }

    private PreventionCommand command(String lot, Map<String, String> details) {
        return new PreventionCommand(PatientRecordAccess.canonicalizePositiveDemographicNo(demographic_no),
                id == null || id.isEmpty() || "null".equals(id) ? null : id, prevention, prevDate, provider, providerName, given,
                nextDate, "neverRemind".equals(neverWarn), snomedId, brand(), lot, details);
    }

    private String brand() {
        return "-1".equals(cvcName) ? null : cvcName;
    }

    /** What the window does not show is not stored; an empty field is. */
    static void putIfSent(Map<String, String> details, String name, String value) {
        if (value != null) {
            details.put(name, value);
        }
    }
}
