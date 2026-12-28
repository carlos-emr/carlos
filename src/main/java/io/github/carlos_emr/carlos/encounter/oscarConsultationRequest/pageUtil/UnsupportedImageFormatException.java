/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.text.MessageFormat;
import java.util.Locale;
import org.openpdf.text.DocumentException;

/**
 * Refuses an attached image whose format CARLOS cannot draw. The exception's own message never names the document,
 * because failures are logged; {@link #describe} names it for the person who prints or faxes the consultation.
 */
public final class UnsupportedImageFormatException extends DocumentException {
    private static final String MESSAGE_KEY = "encounter.oscarConsultationRequest.attachmentFormatUnsupported";

    private final String documentTitle;
    private final String format;

    UnsupportedImageFormatException(String documentTitle, String format) {
        super("Unsupported image format: " + format);
        this.documentTitle = documentTitle;
        this.format = format;
    }

    /**
     * Explains a failed print or fax when an unsupported image caused it.
     *
     * @param failure Throwable the failure, with its causes
     * @param request HttpServletRequest whose language is used
     * @return String localized text that names the document and its format, or null for any other failure
     */
    public static String describe(Throwable failure, HttpServletRequest request) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnsupportedImageFormatException unsupported) {
                Locale locale = LocaleUtils.resolveBundleLocale(request);
                return new MessageFormat(LocaleUtils.getMessage(locale, MESSAGE_KEY), locale)
                        .format(new Object[]{unsupported.documentTitle, unsupported.format});
            }
        }
        return null;
    }
}
