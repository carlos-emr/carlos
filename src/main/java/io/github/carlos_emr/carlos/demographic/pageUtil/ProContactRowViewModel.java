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
 * WEB-INF/jsp/demographic/procontact.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;

/**
 * Immutable view model for a new professional-contact association row rendered by
 * {@code WEB-INF/jsp/demographic/procontact.jsp}.
 *
 * @param id                     String form row index
 * @param searchLabel            String text for the search trigger, or empty when omitted
 * @param providerType           int type constant for internal providers
 * @param contactType            int type constant for external professional contacts
 * @param specialistType         int type constant for professional specialists
 * @param externalContactEnabled boolean {@code true} when external contacts are offered in the UI
 * @since 2027-01-01
 */
public record ProContactRowViewModel(
        String id,
        String searchLabel,
        int providerType,
        int contactType,
        int specialistType,
        boolean externalContactEnabled) {

    /**
     * Builds the view model for a row request, reading the external-contact feature flag from clinic properties.
     *
     * @param id     String form row index, or {@code null}
     * @param search String search button text, or {@code null}
     * @return ProContactRowViewModel ready for rendering
     */
    public static ProContactRowViewModel of(String id, String search) {
        boolean externalEnabled = "true".equals(
                CarlosProperties.getInstance().getProperty("NEW_CONTACTS_UI_EXTERNAL_CONTACT", "true"));
        return new ProContactRowViewModel(
                StringUtils.defaultString(id),
                StringUtils.defaultString(search),
                DemographicContact.TYPE_PROVIDER,
                DemographicContact.TYPE_CONTACT,
                DemographicContact.TYPE_PROFESSIONALSPECIALIST,
                externalEnabled);
    }
}
