/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * The files of an automatic download, in the order in which they are fetched, and how far it is.
 *
 * @since 2026-12-29
 */
public final class AutomaticDownload implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<MailboxFile> files;
    private final List<String> errors;
    private final List<String> notices = new ArrayList<>();
    private int fetched;
    private boolean stopped;

    /** @param errors why files of some billing numbers are missing */
    AutomaticDownload(List<MailboxFile> files, List<String> errors) {
        this.files = List.copyOf(files);
        this.errors = new ArrayList<>(errors);
    }

    public List<MailboxFile> getFiles() {
        return files;
    }

    /** How many of the files are in the inbox. */
    public int getFetched() {
        return fetched;
    }

    /** How many of the files are not in the inbox. */
    public int getRemaining() {
        return files.size() - fetched;
    }

    /** The file to fetch next, or {@code null} when there is none or the download was stopped. */
    public MailboxFile getCurrent() {
        return stopped || fetched == files.size() ? null : files.get(fetched);
    }

    void currentFetched() {
        fetched++;
    }

    /** After this the page does not ask for another file. */
    void stop(String error) {
        stopped = true;
        errors.add(error);
    }

    void addNotice(String notice) {
        notices.add(notice);
    }

    List<String> errors() {
        return errors;
    }

    List<String> notices() {
        return notices;
    }
}
