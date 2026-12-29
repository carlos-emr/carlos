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
package io.github.carlos_emr.carlos.documentManager.mutation;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;

/**
 * Immutable command describing a validated stored-document page mutation request.
 *
 * @param operation mutation operation ({@link Operation})
 * @param documentId positive document identifier
 * @param sourceRevision 64-character lowercase hex SHA-256 revision observed by the viewer
 * @param queueId target queue ID for split operations (defaults to {@code "1"})
 * @param pageSelections ordered page/rotation selections for split operations
 * @param loggedInInfo authenticated session context
 * @since 2026-12-19
 */
public record DocumentPageMutationCommand(
        Operation operation,
        int documentId,
        String sourceRevision,
        String queueId,
        List<PageSelection> pageSelections,
        LoggedInInfo loggedInInfo) {

    /**
     * Compact constructor preserving immutable page selection lists.
     */
    public DocumentPageMutationCommand {
        pageSelections = pageSelections == null ? List.of() : List.copyOf(pageSelections);
    }

    /**
     * Supported stored-document page mutation operations.
     */
    public enum Operation {
        SPLIT("split", false),
        ROTATE_90("rotate90", true),
        ROTATE_180("rotate180", true),
        REMOVE_FIRST_PAGE("removeFirstPage", true);

        private final String methodName;
        private final boolean inPlace;

        Operation(String methodName, boolean inPlace) {
            this.methodName = methodName;
            this.inPlace = inPlace;
        }

        /**
         * Returns the external HTTP {@code method} parameter name for this operation.
         *
         * @return external operation name
         */
        public String methodName() {
            return methodName;
        }

        /**
         * Returns whether this operation replaces the stored document bytes in place.
         *
         * @return {@code true} for in-place mutations; {@code false} for split
         */
        public boolean isInPlace() {
            return inPlace;
        }

        /**
         * Resolves an external {@code method} parameter to a supported {@link Operation}.
         *
         * @param value raw request parameter
         * @return matching operation, or {@code null} when unrecognized
         */
        public static Operation fromMethod(String value) {
            if (value == null) {
                return null;
            }
            for (Operation candidate : values()) {
                if (candidate.methodName.equals(value)) {
                    return candidate;
                }
            }
            return null;
        }
    }

    /**
     * One selected 1-based page and its signed visual rotation delta in multiples of 90 degrees.
     *
     * @param pageNumber positive 1-based source page number
     * @param rotationDeltaDegrees signed 32-bit integer multiple of 90
     */
    public record PageSelection(int pageNumber, int rotationDeltaDegrees) {
    }
}
