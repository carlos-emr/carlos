/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Whether the start of pregnancy on a Rourke record of 2017 or 2020 can be one. The record classes store an unreadable date as
 * no date, and the gestational age on the page and on the print is counted from it, so such an answer is refused before the save.
 * The complete forms check the same in the browser ({@code checkStartOfPregnancy}).
 */
final class RourkeStartOfPregnancyValidator {
    static final String MESSAGE_KEY = "form.rourke.startOfPregnancyError";

    private static final Set<String> FORMS = Set.of("Rourke2017", "Rourke2020");
    private static final DateTimeFormatter SHOWN = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);
    /** The box once kept seven characters, which left years such as 0002 in records. */
    private static final int FIRST_YEAR = 1900;

    private RourkeStartOfPregnancyValidator() {
    }

    /**
     * @param form the name of the form class
     * @param answers the answers of the form by their names
     * @return false for a date that cannot be read or lies after the birth. No date is a valid answer, and so is any date when
     *     the birth date is not known.
     */
    static boolean accepts(String form, UnaryOperator<String> answers) {
        String start = answers.apply("c_startOfGestation");
        if (form == null || !FORMS.contains(form) || start == null || start.isBlank()) return true;
        var birth = date(answers.apply("c_birthDate"));
        return date(start).filter(day -> birth.isEmpty() || !day.isAfter(birth.get())).isPresent();
    }

    private static Optional<LocalDate> date(String text) {
        if (text == null) return Optional.empty();
        try {
            return Optional.of(LocalDate.parse(text.strip(), text.contains("/") ? SHOWN : DateTimeFormatter.ISO_LOCAL_DATE))
                    .filter(day -> day.getYear() >= FIRST_YEAR);
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }
}
