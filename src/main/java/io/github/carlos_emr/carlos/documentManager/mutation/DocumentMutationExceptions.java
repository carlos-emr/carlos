/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.mutation;

/**
 * Domain exceptions separating HTTP 400 validation failures from HTTP 404 missing/deleted
 * document conditions during stored-document page mutations.
 *
 * @since 2026-12-19
 */
public final class DocumentMutationExceptions {

    private DocumentMutationExceptions() {
    }

    /**
     * Raised when client mutation parameters or page bounds are invalid (HTTP 400).
     */
    public static final class InvalidMutationInputException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InvalidMutationInputException(String message) {
            super(message);
        }
    }

    /**
     * Raised when the target document record is missing, deleted, or absent on disk (HTTP 404).
     */
    public static final class DocumentNotFoundException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public DocumentNotFoundException(String message) {
            super(message);
        }
    }
}
