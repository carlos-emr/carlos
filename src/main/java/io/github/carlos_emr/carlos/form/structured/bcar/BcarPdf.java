/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.form.util.JasperTextGuard;
import io.github.carlos_emr.carlos.form.util.LanguageUtil;
import net.sf.jasperreports.engine.DefaultJasperReportsContext;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRTextElement;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.pdf.JRPdfExporter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;

/**
 * Renders BC-AR 2020 pages from trusted classpath templates in the order selected by the clinician.
 *
 * @since 2026-12-19
 */
public final class BcarPdf {
    // Name and referral fields may scale to fit. Keep the smallest printed type on the original sheets.
    private static final float MIN_FONT_SIZE = 6f;

    private BcarPdf() {}

    /** Supplies one page of the authorized record for printing. */
    @FunctionalInterface
    public interface Page {
        /**
         * Loads the values for one selected page.
         *
         * @param number page number from 1 through 6, including attachments on page 6
         * @return non-null properties for that page
         * @throws SQLException if the values cannot be loaded
         */
        Properties values(int number) throws SQLException;
    }

    /**
     * Produces one complete PDF. Any page load or rendering failure aborts the whole result.
     *
     * @param requested one to six distinct page numbers from 1 through 6, in output order
     * @param source callback providing the properties for each selected page
     * @return the complete PDF in the requested order
     * @throws IllegalArgumentException if the selection is empty, duplicated or out of range
     * @throws IllegalStateException if a database read, template or PDF export fails
     */
    public static byte[] render(List<Integer> requested, Page source) {
        if (requested.isEmpty() || requested.size() > 6 || new HashSet<>(requested).size() != requested.size()
                || requested.stream().anyMatch(n -> n == null || n < 1 || n > 6)) {
            throw new IllegalArgumentException("Invalid BC-AR print selection");
        }
        var family = JasperTextGuard.fontFamily(DefaultJasperReportsContext.getInstance());
        var pages = new ArrayList<JasperPrint>();
        var pdf = new ByteArrayOutputStream();
        try {
            for (int page : requested) {
                String path = "/oscar/form/bcar2020/BCAR2020_pg" + page;
                var image = BcarPdf.class.getResource(path + ".png");
                try (var xml = BcarPdf.class.getResourceAsStream(path + ".jrxml")) {
                    if (image == null || xml == null) throw new IOException("Missing BC-AR print resource");
                    var values = source.values(page);
                    var params = new HashMap<String, Object>();
                    for (var key : values.stringPropertyNames()) params.put(key, values.getProperty(key));
                    params.put("background_image", image.toExternalForm());
                    params.put("s_languagePreferred", LanguageUtil.getLanguage(
                            values.getProperty("s_languagePreferred", "")));
                    var report = JasperCompileManager.compileReport(xml);
                    report.getPropertiesMap().setProperty(JRTextElement.PROPERTY_PRINT_KEEP_FULL_TEXT, "true");
                    var print = JasperFillManager.fillReport(report, params, new JREmptyDataSource());
                    if (print.getPages().isEmpty()) throw new IOException("Empty BC-AR page");
                    JasperTextGuard.check(print, family, MIN_FONT_SIZE);
                    pages.add(print);
                }
            }
            var exporter = new JRPdfExporter();
            exporter.setExporterInput(SimpleExporterInput.getInstance(pages));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(pdf));
            exporter.exportReport();
            if (pdf.size() == 0) throw new IOException("Empty BC-AR PDF");
            return pdf.toByteArray();
        } catch (SQLException | JRException | IOException ex) {
            throw new IllegalStateException("BC-AR print failed", ex);
        }
    }
}
