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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Immutable page model for {@code demographic/ManageContacts.jsp}.
 *
 * @param demographicNo String patient demographic number
 * @param patientNameAge String formatted patient name/sex/age banner text
 * @param settings       Settings JSON configuration consumed by {@code manage-contacts.js}
 * @since 2027-01-01
 */
public record ManageContactsViewModel(String demographicNo, String patientNameAge, Settings settings) {

    /**
     * JSON-serializable client configuration for {@code manage-contacts.js}.
     *
     * @param personalRowUrl      String endpoint returning a personal contact row fragment
     * @param professionalRowUrl  String endpoint returning a professional contact row fragment
     * @param demographicSearchUrl String internal patient search popup URL
     * @param providerSearchUrl   String provider search popup URL
     * @param contactSearchUrl    String personal contact search popup URL
     * @param proContactSearchUrl String external professional contact search popup URL
     * @param specialistSearchUrl String professional specialist search popup URL
     * @param demographicType     int {@code DemographicContact.TYPE_DEMOGRAPHIC}
     * @param contactType         int {@code DemographicContact.TYPE_CONTACT}
     * @param providerType        int {@code DemographicContact.TYPE_PROVIDER}
     * @param specialistType      int {@code DemographicContact.TYPE_PROFESSIONALSPECIALIST}
     * @param signedOutMessage    String localized session-expired message
     * @param loadRowErrorMessage String localized row-load failure message
     * @param contacts            List&lt;ContactRow&gt; personal contact entries
     * @param proContacts         List&lt;ProContactRow&gt; professional contact entries
     */
    public record Settings(
            String personalRowUrl,
            String professionalRowUrl,
            String demographicSearchUrl,
            String providerSearchUrl,
            String contactSearchUrl,
            String proContactSearchUrl,
            String specialistSearchUrl,
            int demographicType,
            int contactType,
            int providerType,
            int specialistType,
            String signedOutMessage,
            String loadRowErrorMessage,
            List<ContactRow> contacts,
            List<ProContactRow> proContacts) {

        /** Copies row lists defensively. */
        public Settings {
            contacts = List.copyOf(contacts);
            proContacts = List.copyOf(proContacts);
        }
    }

    /**
     * Serializable personal contact association row.
     */
    public record ContactRow(
            String id,
            String role,
            int type,
            String consentToContact,
            boolean active,
            String contactId,
            String contactName,
            String note,
            boolean sdm,
            boolean ec) {
    }

    /**
     * Serializable professional contact association row.
     */
    public record ProContactRow(
            String id,
            String role,
            int type,
            String consentToContact,
            boolean active,
            String contactId,
            String contactName) {
    }
}
