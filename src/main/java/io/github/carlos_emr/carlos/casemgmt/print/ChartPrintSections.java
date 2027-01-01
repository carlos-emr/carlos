/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.casemgmt.print;

import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.function.Supplier;

/** Clinical labels and layout shared by the whole-chart and selected-section PDF printers. */
public final class ChartPrintSections {
    private final Document document;
    private final PdfWriter writer;
    private final Font font;
    private final SimpleDateFormat formatter;
    private final Supplier<CdsTemporalReadService> temporalDates;

    /**
     * Creates a shared layout helper bound to an open PDF document.
     *
     * @param document      Document target OpenPDF document
     * @param writer        PdfWriter writer attached to {@code document}
     * @param font          Font body font for rendered text
     * @param formatter     SimpleDateFormat date formatter for medication dates
     * @param temporalDates Supplier providing {@link CdsTemporalReadService} lazily when medications exist
     */
    public ChartPrintSections(Document document, PdfWriter writer, Font font, SimpleDateFormat formatter,
                              Supplier<CdsTemporalReadService> temporalDates) {
        this.document = document;
        this.writer = writer;
        this.font = font;
        this.formatter = formatter;
        this.temporalDates = temporalDates;
    }

    /** Allow a heading and the start of its first row to fit, even when the row spans pages. */
    public void heading(String title, int alignment) throws DocumentException {
        float lineHeight = font.getCalculatedLeading(1.5f);
        if (writer.getVerticalPosition(true) - document.bottom() < 4 * lineHeight) {
            document.newPage();
        }
        Paragraph heading = PdfFonts.paragraph(title, new Font(font.getBaseFont(), font.getSize(), Font.UNDERLINE));
        heading.setAlignment(alignment);
        heading.setSpacingBefore(lineHeight / 2);
        document.add(heading);
    }

    /** An explicitly requested empty section can share the preceding page. */
    public void currentMedications(String demoNo, boolean startPage, int alignment) throws DocumentException {
        var prescriptions = new RxPrescriptionData().getUniquePrescriptionsByPatient(Integer.parseInt(demoNo));
        var current = Arrays.stream(prescriptions).filter(drug -> drug.isCurrent() && !drug.isArchived()).toList();
        if (startPage && !current.isEmpty()) {
            document.newPage();
        }
        heading("Current medications", alignment);
        if (current.isEmpty()) {
            document.add(PdfFonts.paragraph("No current medications", font));
            return;
        }
        var dates = temporalDates.get();
        for (var drug : current) {
            String start = dates.display(drug.getRxDate(), PartialDate.DRUGS, drug.getDrugId(),
                    PartialDate.DRUGS_STARTDATE, formatter);
            document.add(PdfFonts.paragraph(start + " - " + drug.getFullOutLine().replace(';', ' '), font));
        }
    }

    /** The history layouts in PreventionItems.xml use the same codes for assessment answers. */
    public static String preventionStatus(Prevention prevention) {
        int code = prevention.getRefusedRawValue();
        String type = prevention.getPreventionType();
        if ("Smoking".equals(type) || "PHV".equals(type)) {
            return switch (code) {
                case 0 -> "Yes";
                case 1 -> "Never";
                case 2 -> "Previous";
                default -> "Unknown status";
            };
        }
        return switch (code) {
            case 0 -> prevention.isNever() ? "Never remind" : "Completed";
            case 1 -> "Refused";
            case 2 -> "Ineligible";
            case 3 -> "Completed externally";
            default -> "Unknown status";
        };
    }
}
