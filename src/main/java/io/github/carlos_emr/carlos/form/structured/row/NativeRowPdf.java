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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import org.openpdf.text.Font;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfArray;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/**
 * Render only the host's bundled native reports. Neither a package nor an HTTP
 * parameter supplies a filename, a print processor, substitute answers or a font.
 */
final class NativeRowPdf {
    private NativeRowPdf() {}

    private record Report(String action, String template, List<String> pages) {}

    private static Report report(NativeRowForm form, int screen) {
        if (screen < 1 || screen > form.pages().size()) throw new IllegalArgumentException("Unsupported native page");
        return switch (form) {
            case HEALTH_PASSPORT -> new Report("preview", "bchp", List.of("bchpPrintCfgPg1", "bchpPrintCfgPg2"));
            case NEWBORN -> switch (screen) {
                case 1 -> new Report("preview", "bcnewborn1", List.of("bcnb1PrintCfgPg1"));
                case 2 -> new Report("preview", "bcnewborn2", List.of("bcnb2PrintCfgPg1"));
                case 3 -> new Report("preview", "bcnewborn2", List.of("bcnb2PrintCfgPg2"));
                default -> throw new IllegalArgumentException("Unknown newborn report page");
            };
            case NEWBORN_2008 -> new Report("preview", screen == 1 ? "bcNewBorn2008pg1" : "bcNewBorn2008pg2",
                    List.of("bcNB2008PrintCfgPg" + screen));

            case INVOICE -> new Report("preview", "invoice", List.of("invoice"));
            case LAB -> new Report("printall", "newReqLab", List.of("labReqPrint"));
            case LAB_2007 -> new Report("printall", "labReqForm07", List.of("labReqPrint07"));
            case LAB_2010 -> new Report("printall", "labReqForm2010", List.of("labReqPrintEncounterForm2010"));
            case BIRTH -> new Report("preview", "bcbirthsummary", List.of("bclbPrintCfgPg1"));
            case BIRTH_2008 -> new Report("preview", "bcbirthsummary2008", List.of("bclb2008PrintCfgPg1"));
            case COUNSELING -> new Report("printall", "CounselingNoteForm", List.of("CounselingNotePrint"));
            case MENTAL_1 -> new Report("printall", "mentalHealthForm1",
                    List.of("mentalHealthForm1Print", "mentalHealthForm1Print_2", "mentalHealthForm1Print_3"));
            case MENTAL_14 -> new Report("printall", "mentalHealthForm14", List.of("mentalHealthForm14Print"));
            case MENTAL_42 -> new Report("printall", "mentalHealthForm42",
                    List.of("mentalHealthForm42Print", "mentalHealthForm42Print_2"));
            case POSITION_HAZARD -> new Report("preview", "PositionHazardForm",
                    List.of("PositionHazardPrint_pg1", "PositionHazardPrint_pg2"));
            case CHF, SELF_ASSESSMENT, ALPHA, IMMUN_ALLERGY, MMSE, PALLIATIVE_CARE, PERI_MENOPAUSAL, ADF_V2, BC_INR, CHART_CHECKLIST, LETTERHEAD, MENTAL_HEALTH,
                    ANNUAL, ANNUAL_V2, GROWTH, GROWTH_INFANT, BCAR, BCAR2007, BCAR2012 -> null;
        };
    }

    static String action(NativeRowForm form) {
        if (form.growth() || form.antenatal()) return "preview";
        var report = report(form, 1);
        return report == null ? null : report.action();
    }

    static InputStream resource(String file) throws IOException {
        var stream = NativeRowPdf.class.getResourceAsStream("/oscar/form/prop/" + file);
        if (stream == null) throw new IOException("Missing bundled native report resource");
        return stream;
    }

