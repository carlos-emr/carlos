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

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrConsentStepViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentDecisionValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrConsentStepValidator;
import io.github.carlos_emr.carlos.integration.dhdr.web.DhdrRequestResolver.PatientRequest;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The steps with which a user asks to see drugs that the patient has blocked (DHDR09.04, plan section 6). Each step
 * answers with JSON and the HTTP status of the step; the script of the DHDR page shows it. A decision that is not the
 * user's, or about another patient, is 404, and nothing is written or sent for it.
 *
 * @since 2026-12-08
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class DhdrConsentController {

    /** The status of an answer to values that were not accepted: nothing was read, written or sent. */
    static final String INVALID = "INVALID";
    /** The status of an answer to an unexpected failure. */
    static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    private static final Logger LOGGER = LogManager.getLogger(DhdrConsentController.class);

    private final DhdrRequestResolver requests;
    private final DhdrConsentDecisionValidator decisions;
    // Created on first use, because not every clinic has DHDR: each is asked for by the request that needs it.
    private final ObjectProvider<DhdrConsentStepViewModelAssembler> answers;
    private final ObjectProvider<DhdrConsentStepValidator> values;
    private final ObjectProvider<DhdrConsentOverrideService> steps;
    private final ObjectProvider<DhdrSearchService> searches;

    public DhdrConsentController(DhdrRequestResolver requests, DhdrConsentDecisionValidator decisions,
            ObjectProvider<DhdrConsentStepValidator> values, ObjectProvider<DhdrConsentStepViewModelAssembler> answers,
            ObjectProvider<DhdrConsentOverrideService> steps, ObjectProvider<DhdrSearchService> searches) {
        this.requests = requests;
        this.decisions = decisions;
        this.values = values;
        this.answers = answers;
        this.steps = steps;
        this.searches = searches;
    }

    /**
     * The answer to the consent prompt. It is recorded before anything else happens; {@code CONTINUE} then starts the
     * consent step.
     *
     * @param searchRef the search that the patient's block stopped
     * @param decision  {@code CONTINUE}, {@code REFUSE} or {@code CANCEL}
     * @param reason    optional; it stays in the decision and is not written into the access log
     */
    @PostMapping("/dhdr/consentDecision")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void decide(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String searchRef, @RequestParam(required = false) String decision,
            @RequestParam(required = false) String reason, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        var posted = decisions.parse(asked.demographicNo(), searchRef, decision, reason);
        if (!posted.isValid()) {
            refuse(response, asked, posted.errors());
            return;
        }
        take(response, asked, Optional.of(posted.command()), "consent decision", command -> {
            DhdrConsentStep step = steps.getObject().decide(
                    request, asked.providerNo(), locale, asked.availability(), command);
            asked.log(LogConst.ADD, "consent decision " + command.decision().name() + " " + step.status().name());
            return step;
        });
    }

    /**
     * Sends the context of a {@code CONTINUE} again, the retry that CM05.01 requires, or continues here after closing
     * the user's other consent session (decision D13; plan section 6.2).
     *
     * @param takeOver    {@code true} when the user chose to close the other session
     * @param takeOverRef the decision of that session, as the page was shown it. Only that one is closed: when another
     *                    is open by then, the user is offered that one instead
     */
    @PostMapping("/dhdr/consentContext")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void continueContext(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String overrideRef, @RequestParam(required = false) String takeOver,
            @RequestParam(required = false) String takeOverRef, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        take(response, asked, values.getObject().context(asked.demographicNo(), overrideRef, takeOver, takeOverRef),
                "consent context", command -> {
                    DhdrConsentStep step = steps.getObject().continueContext(
                            request, asked.providerNo(), locale, asked.availability(), command);
                    asked.log(LogConst.UPDATE, "consent context " + (command.takeOver() ? "takeover " : "")
                            + step.status().name());
                    return step;
                });
    }

    /**
     * Whether a consent session is still the current one of the user (plan section 6.2). It writes and sends nothing.
     *
     * <p>A page with an open step asks every 15 seconds with {@code autoRefresh=true}, the marker by which the idle
     * timers of CARLOS know a page's own polling, so that it never keeps an idle session alive. Without the marker it is
     * the button "Stay signed in" of the viewlet window, which the timers count (section 6.4).</p>
     */
    @PostMapping("/dhdr/consentSession")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void checkSession(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String overrideRef, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        take(response, asked, values.getObject().session(asked.demographicNo(), overrideRef), "consent session check",
                command -> steps.getObject().checkSession(asked.providerNo(), command));
    }

    /** Records one attempt to load the viewlet of the province (plan section 6.4, VF05.01). */
    @PostMapping("/dhdr/viewletAttempt")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void recordAttempt(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute DhdrViewletAttemptForm form, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        take(response, asked, values.getObject().attempt(asked.demographicNo(), form.overrideRef(), form.attemptNo(),
                form.status(), form.endpoint(), form.blockedOrigin()), "viewlet attempt",
                command -> steps.getObject().recordAttempt(asked.providerNo(), command));
    }

    @PostMapping("/dhdr/viewletOutcome")
    @RequiresSignIn("asks for _rx for the patient itself")
    public void recordOutcome(HttpServletRequest request, HttpServletResponse response,
            @ModelAttribute DhdrViewletOutcomeForm form, LoggedInInfo user, Locale locale) throws IOException {
        PatientRequest asked = requests.patient(request, user, locale);
        take(response, asked, values.getObject().outcome(asked.demographicNo(), form.overrideRef(), form.ending(),
                form.successCode(), form.errorCode(), form.utilityCode(), form.dropped()), "viewlet outcome",
                command -> {
                    DhdrConsentStep step = steps.getObject().recordOutcome(
                            request, asked.providerNo(), asked.availability(), command);
                    asked.log(LogConst.UPDATE, "consent outcome " + command.ending().name() + " " + step.status().name()
                            + (step.finalOutcome() == null ? "" : " " + step.finalOutcome().name()));
                    return step;
                });
    }

    /**
     * Takes a step and answers with where it led.
     *
     * @param posted what the page sent, or empty when it cannot be used
     * @param what   the step, for the log of the server
     */
    private <C> void take(HttpServletResponse response, PatientRequest asked, Optional<C> posted, String what,
            Function<C, DhdrConsentStep> step) throws IOException {
        if (posted.isEmpty()) {
            refuse(response, asked, List.of());
            return;
        }
        try {
            DhdrConsentStep reached = step.apply(posted.get());
            DhdrWebReplies.writeJson(response, reached.status().httpStatus(), answers.getObject().assemble(reached,
                    asked.demographicNo(), asked.texts(), ZoneId.systemDefault(), searches.getObject().today(),
                    Instant.now()));
        } catch (SecurityException refused) {
            throw refused;
        } catch (RuntimeException unexpected) {
            LOGGER.error("DHDR {} failed unexpectedly: {}", what, LogSafe.exceptionTrace(unexpected));
            DhdrWebReplies.writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, Map.of(
                    "status", INTERNAL_ERROR,
                    "message", DhdrText.get(asked.texts(), "dhdr.history.consent.msg.INTERNAL_ERROR")));
        }
    }

    private static void refuse(HttpServletResponse response, PatientRequest asked, List<String> errors)
            throws IOException {
        DhdrWebReplies.writeJson(response, HttpServletResponse.SC_BAD_REQUEST, Map.of(
                "status", INVALID,
                "message", DhdrText.get(asked.texts(), "dhdr.history.consent.msg.INVALID"),
                "errors", errors));
    }
}
