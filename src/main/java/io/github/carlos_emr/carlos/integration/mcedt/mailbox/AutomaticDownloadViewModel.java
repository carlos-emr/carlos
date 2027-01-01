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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * Immutable view model for the automatic MCEDT download progress page
 * ({@code WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp}).
 *
 * @param files      List&lt;FileRow&gt; files queued in this download run
 * @param fetched    int count of files already saved to the inbox
 * @param remaining  int count of files not yet saved
 * @param inProgress boolean {@code true} while another file remains to be fetched
 * @since 2026-12-31
 */
public record AutomaticDownloadViewModel(List<FileRow> files, int fetched, int remaining, boolean inProgress) {

    public AutomaticDownloadViewModel {
        files = files == null ? List.of() : List.copyOf(files);
    }

    /**
     * Returns an empty view model when no automatic download session is active.
     *
     * @return AutomaticDownloadViewModel empty view model
     */
    public static AutomaticDownloadViewModel empty() {
        return new AutomaticDownloadViewModel(List.of(), 0, 0, false);
    }

    /**
     * Builds the view model snapshot from the current session {@link AutomaticDownload}.
     *
     * @param download AutomaticDownload active run state, or {@code null}
     * @return AutomaticDownloadViewModel immutable snapshot for rendering
     */
    public static AutomaticDownloadViewModel of(AutomaticDownload download) {
        if (download == null) {
            return empty();
        }
        List<MailboxFile> source = download.getFiles();
        MailboxFile current = download.getCurrent();
        int fetched = download.getFetched();
        List<FileRow> rows = new ArrayList<>(source.size());
        for (int index = 0; index < source.size(); index++) {
            MailboxFile file = source.get(index);
            String status;
            if (index < fetched) {
                status = "Download Completed";
            } else if (Objects.equals(file, current)) {
                status = "Downloading";
            } else {
                status = "Waiting";
            }
            rows.add(new FileRow(Objects.toString(file.id(), null), file.created(), file.type(), file.name(), status));
        }
        return new AutomaticDownloadViewModel(rows, fetched, download.getRemaining(), current != null);
    }

    /**
     * One row in the automatic download progress table.
     *
     * @param id      String decimal resource identifier
     * @param created Date defensive copy of the creation timestamp, or {@code null}
     * @param type    String display resource type
     * @param name    String resource filename
     * @param status  String current download status label
     */
    public record FileRow(String id, Date created, String type, String name, String status) {

        public FileRow {
            created = created == null ? null : new Date(created.getTime());
        }

        @Override
        public Date created() {
            return created == null ? null : new Date(created.getTime());
        }
    }
}
