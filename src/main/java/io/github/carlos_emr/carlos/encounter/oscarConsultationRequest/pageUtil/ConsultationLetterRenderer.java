/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Renders a resolved {@link ConsultationLetterDto} to an OpenPDF document using embedded
 * Unicode-capable {@link PdfFonts}.
 *
 * <p>All image validation, bounded logo/signature reading, and table layout assembly complete
 * BEFORE {@link Document#open()} so signature or asset failures never get masked by OpenPDF's
 * {@code ExceptionConverter("The document has no pages.")}.</p>
 *
 * @since 2026-12-18
 */
final class ConsultationLetterRenderer {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String BUNDLE_BASE = "oscarResources";
    private static final String KEY_PREFIX = "encounter.oscarConsultationRequest.consultationFormPrint.";
    private static final String PDF_CREATOR = "CARLOS EMR";
    private static final long MAX_ASSET_BYTES = 10L * 1024L * 1024L;
    private static final float LOGO_MAX_WIDTH_PT = 266f;
    private static final float LOGO_MAX_HEIGHT_PT = 50f;
    private static final float SIGNATURE_MAX_WIDTH_PT = 200f;
    private static final float SIGNATURE_MAX_HEIGHT_PT = 60f;
    private static final float SIGNATURE_MAX_SCALE_PCT = 40f;

    private ConsultationLetterRenderer() {
    }

    static Set<ConsultationPDFCreator.Omission> render(
            ConsultationLetterDto letter,
            OutputStream outputStream,
            boolean strictSignatureFailure,
            boolean includeFaxFooter,
            List<FaxRecipient> faxCopyRecipients) throws DocumentException {
        if (outputStream == null) {
            throw new DocumentException("Output stream is required");
        }

        ResourceBundle bundle = ResourceBundle.getBundle(BUNDLE_BASE, letter.locale());
        Font bodyFont;
        Font headingFont;
        Font boldHeadingFont;
        try {
            BaseFont baseFont = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
            bodyFont = new Font(baseFont, 10f, Font.NORMAL);
            headingFont = new Font(baseFont, 12f, Font.NORMAL);
            boldHeadingFont = new Font(baseFont, 12f, Font.BOLD);
        } catch (IOException ex) {
            throw new DocumentException("Unable to load consultation PDF fonts");
        }

        EnumSet<ConsultationPDFCreator.Omission> omissions = EnumSet.noneOf(ConsultationPDFCreator.Omission.class);

        // Pre-resolve and decode signature and logo BEFORE opening the Document.
        Image signatureImage = resolveSignatureImage(letter.images(), strictSignatureFailure, omissions);
        Image logoImage = resolveLogoImage(letter.images(), omissions);

        PdfPTable outerTable = buildOuterLayout(
                letter,
                bundle,
                bodyFont,
                headingFont,
                boldHeadingFont,
                logoImage,
                signatureImage,
                includeFaxFooter,
                faxCopyRecipients);

        Document document = new Document(PageSize.LETTER);
        PdfWriter writer = PdfWriter.getInstance(document, outputStream);
        document.addCreator(PDF_CREATOR);
        document.addTitle(msg(bundle, "msgConsReq", "Consultation Request"));

        boolean failed = false;
        try {
            document.open();
            document.add(outerTable);
        } catch (DocumentException ex) {
            failed = true;
            throw ex;
        } catch (RuntimeException ex) {
            failed = true;
            throw new DocumentException("Failed to render consultation letter PDF");
        } finally {
            closeSafely(document, writer, failed);
        }
        return Collections.unmodifiableSet(omissions);
    }

    private static Image resolveSignatureImage(
            ConsultationLetterDto.Images images,
            boolean strictFailure,
            EnumSet<ConsultationPDFCreator.Omission> omissions) throws DocumentException {
        if (!images.signatureRequested()) {
            return null;
        }
        byte[] sigBytes = images.signature();
        if (sigBytes == null || sigBytes.length == 0 || sigBytes.length > MAX_ASSET_BYTES) {
            if (strictFailure) {
                throw new DocumentException(ConsultationLetterAssembler.SIGNATURE_ERROR_MESSAGE);
            }
            omissions.add(ConsultationPDFCreator.Omission.SIGNATURE);
            return null;
        }
        try {
            Image img = Image.getInstance(sigBytes);
            img.setBorder(0);
            float scalePct = computeSignatureScalePercent(img.getPlainWidth(), img.getPlainHeight());
            img.scalePercent(scalePct);
            return img;
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("Failed to decode consultation signature image ({})", ex.getClass().getName());
            if (strictFailure) {
                throw new DocumentException(ConsultationLetterAssembler.SIGNATURE_ERROR_MESSAGE);
            }
            omissions.add(ConsultationPDFCreator.Omission.SIGNATURE);
            return null;
        }
    }

    static float computeSignatureScalePercent(float plainWidth, float plainHeight) {
        if (plainWidth <= 0f || plainHeight <= 0f) {
            return SIGNATURE_MAX_SCALE_PCT;
        }
        float widthPct = SIGNATURE_MAX_WIDTH_PT * 100f / plainWidth;
        float heightPct = SIGNATURE_MAX_HEIGHT_PT * 100f / plainHeight;
        return Math.min(SIGNATURE_MAX_SCALE_PCT, Math.min(widthPct, heightPct));
    }

    private static Image resolveLogoImage(
            ConsultationLetterDto.Images images,
            EnumSet<ConsultationPDFCreator.Omission> omissions) {
        if (!images.logoRequested()) {
            return null;
        }
        byte[] suppliedBytes = images.logo();
        byte[] assetBytes;
        if (suppliedBytes != null) {
            if (suppliedBytes.length == 0 || suppliedBytes.length > MAX_ASSET_BYTES) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
                return null;
            }
            assetBytes = suppliedBytes;
        } else {
            File logoFile = images.logoFile();
            // Absent configured logo file prints no logo and is NOT recorded as Omission.LOGO.
            if (logoFile == null || !logoFile.exists()) {
                return null;
            }
            assetBytes = readValidatedLogoBytes(logoFile);
            if (assetBytes == null) {
                omissions.add(ConsultationPDFCreator.Omission.LOGO);
                return null;
            }
        }
        try {
            Image img = Image.getInstance(assetBytes);
            img.setBorder(0);
            if (img.getPlainWidth() > LOGO_MAX_WIDTH_PT || img.getPlainHeight() > LOGO_MAX_HEIGHT_PT) {
                img.scaleToFit(LOGO_MAX_WIDTH_PT, LOGO_MAX_HEIGHT_PT);
            }
            return img;
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Failed to decode consultation logo image ({})", ex.getClass().getName());
            omissions.add(ConsultationPDFCreator.Omission.LOGO);
            return null;
        }
    }

    private static byte[] readValidatedLogoBytes(File logoFile) {
        try {
            File trustedBase = resolveTrustedLogoDirectory(logoFile);
            File validated = PathValidationUtils.validateExistingPath(logoFile, trustedBase);
            long size = validated.length();
            if (size <= 0L || size > MAX_ASSET_BYTES) {
                return null;
            }
            return readBoundedBytes(validated, MAX_ASSET_BYTES);
        } catch (SecurityException | IOException ex) {
            LOGGER.warn("Rejected or unreadable consultation logo file ({})", ex.getClass().getName());
            return null;
        }
    }

    private static File resolveTrustedLogoDirectory(File logoFile) {
        CarlosProperties props = CarlosProperties.getInstance();
        String configuredLogo = props.getProperty("faxLogoInConsultation");
        if (configuredLogo != null && !configuredLogo.isBlank()) {
            File configured = new File(configuredLogo);
            File parent = configured.getParentFile();
            if (parent != null) {
                return parent;
            }
        }
        String documentDir = props.getProperty("DOCUMENT_DIR");
        if (documentDir != null && !documentDir.isBlank()) {
            return new File(documentDir);
        }
        File parent = logoFile.getParentFile();
        return parent != null ? parent : new File(".");
    }

    private static byte[] readBoundedBytes(File file, long maxBytes) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        long total = 0L;
        try (InputStream in = new FileInputStream(file)) {
            int read;
            while ((read = in.read(chunk)) >= 0) {
                total += read;
                if (total > maxBytes) {
                    return null;
                }
                buffer.write(chunk, 0, read);
            }
        }
        return buffer.toByteArray();
    }

    private static PdfPTable buildOuterLayout(
            ConsultationLetterDto letter,
            ResourceBundle bundle,
            Font bodyFont,
            Font headingFont,
            Font boldHeadingFont,
            Image logoImage,
            Image signatureImage,
            boolean includeFaxFooter,
            List<FaxRecipient> faxCopyRecipients) {

        PdfPTable mainTable = new PdfPTable(1);
        mainTable.setWidthPercentage(100f);
        mainTable.setSplitLate(false);

        mainTable.addCell(wrapTableCell(buildHeaderTable(letter, bundle, headingFont, boldHeadingFont, logoImage)));
        mainTable.addCell(wrapTableCell(buildDetailsTable(
                letter, bundle, bodyFont, headingFont, boldHeadingFont, signatureImage, faxCopyRecipients)));

        if (includeFaxFooter) {
            String faxFooter = msg(bundle, "msgFaxFooterMessage", "");
            if (!faxFooter.isBlank()) {
                PdfPCell footerCell = borderlessCell(PdfFonts.phrase(faxFooter, bodyFont));
                footerCell.setPaddingTop(8f);
                mainTable.addCell(footerCell);
            }
        }
        return mainTable;
    }

    private static PdfPTable buildHeaderTable(
            ConsultationLetterDto letter,
            ResourceBundle bundle,
            Font headingFont,
            Font boldHeadingFont,
            Image logoImage) {
        PdfPTable header = new PdfPTable(2);
        header.setWidthPercentage(100f);
        header.setSplitLate(false);

        // Column 1: Logo + Letterhead name, address, phone/fax (12pt regular headingFont)
        PdfPCell leftCell = new PdfPCell();
        leftCell.setBorder(Rectangle.NO_BORDER);
        leftCell.setPadding(4f);
        if (logoImage != null) {
            leftCell.addElement(logoImage);
        }
        ConsultationLetterDto.Letterhead lh = letter.letterhead();
        String displayName = !isBlank(lh.name()) ? lh.name() : safe(lh.clinicName());
        String displayAddress = !isBlank(lh.address()) ? lh.address() : formatClinicAddress(lh);
        String displayPhone = !isBlank(lh.phone()) ? lh.phone() : safe(lh.clinicPhone());
        String displayFax = !isBlank(lh.fax()) ? lh.fax() : safe(lh.clinicFax());

        Phrase letterheadPhrase = new Phrase();
        if (!displayName.isBlank()) {
            PdfFonts.addText(letterheadPhrase, displayName + "\n", headingFont);
        }
        if (!displayAddress.isBlank()) {
            PdfFonts.addText(letterheadPhrase, displayAddress + "\n", headingFont);
        }
        if (!displayPhone.isBlank() || !displayFax.isBlank()) {
            StringBuilder telecom = new StringBuilder();
            if (!displayPhone.isBlank()) {
                telecom.append(msg(bundle, "msgPhone", "Phone:")).append(' ').append(displayPhone);
            }
            if (!displayFax.isBlank()) {
                if (!telecom.isEmpty()) {
                    telecom.append("  ");
                }
                telecom.append(msg(bundle, "msgFax", "Fax:")).append(' ').append(displayFax);
            }
            PdfFonts.addText(letterheadPhrase, telecom.toString(), headingFont);
        }
        leftCell.addElement(letterheadPhrase);
        header.addCell(leftCell);

        // Column 2: Title, date line (12pt regular with 5pt padding), reply instructions (12pt bold)
        PdfPCell rightCell = new PdfPCell();
        rightCell.setBorder(Rectangle.NO_BORDER);
        rightCell.setPadding(4f);

        PdfPTable rightInner = new PdfPTable(1);
        rightInner.setWidthPercentage(100f);

        PdfPCell titleCell = borderlessCell(
                PdfFonts.phrase(msg(bundle, "msgConsReq", "Consultation Request"), boldHeadingFont));
        titleCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightInner.addCell(titleCell);

        ConsultationLetterDto.Request req = letter.request();
        String dateValue = "1".equals(req.patientWillBook())
                ? msg(bundle, "pwb", "Patient Will Book")
                : safe(req.referralDate());
        PdfPCell dateCell = borderlessCell(
                PdfFonts.phrase(msg(bundle, "msgDate", "Date:") + " " + dateValue, headingFont));
        dateCell.setPadding(5f);
        dateCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightInner.addCell(dateCell);

        String replyInstruction = resolveReplyInstruction(req, lh.clinicName(), bundle);
        PdfPCell replyCell = borderlessCell(PdfFonts.phrase(replyInstruction, boldHeadingFont));
        replyCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightInner.addCell(replyCell);

        rightCell.addElement(rightInner);
        header.addCell(rightCell);
        return header;
    }

    private static String resolveReplyInstruction(
            ConsultationLetterDto.Request req, String clinicName, ResourceBundle bundle) {
        if ("1".equals(req.patientWillBook())) {
            return msg(bundle, "msgPleaseReplyPatient", "Please reply to patient");
        }
        if (req.appointmentInstructionsLookup() && !isBlank(req.appointmentInstructionsLabel())) {
            return req.appointmentInstructionsLabel();
        }
        if (req.multisites()) {
            return "Please reply";
        }
        return msg(bundle, "msgPleaseReplyPart1", "Please reply to")
                + " " + safe(clinicName) + " "
                + msg(bundle, "msgPleaseReplyPart2", "by fax or by phone with appointment");
    }

    private static PdfPTable buildDetailsTable(
            ConsultationLetterDto letter,
            ResourceBundle bundle,
            Font bodyFont,
            Font headingFont,
            Font boldHeadingFont,
            Image signatureImage,
            List<FaxRecipient> faxCopyRecipients) {

        PdfPTable details = new PdfPTable(2);
        details.setWidthPercentage(100f);
        details.setSplitLate(false);

        // Top info row: Specialist (left) and Patient (right)
        details.addCell(buildSpecialistCell(letter, bundle, bodyFont, boldHeadingFont, faxCopyRecipients));
        details.addCell(buildPatientCell(letter, bundle, bodyFont, boldHeadingFont));

        // Clinical sections spanning both columns
        ConsultationLetterDto.Clinical clinical = letter.clinical();
        if (!isBlank(clinical.reason())) {
            // Render reason directly without redundant extra "Reason for consultation:" sub-heading.
            PdfPCell reasonCell = borderedSpanCell(PdfFonts.phrase(clinical.reason(), bodyFont));
            details.addCell(reasonCell);
        }
        if (clinical.clinicalInformation() != null && clinical.clinicalInformation().length() > 1) {
            details.addCell(sectionSpanCell(
                    msg(bundle, "msgClinicalInfom", "Pertinent Clinical Information:"),
                    clinical.clinicalInformation(),
                    boldHeadingFont,
                    bodyFont));
        }
        if (clinical.concurrentProblems() != null && !clinical.concurrentProblems().isEmpty()) {
            String title = !isBlank(clinical.concurrentProblemsTitle())
                    ? clinical.concurrentProblemsTitle()
                    : msg(bundle, "msgSigProb", "Significant Concurrent Problems:");
            details.addCell(sectionSpanCell(title, clinical.concurrentProblems(), boldHeadingFont, bodyFont));
        }
        if (clinical.currentMedications() != null && clinical.currentMedications().length() > 1) {
            String title = !isBlank(clinical.currentMedicationsTitle())
                    ? clinical.currentMedicationsTitle()
                    : msg(bundle, "msgCurrMed", "Current Medications:");
            details.addCell(sectionSpanCell(title, clinical.currentMedications(), boldHeadingFont, bodyFont));
        }
        if (clinical.allergies() != null && clinical.allergies().length() > 1) {
            details.addCell(sectionSpanCell(
                    msg(bundle, "msgAllergies", "Allergies:"),
                    clinical.allergies(),
                    boldHeadingFont,
                    bodyFont));
        }

        // Footer row: Left = Referring Practitioner / Family Doctor (MRP), Right = Signature (left-aligned)
        details.addCell(buildFooterPractitionerCell(letter.footer(), bundle, bodyFont));
        details.addCell(buildSignatureCell(bundle, bodyFont, signatureImage));

        return details;
    }

    private static PdfPCell buildSpecialistCell(
            ConsultationLetterDto letter,
            ResourceBundle bundle,
            Font bodyFont,
            Font boldHeadingFont,
            List<FaxRecipient> faxCopyRecipients) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(5f);

        Phrase content = new Phrase();
        ConsultationLetterDto.Request req = letter.request();
        ConsultationLetterDto.Specialist spec = letter.specialist();

        String urgencyText = mapUrgency(req.urgency(), bundle);
        if (!urgencyText.isBlank()) {
            PdfFonts.addText(content, msg(bundle, "msgUrgency", "Urgency") + ": ", boldHeadingFont);
            PdfFonts.addText(content, urgencyText + "\n", bodyFont);
        }
        if (!isBlank(req.serviceName())) {
            PdfFonts.addText(content, msg(bundle, "msgService", "Service:") + " " + req.serviceName() + "\n", bodyFont);
        }
        if (spec != null) {
            if (!isBlank(spec.name())) {
                PdfFonts.addText(content, msg(bundle, "msgConsultant", "Consultant:") + " " + spec.name() + "\n", bodyFont);
            }
            if (!isBlank(spec.phone())) {
                PdfFonts.addText(content, msg(bundle, "msgPhone", "Phone:") + " " + spec.phone() + "\n", bodyFont);
            }
            if (!isBlank(spec.fax())) {
                PdfFonts.addText(content, msg(bundle, "msgFax", "Fax:") + " " + spec.fax() + "\n", bodyFont);
            }
            if (!isBlank(spec.address())) {
                String cleanAddr = normalizeHtmlAddress(spec.address());
                PdfFonts.addText(content, msg(bundle, "msgAddr", "Address:") + " " + cleanAddr + "\n", bodyFont);
            }
        }
        cell.addElement(content);

        if (faxCopyRecipients != null && !faxCopyRecipients.isEmpty()) {
            cell.addElement(PdfFonts.phrase("Fax Copy(s) to:", boldHeadingFont));
            PdfPTable copyTable = new PdfPTable(2);
            copyTable.setWidthPercentage(100f);
            for (FaxRecipient recipient : faxCopyRecipients) {
                String name = safe(recipient.getName());
                String formattedFax = formatFaxContact(recipient.getRawFax() != null ? recipient.getRawFax() : recipient.getFax());
                copyTable.addCell(borderlessCell(PdfFonts.phrase(name, bodyFont)));
                copyTable.addCell(borderlessCell(PdfFonts.phrase(formattedFax, bodyFont)));
            }
            cell.addElement(copyTable);
        }
        return cell;
    }

    private static PdfPCell buildPatientCell(
            ConsultationLetterDto letter,
            ResourceBundle bundle,
            Font bodyFont,
            Font boldHeadingFont) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(5f);

        ConsultationLetterDto.Patient p = letter.patient();
        Phrase content = new Phrase();
        addLabelLine(content, msg(bundle, "msgPat", "Patient:"), p.name(), bodyFont);
        addLabelLine(content, msg(bundle, "msgAddr", "Address:"), p.address(), bodyFont);
        addLabelLine(content, msg(bundle, "msgPhone", "Phone:"), p.phone(), bodyFont);
        addLabelLine(content, msg(bundle, "msgCellPhone", "Cell Phone:"), p.cellPhone(), bodyFont);
        addLabelLine(content, msg(bundle, "msgWPhone", "Work Phone:"), p.workPhone(), bodyFont);
        addLabelLine(content, msg(bundle, "msgEmail", "Email:"), p.email(), bodyFont);
        if (!isBlank(p.dateOfBirth())) {
            PdfFonts.addText(content,
                    msg(bundle, "msgBirth", "Birthdate:") + " " + p.dateOfBirth() + " (y/m/d)\n", bodyFont);
        }
        addLabelLine(content, msg(bundle, "msgSex", "Sex:"), p.sex(), bodyFont);

        String healthCard = formatHealthCard(p.healthCardType(), p.healthNumber(), p.healthCardVersion());
        if (!healthCard.isBlank()) {
            PdfFonts.addText(content, msg(bundle, "msgCard", "Health Card No.:") + " " + healthCard + "\n", bodyFont);
        }

        if (!"1".equals(letter.request().patientWillBook())) {
            addLabelLine(content, msg(bundle, "msgappDate", "Appointment date:"), p.appointmentDate(), bodyFont);
            String formattedTime = formatAppointmentTime(
                    p.appointmentHour(), p.appointmentMinute(), p.appointmentPm());
            if (!formattedTime.isBlank()) {
                PdfFonts.addText(content, msg(bundle, "msgTime", "Time:") + " " + formattedTime + "\n", bodyFont);
            }
        }
        addLabelLine(content, msg(bundle, "msgChart", "Chart No.:"), p.chartNumber(), bodyFont);

        cell.addElement(content);
        return cell;
    }

    private static PdfPCell buildFooterPractitionerCell(
            ConsultationLetterDto.Footer footer, ResourceBundle bundle, Font bodyFont) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(5f);
        Phrase content = new Phrase();
        if (footer.printReferringPractitioner()) {
            String formatted = formatProviderWithBilling(footer.referringPractitioner(), footer.referringNumber());
            PdfFonts.addText(content,
                    msg(bundle, "msgAssociated2", "Referring Practitioner:") + " " + formatted + "\n", bodyFont);
        }
        if (footer.printFamilyDoctor()) {
            String formatted = formatProviderWithBilling(footer.familyDoctor(), footer.familyDoctorNumber());
            PdfFonts.addText(content,
                    msg(bundle, "msgFamilyDoc2", "MRP:") + " " + formatted, bodyFont);
        }
        cell.addElement(content);
        return cell;
    }

    private static PdfPCell buildSignatureCell(
            ResourceBundle bundle, Font bodyFont, Image signatureImage) {
        PdfPCell cell = new PdfPCell();
        cell.setPadding(5f);
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell.addElement(PdfFonts.phrase(msg(bundle, "msgSignature", "Signature:"), bodyFont));
        if (signatureImage != null) {
            signatureImage.setAlignment(Image.LEFT);
            cell.addElement(signatureImage);
        }
        return cell;
    }

    static String formatAppointmentTime(String hour, String minute, String amPm) {
        if (isBlank(hour)) {
            return "";
        }
        String h = hour.trim();
        String m = minute == null ? "" : minute.trim();
        String period = amPm == null ? "" : amPm.trim();
        try {
            int hourVal = Integer.parseInt(h);
            int minVal = m.isEmpty() ? 0 : Integer.parseInt(m);
            if (hourVal >= 1 && hourVal <= 12 && minVal >= 0 && minVal <= 59) {
                String formattedMin = minVal < 10 ? "0" + minVal : Integer.toString(minVal);
                return (hourVal + ":" + formattedMin + (period.isEmpty() ? "" : " " + period)).trim();
            }
        } catch (NumberFormatException ignored) {
            // Fall through to verbatim formatting for out-of-range or legacy values.
        }
        StringBuilder verbatim = new StringBuilder(h);
        if (!m.isEmpty()) {
            verbatim.append(':').append(m);
        }
        if (!period.isEmpty()) {
            verbatim.append(' ').append(period);
        }
        return verbatim.toString().trim();
    }

    static String formatProviderWithBilling(String name, String billingNumber) {
        String cleanName = safe(name).trim();
        String cleanNum = safe(billingNumber).trim();
        if (cleanName.isEmpty() && cleanNum.isEmpty()) {
            return "";
        }
        if (cleanNum.isEmpty()) {
            return cleanName;
        }
        if (cleanName.isEmpty()) {
            return "(" + cleanNum + ")";
        }
        return cleanName + " (" + cleanNum + ")";
    }

    private static String mapUrgency(String urgency, ResourceBundle bundle) {
        if (urgency == null) {
            return "";
        }
        return switch (urgency.trim()) {
            case "1" -> msg(bundle, "msgUrgent", "Urgent");
            case "2" -> msg(bundle, "msgNUrgent", "Non-Urgent");
            case "3" -> msg(bundle, "msgReturn", "Return");
            default -> "";
        };
    }

    private static String formatClinicAddress(ConsultationLetterDto.Letterhead lh) {
        StringBuilder sb = new StringBuilder();
        if (!isBlank(lh.clinicAddress())) {
            sb.append(lh.clinicAddress().trim());
        }
        StringBuilder cityLine = new StringBuilder();
        if (!isBlank(lh.clinicCity())) {
            cityLine.append(lh.clinicCity().trim());
        }
        if (!isBlank(lh.clinicProvince())) {
            if (!cityLine.isEmpty()) {
                cityLine.append(", ");
            }
            cityLine.append(lh.clinicProvince().trim()).append('.');
        }
        if (!isBlank(lh.clinicPostal())) {
            if (!cityLine.isEmpty()) {
                cityLine.append(' ');
            }
            cityLine.append(lh.clinicPostal().trim());
        }
        if (!cityLine.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(cityLine);
        }
        return sb.toString();
    }

    private static String formatHealthCard(String type, String num, String version) {
        StringBuilder sb = new StringBuilder();
        if (!isBlank(type)) {
            sb.append('(').append(type.trim()).append(") ");
        }
        if (!isBlank(num)) {
            sb.append(num.trim());
        }
        if (!isBlank(version)) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(version.trim());
        }
        return sb.toString().trim();
    }

    private static String normalizeHtmlAddress(String address) {
        return address
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replace("&nbsp;", " ");
    }

    private static String formatFaxContact(String rawFax) {
        if (isBlank(rawFax)) {
            return "";
        }
        try {
            var parsed = FaxDestination.storedContact(rawFax);
            return parsed != null ? parsed.toString() : rawFax.trim();
        } catch (RuntimeException ex) {
            return rawFax.trim();
        }
    }

    private static void addLabelLine(Phrase target, String label, String value, Font font) {
        if (!isBlank(value)) {
            PdfFonts.addText(target, label + " " + value + "\n", font);
        }
    }

    private static PdfPCell sectionSpanCell(String heading, String body, Font headingFont, Font bodyFont) {
        Phrase phrase = new Phrase();
        PdfFonts.addText(phrase, heading + "\n", headingFont);
        PdfFonts.addText(phrase, body, bodyFont);
        return borderedSpanCell(phrase);
    }

    private static PdfPCell borderedSpanCell(Phrase phrase) {
        PdfPCell cell = new PdfPCell(phrase);
        cell.setColspan(2);
        cell.setPadding(5f);
        return cell;
    }

    private static PdfPCell wrapTableCell(PdfPTable nested) {
        PdfPCell cell = new PdfPCell(nested);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0f);
        return cell;
    }

    private static PdfPCell borderlessCell(Phrase phrase) {
        PdfPCell cell = new PdfPCell(phrase);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2f);
        return cell;
    }

    private static String msg(ResourceBundle bundle, String key, String fallback) {
        try {
            return bundle.getString(KEY_PREFIX + key);
        } catch (MissingResourceException ex) {
            return fallback;
        }
    }

    private static void closeSafely(Document document, PdfWriter writer, boolean suppressCloseErrors) {
        if (document.isOpen()) {
            try {
                document.close();
            } catch (RuntimeException ex) {
                if (!suppressCloseErrors) {
                    throw ex;
                }
            }
        }
        try {
            writer.close();
        } catch (RuntimeException ex) {
            if (!suppressCloseErrors) {
                LOGGER.warn("Error closing consultation PDF writer ({})", ex.getClass().getName());
            }
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
