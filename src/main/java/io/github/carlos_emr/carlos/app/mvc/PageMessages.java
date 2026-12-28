/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What one controller has to tell the user: errors, notes, and errors that belong to a field.
 *
 * @since 2026-12-28
 */
final class PageMessages {

    private final List<String> errors = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final Map<String, List<String>> fieldErrors = new LinkedHashMap<>();

    void addError(String text) {
        errors.add(text);
    }

    void addNote(String text) {
        notes.add(text);
    }

    void addFieldError(String field, String text) {
        fieldErrors.computeIfAbsent(field, unused -> new ArrayList<>()).add(text);
    }

    boolean hasErrors() {
        return !errors.isEmpty() || !fieldErrors.isEmpty();
    }

    List<String> errors() {
        return new ArrayList<>(errors);
    }

    List<String> notes() {
        return new ArrayList<>(notes);
    }

    Map<String, List<String>> fieldErrors() {
        return new LinkedHashMap<>(fieldErrors);
    }
}
