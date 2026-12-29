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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

/**
 * One saved record in a chart list.
 *
 * @param demographicNo chart that holds it; another number than the open chart when that chart was merged into it
 * @param formId installed form that opens it, null when none does
 * @param label form name for the chart
 * @param latest the record of its form and chart number that no other one continues, by the ledger and not by the clock; the
 *               last one by date where only the date is known. A merged chart has a latest record of its own.
 * @param problem null when it can be opened
 * @param url address relative to the context path that opens it or explains why it cannot be opened
 * @param manifest release that wrote it, null for a record that no release has pinned
 */
public record HistoryEntry(RecordRef ref, int demographicNo, String formId, String label, LocalDateTime created, LocalDateTime edited,
                           String author, boolean latest, Boolean complete, HandlerProblem problem, String url, String manifest) {
    public HistoryEntry(RecordRef ref, int demographicNo, String formId, String label, LocalDateTime created, LocalDateTime edited,
                        String author, boolean latest, Boolean complete, HandlerProblem problem, String url) {
        this(ref, demographicNo, formId, label, created, edited, author, latest, complete, problem, url, null);
    }

    HistoryEntry latest(boolean newest) {
        return newest == latest ? this
                : new HistoryEntry(ref, demographicNo, formId, label, created, edited, author, newest, complete, problem, url, manifest);
    }

    /** Key that is the same for all records which a clinician knows as one form. */
    public String form() {
        return formId != null ? formId : problem != null && problem.formId() != null ? problem.formId() : ref.source();
    }

    /** Address for a list that stays on the screen: a revision that is saved in the meantime is opened instead of this one. */
    public String latestUrl() {
        if (!latest || problem != null) return url;
        return formId == null ? url.substring(0, url.lastIndexOf('=') + 1) + "latest"
                : "/form/native?form=" + URLEncoder.encode(formId, StandardCharsets.UTF_8) + "&demographic_no=" + demographicNo + "&formId=latest";
    }
}
