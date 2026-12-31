/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.report.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import org.openpdf.text.Document;
import org.openpdf.text.Font;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Envelopes with the mailing addresses of patients, one page of a PDF for each patient. The size is that of a #10
 * envelope. If the user has chosen a printer for envelopes, the PDF sends itself there when it is opened.
 *
 * @see UserProperty#DEFAULT_PRINTER_PDF_ENVELOPE
 * @see UserProperty#DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT
 * @since 2006-09-25
 */
@Service
public class PatientEnvelopePdfService {

    private static final Pattern DEMOGRAPHIC_NO = Pattern.compile("\\d{1,10}");
    private static final String FONT = "/library/eforms/dejavufonts/ttf/DejaVuSans.ttf";
    private static final float WIDTH = 684;
    private static final float HEIGHT = 297;
    /** The address stands to the right of this line and below the other, and it may reach the edges of the envelope. */
    private static final float LEFT = 252;
    private static final float TOP = 144;
    private static final int LARGEST_FONT = 18;
    private static final int SMALLEST_FONT = 8;

    private final DemographicManager patients;
    private final UserPropertyDAO preferences;
    private final ResourceLoader resources;

    /** @param resources finds the font among the files of the web application */
    public PatientEnvelopePdfService(DemographicManager patients, UserPropertyDAO preferences, ResourceLoader resources) {
        this.patients = patients;
        this.preferences = preferences;
        this.resources = resources;
    }

    /**
     * @param numbers the numbers of patients as they were sent
     * @return the patients in the same order, without those that a number does not name or that the user does not get
     */
    public List<Demographic> find(LoggedInInfo user, List<String> numbers) {
        return numbers.stream()
                .filter(number -> number != null && DEMOGRAPHIC_NO.matcher(number).matches())
                .map(number -> patients.getDemographic(user, number))
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * @param providerNo whose printer is used
     * @param addressees at least one patient
     * @throws RuntimeException if an address cannot be printed whole; no envelope is printed then
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of a stored yes/no preference, not a security decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of a stored yes/no preference, not a security decision")
    public byte[] print(String providerNo, List<Demographic> addressees) {
        UserProperty printer = preferences.getProp(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE);
        UserProperty silent = preferences.getProp(providerNo, UserProperty.DEFAULT_PRINTER_PDF_ENVELOPE_SILENT_PRINT);
        return draw(addressees, printScript(printer == null ? null : printer.getValue(),
                silent != null && "yes".equalsIgnoreCase(silent.getValue())));
    }

    /**
     * The script that sends the PDF to a printer. The name of the printer is a text that a user typed, so it is encoded
     * for the script: a quote in it would end the text and run what follows.
     *
     * @return an empty text if there is no printer
     */
    static String printScript(String printer, boolean silent) {
        if (printer == null || printer.isEmpty()) {
            return "";
        }
        return "var params = this.getPrintParams();"
                + "params.pageHandling=params.constants.handling.none;"
                + "params.printerName='" + SafeEncode.forJavaScript(printer) + "';"
                + (silent ? "params.interactive=params.constants.interactionLevel.silent;" : "")
                + "this.print(params);";
    }

    byte[] draw(List<Demographic> addressees, String script) {
        BaseFont font = font();
        Document document = new Document(new Rectangle(0, 0, WIDTH, HEIGHT), LEFT, 0, TOP, 0);
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        PdfWriter writer = PdfWriter.getInstance(document, pdf);
        document.open();
        try {
            for (Demographic addressee : addressees) {
                ColumnText column = new ColumnText(writer.getDirectContent());
                column.setSimpleColumn(LEFT, 0, WIDTH, HEIGHT - TOP);
                column.addElement(fit(address(addressee), font));
                if (ColumnText.hasMoreText(column.go())) {
                    throw new IllegalStateException("Envelope address overflow");
                }
                document.newPage();
            }
            writer.setOpenAction(PdfAction.javaScript(script, writer));
        } finally {
            document.close();
        }
        return pdf.toByteArray();
    }

    /** Name, street, town with province, and postal code, each on a line. What is missing stays empty. */
    static String address(Demographic patient) {
        return Objects.toString(patient.getFirstName(), "") + " " + Objects.toString(patient.getLastName(), "") + "\n"
                + Objects.toString(patient.getAddress(), "") + "\n"
                + Objects.toString(patient.getCity(), "") + ", "
                + Objects.toString(ISO36612.forAddress(patient.getProvince()), "") + "\n"
                + Objects.toString(patient.getPostal(), "");
    }

    /** The largest letters with which the whole address fits on the envelope. */
    private static Paragraph fit(String address, BaseFont font) {
        if (address.codePoints().anyMatch(letter -> !Character.isWhitespace(letter) && !font.charExists(letter))) {
            throw new IllegalArgumentException("The envelope font cannot represent this address");
        }
        for (int size = LARGEST_FONT; size >= SMALLEST_FONT; size--) {
            Paragraph paragraph = new Paragraph(address, new Font(font, size));
            paragraph.setLeading((float) size + 4);
            ColumnText probe = new ColumnText(null);
            probe.setSimpleColumn(0, 0, WIDTH - LEFT, HEIGHT - TOP);
            probe.addElement(paragraph);
            if (!ColumnText.hasMoreText(probe.go(true))) {
                return paragraph;
            }
        }
        throw new IllegalArgumentException("Envelope address does not fit");
    }

    private BaseFont font() {
        try (InputStream file = resources.getResource(FONT).getInputStream()) {
            return BaseFont.createFont("carlos-envelope.ttf", BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true,
                    file.readAllBytes(), null);
        } catch (IOException missing) {
            throw new IllegalStateException("The envelope font could not be loaded", missing);
        }
    }
}
