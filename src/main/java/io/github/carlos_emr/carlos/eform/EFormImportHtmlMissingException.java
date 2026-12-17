/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import java.io.IOException;

/**
 * An eForm archive whose {@code eform.properties} names an HTML file the archive does not hold.
 *
 * <p>The import stops before any form is registered or any asset published. This is an
 * {@link IOException} so callers that only know "the archive could not be imported" keep
 * working; the import page catches it first to tell the administrator which form and which
 * file name are at fault, since the archive itself is readable and within every limit.</p>
 *
 * @since 2026-12-09
 */
public class EFormImportHtmlMissingException extends IOException {

    private static final long serialVersionUID = 1L;

    private final String formName;
    private final String htmlFileName;

    /**
     * @param formName     the {@code form.name} of the form that cannot be registered
     * @param htmlFileName the {@code form.htmlFilename} value no archive entry matches
     */
    public EFormImportHtmlMissingException(String formName, String htmlFileName) {
        super("ZIP form refers to a missing HTML entry");
        this.formName = formName;
        this.htmlFileName = htmlFileName;
    }

    /** @return the title of the form whose HTML is missing */
    public String getFormName() {
        return formName;
    }

    /** @return the file name the archive's properties give for the form's HTML */
    public String getHtmlFileName() {
        return htmlFileName;
    }
}
