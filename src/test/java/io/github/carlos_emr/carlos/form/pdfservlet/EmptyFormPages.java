/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import io.github.carlos_emr.CarlosProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Blank Letter pages in the form folder of a clinic. The printed page of a form travels with the form's package and is not in
 * CARLOS, and these tests look only at what {@link FrmPDFServlet} writes on a page.
 */
final class EmptyFormPages implements BeforeEachCallback, AfterEachCallback {
    private static final String FOLDER = "pdfFORMDIR";
    /** Number of pages of each template. */
    private final Map<String, Integer> templates = new LinkedHashMap<>();
    private final Map<String, String> layouts = new LinkedHashMap<>();
    private Path folder;
    private String before;

    /** Templates of one page. */
    EmptyFormPages(String... templates) {
        for (String template : templates) with(template, 1);
    }

    EmptyFormPages with(String template, int pages) {
        templates.put(template, pages);
        return this;
    }

    /** Clinic-supplied print and plot files sit beside the PDF they describe. */
    EmptyFormPages layout(String name, String contents) {
        layouts.put(name, contents);
        return this;
    }

    @Override
    public void beforeEach(ExtensionContext test) throws IOException {
        folder = Files.createTempDirectory("form-pages");
        for (var template : templates.entrySet()) {
            try (var pdf = new PDDocument()) {
                for (int page = 0; page < template.getValue(); page++) pdf.addPage(new PDPage(PDRectangle.LETTER));
                pdf.save(folder.resolve(template.getKey() + ".pdf").toFile());
            }
        }
        for (var layout : layouts.entrySet()) {
            Files.writeString(folder.resolve(layout.getKey() + ".txt"), layout.getValue());
        }
        before = CarlosProperties.getInstance().getProperty(FOLDER);
        CarlosProperties.getInstance().setProperty(FOLDER, folder.toString());
    }

    @Override
    public void afterEach(ExtensionContext test) throws IOException {
        if (before == null) CarlosProperties.getInstance().remove(FOLDER);
        else CarlosProperties.getInstance().setProperty(FOLDER, before);
        for (String template : templates.keySet()) Files.deleteIfExists(folder.resolve(template + ".pdf"));
        for (String name : layouts.keySet()) Files.deleteIfExists(folder.resolve(name + ".txt"));
        Files.deleteIfExists(folder);
    }
}
