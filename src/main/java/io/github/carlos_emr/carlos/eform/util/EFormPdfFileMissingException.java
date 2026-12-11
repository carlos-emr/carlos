/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform.util;

/**
 * An eForm asked for a PDF drawn on a file that is not in the eForm image library: the template
 * PDF itself, or the layout that says where a growth graph's points go.
 *
 * <p>The files are the clinic's own, uploaded with the form, so a missing one is a set-up gap an
 * administrator can close, not a server fault. {@code EFormPDFServlet} answers it with the
 * {@link io.github.carlos_emr.carlos.eform.EFormNotice notice page} naming the file.</p>
 *
 * @since 2026-12-09
 */
public class EFormPdfFileMissingException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String messageKey;
    private final String fileName;

    /**
     * @param messageKey String resource key of the sentence shown to the clinician
     * @param fileName   String the missing file's name: one validated file-name component, never a path
     */
    public EFormPdfFileMissingException(String messageKey, String fileName) {
        super("eForm PDF file is not in the image library");
        this.messageKey = messageKey;
        this.fileName = fileName;
    }

    /** @return String resource key of the sentence shown to the clinician */
    public String getMessageKey() {
        return messageKey;
    }

    /** @return String the missing file's name */
    public String getFileName() {
        return fileName;
    }
}
