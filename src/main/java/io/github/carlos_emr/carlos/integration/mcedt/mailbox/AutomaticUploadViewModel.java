/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUpload.Entry;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUpload.State;

/**
 * Immutable view model for the automatic MCEDT upload progress page
 * ({@code WEB-INF/jsp/mcedt/mailbox/autoUpload.jsp}).
 *
 * @param files      List&lt;FileRow&gt; files tracked in this upload run
 * @param finished   boolean {@code true} when every file has a terminal Ministry answer
 * @param nextAction String next step route path ({@code /mcedt/autoUploadToMcedt} or
 *                   {@code /mcedt/autoUploadSubmitToMcedt}), or {@code null} when stopped or complete
 * @since 2026-12-31
 */
public record AutomaticUploadViewModel(List<FileRow> files, boolean finished, String nextAction) {

    private static final String UPLOAD_STEP = "/mcedt/autoUploadToMcedt";
    private static final String SUBMIT_STEP = "/mcedt/autoUploadSubmitToMcedt";

    public AutomaticUploadViewModel {
        files = files == null ? List.of() : List.copyOf(files);
    }

    /**
     * Builds the view model snapshot from the current session {@link AutomaticUpload}.
     *
     * @param upload AutomaticUpload active run state, or {@code null}
     * @return AutomaticUploadViewModel immutable snapshot for rendering
     */
    public static AutomaticUploadViewModel of(AutomaticUpload upload) {
        if (upload == null) {
            return new AutomaticUploadViewModel(List.of(), false, null);
        }
        Entry current = upload.getCurrent();
        List<FileRow> rows = upload.getFiles().stream()
                .map(file -> FileRow.of(file, current))
                .toList();
        String nextAction = null;
        if (current != null) {
            nextAction = current.getState() == State.WAITING ? UPLOAD_STEP : SUBMIT_STEP;
        }
        return new AutomaticUploadViewModel(rows, upload.isFinished(), nextAction);
    }

    /**
     * One row in the automatic upload progress table.
     *
     * @param name     String filename
     * @param created  String formatted modification timestamp matching {@link java.util.Date#toString()}
     * @param progress String display progress text
     * @param answer   String Ministry response message, or {@code null}
     */
    public record FileRow(String name, String created, String progress, String answer) {

        private static FileRow of(Entry file, Entry current) {
            String progress;
            if (!Objects.equals(file, current)) {
                progress = file.getState().getText();
            } else if (file.getState() == State.WAITING) {
                progress = "Uploading...";
            } else {
                progress = "Submitting...";
            }
            return new FileRow(
                    file.getName(),
                    file.getCreated() == null ? "" : file.getCreated().toString(),
                    progress,
                    file.getAnswer());
        }
    }
}
