/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Renders a {@link ConsultationLetterDto} into a US Letter OpenPDF clinical consultation
 * referral letter using bundled Unicode/CJK fonts via {@link PdfFonts}.
 *
 * <p>All image payloads (logo and signature) are validated and decoded prior to calling
 * {@link Document#open()} so that signature failures or primary checked exceptions are
 * never masked by OpenPDF close-time exceptions.</p>
 *
 * @since 2026-12-19
 */
final class ConsultationLetterPdfRenderer {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String BUNDLE_NAME = "oscarResources";
    private static final String KEY_PREFIX = "encounter.oscarConsultationRequest.consultationFormPrint.";
    private static final String DOCUMENT_CREATOR = "CARLOS EMR";
    private static final String DOCUMENT_TITLE = "Consultation Request";

    private static final int MAX_LOGO_BYTES = 10 * 1024 * 1024;
    private static final int MAX_SIGNATURE_BYTES = 10 * 1024 * 1024;
    private static final float PAGE_MARGIN_PT = 36f;
    private static final float LOGO_MAX_WIDTH_PT = 190f;
    private static final float LOGO_MAX_HEIGHT_PT = 64f;
    private static final float SIGNATURE_MAX_WIDTH_PT = 180f;
    private static final float SIGNATURE_MAX_HEIGHT_PT = 54f;

    private static final Color BORDER_COLOR = new Color(185, 192, 200);
    private static final Color SECTION_BG = new Color(242, 245, 248);
    private static final Color MUTED_TEXT = new Color(75, 85, 95);

    private static final Pattern HTML_BR_PATTERN = Pattern.compile("(?i)<br\\s*/?>");
    private static final Pattern HTML_NBSP_PATTERN = Pattern.compile("(?i)&nbsp;");

    private ConsultationLetterPdfRenderer() {
    }

    /**
     * Renders the consultation letter to {@code outputStream}.
     *
     * @param letter             ConsultationLetterDto resolved letter content
     * @param outputStream       OutputStream destination stream
     * @param strictSignature    boolean when {@code true}, unreadable or missing requested signature throws
     *                           {@link DocumentException}; when {@code false}, records {@link ConsultationPDFCreator.Omission#SIGNATURE}
     * @param requestForError    HttpServletRequest optional request on which to set {@code errorMessage} on strict failure
     * @param faxTransmission    boolean {@code true} only for fax transmissions (enables fax confidentiality footer)
     * @param copyToDestinations List of formatted copy-to destinations for faxed consultations
     * @return Set of {@link ConsultationPDFCreator.Omission} unmodifiable set of omitted image artifacts
     * @throws DocumentException if OpenPDF rendering fails or strict signature verification fails
     */
    static Set<ConsultationPDFCreator.Omission> render(
            ConsultationLetterDto letter,
            OutputStream outputStream,
            boolean strictSignature,
            HttpServletRequest requestForError,
            boolean faxTransmission,
            List<String> copyToDestinations) throws DocumentException {
        if (outputStream == null) {
            throw new DocumentException("Output stream is required");
        }

        EnumSet<ConsultationPDFCreator.Omission> omissions = EnumSet.noneOf(ConsultationPDFCreator.Omission.class);

        // Pre-open preparation: resolve and decode logo & signature BEFORE opening the PDF document.
        Image logoImage = prepareLogoImage(letter.images(), omissions);
        Image signatureImage = prepareSignatureImage(letter.images(), strictSignature, requestForError, omissions);

        ResourceBundle bundle = loadBundle(letter.locale());
        Font titleFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 14, Font.NORMAL, Color.BLACK);
        Font letterheadFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 12, Font.NORMAL, Color.BLACK);
        Font sectionFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 10, Font.NORMAL, Color.BLACK);
        Font labelFont = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 9, Font.NORMAL, Color.BLACK);
        Font bodyFont = PdfFonts.getFont(BaseFont.HELVETICA, 9, Font.NORMAL, Color.BLACK);
        Font smallFont = PdfFonts.getFont(BaseFont.HELVETICA, 8, Font.NORMAL, MUTED_TEXT);

        Document document = new Document(
                PageSize.LETTER, PAGE_MARGIN_PT, PAGE_MARGIN_PT, PAGE_MARGIN_PT, PAGE_MARGIN_PT);
        Throwable primaryFailure = null;
        try {
            PdfWriter.getInstance(document, outputStream);
            document.addCreator(DOCUMENT_CREATOR);
            document.addTitle(DOCUMENT_TITLE);
            document.open();

            PdfPTable outerContainer = new PdfPTable(1);
            outerContainer.setWidthPercentage(100f);
            outerContainer.setSplitLate(false);
            outerContainer.setSplitRows(true);

            addFullWidthCell(outerContainer, buildLetterheadSection(
                    letter.letterhead(), logoImage, letterheadFont, bodyFont), 0f, 8f);
            addFullWidthCell(outerContainer, buildRequestBanner(
                    letter.letterhead(), letter.request(), bundle, titleFont, sectionFont, bodyFont), 0f, 8f);
            addFullWidthCell(outerContainer, buildParticipantGrid(
                    letter.specialist(), letter.request(), letter.patient(), copyToDestinations,
                    bundle, sectionFont, labelFont, bodyFont), 0f, 8f);
            addFullWidthCell(outerContainer, buildClinicalSection(
                    letter.clinical(), bundle, sectionFont, bodyFont), 0f, 8f);

            if (signatureImage != null) {
                addFullWidthCell(outerContainer, buildSignatureBlock(signatureImage, bundle, labelFont), 2f, 8f);
            }

            PdfPTable footerTable = buildPractitionerFooter(letter.footer(), bundle, labelFont, bodyFont);
            if (footerTable != null) {
                addFullWidthCell(outerContainer, footerTable, 2f, 6f);
            }

            if (faxTransmission) {
                String faxFooter = text(bundle, "msgFaxFooterMessage");
                if (!faxFooter.isBlank()) {
                    Paragraph footerPara = PdfFonts.paragraph(faxFooter, smallFont);
                    PdfPCell footerCell = borderlessCell(footerPara);
                    footerCell.setPaddingTop(8f);
                    footerCell.setBorder(Rectangle.TOP);
                    footerCell.setBorderColorTop(BORDER_COLOR);
                    outerContainer.addCell(footerCell);
                }
            }

            document.add(outerContainer);
        } catch (RuntimeException e) {
            primaryFailure = e;
            if (e instanceof DocumentException de) {
                throw de;
            }
            throw new DocumentException("Unable to generate consultation letter PDF");
        } finally {
            closeDocumentSafely(document, primaryFailure);
        }

        return Collections.unmodifiableSet(omissions);
    }

    private static Image prepareLogoImage(
            ConsultationLetterDto.Images images, EnumSet<ConsultationPDFCreator.Omission> omissions) {
        if (images == null || !images.logoRequested()) {
            return null;
        }
        byte[] explicitBytes = images.logo();
        if (explicitBytes != null) {
            if (explicitBytes.length == 0 || explicitBytes.length > MAX_LOGO_BYTES) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
                return null;
            }
            Image decoded = decodeBoundedImage(explicitBytes, LOGO_MAX_WIDTH_PT, LOGO_MAX_HEIGHT_PT);
            if (decoded == null) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
            }
            return decoded;
        }

        File logoFile = images.logoFile();
        if (logoFile == null) {
            // Absent/uninstalled configured logo is NOT an omission.
            return null;
        }
        return loadValidatedLogoFile(logoFile, omissions);
    }

    private static Image loadValidatedLogoFile(
            File logoFile, EnumSet<ConsultationPDFCreator.Omission> omissions) {
        try {
            File validated = validateLogoFileContainment(logoFile);
            Path path = validated.toPath();
            if (!Files.exists(path)) {
                // Absent file on disk is treated as uninstalled, not an omission.
                return null;
            }
            if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
                return null;
            }
            byte[] bounded = readBoundedBytes(path, MAX_LOGO_BYTES);
            if (bounded == null || bounded.length == 0) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
                return null;
            }
            Image decoded = decodeBoundedImage(bounded, LOGO_MAX_WIDTH_PT, LOGO_MAX_HEIGHT_PT);
            if (decoded == null) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
            }
            return decoded;
        } catch (IOException | RuntimeException e) {
            logger.warn("Skipping consultation logo due to validation or read failure");
            omissions.add(ConsultationPDFCreator.Omission.LOGO);
            return null;
        }
    }

    private static File validateLogoFileContainment(File logoFile) {
        CarlosProperties props = CarlosProperties.getInstance();
        List<File> allowedDirs = new ArrayList<>();
        addConfiguredDir(allowedDirs, props.getProperty("DOCUMENT_DIR"));
        addConfiguredDir(allowedDirs, props.getProperty("eform_image"));
        addParentOfConfiguredFile(allowedDirs, props.getProperty("faxLogoInConsultation"));
        addParentOfConfiguredFile(allowedDirs, props.getProperty("clinicLetterheadLogo"));

        for (File dir : allowedDirs) {
            try {
                return PathValidationUtils.validateExistingPath(logoFile, dir);
            } catch (SecurityException ignored) {
                // Try the next permitted logo/document root.
            }
        }
        throw new SecurityException("Consultation logo path is outside permitted directories");
    }

    private static void addConfiguredDir(List<File> dirs, String configuredPath) {
        if (configuredPath == null || configuredPath.isBlank()) {
            return;
        }
        try {
            File dir = PathValidationUtils.resolveConfiguredDirectory(configuredPath, "consultation logo directory");
            if (dir.isDirectory()) {
                dirs.add(dir);
            }
        } catch (SecurityException ignored) {
            // Invalid or non-existent optional logo directory is skipped fail-closed.
        }
    }

    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "configuredFilePath originates exclusively from trusted server carlos.properties, not HTTP input; callers enforce PathValidationUtils.validateExistingPath")
    private static void addParentOfConfiguredFile(List<File> dirs, String configuredFilePath) {
        if (configuredFilePath == null || configuredFilePath.isBlank()) {
            return;
        }
        File parent = new File(configuredFilePath.trim()).getParentFile();
        if (parent != null && parent.isDirectory()) {
            dirs.add(parent);
        }
    }

    private static byte[] readBoundedBytes(Path path, int maxBytes) throws IOException {
        try (InputStream in = Files.newInputStream(path)) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int total = 0;
            int read;
            while ((read = in.read(chunk)) != -1) {
                total += read;
                if (total > maxBytes) {
                    return null;
                }
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        }
    }

    private static Image prepareSignatureImage(
            ConsultationLetterDto.Images images,
            boolean strictSignature,
            HttpServletRequest requestForError,
            EnumSet<ConsultationPDFCreator.Omission> omissions) throws DocumentException {
        if (images == null || !images.signatureRequested()) {
            return null;
        }
        byte[] sigBytes = images.signature();
        if (sigBytes == null || sigBytes.length == 0 || sigBytes.length > MAX_SIGNATURE_BYTES) {
            return handleSignatureFailure(strictSignature, requestForError, omissions);
        }
        Image decoded = decodeBoundedImage(sigBytes, SIGNATURE_MAX_WIDTH_PT, SIGNATURE_MAX_HEIGHT_PT);
        if (decoded == null) {
            return handleSignatureFailure(strictSignature, requestForError, omissions);
        }
        return decoded;
    }

    private static Image handleSignatureFailure(
            boolean strictSignature,
            HttpServletRequest requestForError,
            EnumSet<ConsultationPDFCreator.Omission> omissions) throws DocumentException {
        if (strictSignature) {
            if (requestForError != null) {
                requestForError.setAttribute("errorMessage", ConsultationLetterDataAssembler.SIGNATURE_ERROR_MESSAGE);
            }
            throw new DocumentException(ConsultationLetterDataAssembler.SIGNATURE_ERROR_MESSAGE);
        }
        omissions.add(ConsultationPDFCreator.Omission.SIGNATURE);
        return null;
    }

    private static Image decodeBoundedImage(byte[] bytes, float maxWidth, float maxHeight) {
        try {
            Image image = Image.getInstance(bytes);
            float plainWidth = image.getPlainWidth();
            float plainHeight = image.getPlainHeight();
            if (plainWidth <= 0f || plainHeight <= 0f) {
                return null;
            }
            float scale = Math.min(1f, Math.min(maxWidth / plainWidth, maxHeight / plainHeight));
            image.scaleAbsolute(plainWidth * scale, plainHeight * scale);
            return image;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static PdfPTable buildLetterheadSection(
            ConsultationLetterDto.Letterhead lh, Image logoImage, Font headingFont, Font bodyFont) {
        PdfPTable table = logoImage != null ? new PdfPTable(new float[]{1.1f, 2.2f}) : new PdfPTable(1);
        table.setWidthPercentage(100f);
        table.setSplitLate(false);

        if (logoImage != null) {
            PdfPCell logoCell = new PdfPCell(logoImage, false);
            logoCell.setBorder(Rectangle.NO_BORDER);
            logoCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            logoCell.setPaddingRight(10f);
            table.addCell(logoCell);
        }

        Paragraph info = new Paragraph();
        info.setLeading(13f);
        String displayName = nonBlankOrFallback(lh.name(), lh.clinicName());
        if (!displayName.isBlank()) {
            PdfFonts.addText(info, displayName + "\n", headingFont);
        }
        String address = resolveLetterheadAddress(lh);
        if (!address.isBlank()) {
            PdfFonts.addText(info, address + "\n", bodyFont);
        }
        String phone = nonBlankOrFallback(lh.phone(), lh.clinicPhone());
        String fax = nonBlankOrFallback(lh.fax(), lh.clinicFax());
        List<String> contactParts = new ArrayList<>(2);
        if (!phone.isBlank()) {
            contactParts.add("Tel: " + phone.trim());
        }
        if (!fax.isBlank()) {
            contactParts.add("Fax: " + fax.trim());
        }
        if (!contactParts.isEmpty()) {
            PdfFonts.addText(info, String.join("   ", contactParts), bodyFont);
        }

        PdfPCell textCell = borderlessCell(info);
        textCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        textCell.setHorizontalAlignment(logoImage != null ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER);
        info.setAlignment(logoImage != null ? Element.ALIGN_RIGHT : Element.ALIGN_CENTER);
        table.addCell(textCell);
        return table;
    }

    private static String resolveLetterheadAddress(ConsultationLetterDto.Letterhead lh) {
        if (lh.address() != null && !lh.address().isBlank()) {
            return normalizeHtmlBreaks(lh.address());
        }
        List<String> lines = new ArrayList<>();
        if (lh.clinicAddress() != null && !lh.clinicAddress().isBlank()) {
            lines.add(lh.clinicAddress().trim());
        }
        String locality = formatCityProvincePostal(lh.clinicCity(), lh.clinicProvince(), lh.clinicPostal());
        if (!locality.isBlank()) {
            lines.add(locality);
        }
        return String.join("\n", lines);
    }

    private static String formatCityProvincePostal(String city, String province, String postal) {
        String c = safe(city).trim();
        String p = safe(province).trim();
        String z = safe(postal).trim();
        StringBuilder sb = new StringBuilder();
        if (!c.isEmpty()) {
            sb.append(c);
        }
        if (!p.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(p);
        }
        if (!z.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(z);
        }
        return sb.toString();
    }

    private static PdfPTable buildRequestBanner(
            ConsultationLetterDto.Letterhead lh,
            ConsultationLetterDto.Request req,
            ResourceBundle bundle,
            Font titleFont,
            Font sectionFont,
            Font bodyFont) {
        PdfPTable banner = new PdfPTable(new float[]{1.4f, 1.6f});
        banner.setWidthPercentage(100f);
        banner.setSplitLate(false);

        Paragraph left = new Paragraph();
        PdfFonts.addText(left, text(bundle, "msgConsReq"), titleFont);
        PdfPCell leftCell = new PdfPCell(left);
        leftCell.setBorder(Rectangle.TOP | Rectangle.BOTTOM);
        leftCell.setBorderColor(BORDER_COLOR);
        leftCell.setBackgroundColor(SECTION_BG);
        leftCell.setPadding(6f);
        banner.addCell(leftCell);

        Paragraph right = new Paragraph();
        right.setAlignment(Element.ALIGN_RIGHT);
        boolean patientWillBook = "1".equals(safe(req.patientWillBook()).trim());
        String dateDisplay = patientWillBook ? text(bundle, "pwb") : safe(req.referralDate()).trim();
        PdfFonts.addText(right, text(bundle, "msgDate") + " " + dateDisplay + "\n", sectionFont);
        String replyInstruction = resolveReplyInstructions(lh, req, bundle);
        if (!replyInstruction.isBlank()) {
            PdfFonts.addText(right, replyInstruction, bodyFont);
        }
        PdfPCell rightCell = new PdfPCell(right);
        rightCell.setBorder(Rectangle.TOP | Rectangle.BOTTOM);
        rightCell.setBorderColor(BORDER_COLOR);
        rightCell.setBackgroundColor(SECTION_BG);
        rightCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightCell.setPadding(6f);
        banner.addCell(rightCell);

        return banner;
    }

    static String resolveReplyInstructions(
            ConsultationLetterDto.Letterhead lh,
            ConsultationLetterDto.Request req,
            ResourceBundle bundle) {
        if ("1".equals(safe(req.patientWillBook()).trim())) {
            return text(bundle, "msgPleaseReplyPatient");
        }
        if (req.appointmentInstructionsLookup()
                && req.appointmentInstructionsLabel() != null
                && !req.appointmentInstructionsLabel().isBlank()) {
            return req.appointmentInstructionsLabel().trim();
        }
        String part1 = text(bundle, "msgPleaseReplyPart1");
        String part2 = text(bundle, "msgPleaseReplyPart2");
        String targetName = req.multisites()
                ? nonBlankOrFallback(lh.name(), lh.clinicName())
                : nonBlankOrFallback(lh.clinicName(), lh.name());
        return (part1 + " " + targetName.trim() + " " + part2).trim();
    }

    private static PdfPTable buildParticipantGrid(
            ConsultationLetterDto.Specialist specialist,
            ConsultationLetterDto.Request req,
            ConsultationLetterDto.Patient patient,
            List<String> copyToDestinations,
            ResourceBundle bundle,
            Font sectionFont,
            Font labelFont,
            Font bodyFont) {
        PdfPTable grid = new PdfPTable(new float[]{1f, 1f});
        grid.setWidthPercentage(100f);
        grid.setSplitLate(false);
        grid.setSplitRows(true);

        PdfPTable specialistTable = new PdfPTable(new float[]{0.9f, 1.5f});
        specialistTable.setWidthPercentage(100f);
        specialistTable.setSplitLate(false);
        addKeyValueRow(specialistTable, text(bundle, "msgUrgency") + ":",
                resolveUrgencyLabel(req.urgency(), bundle), labelFont, bodyFont);
        addKeyValueRow(specialistTable, text(bundle, "msgService"), safe(req.serviceName()), labelFont, bodyFont);
        if (specialist != null) {
            addKeyValueRow(specialistTable, text(bundle, "msgConsultant"), safe(specialist.name()), labelFont, bodyFont);
            addKeyValueRow(specialistTable, text(bundle, "msgPhone"), safe(specialist.phone()), labelFont, bodyFont);
            addKeyValueRow(specialistTable, text(bundle, "msgFax"), safe(specialist.fax()), labelFont, bodyFont);
            addKeyValueRow(specialistTable, text(bundle, "msgAddr"),
                    normalizeHtmlBreaks(specialist.address()), labelFont, bodyFont);
        }
        if (copyToDestinations != null && !copyToDestinations.isEmpty()) {
            addKeyValueRow(specialistTable, "CC:", String.join("\n", copyToDestinations), labelFont, bodyFont);
        }

        PdfPTable patientTable = new PdfPTable(new float[]{0.95f, 1.45f});
        patientTable.setWidthPercentage(100f);
        patientTable.setSplitLate(false);
        addKeyValueRow(patientTable, text(bundle, "msgPat"), safe(patient.name()), labelFont, bodyFont);
        addKeyValueRow(patientTable, text(bundle, "msgAddr"),
                normalizeHtmlBreaks(patient.address()), labelFont, bodyFont);
        addKeyValueRow(patientTable, text(bundle, "msgPhone"), safe(patient.phone()), labelFont, bodyFont);
        if (!safe(patient.cellPhone()).isBlank()) {
            addKeyValueRow(patientTable, text(bundle, "msgCellPhone"), patient.cellPhone(), labelFont, bodyFont);
        }
        if (!safe(patient.workPhone()).isBlank()) {
            addKeyValueRow(patientTable, text(bundle, "msgWPhone"), patient.workPhone(), labelFont, bodyFont);
        }
        if (!safe(patient.email()).isBlank()) {
            addKeyValueRow(patientTable, text(bundle, "msgEmail"), patient.email(), labelFont, bodyFont);
        }
        String dobText = safe(patient.dateOfBirth()).trim();
        addKeyValueRow(patientTable, text(bundle, "msgBirth"),
                dobText.isEmpty() ? "" : dobText + " (y/m/d)", labelFont, bodyFont);
        addKeyValueRow(patientTable, text(bundle, "msgSex"), safe(patient.sex()), labelFont, bodyFont);
        addKeyValueRow(patientTable, text(bundle, "msgCard"), formatHealthCard(patient), labelFont, bodyFont);
        addKeyValueRow(patientTable, text(bundle, "msgChart"), safe(patient.chartNumber()), labelFont, bodyFont);

        if (!"1".equals(safe(req.patientWillBook()).trim())) {
            addKeyValueRow(patientTable, text(bundle, "msgappDate"), safe(patient.appointmentDate()), labelFont, bodyFont);
            addKeyValueRow(patientTable, text(bundle, "msgTime"),
                    formatTwelveHourTime(patient.appointmentHour(), patient.appointmentMinute(), patient.appointmentPm()),
                    labelFont, bodyFont);
        }

        PdfPCell leftWrapper = boxedSectionCell(specialistTable);
        leftWrapper.setPaddingRight(6f);
        PdfPCell rightWrapper = boxedSectionCell(patientTable);
        rightWrapper.setPaddingLeft(6f);
        grid.addCell(leftWrapper);
        grid.addCell(rightWrapper);
        return grid;
    }

    static String resolveUrgencyLabel(String urgencyCode, ResourceBundle bundle) {
        if (urgencyCode == null) {
            return "";
        }
        return switch (urgencyCode.trim()) {
            case "1" -> text(bundle, "msgUrgent");
            case "2" -> text(bundle, "msgNUrgent");
            case "3" -> text(bundle, "msgReturn");
            default -> "";
        };
    }

    static String formatTwelveHourTime(String rawHour, String rawMinute, String rawPeriod) {
        String hourText = safe(rawHour).trim();
        if (hourText.isEmpty()) {
            return "";
        }
        String minuteText = safe(rawMinute).trim();
        String periodText = safe(rawPeriod).trim();

        String normalizedMinute;
        if (minuteText.isEmpty()) {
            normalizedMinute = "00";
        } else {
            try {
                int parsedMinute = Integer.parseInt(minuteText);
                normalizedMinute = (parsedMinute >= 0 && parsedMinute < 10)
                        ? "0" + parsedMinute
                        : String.valueOf(parsedMinute);
            } catch (NumberFormatException e) {
                normalizedMinute = minuteText;
            }
        }

        String normalizedHour = hourText;
        String normalizedPeriod = periodText.toUpperCase(Locale.ROOT);
        try {
            int parsedHour = Integer.parseInt(hourText);
            if (normalizedPeriod.isEmpty() && parsedHour >= 0 && parsedHour <= 23) {
                normalizedPeriod = parsedHour >= 12 ? "PM" : "AM";
                int hour12 = parsedHour % 12;
                normalizedHour = String.valueOf(hour12 == 0 ? 12 : hour12);
            } else if (parsedHour >= 1 && parsedHour <= 12) {
                normalizedHour = String.valueOf(parsedHour);
            } else if (parsedHour == 0 && !normalizedPeriod.isEmpty()) {
                normalizedHour = "12";
            } else if (parsedHour > 12 && parsedHour <= 23) {
                normalizedHour = String.valueOf(parsedHour - 12);
                if (normalizedPeriod.isEmpty()) {
                    normalizedPeriod = "PM";
                }
            }
        } catch (NumberFormatException ignored) {
            // Preserve non-numeric input as provided.
        }

        StringBuilder result = new StringBuilder();
        result.append(normalizedHour).append(':').append(normalizedMinute);
        if (!normalizedPeriod.isEmpty()) {
            result.append(' ').append(normalizedPeriod);
        }
        return result.toString();
    }

    private static String formatHealthCard(ConsultationLetterDto.Patient patient) {
        List<String> parts = new ArrayList<>(3);
        if (!safe(patient.healthCardType()).isBlank()) {
            parts.add("(" + patient.healthCardType().trim() + ")");
        }
        if (!safe(patient.healthNumber()).isBlank()) {
            parts.add(patient.healthNumber().trim());
        }
        if (!safe(patient.healthCardVersion()).isBlank()) {
            parts.add(patient.healthCardVersion().trim());
        }
        return String.join(" ", parts);
    }

    private static PdfPTable buildClinicalSection(
            ConsultationLetterDto.Clinical clinical,
            ResourceBundle bundle,
            Font sectionFont,
            Font bodyFont) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        table.setSplitLate(false);
        table.setSplitRows(true);

        addClinicalNarrativeRow(table, text(bundle, "msgReason"), safe(clinical.reason()), sectionFont, bodyFont);

        if (isNonBlank(clinical.clinicalInformation())) {
            addClinicalNarrativeRow(
                    table, text(bundle, "msgClinicalInfom"), clinical.clinicalInformation(), sectionFont, bodyFont);
        }
        if (isNonBlank(clinical.concurrentProblems())) {
            String title = nonBlankOrFallback(clinical.concurrentProblemsTitle(), text(bundle, "msgSigProb"));
            addClinicalNarrativeRow(table, title, clinical.concurrentProblems(), sectionFont, bodyFont);
        }
        if (isNonBlank(clinical.currentMedications())) {
            String title = nonBlankOrFallback(clinical.currentMedicationsTitle(), text(bundle, "msgCurrMed"));
            addClinicalNarrativeRow(table, title, clinical.currentMedications(), sectionFont, bodyFont);
        }
        if (isNonBlank(clinical.allergies())) {
            addClinicalNarrativeRow(table, text(bundle, "msgAllergies"), clinical.allergies(), sectionFont, bodyFont);
        }
        return table;
    }

    private static void addClinicalNarrativeRow(
            PdfPTable table, String heading, String content, Font headingFont, Font bodyFont) {
        PdfPCell headingCell = new PdfPCell(PdfFonts.phrase(heading, headingFont));
        headingCell.setBackgroundColor(SECTION_BG);
        headingCell.setBorderColor(BORDER_COLOR);
        headingCell.setPadding(5f);
        table.addCell(headingCell);

        Paragraph body = new Paragraph();
        body.setLeading(13f);
        PdfFonts.addText(body, safe(content), bodyFont);
        PdfPCell contentCell = new PdfPCell(body);
        contentCell.setBorderColor(BORDER_COLOR);
        contentCell.setPadding(6f);
        table.addCell(contentCell);
    }

    private static PdfPTable buildSignatureBlock(
            Image signatureImage, ResourceBundle bundle, Font labelFont) {
        PdfPTable table = new PdfPTable(new float[]{0.7f, 2.3f});
        table.setWidthPercentage(100f);
        table.setSplitLate(false);

        PdfPCell labelCell = borderlessCell(PdfFonts.phrase(text(bundle, "msgSignature"), labelFont));
        labelCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(labelCell);

        PdfPCell imageCell = new PdfPCell(signatureImage, false);
        imageCell.setBorder(Rectangle.NO_BORDER);
        imageCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(imageCell);
        return table;
    }

    private static PdfPTable buildPractitionerFooter(
            ConsultationLetterDto.Footer footer, ResourceBundle bundle, Font labelFont, Font bodyFont) {
        if (!footer.printReferringPractitioner() && !footer.printFamilyDoctor()) {
            return null;
        }
        PdfPTable table = new PdfPTable(new float[]{1.1f, 2.9f});
        table.setWidthPercentage(100f);
        table.setSplitLate(false);

        if (footer.printReferringPractitioner()) {
            addKeyValueRow(table, text(bundle, "msgAssociated2"),
                    formatPractitionerLine(footer.referringPractitioner(), footer.referringNumber()),
                    labelFont, bodyFont);
        }
        if (footer.printFamilyDoctor()) {
            addKeyValueRow(table, text(bundle, "msgFamilyDoc2"),
                    formatPractitionerLine(footer.familyDoctor(), footer.familyDoctorNumber()),
                    labelFont, bodyFont);
        }
        return table;
    }

    static String formatPractitionerLine(String name, String billingNumber) {
        String n = safe(name).trim();
        String num = safe(billingNumber).trim();
        if (n.isEmpty()) {
            return num;
        }
        if (num.isEmpty()) {
            return n;
        }
        return n + " (" + num + ")";
    }

    static String normalizeHtmlBreaks(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String withNewlines = HTML_BR_PATTERN.matcher(raw).replaceAll("\n");
        return HTML_NBSP_PATTERN.matcher(withNewlines).replaceAll(" ");
    }

    private static void addKeyValueRow(
            PdfPTable table, String label, String value, Font labelFont, Font valueFont) {
        PdfPCell keyCell = borderlessCell(PdfFonts.phrase(safe(label), labelFont));
        keyCell.setPaddingTop(2f);
        keyCell.setPaddingBottom(2f);
        keyCell.setPaddingRight(4f);
        keyCell.setVerticalAlignment(Element.ALIGN_TOP);
        table.addCell(keyCell);

        PdfPCell valCell = borderlessCell(PdfFonts.phrase(safe(value), valueFont));
        valCell.setPaddingTop(2f);
        valCell.setPaddingBottom(2f);
        valCell.setVerticalAlignment(Element.ALIGN_TOP);
        table.addCell(valCell);
    }

    private static PdfPCell boxedSectionCell(PdfPTable innerTable) {
        PdfPCell cell = new PdfPCell(innerTable);
        cell.setBorderColor(BORDER_COLOR);
        cell.setPadding(6f);
        return cell;
    }

    private static void addFullWidthCell(
            PdfPTable outer, PdfPTable inner, float padTop, float padBottom) {
        PdfPCell cell = new PdfPCell(inner);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPaddingTop(padTop);
        cell.setPaddingBottom(padBottom);
        cell.setPaddingLeft(0f);
        cell.setPaddingRight(0f);
        outer.addCell(cell);
    }

    private static PdfPCell borderlessCell(Phrase phrase) {
        PdfPCell cell = new PdfPCell(phrase);
        cell.setBorder(Rectangle.NO_BORDER);
        return cell;
    }

    private static ResourceBundle loadBundle(Locale locale) {
        Locale effective = locale == null ? Locale.ENGLISH : locale;
        try {
            return ResourceBundle.getBundle(BUNDLE_NAME, effective);
        } catch (MissingResourceException e) {
            return ResourceBundle.getBundle(BUNDLE_NAME, Locale.ENGLISH);
        }
    }

    private static String text(ResourceBundle bundle, String suffix) {
        try {
            return bundle.getString(KEY_PREFIX + suffix);
        } catch (MissingResourceException e) {
            return suffix;
        }
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nonBlankOrFallback(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return safe(fallback);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static void closeDocumentSafely(Document document, Throwable primaryFailure) {
        if (document == null || !document.isOpen()) {
            return;
        }
        try {
            document.close();
        } catch (RuntimeException closeError) {
            if (primaryFailure != null) {
                primaryFailure.addSuppressed(closeError);
            } else {
                throw closeError;
            }
        }
    }
}