    static byte[] render(NativeRowSnapshot snapshot) throws IOException {
        var report = report(snapshot.form(), snapshot.page());
        if (report == null || "printall".equals(report.action()) && snapshot.source() == 0) {
            throw new IllegalArgumentException("No matching native report");
        }
        var output = new ByteArrayOutputStream();
        try (var input = resource(report.template() + ".pdf"); var reader = new PdfReader(input)) {
            if (reader.getNumberOfPages() != report.pages().size()) throw incompatible();
            // The original BC Newborn continuation sheet has default resources but no interactive
            // fields. ISO 32000 requires a Fields array whenever the AcroForm dictionary exists.
            if (snapshot.form() == NativeRowForm.NEWBORN && snapshot.page() > 1) {
                var acroForm = reader.getCatalog().getAsDict(PdfName.ACROFORM);
                if (acroForm != null && !acroForm.contains(PdfName.FIELDS)) {
                    acroForm.put(PdfName.FIELDS, new PdfArray());
                }
            }
            if (snapshot.form() == NativeRowForm.HEALTH_PASSPORT) {
                return NativePassportPdf.render(reader, snapshot, report.pages());
            }
            var seen = new HashSet<String>();
            try (var stamper = new PdfStamper(reader, output)) {
                var overflow = new NativeReportContinuation();
                for (int page = 1; page <= report.pages().size(); page++) {
                    var size = reader.getPageSize(page);
                    boolean originalBirth = snapshot.form() == NativeRowForm.BIRTH || snapshot.form() == NativeRowForm.NEWBORN;
                    if (Math.abs(size.getWidth() - (originalBirth ? 609.67f : 612f)) > .01f
                            || Math.abs(size.getHeight() - (originalBirth ? 789.85f : 792f)) > .01f
                            || reader.getPageRotation(page) != 0) {
                        throw incompatible();
                    }
                    var settings = new Properties();
                    // Same last-declaration-wins behavior as FrmPDFServlet, including Position Hazard page 2.
                    try (var inputPage = resource(report.pages().get(page - 1) + ".txt")) {
                        settings.load(inputPage);
                    }
                    var canvas = stamper.getOverContent(page);
                    if (snapshot.form().order()) {
                        NativeOrderPdf.render(canvas, snapshot, settings, size.getHeight());
                        settings.stringPropertyNames().stream().filter(snapshot.form().controls::containsKey).forEach(seen::add);
                        seen.addAll(NativeOrderPdf.additional(snapshot.form()));
                        continue;
                    }
                    for (var key : settings.stringPropertyNames().stream().sorted().toList()) {
                        String[] spec = Arrays.stream(settings.getProperty(key).strip().split(","))
                                .map(String::strip).toArray(String[]::new);
                        // The original config also puts this page 3 check beyond the bottom of page 2.
                        if (snapshot.form() == NativeRowForm.MENTAL_1 && page == 2 && "harmHimselfB2".equals(key)
                                && spec.length == 7 && "851".equals(spec[2])) continue;
                        if (snapshot.form() == NativeRowForm.NEWBORN && key.startsWith("__$line")) {
                            line(canvas, spec);
                            continue;
                        }
                        if ((snapshot.form().birth() || snapshot.form().newborn()
                                || snapshot.form() == NativeRowForm.INVOICE) && key.startsWith("__")) {
                            caption(canvas, size.getHeight(), spec);
                            continue;
                        }
                        var column = snapshot.form().columns.get(key);
                        // The host's 2008 config retains 39 placeholders from the earlier edition.
                        // They have no 2008 answer and cannot be populated from any other source.
                        if (column == null && snapshot.form() == NativeRowForm.BIRTH_2008
                                && NativeRowForm.BIRTH.controls.containsKey(key)) continue;
                        if (column == null || !seen.add(key)) throw incompatible();
                        draw(stamper, canvas, snapshot, column, spec, size.getHeight(), overflow);
                    }
                }
                if (!overflow.isEmpty()) {
                    if (snapshot.form() != NativeRowForm.INVOICE) throw incompatible();
                    overflow.append(stamper, report.pages().size(), "Invoice", snapshot);
                }
            }
            var required = new HashSet<String>();
            snapshot.form().controls.forEach((key, column) -> {
                if (snapshot.form().controlPages.get(key) == snapshot.page()) required.add(column.name());
            });
            switch (snapshot.form()) {
                case MENTAL_1 -> required.addAll(Set.of("clientName", "clientAddress"));
                case MENTAL_14 -> required.addAll(Set.of("clientName", "clientDOB"));
                case COUNSELING -> required.addAll(Set.of("cl_name", "cl_address1", "cl_address2", "cl_phone", "cl_fax"));
                default -> { }
            }
            if (!seen.equals(required)) throw incompatible();
        } catch (RuntimeException failure) {
            // Keep document contents and library diagnostics out of error responses.
            throw new IOException("Native report could not be rendered");
        }
        return output.toByteArray();
    }

    private static IOException incompatible() {
        return new IOException("Incompatible bundled native report");
    }

    /** Original BC Newborn draws the donor-milk checkbox in native bottom-left coordinates. */
    private static void line(PdfContentByte canvas, String[] spec) throws IOException {
        if (spec.length != 5 || !"0.5".equals(spec[4])) throw incompatible();
        canvas.saveState();
        canvas.setLineWidth(0.5f);
        canvas.moveTo(Float.parseFloat(spec[0]), Float.parseFloat(spec[1]));
        canvas.lineTo(Float.parseFloat(spec[2]), Float.parseFloat(spec[3]));
        canvas.stroke();
        canvas.restoreState();
    }

