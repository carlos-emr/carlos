/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Derived from WEB-INF/jsp/demographic/professionalSpecialistSearch.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;

/**
 * Immutable view model for {@code WEB-INF/jsp/demographic/professionalSpecialistSearch.jsp}.
 *
 * @param form        String opener form name
 * @param elementName String opener contact name field
 * @param elementId   String opener contact identifier field
 * @param keyword     String search keyword displayed above results
 * @param searched    boolean {@code true} when a directory search ran
 * @param contacts    List of {@link Row} results
 * @param settings    Settings serialized to JSON for the page script
 * @since 2027-01-01
 */
public record ProfessionalSpecialistSearchViewModel(
        String form,
        String elementName,
        String elementId,
        String keyword,
        boolean searched,
        List<Row> contacts,
        Settings settings) {

    /** Copies the result list defensively. */
    public ProfessionalSpecialistSearchViewModel {
        contacts = contacts == null ? List.of() : List.copyOf(contacts);
    }

    /**
     * One selectable professional specialist result row.
     *
     * @param id            String specialist identifier returned to the opener
     * @param selectionName String {@code lastName,firstName} returned to the opener
     * @param lastName      String last name for display
     * @param firstName     String first name for display
     * @param phoneNumber   String phone number for display
     */
    public record Row(
            String id,
            String selectionName,
            String lastName,
            String firstName,
            String phoneNumber) {
    }

    /**
     * Settings passed to {@code js/demographic/specialist-search.js} via {@code data-settings}.
     *
     * @param form        String opener form name
     * @param elementName String opener contact name field
     * @param elementId   String opener contact identifier field
     */
    public record Settings(String form, String elementName, String elementId) {
    }

    /**
     * Builds the view model from request parameters and specialist search results.
     *
     * @param form           String opener form name, or {@code null}
     * @param elementName    String opener contact name field, or {@code null}
     * @param elementId      String opener contact identifier field, or {@code null}
     * @param keyword        String search keyword, or {@code null}
     * @param rawSpecialists List of matching specialists, or {@code null} when no search ran
     * @return ProfessionalSpecialistSearchViewModel ready for rendering
     */
    public static ProfessionalSpecialistSearchViewModel of(
            String form,
            String elementName,
            String elementId,
            String keyword,
            List<ProfessionalSpecialist> rawSpecialists) {
        String safeForm = StringUtils.defaultString(form);
        String safeElementName = StringUtils.defaultString(elementName);
        String safeElementId = StringUtils.defaultString(elementId);
        String safeKeyword = StringUtils.defaultString(keyword);
        List<Row> rows = rawSpecialists == null
                ? List.of()
                : rawSpecialists.stream()
                        .filter(specialist -> specialist != null)
                        .map(ProfessionalSpecialistSearchViewModel::toRow)
                        .toList();
        return new ProfessionalSpecialistSearchViewModel(
                safeForm,
                safeElementName,
                safeElementId,
                safeKeyword,
                rawSpecialists != null,
                rows,
                new Settings(safeForm, safeElementName, safeElementId));
    }

    private static Row toRow(ProfessionalSpecialist specialist) {
        String id = specialist.getId() == null ? "" : String.valueOf(specialist.getId());
        String lastName = StringUtils.defaultString(specialist.getLastName());
        String firstName = StringUtils.defaultString(specialist.getFirstName());
        return new Row(
                id,
                lastName + "," + firstName,
                lastName,
                firstName,
                StringUtils.defaultString(specialist.getPhoneNumber()));
    }
}
