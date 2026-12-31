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

import java.io.File;
import java.io.Serializable;
import java.math.BigInteger;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import ca.ontario.health.edt.ResponseResult;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.isAccepted;

/**
 * The files of an automatic upload, in the order in which they are sent, and what has become of each of them.
 *
 * @since 2026-12-29
 */
public final class AutomaticUpload implements Serializable {

    private static final long serialVersionUID = 1L;

    private final List<Entry> files;
    private final boolean complete;
    private boolean stopped;

    /** @param complete whether the outbox has every claim file that was generated */
    AutomaticUpload(List<File> files, boolean complete) {
        this.files = files.stream().map(Entry::new).toList();
        this.complete = complete;
    }

    public List<Entry> getFiles() {
        return files;
    }

    /** The file whose turn it is, or {@code null} when all files are done or the upload was stopped. */
    public Entry getCurrent() {
        return stopped ? null : files.stream().filter(Entry::isOpen).findFirst().orElse(null);
    }

    /** The file whose turn it is, if it is that far. */
    Optional<Entry> due(State state) {
        return Optional.ofNullable(getCurrent()).filter(file -> file.state == state);
    }

    boolean isComplete() {
        return complete;
    }

    /** Whether the Ministry has answered for every file, and none of those that it has is left in the outbox. */
    public boolean isFinished() {
        return !stopped && !files.isEmpty() && files.stream().noneMatch(Entry::isOpen);
    }

    /** After this the page does not ask for another step. */
    void stop() {
        stopped = true;
    }

    /** How far a file is, with the text that the page shows for it. */
    public enum State {
        WAITING(""),
        UPLOADED("Successful Upload"),
        NOT_UPLOADED("Failed Upload"),
        SUBMITTED("Successful Submit"),
        NOT_SUBMITTED("Failed Submit");

        private final String text;

        State(String text) {
            this.text = text;
        }

        public String getText() {
            return text;
        }
    }

    /** One of the files. */
    public static final class Entry implements Serializable {

        private static final long serialVersionUID = 1L;

        private final String name;
        private final Date created;
        private State state = State.WAITING;
        private BigInteger uploadId;
        private String answer;

        private Entry(File file) {
            name = file.getName();
            created = new Date(file.lastModified());
        }

        public String getName() {
            return name;
        }

        public Date getCreated() {
            return created;
        }

        public State getState() {
            return state;
        }

        /** What the Ministry said about the file. */
        public String getAnswer() {
            return answer;
        }

        /** The id that the Ministry gave the uploaded file. */
        BigInteger uploadId() {
            return uploadId;
        }

        void uploaded(ResponseResult receipt) {
            uploadId = receipt.getResourceID();
            state = isAccepted(receipt) ? State.UPLOADED : State.NOT_UPLOADED;
            answer = receipt.getResult().getMsg();
        }

        void submitted(ResponseResult receipt) {
            state = isAccepted(receipt) ? State.SUBMITTED : State.NOT_SUBMITTED;
            answer = receipt.getResult().getMsg();
        }

        private boolean isOpen() {
            return state == State.WAITING || state == State.UPLOADED;
        }
    }
}
