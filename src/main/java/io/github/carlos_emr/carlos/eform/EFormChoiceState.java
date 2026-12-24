/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * What the checkboxes and multiple selects of an eForm page showed when it was saved.
 *
 * <p><b>Why the page says it.</b> A browser posts only ticked boxes and chosen options. An unticked
 * box posts nothing, exactly like a box that the form's own script disabled or removed, and the
 * stored form is built from the template: a box that starts ticked came back ticked after the user
 * had cleared it. Boxes that share a name and have no {@code value} all post {@code "on"}, so the
 * server could not tell which of them was ticked either. {@code eform_floating_toolbar.js} (section
 * {@code eform-choice-state}) therefore posts {@value #PARAMETER} with each save, and
 * {@code EForm.setValues} applies it to the stored form.</p>
 *
 * <p><b>Format.</b> One argument: JSON, {@code {"boxes": {name: state}, "emptyLists": [name]}}, as
 * base64url text. A state has one character for each checkbox of the name, in page order:
 * {@code 1} ticked, {@code 0} unticked, {@code -} disabled. {@code emptyLists} names the enabled
 * multiple selects in which nothing is chosen.</p>
 *
 * <p>The argument only says how the form's own controls are shown. It is not a field: it gets no
 * value row, and names that are not on the template are ignored.</p>
 *
 * @since 2026-12-24
 */
public final class EFormChoiceState {

    /** The request argument. {@code eform_floating_toolbar.js} uses the same name. */
    public static final String PARAMETER = "carlos-choice-state";

    /** A save whose page reported nothing: a page without such controls, or one that ran no script. */
    public static final EFormChoiceState NONE = new EFormChoiceState(Map.of(), Set.of());

    /** Room for more boxes than Tomcat would accept as arguments. */
    static final int MAX_CHARS = 1024 * 1024;

    private static final Pattern STATE = Pattern.compile("[01-]+");
    private static final ObjectMapper JSON =
            new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final Map<String, String> boxes;
    private final Set<String> emptyLists;

    private EFormChoiceState(Map<String, String> boxes, Set<String> emptyLists) {
        this.boxes = Map.copyOf(boxes);
        this.emptyLists = Set.copyOf(emptyLists);
    }

    /** Why a submission's choice state was refused. Names the failed rule only, never what was posted. */
    public static final class InvalidChoiceStateException extends Exception {
        private static final long serialVersionUID = 1L;

        InvalidChoiceStateException(String reason) {
            super(reason);
        }
    }

    /**
     * Reads the argument of one save.
     *
     * @param posted every value posted as {@value #PARAMETER}, or {@code null} when there is none
     * @return the state, {@link #NONE} when the page posted none
     * @throws InvalidChoiceStateException when the argument is not what the page writes
     */
    public static EFormChoiceState read(String[] posted) throws InvalidChoiceStateException {
        if (posted == null || posted.length == 0) return NONE;
        if (posted.length > 1) throw new InvalidChoiceStateException("choice state posted more than once");
        if (posted[0].length() > MAX_CHARS) throw new InvalidChoiceStateException("choice state is too long");
        JsonNode root;
        try {
            root = JSON.readTree(Base64.getUrlDecoder().decode(posted[0]));
        } catch (IllegalArgumentException | IOException e) {
            // The cause can quote the content, which holds the form's field names.
            throw new InvalidChoiceStateException("choice state is not readable");
        }
        if (!root.path("boxes").isObject() || !root.path("emptyLists").isArray()) {
            throw new InvalidChoiceStateException("choice state has the wrong shape");
        }
        Map<String, String> boxes = new HashMap<>();
        for (Map.Entry<String, JsonNode> entry : root.path("boxes").properties()) {
            String state = entry.getValue().isTextual() ? entry.getValue().textValue() : "";
            if (!STATE.matcher(state).matches()) {
                throw new InvalidChoiceStateException("choice state of a checkbox is malformed");
            }
            boxes.put(entry.getKey(), state);
        }
        Set<String> emptyLists = new HashSet<>();
        for (JsonNode name : root.path("emptyLists")) {
            if (!name.isTextual()) throw new InvalidChoiceStateException("choice state of a list is malformed");
            emptyLists.add(name.textValue());
        }
        return new EFormChoiceState(boxes, emptyLists);
    }

    /**
     * The reported state of the checkboxes called {@code name}, in page order: {@code 1} ticked,
     * {@code 0} unticked, {@code -} disabled.
     *
     * @return the state, or {@code null} when the page reported none for this name
     */
    public String boxes(String name) {
        return boxes.get(name);
    }

    /** The names of the multiple selects in which the page showed no choice. */
    public Set<String> emptyLists() {
        return emptyLists;
    }
}
