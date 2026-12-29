/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The translated texts of the application, for messages written in Java. Pages read the same files
 * themselves.
 *
 * @since 2026-12-28
 */
final class PageTexts {

    private static final MessageSource TEXTS = load();

    private PageTexts() {
    }

    private static MessageSource load() {
        ResourceBundleMessageSource texts = new ResourceBundleMessageSource();
        // Without this, Spring takes the class loader of the thread that happens to ask first.
        texts.setBeanClassLoader(PageTexts.class.getClassLoader());
        texts.setBasenames("MessageResources_mcedt", "oscarResources");
        texts.setDefaultEncoding("UTF-8");
        // An apostrophe is written twice in the files, also in texts without a placeholder.
        texts.setAlwaysUseMessageFormat(true);
        return texts;
    }

    /** The text for a key, or the fallback when no file has the key. */
    static String text(String key, String fallback, Object[] arguments, Locale language) {
        return TEXTS.getMessage(key, arguments, fallback, language);
    }
}
