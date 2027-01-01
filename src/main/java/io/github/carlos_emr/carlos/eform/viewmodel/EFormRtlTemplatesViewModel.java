/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.List;

/**
 * Immutable page model for the Rich Text Letter template option list
 * ({@code efmformrtl_templates.jsp}).
 *
 * @param templates ordered additional {@code .rtl} template options excluding {@code blank.rtl}
 * @since 2027-01-01
 */
public record EFormRtlTemplatesViewModel(List<TemplateOption> templates) {

    public EFormRtlTemplatesViewModel {
        templates = templates == null ? List.of() : List.copyOf(templates);
    }

    public List<TemplateOption> getTemplates() {
        return templates;
    }

    /**
     * One dropdown option for an uploaded Rich Text Letter template.
     *
     * @param fileName    raw template filename (option {@code value})
     * @param displayName filename without its trailing extension
     */
    public record TemplateOption(String fileName, String displayName) {

        public TemplateOption {
            fileName = fileName == null ? "" : fileName;
            displayName = displayName == null ? "" : displayName;
        }

        public String getFileName() {
            return fileName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }
}
