/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** A clinic for unit tests in which every clinician opens the inbox and nobody has a forwarding rule. */
public final class OpenInboxes {

    private OpenInboxes() {
    }

    public static OlisRecipientResolver ofEveryone() {
        OlisRecipientResolver resolver = mock(OlisRecipientResolver.class);
        when(resolver.resolve(any())).thenAnswer(call -> {
            Map<String, String> recipients = new LinkedHashMap<>();
            call.<Collection<String>>getArgument(0).forEach(clinician -> recipients.put(clinician, "N"));
            return recipients;
        });
        return resolver;
    }
}
