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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentStep;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrConsentOverrideService;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrMessages;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrConsentStepViewModel;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrNotice;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrSearchResultViewModel;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.ResourceBundle;

/**
 * Turns how one consent step request ended into the reply the DHDR page's consent script reads
 * (plan section 6).
 *
 * <p>Presentation only; it writes nothing. The wording OntarioMD mandates (DHDR09.05) is taken
 * from {@link DhdrMessages} as it is; every other text comes from the language bundle, under
 * {@code dhdr.history.consent.}, so the page's scripts receive the same labels.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrConsentStepViewModelAssembler {

    /** A message that reports a success. */
    static final String SUCCESS = "success";

    /** The longest reason from Context Management that is shown. */
    static final int MAX_REASON = 300;

    private static final String KEY = "dhdr.history.consent.";
    private static final String HISTORY_KEY = "dhdr.history.";

    private final DhdrSearchResultViewModelAssembler searchAssembler;

    /**
     * @param searchAssembler DhdrSearchResultViewModelAssembler builds the reply of the search that follows
     */
    public DhdrConsentStepViewModelAssembler(DhdrSearchResultViewModelAssembler searchAssembler) {
        this.searchAssembler = Objects.requireNonNull(searchAssembler, "searchAssembler");
    }

    /**
     * @param step          DhdrConsentStep how the request ended
     * @param demographicNo int the patient
     * @param bundle        ResourceBundle the page's language bundle
     * @param zone          ZoneId the clinic's time zone
     * @param today         LocalDate today at the clinic
     * @param now           Instant the moment of the reply, from which the page counts
     * @return DhdrConsentStepViewModel the reply for the page
     */
    public DhdrConsentStepViewModel assemble(DhdrConsentStep step, int demographicNo, ResourceBundle bundle,
            ZoneId zone, LocalDate today, Instant now) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(now, "now");
        Wording wording = word(step, bundle, zone);
        CmsEventResult failed = step.failedEvent();
        PcoiViewletLaunch launch = step.status() == DhdrConsentStep.Status.VIEWLET_READY ? step.launch() : null;
        boolean usable = launch != null && launch.isUsable();
        DhdrSearchResultViewModel search = step.search() == null ? null
                : searchAssembler.assemble(step.search(), demographicNo, bundle, zone, today);
        return new DhdrConsentStepViewModel(
                step.status().name(),
                step.overrideId() == null ? "" : String.valueOf(step.overrideId()),
                step.decision() == null ? "" : step.decision().name(),
                step.finalOutcome() == null ? "" : step.finalOutcome().name(),
                wording.level(),
                wording.message(),
                wording.toast(),
                wording.items(),
                wording.actions(),
                failed == null ? "" : failed.event(),
                failed == null ? "" : orEmpty(failed.cmsCode()),
                failed == null ? "" : cut(failed.reason()),
                failed == null ? "" : orEmpty(failed.supportRef()),
                usable ? launch.launchUrl() : "",
                usable ? launch.origin() : "",
                usable ? launch.endpoint() : "",
                usable ? secondsUntil(step.usableUntil(), now) : null,
                usable && step.limits() != null ? step.limits().idleSeconds() : null,
                usable && step.limits() != null ? step.limits().loadSeconds() : null,
                usable && step.limits() != null ? secondsUntil(step.limits().fixedEndAt(), now) : null,
                step.otherStartedAt() == null ? "" : DhdrDisplayDates.dateTime(step.otherStartedAt(), zone),
                step.otherOverrideId() == null ? "" : String.valueOf(step.otherOverrideId()),
                closeNotice(step.closeStatus(), bundle),
                supersededNotice(step.supersededClose(), bundle),
                search);
    }

    /** What the page says, and offers, for one step. */
    private record Wording(String level, String message, boolean toast, List<String> items, List<String> actions) {
    }

    private static Wording word(DhdrConsentStep step, ResourceBundle bundle, ZoneId zone) {
        String at = step.otherStartedAt() == null ? "" : DhdrDisplayDates.dateTime(step.otherStartedAt(), zone);
        return switch (step.status()) {
            case DECISION_RECORDED -> step.finalOutcome() == DhdrConsentCodes.FinalOutcome.REFUSED
                    ? new Wording(DhdrNotice.INFO, DhdrMessages.CONSENT_REFUSED, true, List.of(), List.of())
                    : new Wording(DhdrNotice.INFO, DhdrMessages.CONSENT_CANCELLED, true, List.of(), List.of());
            case VIEWLET_READY, ATTEMPT_RECORDED, SESSION_CURRENT, SESSION_CLOSED -> quiet();
            case OTHER_SESSION_OPEN -> new Wording(DhdrNotice.WARNING, text(bundle, "msg.otherSession", at), false,
                    List.of(), List.of(DhdrConsentStepViewModel.TAKE_OVER, DhdrConsentStepViewModel.CANCEL));
            case CONTEXT_FAILED -> contextFailed(step.failedEvent(), bundle);
            case PATIENT_OPEN_REFUSED -> new Wording(DhdrNotice.DANGER, text(bundle, "msg.patientOpenRefused"), false,
                    List.of(), List.of(DhdrConsentStepViewModel.TRY_AGAIN, DhdrConsentStepViewModel.CONNECT,
                    DhdrConsentStepViewModel.CANCEL));
            case NOT_STARTED -> notStarted(step, bundle);
            case CONNECT_REQUIRED -> new Wording(DhdrNotice.WARNING, text(bundle, "msg.CONNECT_REQUIRED"), false,
                    List.of(), List.of(DhdrConsentStepViewModel.CONNECT));
            case AUTHORITY_PENDING -> new Wording(DhdrNotice.WARNING, text(bundle, "msg.AUTHORITY_PENDING"), false,
                    List.of(), List.of(DhdrConsentStepViewModel.PICK_ORGANISATION));
            case OUTCOME_RECORDED -> outcome(step.finalOutcome(), bundle);
            case SESSION_SUPERSEDED, SEARCH_TOO_OLD, FINISHED, CONNECTION_CHANGED, CONFLICT, NOT_FOUND ->
                    new Wording(DhdrNotice.WARNING, text(bundle, "msg." + step.status().name()), false, List.of(),
                            List.of(DhdrConsentStepViewModel.SEARCH_AGAIN));
        };
    }

    private static Wording contextFailed(CmsEventResult failed, ResourceBundle bundle) {
        CmsEventResult.Outcome outcome = failed == null ? CmsEventResult.Outcome.NO_ANSWER : failed.outcome();
        List<String> actions = switch (outcome) {
            case CONNECT_REQUIRED, UNAUTHORIZED ->
                    List.of(DhdrConsentStepViewModel.CONNECT, DhdrConsentStepViewModel.CANCEL);
            case AUTHORITY_PENDING ->
                    List.of(DhdrConsentStepViewModel.PICK_ORGANISATION, DhdrConsentStepViewModel.CANCEL);
            case NOT_SET_UP -> List.of(DhdrConsentStepViewModel.CANCEL);
            default -> List.of(DhdrConsentStepViewModel.TRY_AGAIN, DhdrConsentStepViewModel.CANCEL);
        };
        String key = "msg.context." + outcome.name();
        String message = DhdrText.has(bundle, KEY + key) ? text(bundle, key) : text(bundle, "msg.context.other");
        return new Wording(DhdrNotice.DANGER, message, false, List.of(), actions);
    }

    private static Wording notStarted(DhdrConsentStep step, ResourceBundle bundle) {
        String detail = step.detail() == null ? "" : step.detail();
        List<String> items = step.missingItems().stream().map(item -> item(detail, item, bundle)).toList();
        List<String> actions = DhdrConsentOverrideService.DETAIL_CONNECTION_ENDING.equals(detail)
                ? List.of(DhdrConsentStepViewModel.CONNECT) : List.of(DhdrConsentStepViewModel.SEARCH_AGAIN);
        String key = "msg.notStarted." + detail;
        String message = DhdrText.has(bundle, KEY + key) ? text(bundle, key) : text(bundle, "msg.notStarted.other");
        return new Wording(DhdrNotice.WARNING, message, false, items, actions);
    }

    /** One missing or unusable item, worded. */
    private static String item(String detail, String item, ResourceBundle bundle) {
        String key = switch (detail) {
            case DhdrConsentOverrideService.DETAIL_NOT_SET_UP -> HISTORY_KEY + "label.setup." + item;
            case DhdrConsentOverrideService.DETAIL_CMS_NOT_SET_UP -> KEY + "setup.cms." + item;
            case DhdrConsentOverrideService.DETAIL_VIEWLET_NOT_SET_UP -> KEY + "setup.viewlet." + item;
            default -> DhdrText.has(bundle, HISTORY_KEY + "label.item." + item)
                    ? HISTORY_KEY + "label.item." + item : KEY + "item." + item;
        };
        return DhdrText.has(bundle, key) ? DhdrText.get(bundle, key) : item;
    }

    private static Wording outcome(DhdrConsentCodes.FinalOutcome outcome, ResourceBundle bundle) {
        if (outcome == null) {
            return quiet();
        }
        return switch (outcome) {
            case OVERRIDE_REPORTED -> new Wording(SUCCESS, text(bundle, "msg.outcome.OVERRIDE_REPORTED"), false,
                    List.of(), List.of());
            case VIEWLET_ERROR -> new Wording(DhdrNotice.DANGER, text(bundle, "msg.outcome.VIEWLET_ERROR"), false,
                    List.of(), List.of());
            case VIEWLET_CANCELLED -> new Wording(DhdrNotice.INFO, DhdrMessages.CONSENT_CANCELLED, false, List.of(),
                    List.of());
            case NO_RESULT_REPORTED -> new Wording(DhdrNotice.INFO, text(bundle, "msg.outcome.NO_RESULT_REPORTED"),
                    false, List.of(), List.of());
            case CONTEXT_ABANDONED -> new Wording(DhdrNotice.INFO, DhdrMessages.CONSENT_CANCELLED, true, List.of(),
                    List.of());
            case VIEWLET_NOT_LOADED, ORGANISATION_SWITCH, SUPERSEDED ->
                    new Wording(DhdrNotice.WARNING, text(bundle, "msg.outcome." + outcome.name()), false, List.of(),
                            List.of(DhdrConsentStepViewModel.SEARCH_AGAIN));
            default -> quiet();
        };
    }

    private static String closeNotice(DhdrConsentCodes.CloseStatus status, ResourceBundle bundle) {
        if (status == DhdrConsentCodes.CloseStatus.FAILED || status == DhdrConsentCodes.CloseStatus.NOT_SENT) {
            return text(bundle, "msg.close." + status.name());
        }
        return "";
    }

    private static String supersededNotice(DhdrConsentCodes.CloseStatus status, ResourceBundle bundle) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case FAILED, NOT_SENT -> text(bundle, "msg.superseded." + status.name());
            case ACKNOWLEDGED, NOT_NEEDED -> text(bundle, "msg.superseded.CLOSED");
        };
    }

    private static Wording quiet() {
        return new Wording(DhdrNotice.INFO, "", false, List.of(), List.of());
    }

    private static Long secondsUntil(Instant at, Instant now) {
        return at == null ? null : Math.max(0L, Duration.between(now, at).getSeconds());
    }

    private static String text(ResourceBundle bundle, String key, String... values) {
        return DhdrText.get(bundle, KEY + key, values);
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String cut(String reason) {
        if (reason == null) {
            return "";
        }
        return reason.length() > MAX_REASON ? reason.substring(0, MAX_REASON) : reason;
    }
}
