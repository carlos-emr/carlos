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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;

import java.util.Objects;

/**
 * {@code dhdr/viewletOutcome}: how a consent session ended, as the page reports it, and the codes
 * the viewlet returned (plan section 6.3). The server applies the rules; the page decides nothing.
 *
 * @param demographicNo int the patient the request was authorised for
 * @param overrideId    long the decision
 * @param ending        DhdrConsentCodes.Ending how the session ended
 * @param message       PcoiViewletMessage the codes, for {@link DhdrConsentCodes.Ending#MESSAGE}; empty otherwise
 * @since 2026-12-08
 */
public record DhdrViewletOutcomeCommand(int demographicNo, long overrideId, DhdrConsentCodes.Ending ending,
        PcoiViewletMessage message) {

    /** Requires a decision and an ending; keeps codes only with a message. */
    public DhdrViewletOutcomeCommand {
        if (overrideId <= 0) {
            throw new IllegalArgumentException("an outcome names its decision");
        }
        Objects.requireNonNull(ending, "ending");
        message = ending == DhdrConsentCodes.Ending.MESSAGE && message != null ? message : PcoiViewletMessage.NONE;
    }
}
