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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentStepViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentStepViewModel;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

/**
 * The replies the five consent step actions share (plan section 6): the step as JSON, a request
 * whose values were not accepted, and an unexpected failure. Each reply is written straight to
 * the response, and the action then returns {@code NONE}.
 *
 * @since 2026-12-08
 */
final class DhdrConsentReplies {

    /** The status of a reply to values that were not accepted. */
    static final String INVALID = "INVALID";

    /** The status of a reply to an unexpected failure. */
    static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private DhdrConsentReplies() {
    }

    /**
     * @param response      HttpServletResponse the reply
     * @param assembler     DhdrConsentStepViewModelAssembler words the step
     * @param step          DhdrConsentStep how the request ended
     * @param demographicNo int the patient
     * @param bundle        ResourceBundle the page's language bundle
     * @param today         LocalDate today at the clinic
     * @throws IOException when the reply cannot be written
     */
    static void writeStep(HttpServletResponse response, DhdrConsentStepViewModelAssembler assembler,
            DhdrConsentStep step, int demographicNo, ResourceBundle bundle, LocalDate today) throws IOException {
        DhdrConsentStepViewModel model = assembler.assemble(step, demographicNo, bundle, ZoneId.systemDefault(),
                today, Instant.now());
        DhdrWebReplies.writeJson(response, step.status().httpStatus(), model);
    }

    /**
     * Answers 400: nothing was read, written or sent.
     *
     * @param response HttpServletResponse the reply
     * @param bundle   ResourceBundle the page's language bundle
     * @param errors   List&lt;String&gt; the codes of the values that were not accepted
     * @throws IOException when the reply cannot be written
     */
    static void writeInvalid(HttpServletResponse response, ResourceBundle bundle, List<String> errors)
            throws IOException {
        DhdrWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, Map.of(
                "status", INVALID,
                "message", DhdrText.get(bundle, "dhdr.history.consent.msg.INVALID"),
                "errors", errors));
    }

    /**
     * Answers 503 after an unexpected failure. Only the exception's type is logged: its message
     * can carry what a service returned.
     *
     * @param response HttpServletResponse the reply
     * @param bundle   ResourceBundle the page's language bundle
     * @param logger   Logger the action's logger
     * @param what     String which request failed, for the log
     * @param failure  RuntimeException what was thrown
     * @throws IOException when the reply cannot be written
     */
    static void writeInternalError(HttpServletResponse response, ResourceBundle bundle, Logger logger, String what,
            RuntimeException failure) throws IOException {
        logger.error("DHDR {} failed unexpectedly: {}", what, failure.getClass().getName());
        DhdrWebReplies.writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, Map.of(
                "status", INTERNAL_ERROR,
                "message", DhdrText.get(bundle, "dhdr.history.consent.msg.INTERNAL_ERROR")));
    }
}
