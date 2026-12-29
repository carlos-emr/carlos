/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/** Builds ONE ID actions for tests outside this package: their constructors are package-private. */
public final class OneIdWebActionFactory {

    private OneIdWebActionFactory() {
    }

    public static OneIdDirectChallengeController directChallenge(
            OneIdProfileRuntimeLoader profileLoader,
            OneIdDirectLoginService directLoginService,
            PrimarySessionCompletionService completionService) {
        return new OneIdDirectChallengeController(
                OneIdActionScenario.ontario(), providerOf(profileLoader), providerOf(directLoginService), providerOf(completionService));
    }
}
