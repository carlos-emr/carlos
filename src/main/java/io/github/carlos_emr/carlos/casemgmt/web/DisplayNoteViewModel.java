/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.common.NoteMarkupNode;

import java.util.List;

/**
 * Immutable page model for {@code casemgmt/displayNote.jsp}.
 *
 * @param mode  String display mode: {@code raw}, {@code formatted}, or {@code plain}
 * @param text  String raw unescaped note text
 * @param nodes List&lt;NoteMarkupNode&gt; parsed markdown nodes when {@code mode} is {@code formatted}
 * @since 2027-01-01
 */
public record DisplayNoteViewModel(String mode, String text, List<NoteMarkupNode> nodes) {

    public DisplayNoteViewModel {
        text = text == null ? "" : text;
        nodes = nodes == null ? List.of() : List.copyOf(nodes);
    }

    /**
     * Builds the display model for a single expanded note fragment.
     *
     * @param rawNote       String stored note text
     * @param raw           boolean true when raw text was requested
     * @param formattedNote boolean true when markdown formatting is active for this note and viewer
     * @return DisplayNoteViewModel immutable model
     */
    public static DisplayNoteViewModel of(String rawNote, boolean raw, boolean formattedNote) {
        String safeText = rawNote == null ? "" : rawNote;
        if (raw) {
            return new DisplayNoteViewModel("raw", safeText, List.of());
        }
        if (formattedNote) {
            return new DisplayNoteViewModel("formatted", safeText, NoteMarkupNode.fromMarkdown(safeText));
        }
        return new DisplayNoteViewModel("plain", safeText, List.of());
    }
}
