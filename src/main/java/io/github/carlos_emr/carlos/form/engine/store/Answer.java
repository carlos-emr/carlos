/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

/**
 * Stored state of one question. A question without any stored value has no {@code Answer} at all.
 *
 * @param text exact text, null for {@link State#NULL}, empty for {@link State#BLANK}
 */
public record Answer(State state, String text) {
    public static final Answer NULL = new Answer(State.NULL, null);
    public static final Answer BLANK = new Answer(State.BLANK, "");
    public static final Answer YES = new Answer(State.VALUE, "true");
    public static final Answer NO = new Answer(State.VALUE, "false");

    /** How a value is present. */
    public enum State {
        NULL, BLANK, VALUE,
        /** Stored value that the question type cannot express. It is shown and kept as it is. */
        UNREPRESENTED
    }

    public Answer {
        boolean valid = switch (state) {
            case NULL -> text == null;
            case BLANK -> text != null && text.isEmpty();
            case VALUE -> text != null && !text.isEmpty();
            case UNREPRESENTED -> text != null;
        };
        if (!valid) throw new IllegalArgumentException("Answer state does not match its text");
    }

    public static Answer of(String text) {
        if (text == null) return NULL;
        return text.isEmpty() ? BLANK : new Answer(State.VALUE, text);
    }

    /** True when the clinician or the chart recorded something other than "not answered". */
    public boolean isRecorded() {
        return state == State.VALUE || state == State.UNREPRESENTED;
    }

    /** Never the content: answers must not reach a log. */
    @Override
    public String toString() {
        return "Answer[" + state + "]";
    }
}
