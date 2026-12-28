/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria.StoredWords;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.model.ServiceRequest.ServiceRequestStatus;
import org.hl7.fhir.r4.model.Task.TaskStatus;

/**
 * The statuses an application reads on a ServiceRequest and its Task, and the stored words behind each of them, so
 * that a search by status finds a referral under the status it is returned with.
 *
 * <p>The status of a ServiceRequest belongs to the one who asked. What the specialist did with it, a refusal for
 * example, is the status of the Task. Some rows still hold {@code rejected} as the status of the referral. That is no
 * status a request can have, so such a referral is returned as active.</p>
 *
 * <p>While a change from the partner waits for a clinician, the content that is returned may no longer be right. An
 * active referral is returned as on hold until the decision, so that an application does not rely on it.</p>
 *
 * @since 2026-12-25
 */
public final class FhirR4ReferralStatuses {

    private static final String ANY_OTHER_WORD = "another word";

    private static final Set<String> REQUEST_WORDS = Arrays.stream(ServiceRequestStatus.values())
            .map(ServiceRequestStatus::toCode)
            .filter(code -> code != null && !"?".equals(code)).collect(Collectors.toUnmodifiableSet());

    private static final Set<String> TASK_WORDS = Arrays.stream(TaskStatus.values()).map(TaskStatus::toCode)
            .filter(code -> code != null && !"?".equals(code)).collect(Collectors.toUnmodifiableSet());

    private FhirR4ReferralStatuses() {
    }

    public static ServiceRequestStatus ofServiceRequest(String stored, boolean changeWaits) {
        return switch (normalize(stored)) {
            case "draft" -> ServiceRequestStatus.DRAFT;
            case "on-hold" -> ServiceRequestStatus.ONHOLD;
            case "revoked" -> ServiceRequestStatus.REVOKED;
            case "completed" -> ServiceRequestStatus.COMPLETED;
            case "entered-in-error" -> ServiceRequestStatus.ENTEREDINERROR;
            case "unknown" -> ServiceRequestStatus.UNKNOWN;
            default -> changeWaits ? ServiceRequestStatus.ONHOLD : ServiceRequestStatus.ACTIVE;
        };
    }

    public static TaskStatus ofTask(String stored) {
        String word = normalize(stored);
        if (word.isEmpty()) {
            return TaskStatus.REQUESTED;
        }
        return TASK_WORDS.contains(word) ? TaskStatus.fromCode(word) : TaskStatus.INPROGRESS;
    }

    /**
     * @param codes       Set the codes an application asks for
     * @param changeWaits boolean whether the words are for referrals with a change that waits for a clinician
     * @return StoredWords the words of the referrals that are returned with one of these codes
     */
    public static StoredWords storedForServiceRequest(Set<String> codes, boolean changeWaits) {
        return storedFor(codes, REQUEST_WORDS, word -> ofServiceRequest(word, changeWaits).toCode());
    }

    /** @return StoredWords the words of the referrals whose Task is returned with one of these codes */
    public static StoredWords storedForTask(Set<String> codes) {
        return storedFor(codes, TASK_WORDS, word -> ofTask(word).toCode());
    }

    private static StoredWords storedFor(Set<String> codes, Set<String> known, Function<String, String> returned) {
        boolean others = codes.contains(returned.apply(ANY_OTHER_WORD));
        Set<String> words = known.stream().filter(word -> codes.contains(returned.apply(word)) != others)
                .collect(Collectors.toUnmodifiableSet());
        return new StoredWords(words, others, codes.contains(returned.apply("")));
    }

    private static String normalize(String stored) {
        return Objects.requireNonNullElse(stored, "").trim().toLowerCase(Locale.ROOT);
    }
}
