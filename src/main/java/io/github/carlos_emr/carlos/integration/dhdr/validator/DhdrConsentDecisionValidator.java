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
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentDecisionCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads a posted answer to the consent prompt (DHDR09.04). A reason longer than its column is
 * refused here, before anything is recorded, rather than cut (plan section 6.2).
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrConsentDecisionValidator {

    /** The decision is not one of CONTINUE, REFUSE or CANCEL. */
    public static final String DECISION_INVALID = "DECISION_INVALID";
    /** The blocked search is not named by a positive whole number. */
    public static final String SEARCH_INVALID = "SEARCH_INVALID";
    /** The reason is longer than 512 characters. */
    public static final String REASON_TOO_LONG = "REASON_TOO_LONG";

    /**
     * The posted values, read into a command, or what was wrong with them.
     *
     * @param command DhdrConsentDecisionCommand the decision, or {@code null} when not valid
     * @param errors  List&lt;String&gt; the fixed codes of the values that were not accepted
     */
    public record Result(DhdrConsentDecisionCommand command, List<String> errors) {

        /** Copies the list. */
        public Result {
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        /**
         * @return boolean whether every value was accepted
         */
        public boolean isValid() {
            return command != null;
        }
    }

    /**
     * @param demographicNo int the patient the request was authorised for
     * @param searchRef     String the posted search reference
     * @param decision      String the posted decision
     * @param reason        String the posted reason, or {@code null}
     * @return Result the command, or the errors
     */
    public Result parse(int demographicNo, String searchRef, String decision, String reason) {
        List<String> errors = new ArrayList<>();
        Optional<DhdrConsentCodes.Decision> chosen = DhdrConsentCodes.Decision.fromCode(decision);
        if (chosen.isEmpty()) {
            errors.add(DECISION_INVALID);
        }
        long search = DhdrConsentStepValidator.positiveLong(searchRef);
        if (search <= 0) {
            errors.add(SEARCH_INVALID);
        }
        String trimmed = reason == null ? null : reason.strip();
        if (trimmed != null && trimmed.length() > DhdrConsentDecisionCommand.MAX_REASON) {
            errors.add(REASON_TOO_LONG);
        }
        if (!errors.isEmpty()) {
            return new Result(null, errors);
        }
        return new Result(new DhdrConsentDecisionCommand(demographicNo, search, chosen.get(), trimmed), List.of());
    }
}
