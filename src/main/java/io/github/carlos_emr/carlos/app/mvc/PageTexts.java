/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Locale;

import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * The translated texts of the application, for messages written in Java. Pages read the same files
 * themselves.
 *
 * @since 2026-12-28
 */
final class PageTexts {

    /** For {@link PageSupport}, which nothing can be injected into. */
    static final ResourceBundleMessageSource TEXTS = load();

    private PageTexts() {
    }

    static ResourceBundleMessageSource load() {
        ResourceBundleMessageSource texts = new ResourceBundleMessageSource();
        // Without this, Spring takes the class loader of the thread that happens to ask first.
        texts.setBeanClassLoader(PageTexts.class.getClassLoader());
        texts.setBasenames("MessageResources_mcedt", "oscarResources");
        texts.setDefaultEncoding("UTF-8");
        // In place of the language of the server, which no user has asked for.
        texts.setDefaultLocale(Locale.ENGLISH);
        // An apostrophe is written twice in the files, also in texts without a placeholder.
        texts.setAlwaysUseMessageFormat(true);
        // A missing text shows its key, as it does on a page.
        texts.setUseCodeAsDefaultMessage(true);
        return texts;
    }
}
