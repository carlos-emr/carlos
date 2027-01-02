/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from
 * WEB-INF/jsp/demographic/procontactSearch.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;

/**
 * Immutable view model for {@code WEB-INF/jsp/demographic/procontactSearch.jsp}.
 *
 * @param form          String opener form name
 * @param elementName   String opener contact name field
 * @param elementId     String opener contact identifier field
 * @param keyword       String search keyword shown above results
 * @param contactType   String normalized contact type ({@code 2} for external contact, {@code 3} otherwise)
 * @param listAll       boolean {@code true} when {@code list=all} includes specialists and hides the search bar
 * @param searched      boolean {@code true} when a search was executed
 * @param contacts      List of {@link Row} results
 * @param addContactUrl String encoded application-relative URL for adding or editing a professional contact
 * @param settings      Settings serialized to JSON for the page script
 * @since 2027-01-01
 */
public record ProContactSearchViewModel(
        String form,
        String elementName,
        String elementId,
        String keyword,
        String contactType,
        boolean listAll,
        boolean searched,
        List<Row> contacts,
        String addContactUrl,
        Settings settings) {

    /** Copies the result list defensively. */
    public ProContactSearchViewModel {
        contacts = contacts == null ? List.of() : List.copyOf(contacts);
    }

    /**
     * One selectable professional contact result row.
     *
     * @param selectionKey   String composite {@code systemId_id} passed back to the opener
     * @param selectionName  String {@code lastName,firstName} passed back to the opener
     * @param lastName       String last name for display
     * @param firstName      String first name for display
     * @param residencePhone String residence phone number for display
     */
    public record Row(
            String selectionKey,
            String selectionName,
            String lastName,
            String firstName,
            String residencePhone) {
    }

    /**
     * Settings passed to {@code js/demographic/procontact-search.js} via {@code data-settings}.
     *
     * @param form        String opener form name
     * @param elementName String opener contact name field
     * @param elementId   String opener contact identifier field
     */
    public record Settings(String form, String elementName, String elementId) {
    }

    /**
     * Assembles the view model from request parameters and directory search results.
     *
     * @param form        String opener form name, or {@code null}
     * @param elementName String opener contact name field, or {@code null}
     * @param elementId   String opener contact identifier field, or {@code null}
     * @param keyword     String search keyword, or {@code null} when the window opened without searching
     * @param contactRole String preselected role forwarded to the add form, or {@code null}
     * @param contactType String requested contact type, or {@code null}
     * @param list        String list selector ({@code "all"} includes specialists)
     * @param rawContacts List of matching contacts, or {@code null} when no search ran
     * @return ProContactSearchViewModel ready for rendering
     */
    public static ProContactSearchViewModel of(
            String form,
            String elementName,
            String elementId,
            String keyword,
            String contactRole,
            String contactType,
            String list,
            List<? extends Contact> rawContacts) {
        String safeForm = StringUtils.defaultString(form);
        String safeElementName = StringUtils.defaultString(elementName);
        String safeElementId = StringUtils.defaultString(elementId);
        String safeKeyword = StringUtils.defaultString(keyword);
        String safeContactRole = StringUtils.defaultString(contactRole);
        // External professional contacts (TYPE_CONTACT) are only kept when explicitly requested;
        // otherwise default to professional specialists for the Health Care Team panel (#4987).
        String normalizedContactType = String.valueOf(DemographicContact.TYPE_CONTACT).equals(contactType)
                ? String.valueOf(DemographicContact.TYPE_CONTACT)
                : String.valueOf(DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        boolean listAll = "all".equals(list);
        String addContactUrl = LocalAddress.of("/demographic/ContactAddProfessional")
                .with("keyword", safeKeyword)
                .with("contactRole", safeContactRole)
                .with("contactType", normalizedContactType)
                .with("parentForm", safeForm)
                .with("parentElementName", safeElementName)
                .with("parentElementId", safeElementId)
                .toString();
        List<Row> rows = rawContacts == null
                ? List.of()
                : rawContacts.stream()
                        .filter(contact -> contact != null)
                        .map(ProContactSearchViewModel::toRow)
                        .toList();
        return new ProContactSearchViewModel(
                safeForm,
                safeElementName,
                safeElementId,
                safeKeyword,
                normalizedContactType,
                listAll,
                rawContacts != null,
                rows,
                addContactUrl,
                new Settings(safeForm, safeElementName, safeElementId));
    }

    private static Row toRow(Contact contact) {
        String systemId = contact instanceof ProfessionalContact professional
                ? StringUtils.defaultString(professional.getSystemId())
                : "";
        String id = contact.getId() == null ? "" : String.valueOf(contact.getId());
        String lastName = StringUtils.defaultString(contact.getLastName());
        String firstName = StringUtils.defaultString(contact.getFirstName());
        return new Row(
                systemId + "_" + id,
                lastName + "," + firstName,
                lastName,
                firstName,
                StringUtils.defaultString(contact.getResidencePhone()));
    }
}
