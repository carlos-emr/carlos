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
 * {@code dhdr/consentSession}: is this consent session still the user's current one? Asked every
 * 15 seconds while a consent step is open, and by the viewlet window's <strong>Stay signed in</strong>
 * button (plan sections 6.2 and 6.4). It reads one row and changes nothing.
 *
 * @param demographicNo int the patient the request was authorised for
 * @param overrideId    long the decision
 * @since 2026-12-08
 */
public record DhdrConsentSessionCommand(int demographicNo, long overrideId) {

    /** Requires a decision number. */
    public DhdrConsentSessionCommand {
        if (overrideId <= 0) {
            throw new IllegalArgumentException("a consent step names its decision");
        }
    }
}
