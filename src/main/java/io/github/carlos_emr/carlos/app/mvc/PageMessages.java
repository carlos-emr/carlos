/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.context.MessageSource;
import org.springframework.validation.Errors;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import jakarta.servlet.ServletRequest;

/**
 * What a handler has to tell the user: errors, notes, and errors that belong to a field of the form.
 * A handler that has something to say takes one as an argument.
 *
 * <p>A message is a key of the {@code oscarResources} files with the values for its placeholders, and
 * is translated here. The page finds the messages under {@code actionErrors}, {@code actionMessages}
 * and {@code fieldErrors} and shows them with {@code <carlos:messages>}, which encodes them: never add
 * HTML here.</p>
 *
 * @since 2026-12-28
 */
public final class PageMessages {

    private final MessageSource texts;
    private final Locale language;
    private final List<String> errors = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private final Map<String, List<String>> fieldErrors = new LinkedHashMap<>();

    /**
     * @param texts    the translated texts
     * @param language the language of the user
     */
    public PageMessages(MessageSource texts, Locale language) {
        this.texts = texts;
        this.language = language;
    }

    /** The text for a key in the language of the user, or the key itself when no file has it. */
    public String text(String key, Object... arguments) {
        return texts.getMessage(key, arguments, language);
    }

    public void addError(String key, Object... arguments) {
        errors.add(text(key, arguments));
    }

    public void addNote(String key, Object... arguments) {
        notes.add(text(key, arguments));
    }

    /** Adds an error that is a whole sentence already. */
    public void addErrorText(String text) {
        errors.add(text);
    }

    /** Adds a note that is a whole sentence already. */
    public void addNoteText(String text) {
        notes.add(text);
    }

    public void addFieldError(String field, String key, Object... arguments) {
        addFieldErrorText(field, text(key, arguments));
    }

    /** Adds an error about a field of the form that is a whole sentence already. */
    public void addFieldErrorText(String field, String text) {
        fieldErrors.computeIfAbsent(field, unused -> new ArrayList<>()).add(text);
    }

    /** Adds what was wrong with the values of a form object. */
    public void addErrors(Errors problems) {
        for (FieldError problem : problems.getFieldErrors()) {
            addFieldErrorText(problem.getField(), texts.getMessage(problem, language));
        }
        for (ObjectError problem : problems.getGlobalErrors()) {
            addErrorText(texts.getMessage(problem, language));
        }
    }

    /** Adds why uploaded files were not accepted. */
    public void addErrors(UploadRefusedException refused) {
        for (UploadRefusal refusal : refused.refusals()) {
            addError(refusal.key(), refusal.arguments().toArray());
        }
    }

    public boolean hasErrors() {
        return !errors.isEmpty() || !fieldErrors.isEmpty();
    }

    public List<String> errors() {
        return new ArrayList<>(errors);
    }

    public List<String> notes() {
        return new ArrayList<>(notes);
    }

    public Map<String, List<String>> fieldErrors() {
        return new LinkedHashMap<>(fieldErrors);
    }

    /** Begins with what the handler said that passed the request on to this address: its page is the one shown. */
    void takeOver(ServletRequest request) {
        if (request.getAttribute("actionErrors") instanceof List<?> said) {
            said.forEach(text -> errors.add(String.valueOf(text)));
        }
        if (request.getAttribute("actionMessages") instanceof List<?> said) {
            said.forEach(text -> notes.add(String.valueOf(text)));
        }
        if (request.getAttribute("fieldErrors") instanceof Map<?, ?> said) {
            said.forEach((field, texts) -> ((List<?>) texts).forEach(
                    text -> addFieldErrorText(String.valueOf(field), String.valueOf(text))));
        }
    }

    /** Puts the messages before the page. They can still be added to until it is drawn. */
    void publish(Map<String, Object> model) {
        model.put("actionErrors", errors);
        model.put("actionMessages", notes);
        model.put("fieldErrors", fieldErrors);
    }
}