    private static void caption(PdfContentByte canvas, float height, String[] spec) throws IOException {
        if (spec.length != 7 || !"left".equals(spec[0]) || !"0".equals(spec[3])
                || !"BaseFont.HELVETICA".equals(spec[4]) || !Set.of("6", "7", "12", "20").contains(spec[5])
                || spec[6].isBlank()) throw incompatible();
        var face = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT, spec[6], new Font(face, Float.parseFloat(spec[5])),
                Float.parseFloat(spec[1]), height - Float.parseFloat(spec[2]), 0);
    }

    private static void draw(PdfStamper stamper, PdfContentByte canvas, NativeRowSnapshot snapshot,
                             NativeRowForm.Column column, String[] spec, float height,
                             NativeReportContinuation continuation) throws IOException {
        boolean rightAligned = "right".equals(spec[0]) && snapshot.form().birth();
        if (spec.length != 6 && spec.length != 7 && spec.length != 8 && spec.length != 10
                || !rightAligned && !"left".equals(spec[0]) || !"0".equals(spec[3]) || column.flag() != (spec.length == 7)
                || spec.length == 8 && !"fit".equals(spec[6]) || spec.length == 10 && !"_".equals(spec[6])) {
            throw incompatible();
        }
        String key = column.name();
        String value = snapshot.raw().get(key);
        if ("date".equals(column.type()) && value != null) value = snapshot.displayDate(value);
        String face = switch (spec[4]) {
            case "BaseFont.HELVETICA" -> BaseFont.HELVETICA;
            case "BaseFont.COURIER" -> BaseFont.COURIER;
            case "BaseFont.TIMES_ROMAN" -> BaseFont.TIMES_ROMAN;
            case "BaseFont.ZAPFDINGBATS" -> BaseFont.ZAPFDINGBATS;
            default -> throw incompatible();
        };
        float x = Float.parseFloat(spec[1]);
        float y = height - Float.parseFloat(spec[2]);
        float size = Float.parseFloat(spec[5]);
        boolean dingbat = BaseFont.ZAPFDINGBATS.equals(face);
        boolean printedFlag = column.flag() && (snapshot.form().birth() || snapshot.form().newborn())
                && ("X".equals(spec[6]) || "ar2_9Test1a".equals(key) && "DEFERRED".equals(spec[6]));
        if (column.flag() != dingbat && !printedFlag
                || x < 0 || x >= 612 || y <= 0 || y > height || size < 6 || size > 14) throw incompatible();
        if (value == null || value.isEmpty() || !column.flag() && value.isBlank()) return;
        if (column.flag()) {
            if ("0".equals(value)) return;
            if (!"1".equals(value)) throw new IOException("Review unrecognized checkbox before printing");
            value = spec[6];
        }
        var base = PdfFonts.createFont(face, dingbat ? BaseFont.ZAPFDINGBATS : BaseFont.CP1252,
                BaseFont.NOT_EMBEDDED);
        if (column.kind() == Kind.TEXTAREA) {
            if (snapshot.form() == NativeRowForm.INVOICE && "comments".equals(key)) {
                if (spec.length != 10) throw incompatible();
                var text = new ColumnText(canvas);
                text.setSimpleColumn(x, height - Float.parseFloat(spec[8]), Float.parseFloat(spec[7]), y,
                        Float.parseFloat(spec[9]), PdfContentByte.ALIGN_LEFT);
                text.setText(PdfFonts.phrase(12, value, new Font(base, size)));
                // Simulate with an independent cursor so an overflowing answer never prints in part.
                if (ColumnText.hasMoreText(ColumnText.duplicate(text).go(true))) {
                    attached(canvas, continuation, key, value, base, x, y - size);
                } else if (ColumnText.hasMoreText(text.go())) {
                    throw overflow();
                }
            } else if (snapshot.form() == NativeRowForm.COUNSELING && "comments".equals(key)) {
                if (spec.length != 10) throw incompatible();
                counseling(stamper, canvas, snapshot, value, new Font(base, size), x, y, Float.parseFloat(spec[7]));
            } else if (spec.length == 10) {
                paragraph(canvas, value, new Font(base, size), x, y, Math.min(601, Float.parseFloat(spec[7])),
                        Math.max(12, height - Float.parseFloat(spec[8])), Float.parseFloat(spec[9]));
            } else if (snapshot.form() == NativeRowForm.NEWBORN_2008) {
                float bottom = switch (key) {
                    case "Section16Text", "Section16TextPg3" -> height - 480;
                    case "ProblemsrequiringFollowup", "ProblemsrequiringFollowupPg3" -> height - 580;
                    default -> throw incompatible();
                };
                paragraph(canvas, value, new Font(base, size), x, y + 9, 582, bottom, 9);
            } else if (snapshot.form() == NativeRowForm.BIRTH_2008
                    && Set.of("birMDPres", "birNurPres", "birOtherPres").contains(key)) {
                paragraph(canvas, value, new Font(base, size), x, y + 9, 582, y - 24, 9);
            } else if (snapshot.form() == NativeRowForm.POSITION_HAZARD) {
                // These boxes hold several lines. The old single-baseline renderer discarded lines after the first.
                float bottom = switch (key) {
                    case "Nanotechnology" -> 792 - 407;
                    case "AdditionalNotes" -> 792 - 620;
                    default -> throw incompatible();
                };
                paragraph(canvas, value, new Font(base, size), x, y + 10, 580, bottom, 10);
            } else throw incompatible();
            return;
        }
        // Counseling header boxes are top-aligned and the original right edges extend beyond Letter.
        float right = spec.length >= 8 ? Math.min(602f, Float.parseFloat(spec[7])) : 602f;
        if (spec.length == 10) {
            y -= Float.parseFloat(spec[9]);
            if (x < 200) right = 300f;
        }
        if (value.contains("\n") || value.contains("\r") || value.length() > 1024) throw overflow();
        // The two adjacent "Other" and "Primary indication" blanks formerly shared one origin.
        if (snapshot.form() == NativeRowForm.BIRTH_2008 && "labOther2".equals(key)) right = 382f;
        if (snapshot.form() == NativeRowForm.NEWBORN_2008) {
            right = switch (key) {
                case "c_surname", "c_hospitalName", "c_city", "c_address" -> 495f;
                case "c_province" -> 412f;
                default -> right;
            };
        }
        if (snapshot.form() == NativeRowForm.INVOICE && "dateOfBirth".equals(key)) right = 448f;
        float width = rightAligned ? x - 12 : right - x;
        float natural = ColumnText.getWidth(PdfFonts.phrase(value, new Font(base, size)));
        if (natural > width) {
            size *= width / natural;
            if (size < 6f) {
                if (snapshot.form() != NativeRowForm.INVOICE) throw overflow();
                attached(canvas, continuation, key, value, base, x, y);
                return;
            }
        }
        PdfFonts.showTextAligned(canvas, rightAligned ? PdfContentByte.ALIGN_RIGHT : PdfContentByte.ALIGN_LEFT,
                value, new Font(base, size), x, y, 0);
    }

    /** Fixed-width Invoice boxes use an explicit cross-reference for text that would be illegible. */
    private static void attached(PdfContentByte canvas, NativeReportContinuation continuation, String key,
                                 String value, BaseFont face, float x, float y) throws IOException {
        String label = switch (key) {
            case "patientName" -> "Patient name";
            case "c_address" -> "Patient address";
            case "c_address2" -> "City, province and postal code";
            case "c_phone" -> "Patient telephone";
            case "c_phn" -> "Patient health number";
            case "invoiceTo" -> "Invoice recipient";
            case "invoiceRef" -> "Reference";
            case "serviceType" -> "Service";
            case "comments" -> "Comments";
            case "signature" -> "Signature";
            default -> throw incompatible();
        };
        continuation.add(label, value);
        PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                label + " - see attached continuation", new Font(face, 8), x, y, 0);
    }

    /** Preserve the native first page and carry the same text cursor across additional sheets. */
    private static void counseling(PdfStamper stamper, PdfContentByte canvas, NativeRowSnapshot snapshot,
                                   String value, Font font, float x, float top, float right) throws IOException {
        var text = new ColumnText(canvas);
        text.setText(PdfFonts.phrase(12, value, font));
        text.setSimpleColumn(x, 30, right, top, 9, PdfContentByte.ALIGN_LEFT);
        int page = 1;
        while (ColumnText.hasMoreText(text.go())) {
            if (text.getLinesWritten() == 0) throw overflow();
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_RIGHT, "Continued on page " + (page + 1),
                    font, right, 16, 0);
            stamper.insertPage(++page, org.openpdf.text.PageSize.LETTER);
            canvas = stamper.getOverContent(page);
            PdfFonts.showTextAligned(canvas, PdfContentByte.ALIGN_LEFT,
                    "Counseling note  /  Chart " + snapshot.patient() + "  /  Record " + snapshot.source()
                            + "  /  Page " + page, font, x, 754, 0);
            text.setCanvas(canvas);
            text.setSimpleColumn(x, 30, right, 732, 9, PdfContentByte.ALIGN_LEFT);
        }
    }

    private static void paragraph(PdfContentByte canvas, String value, Font font, float x, float top,
                                  float right, float bottom, float leading) throws IOException {
        if (value.length() > 32768) throw overflow();
        var text = new ColumnText(canvas);
        text.setSimpleColumn(x, bottom, right, top, leading, PdfContentByte.ALIGN_LEFT);
        text.setText(PdfFonts.phrase(12, value, font));
        if (ColumnText.hasMoreText(text.go())) throw overflow();
    }

    private static IOException overflow() {
        return new IOException("The entered text does not fit the clinical report");
    }
}
