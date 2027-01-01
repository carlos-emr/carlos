/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.List;

/**
 * View model for the prevention vaccine disambiguation popup.
 *
 * @param nameAge     formatted patient name, sex and age heading
 * @param unavailable whether any mapped vaccine could not be resolved
 * @param choices     selectable CVC immunization choices
 * @param fallbackUrl application-relative URL when no mapped vaccine is available
 */
public record PreventionDisambiguateViewModel(
        String nameAge,
        boolean unavailable,
        List<Choice> choices,
        String fallbackUrl) {

    /** Creates an immutable copy of the selectable choices. */
    public PreventionDisambiguateViewModel {
        choices = List.copyOf(choices);
    }

    /**
     * One selectable vaccine entry.
     *
     * @param url        application-relative URL to the prevention entry form
     * @param label      vaccine picklist display name
     * @param snomedCode SNOMED CT code shown when multiple choices share the same label, or {@code null}
     */
    public record Choice(String url, String label, String snomedCode) {
    }
}
