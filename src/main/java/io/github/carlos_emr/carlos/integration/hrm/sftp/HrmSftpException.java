/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.sftp;

/**
 * Typed, PHI-free exception thrown by {@link HrmSftpClient} implementations for
 * transport, authentication, host-key verification, size-bound, and file operation failures.
 *
 * @since 2026-12-20
 */
public class HrmSftpException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Fixed operational error categories for alerting and audit logging. */
    public enum Category {
        CONNECTION_FAILED,
        AUTH_FAILED,
        HOST_KEY_MISMATCH,
        DIRECTORY_ERROR,
        DOWNLOAD_FAILED,
        FILE_TOO_LARGE,
        DELETE_FAILED,
        INVALID_FILENAME
    }

    private final Category category;

    /**
     * Constructs an SFTP exception with a fixed category and PHI-free message.
     *
     * @param category Category failure category
     * @param message  String PHI-free diagnostic message
     */
    public HrmSftpException(Category category, String message) {
        super(message);
        this.category = category;
    }

    /**
     * Constructs an SFTP exception with a fixed category, PHI-free message, and underlying cause.
     *
     * @param category Category failure category
     * @param message  String PHI-free diagnostic message
     * @param cause    Throwable underlying transport exception
     */
    public HrmSftpException(Category category, String message, Throwable cause) {
        super(message, cause);
        this.category = category;
    }

    /**
     * Returns the operational failure category.
     *
     * @return Category failure category
     */
    public Category getCategory() {
        return category;
    }
}
