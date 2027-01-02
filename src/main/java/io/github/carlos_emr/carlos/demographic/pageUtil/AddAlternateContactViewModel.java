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
 * Immutable page model for {@code demographic/AddAlternateContact.jsp}.
 *
 * @param creatorDemo          String demographic number of the patient whose relationships are managed
 * @param creatorNameAge       String formatted name/sex/age banner text for the creator patient
 * @param searchMode           String active search mode for patient lookup
 * @param linkingDemo          String selected candidate patient demographic number, if any
 * @param linkingName          String selected candidate patient display name, if any
 * @param relationshipOptions  List&lt;RelationshipOption&gt; active relationship type options
 * @param relationships        List&lt;RelationshipRow&gt; authorized existing relationship rows
 * @since 2027-01-01
 */
public record AddAlternateContactViewModel(
        String creatorDemo,
        String creatorNameAge,
        String searchMode,
        String linkingDemo,
        String linkingName,
        List<RelationshipOption> relationshipOptions,
        List<RelationshipRow> relationships) {

    /** Copies list fields defensively. */
    public AddAlternateContactViewModel {
        relationshipOptions = List.copyOf(relationshipOptions);
        relationships = List.copyOf(relationships);
    }

    /**
     * Active relationship dropdown option.
     *
     * @param value String submitted option value
     * @param label String displayed option text
     */
    public record RelationshipOption(String value, String label) {
    }

    /**
     * Existing relationship table row.
     *
     * @param id       String relationship record ID
     * @param name     String formatted related patient name
     * @param relation String relationship type text
     * @param sdm      String "yes" when substitute decision maker, otherwise empty
     * @param notes    String free-text relationship notes
     */
    public record RelationshipRow(String id, String name, String relation, String sdm, String notes) {
    }
}
