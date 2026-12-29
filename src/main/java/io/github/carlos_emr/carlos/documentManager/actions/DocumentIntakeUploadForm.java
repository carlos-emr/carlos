/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

/**
 * The fields of a request to {@link DocumentIntakeUploadController}.
 *
 * @since 2026-12-29
 */
public class DocumentIntakeUploadForm {

    private String method;
    private String destination;
    private String queue;
    private String destFolder;
    private String provider;
    private String source;

    /**
     * Binds the requested upload operation method name.
     *
     * @param method operation identifier
     */
    public void setMethod(String method) {
        this.method = method;
    }

    /**
     * Binds the target upload destination.
     *
     * @param destination destination identifier
     */
    public void setDestination(String destination) {
        this.destination = destination;
    }

    /**
     * Binds the target queue identifier.
     *
     * @param queue queue identifier string
     */
    public void setQueue(String queue) {
        this.queue = queue;
    }

    /**
     * Binds the incoming document subfolder name.
     *
     * @param destFolder folder name
     */
    public void setDestFolder(String destFolder) {
        this.destFolder = destFolder;
    }

    /**
     * Binds the target provider number for standard upload routing.
     *
     * @param provider provider number
     */
    public void setProvider(String provider) {
        this.provider = provider;
    }

    /**
     * Binds optional upload source metadata.
     *
     * @param source upload source label
     */
    public void setSource(String source) {
        this.source = source;
    }

    public String getDestFolder() {
        return destFolder;
    }

    public String getDestination() {
        return destination;
    }

    public String getMethod() {
        return method;
    }

    public String getProvider() {
        return provider;
    }

    public String getQueue() {
        return queue;
    }

    public String getSource() {
        return source;
    }
}
