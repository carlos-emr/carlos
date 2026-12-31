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
import java.util.Map;
import java.util.Objects;

/**
 * What the windows of a prevention and of an RH injection ask for besides {@link PreventionForm}. Each type of prevention
 * shows other fields. They are stored under the names of the fields.
 *
 * @param lotItem  the lot that was chosen from a list, {@code -1} or {@code 0} if {@code lot} has a typed one
 * @param doseUnit stored behind the dose
 */
record PreventionDetailsForm(String location, String location2, String din, String route, String comments, String result,
        String reason, String neverReason, String manufacture, String dosage, String product, String workflowId, String formId,
        String dose1, String dose2, String chronic, String pregnant, String remote, String healthcareworker,
        String householdcontact, String firstresponderpolice, String firstresponderfire, String swineworker,
        String poultryworker, String firstnations, String name, String expiryDate, String lotItem, String lot,
        String dose, String doseUnit) {

    String chosenLot() {
        return lotItem == null || "-1".equals(lotItem) || "0".equals(lotItem) ? lot : lotItem;
    }

    private String doseWithUnit() {
        return doseUnit == null || doseUnit.isEmpty() ? dose : (Objects.toString(dose, "") + " " + doseUnit).trim();
    }

    Map<String, String> toStore() {
        Map<String, String> details = new LinkedHashMap<>();
        PreventionForm.putIfSent(details, "location", location);
        PreventionForm.putIfSent(details, "location2", location2);
        PreventionForm.putIfSent(details, "din", din);
        PreventionForm.putIfSent(details, "route", route);
        PreventionForm.putIfSent(details, "comments", comments);
        PreventionForm.putIfSent(details, "result", result);
        PreventionForm.putIfSent(details, "reason", reason);
        PreventionForm.putIfSent(details, "neverReason", neverReason);
        PreventionForm.putIfSent(details, "manufacture", manufacture);
        PreventionForm.putIfSent(details, "dosage", dosage);
        PreventionForm.putIfSent(details, "product", product);
        PreventionForm.putIfSent(details, "workflowId", workflowId);
        PreventionForm.putIfSent(details, "formId", formId);
        PreventionForm.putIfSent(details, "dose1", dose1);
        PreventionForm.putIfSent(details, "dose2", dose2);
        PreventionForm.putIfSent(details, "chronic", chronic);
        PreventionForm.putIfSent(details, "pregnant", pregnant);
        PreventionForm.putIfSent(details, "remote", remote);
        PreventionForm.putIfSent(details, "healthcareworker", healthcareworker);
        PreventionForm.putIfSent(details, "householdcontact", householdcontact);
        PreventionForm.putIfSent(details, "firstresponderpolice", firstresponderpolice);
        PreventionForm.putIfSent(details, "firstresponderfire", firstresponderfire);
        PreventionForm.putIfSent(details, "swineworker", swineworker);
        PreventionForm.putIfSent(details, "poultryworker", poultryworker);
        PreventionForm.putIfSent(details, "firstnations", firstnations);
        PreventionForm.putIfSent(details, "name", name);
        PreventionForm.putIfSent(details, "expiryDate", expiryDate);
        PreventionForm.putIfSent(details, "lot", chosenLot());
        PreventionForm.putIfSent(details, "dose", doseWithUnit());
        return details;
    }
}
