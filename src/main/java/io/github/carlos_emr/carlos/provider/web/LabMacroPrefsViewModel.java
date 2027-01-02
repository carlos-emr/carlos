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
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setLabMacroPrefs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * View model for the Lab Macro Preferences window ({@code provider/setLabMacroPrefs.jsp}).
 *
 * @param status            save outcome ({@code "success"}, {@code "error"}, {@code "tooLong"}), or {@code null} on initial load
 * @param labMacroLength    character length of the submitted macro JSON when {@code status} is {@code "tooLong"}, otherwise {@code null}
 * @param labMacroMaxLength maximum allowed macro JSON length when {@code status} is {@code "tooLong"}, otherwise {@code null}
 * @param parseError        whether stored macro JSON could not be parsed
 * @param rawEditorOpen     whether the raw JSON editor panel should open expanded
 * @param rawJsonValue      JSON text displayed in the raw editor textarea
 * @param macros            parsed macro rows to render in the form editor
 * @param providers         active providers offered in the tickler assignee dropdowns
 * @since 2026-12-31
 */
public record LabMacroPrefsViewModel(
        String status,
        Integer labMacroLength,
        Integer labMacroMaxLength,
        boolean parseError,
        boolean rawEditorOpen,
        String rawJsonValue,
        List<MacroRow> macros,
        List<ProviderOption> providers) {

    public LabMacroPrefsViewModel {
        macros = List.copyOf(macros);
        providers = List.copyOf(providers);
    }

    /**
     * One editable macro row in the form editor.
     *
     * @param name      macro display name
     * @param comment   acknowledgement comment text
     * @param message   optional tickler message
     * @param ticklerTo assigned provider number, or empty string when unassigned
     * @param quantity  follow-up delay quantity as text
     * @param timeUnits follow-up delay unit code ({@code "1"}, {@code "7"}, {@code "30"}, or {@code "365"})
     */
    public record MacroRow(
            String name,
            String comment,
            String message,
            String ticklerTo,
            String quantity,
            String timeUnits) {
    }

    /**
     * One active provider entry offered for tickler assignment.
     *
     * @param providerNo provider number
     * @param fullName   display name shown in the dropdown
     */
    public record ProviderOption(String providerNo, String fullName) {
    }
}
