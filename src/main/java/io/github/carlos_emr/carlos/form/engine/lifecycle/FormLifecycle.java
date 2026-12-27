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

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.util.Map;

/** Use cases of the engine. Every method checks access itself; callers only translate requests and responses. */
public interface FormLifecycle {
    OpenedForm open(LoggedInInfo user, HttpSession session, OpenRequest request) throws FormRefusal;

    /**
     * Compares the address of a request with its editor, so that the audit cannot name another chart than the one that is changed.
     * An unknown token passes, because the request itself knows best what to say about it.
     *
     * @throws FormRefusal {@code NOT_FOUND} when the editor belongs to another form or patient
     */
    void requireSame(LoggedInInfo user, HttpSession session, String token, String formId, int demographicNo) throws FormRefusal;

    SaveOutcome save(LoggedInInfo user, HttpSession session, SaveRequest request) throws FormRefusal;

    /**
     * A null patch discards the entire draft. An empty patch removes only the editable answers.
     * @return whether the editor still owns any draft after this request
     */
    boolean draft(LoggedInInfo user, HttpSession session, String token, AnswerPatch patch) throws FormRefusal;

    /**
     * Tells whether the page of an editor is still open. When too many forms are open, those that were left make room first,
     * and then the one that was not used for the longest time. A page that comes back can still be saved.
     *
     * @throws FormRefusal when the editor is no longer known, so that an open page can say it before more is typed
     */
    void window(LoggedInInfo user, HttpSession session, String token, boolean open) throws FormRefusal;

    /**
     * @param isRenewed whether the result counts as new for what is calculated from it. It does not when the same question had failed
     *        at the opening: what is recorded then stays until one of its answers changes
     */
    record Invoked(OperationResult result, boolean isRenewed) { }

    /** Runs an operation that the behaviour file names. */
    Invoked invoke(LoggedInInfo user, HttpSession session, String token, String operation, Map<String, Object> arguments, String receipt) throws FormRefusal;

    byte[] report(LoggedInInfo user, HttpSession session, ReportCommand command) throws FormRefusal;

    /** Loads one saved record for read-only export without creating a session editor or running open operations. */
    ExportedForm export(LoggedInInfo user, String formId, int demographicNo, int recordId, String source) throws FormRefusal;
}
