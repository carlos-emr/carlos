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
 */
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * Who asked for a saved summary to be made. The pairing with the requesting provider is enforced where a draft is
 * saved: an {@link #INTERACTIVE} summary names the clinician who pressed the button, a {@link #SCHEDULED} one (made by
 * the background planner) names nobody, so a scheduled row can never pass as a clinician's request.
 *
 * @since 2026-12-03
 */
public enum Origin {
    /** A clinician pressed "Summarize"; the requesting provider is required. */
    INTERACTIVE,
    /** The background planner made it; there is no requesting provider. */
    SCHEDULED;

    /**
     * Checks the origin's pairing with the requesting provider.
     *
     * @param requestedBy the provider number, or {@code null}
     * @throws IllegalArgumentException when the pairing is wrong
     */
    public void checkRequestedBy(String requestedBy) {
        boolean named = requestedBy != null && !requestedBy.isBlank();
        if (this == INTERACTIVE && !named) {
            throw new IllegalArgumentException("An interactive summary must name the provider who asked for it");
        }
        if (this == SCHEDULED && requestedBy != null) {
            throw new IllegalArgumentException("A scheduled summary must not name a requesting provider");
        }
        if (named && requestedBy.length() > 6) {
            throw new IllegalArgumentException("A provider number is longer than 6 characters");
        }
    }
}
