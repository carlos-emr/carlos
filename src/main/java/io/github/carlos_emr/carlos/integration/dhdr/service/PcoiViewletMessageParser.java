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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletMessage;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Reads the return codes the page took from the PCOI viewlet's message and decides what the
 * consent session's outcome was (plan section 6.3, DHDR11.01).
 *
 * <p>A message can carry successes, errors and a cancel at once: the developer guide says some
 * downstream calls can fail while others succeed. The rows of the plan's table are read in order
 * and the first that applies decides: any success means the override was reported; errors without
 * a success mean it failed; the cancel code alone means the user cancelled; anything else, and a
 * frame that closed with no message, means no result was reported. Whatever is decided here,
 * the search that follows decides what the user sees.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class PcoiViewletMessageParser {

    /** A return code: capital letters, digits and underscores, at most 64 characters. */
    public static final Pattern CODE = Pattern.compile("^[A-Z0-9_]{1,64}$");

    /** The code the viewlet sends when the user cancelled in it. */
    public static final String CANCELLED = "PCOI_CONSENT_CANCELLED";

    /** The most codes kept from one list. */
    static final int MAX_CODES = 20;

    /**
     * Keeps the codes that match {@link #CODE}, at most {@value #MAX_CODES} from each list, and
     * counts the rest with those the page already dropped.
     *
     * @param successes     String[] the posted success codes, or {@code null}
     * @param errors        String[] the posted error codes, or {@code null}
     * @param utility       String[] the posted utility codes, or {@code null}
     * @param droppedOnPage int how many codes the page dropped
     * @return PcoiViewletMessage the accepted codes
     */
    public PcoiViewletMessage read(String[] successes, String[] errors, String[] utility, int droppedOnPage) {
        int[] dropped = {Math.max(0, droppedOnPage)};
        List<String> kept = codes(successes, dropped);
        List<String> failed = codes(errors, dropped);
        List<String> other = codes(utility, dropped);
        return new PcoiViewletMessage(kept, failed, other, dropped[0]);
    }

    /**
     * @param ending  DhdrConsentCodes.Ending how the page says the session ended
     * @param message PcoiViewletMessage the codes, for a message
     * @return DhdrConsentCodes.FinalOutcome how the decision ended
     */
    public DhdrConsentCodes.FinalOutcome classify(DhdrConsentCodes.Ending ending, PcoiViewletMessage message) {
        Objects.requireNonNull(ending, "ending");
        PcoiViewletMessage codes = message == null ? PcoiViewletMessage.NONE : message;
        return switch (ending) {
            case MESSAGE -> classifyMessage(codes);
            case CLOSED_NO_MESSAGE -> DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED;
            case WINDOW_LEFT -> DhdrConsentCodes.FinalOutcome.WINDOW_LEFT;
            case CONTEXT_ABANDONED -> DhdrConsentCodes.FinalOutcome.CONTEXT_ABANDONED;
            case ORGANISATION_SWITCH -> DhdrConsentCodes.FinalOutcome.ORGANISATION_SWITCH;
            case SUPERSEDED -> DhdrConsentCodes.FinalOutcome.SUPERSEDED;
            case NOT_LOADED -> DhdrConsentCodes.FinalOutcome.VIEWLET_NOT_LOADED;
        };
    }

    private static DhdrConsentCodes.FinalOutcome classifyMessage(PcoiViewletMessage message) {
        if (!message.successes().isEmpty()) {
            // PCOI_CONSENT_SUCCESS_02 or 201 confirm DHDR; PCOI_CONSENT_SUCCESS_01 confirms only
            // the consent record. Either way the search that follows decides, and errors or a
            // cancel beside a success are shown and recorded without changing the outcome.
            return DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED;
        }
        if (!message.errors().isEmpty()) {
            return DhdrConsentCodes.FinalOutcome.VIEWLET_ERROR;
        }
        if (message.utility().equals(List.of(CANCELLED))) {
            return DhdrConsentCodes.FinalOutcome.VIEWLET_CANCELLED;
        }
        return DhdrConsentCodes.FinalOutcome.NO_RESULT_REPORTED;
    }

    private static List<String> codes(String[] posted, int[] dropped) {
        List<String> kept = new ArrayList<>();
        if (posted == null) {
            return kept;
        }
        for (String raw : posted) {
            String code = raw == null ? "" : raw.trim();
            if (CODE.matcher(code).matches() && kept.contains(code)) {
                // A repeat adds nothing, whether or not the list is full, so it is not a loss.
                continue;
            }
            if (CODE.matcher(code).matches() && kept.size() < MAX_CODES) {
                kept.add(code);
            } else {
                dropped[0]++;
            }
        }
        return kept;
    }
}
