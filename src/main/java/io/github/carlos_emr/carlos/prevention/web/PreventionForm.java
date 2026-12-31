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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.prevention.service.PreventionCommand;

/**
 * The window of a prevention, or the window of an injection in the RH form.
 *
 * <p>Each type of prevention shows other details. They are stored under the names of their fields, so they are read
 * from all fields of the request with {@link #STORED_AS_NAMED}.</p>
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

    /** The details that are stored as they are, under the name of their field. */
    private static final List<String> STORED_AS_NAMED = List.of("location", "location2", "din", "route", "comments", "result",
            "reason", "neverReason", "manufacture", "dosage", "product", "workflowId", "formId", "dose1", "dose2", "chronic",
            "pregnant", "remote", "healthcareworker", "householdcontact", "firstresponderpolice", "firstresponderfire",
            "swineworker", "poultryworker", "firstnations", "name", "expiryDate", "providerName");

    PreventionCommand toCommand(String patient, Map<String, String> fields) {
        return new PreventionCommand(patient, id == null || id.isEmpty() || "null".equals(id) ? null : id, prevention,
                prevDate, provider, providerName, given, nextDate, "neverRemind".equals(neverWarn), snomedId, brand(),
                lot(fields), details(fields));
    }

    private String brand() {
        return "-1".equals(cvcName) ? null : cvcName;
    }

    /** The lot that was chosen, or the one that was typed. */
    private static String lot(Map<String, String> fields) {
        String chosen = fields.get("lotItem");
        return chosen == null || "-1".equals(chosen) || "0".equals(chosen) ? fields.get("lot") : chosen;
    }

    private static String dose(Map<String, String> fields) {
        String unit = fields.get("doseUnit");
        String dose = fields.get("dose");
        return unit == null || unit.isEmpty() ? dose : (Objects.toString(dose, "") + " " + unit).trim();
    }

    private Map<String, String> details(Map<String, String> fields) {
        Map<String, String> details = new LinkedHashMap<>();
        for (String name : STORED_AS_NAMED) {
            details.put(name, fields.get(name));
        }
        details.put("lot", lot(fields));
        details.put("dose", dose(fields));
        details.put("brandSnomedId", brand());
        // What the window does not show is not stored; an empty field is.
        details.values().removeIf(Objects::isNull);
        return details;
    }
}
