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
package io.github.carlos_emr.carlos.integration.dhdr.command;

/**
 * {@code dhdr/consentContext}: send the provincial context of a Continue again after a failure
 * (CM05.01), or close the user's other open consent session and continue here (decision D13).
 *
 * @param demographicNo int the patient the request was authorised for
 * @param overrideId    long the decision
 * @param takeOver      boolean whether the user chose to close the other session and continue here
 * @since 2026-12-08
 */
public record DhdrConsentContextCommand(int demographicNo, long overrideId, boolean takeOver) {

    /** Requires a decision number. */
    public DhdrConsentContextCommand {
        if (overrideId <= 0) {
            throw new IllegalArgumentException("a consent step names its decision");
        }
    }
}
