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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import java.io.Serial;
import java.util.List;

/** A request that is refused. Messages are for the clinician, name questions and contain no answers. */
public final class FormRefusal extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;
    private final Code code;
    private final transient List<Issue> issues;
    private final boolean hidden;

    /** Reason with its HTTP status. {@code UNCERTAIN}: nobody knows whether it was carried out, so the same receipt has to be sent again. */
    public enum Code {
        INVALID(400), DENIED(403), NOT_FOUND(404), STALE(409), CONFLICT(409), CHECK(422), REPORT(422), UNCERTAIN(500), UNAVAILABLE(503);
        private final int status;

        Code(int status) {
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    /**
     * @param item link id, null when the issue is not about one question
     * @param row key of the row in a repeating group, null otherwise
     * @param check id of the check that failed, null when no check of the package is involved
     * @param confirmable the clinician can accept it by sending {@code check} with the next save
     */
    public record Issue(String item, String row, String check, String message, boolean confirmable) {
        public Issue(String item, String check, String message, boolean confirmable) {
            this(item, null, check, message, confirmable);
        }
    }

    public FormRefusal(Code code, String message, List<Issue> issues) {
        this(code, message, issues, false);
    }

    private FormRefusal(Code code, String message, List<Issue> issues, boolean hidden) {
        super(message);
        this.code = code;
        this.issues = List.copyOf(issues);
        this.hidden = hidden;
    }

    /** A form or record that a rule hides from this user. The answer is the same as for one that does not exist. */
    static FormRefusal hidden(String message) {
        return new FormRefusal(Code.NOT_FOUND, message, List.of(), true);
    }

    public FormRefusal(Code code, String message) {
        this(code, message, List.of());
    }

    public Code code() {
        return code;
    }

    public List<Issue> issues() {
        return issues;
    }

    /** For the audit only: it exists, but the user may not know that. Never tell the browser. */
    public boolean isHidden() {
        return hidden;
    }
}
