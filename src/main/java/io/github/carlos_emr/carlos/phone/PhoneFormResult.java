/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;

/**
 * Either changes ready for persistence or the messages for the posted controls, in form order.
 * A null preference leaves the setting alone and an empty preference clears it.
 */
public record PhoneFormResult(Map<String, String> toStore, Map<String, String> errors,
                              Map<String, Object[]> errorArguments, String preferred,
                              List<PhoneOriginalRow> serverFixes) {
    public PhoneFormResult {
        errors = Collections.unmodifiableMap(new LinkedHashMap<>(errors));
        errorArguments = Collections.unmodifiableMap(new LinkedHashMap<>(errorArguments));
        toStore = errors.isEmpty() ? Collections.unmodifiableMap(new LinkedHashMap<>(toStore)) : Map.of();
        preferred = errors.isEmpty() ? preferred : null;
        serverFixes = errors.isEmpty() ? List.copyOf(serverFixes) : List.of();
    }

    /** Whether any changed control needs a correction before the caller saves. */
    public boolean refused() {
        return !errors.isEmpty();
    }
}
