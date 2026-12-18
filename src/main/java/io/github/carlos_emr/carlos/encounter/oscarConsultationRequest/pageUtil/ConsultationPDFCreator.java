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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.phone.PhoneNumber;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.BadElementException;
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
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfWriter;

/**
 * Clean-room OpenPDF facade generating clinical consultation request letters from either an
 * {@link HttpServletRequest} / {@link EctConsultationFaxForm} or a request-free
 * {@link ConsultationLetterDto}.
 *
 * @since 2026-12-18
 */
public class ConsultationPDFCreator extends PdfPageEventHelper {

    public static final class SignatureRenderingException extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        public SignatureRenderingException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public enum Omission {
        SIGNATURE,
        LOGO
    }

    private static final float SIGNATURE_IMAGE_SCALE_PERCENT = 40f;
    private static final float SIGNATURE_IMAGE_MAX_WIDTH = 200f;
    private static final float SIGNATURE_IMAGE_MAX_HEIGHT = 60f;
    private static final float[] SIGNATURE_ROW_WIDTHS = new float[] {1.55f, 1.0f};
    private static final float SIGNATURE_TOP_PADDING = 10f;
    private static final float SIGNATURE_LABEL_BOTTOM_PADDING = 2f;
    private static final float LOGO_MAX_HEIGHT = 50f;
    private static final String RESOURCE_PREFIX =
            "encounter.oscarConsultationRequest.consultationFormPrint.";
    private static final String SIGNATURE_PRINT_ERROR =
            "The consultation request could not be printed because "
                    + "its stored signature could not be verified or rendered.";
    private static final Pattern BR_TAG_PATTERN = Pattern.compile("(?i)<br\\s*/?>");

    private static final Logger logger = MiscUtils.getLogger();

    private final HttpServletRequest request;
    private final OutputStream os;
    private Document document;
    private BaseFont bf;
    private Font font;
    private Font boldFontHeading;
    private Font heading;
    private EctConsultationFormRequestUtil reqFrm;
    private byte[] signatureImageOverride;
    private boolean suppressSignature;
    private CarlosProperties props;
    private ClinicData clinic;
    private ResourceBundle oscarR;
    private EctConsultationFaxForm ectConsultationFaxForm;
    private ConsultationLetterDto letter;
    private final Set<Omission> omissions = EnumSet.noneOf(Omission.class);

    public ConsultationPDFCreator(HttpServletRequest request, OutputStream os) {
        this.request = request;
        this.os = os;
    }

    public ConsultationPDFCreator(EctConsultationFaxForm ectConsultationFaxForm, OutputStream os) {
        this(ectConsultationFaxForm.getRequest(), os);
        this.ectConsultationFaxForm = ectConsultationFaxForm;
    }

    public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os) {
        this.request = null;
        this.os = os;
        this.letter = Objects.requireNonNull(letter);
    }

    public Set<Omission> printLetter() throws DocumentException {
        if (request != null || letter == null) {
            throw new IllegalStateException("printLetter() requires request-free ConsultationLetterDto construction");
        }
        omissions.clear();
        initializeFonts();
        oscarR = ConsultationLabsNotIncluded.bundle(letter.locale());
        renderDocument(null);
        return omissions();
    }

    public Set<Omission> omissions() {
        return Collections.unmodifiableSet(EnumSet.copyOf(omissions));
    }

    public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException {
        omissions.clear();
        props = CarlosProperties.getInstance();
        clinic = new ClinicData();
        Locale locale = request == null || request.getLocale() == null ? Locale.ENGLISH : request.getLocale();
        oscarR = ConsultationLabsNotIncluded.bundle(locale);
        initializeFonts();

        Object overrideAttr = request == null ? null
                : request.getAttribute(ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE);
        signatureImageOverride = overrideAttr instanceof byte[] bytes ? bytes.clone() : null;
        suppressSignature = request != null
                && Boolean.TRUE.equals(request.getAttribute(ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE));

        reqFrm = new EctConsultationFormRequestUtil();
        Object authorizedRequestId = request == null ? null : request.getAttribute("reqId");
        String effectiveReqId = authorizedRequestId != null
                ? authorizedRequestId.toString()
                : (request == null ? null : request.getParameter("reqId"));
        reqFrm.estRequestFromId(loggedInInfo, effectiveReqId);

        if (ConsultationPreviewOverlay.requested(request)) {
            ConsultationPreviewOverlay.apply(
                    reqFrm,
                    request,
                    ConsultationPreviewOverlay.appointmentInstructionLabelResolver(loggedInInfo));
        }

        try {
            letter = requestLetter(loggedInInfo);
            renderDocument(loggedInInfo);
        } catch (SignatureRenderingException e) {
            throw reportSignaturePrintFailure(request, e);
        }
    }

    static DocumentException reportSignaturePrintFailure(
            HttpServletRequest request, SignatureRenderingException e) {
        logger.error("Consultation signature could not be verified or rendered ({})",
                e.getClass().getSimpleName());
        if (request != null) {
            request.setAttribute("errorMessage", SIGNATURE_PRINT_ERROR);
        }
        return new DocumentException(e);
    }

    private void initializeFonts() throws DocumentException {
        try {
            bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        } catch (IOException e) {
            throw new DocumentException(e);
        }
        font = new Font(bf, 10, Font.NORMAL);
        heading = new Font(bf, 12, Font.NORMAL);
        boldFontHeading = new Font(bf, 12, Font.BOLD);
    }

    private void renderDocument(LoggedInInfo loggedInInfo) throws DocumentException {
        document = new Document(PageSize.LETTER, 36f, 36f, 36f, 36f);
        PdfWriter writer = PdfWriter.getInstance(document, os);
        writer.setPageEvent(this);
        document.addCreator("CARLOS EMR");
        document.open();
        try {
            document.add(createConsultationRequest(loggedInInfo));
        } finally {
            if (document.isOpen()) {
                document.close();
            }
        }
    }

    private PdfPTable createConsultationRequest(LoggedInInfo loggedInInfo) {
        PdfPTable main = new PdfPTable(1);
        main.setWidthPercentage(100f);

        addToTable(main, createClinicInfoHeader(), false);
        addToTable(main, createDateLine(Element.ALIGN_RIGHT), false);
        addToTable(main, createConsultationRequestHeader(Element.ALIGN_CENTER), false);
        addToTable(main, createReplyHeader(Element.ALIGN_CENTER), false);

        PdfPTable infoRow = new PdfPTable(2);
        infoRow.setWidthPercentage(100f);
        addToTable(infoRow, createSpecialistTable(), true);
        addToTable(infoRow, createPatientTable(), true);
        addToTable(main, infoRow, false);

        addToTable(main, createConsultDetailTable(), true);
        addSignature(main);
        addToTable(main, createReferringPracAndMRPDetailTable(), false);

        PdfPTable confidentialityFooter = new PdfPTable(1);
        confidentialityFooter.setWidthPercentage(100f);
        PdfPCell footerCell = new PdfPCell(PdfFonts.phrase(getResource("msgFaxFooterMessage"), font));
        footerCell.setBorder(Rectangle.TOP);
        footerCell.setPaddingTop(6f);
        confidentialityFooter.addCell(footerCell);
        addToTable(main, confidentialityFooter, false);

        return main;
    }

    private ConsultationLetterDto requestLetter(LoggedInInfo loggedInInfo) {
        Locale locale = request == null || request.getLocale() == null ? Locale.ENGLISH : request.getLocale();
        return ConsultationLetterAssembler.assembleFromRequest(
                reqFrm, clinic, props, locale, suppressSignature, signatureImageOverride);
    }

    private String resolveLetterheadName() {
        return ConsultationLetterAssembler.resolveLetterheadName(reqFrm, clinic);
    }

    private PdfPCell addTable(PdfPTable main, PdfPTable add) {
        return addToTable(main, add, false);
    }

    private PdfPCell addToTable(PdfPTable main, PdfPTable add, boolean border) {
        PdfPCell cell = new PdfPCell(add);
        cell.setBorder(border ? Rectangle.BOX : Rectangle.NO_BORDER);
        cell.setPadding(border ? 4f : 2f);
        main.addCell(cell);
        return cell;
    }

    private PdfPCell addToTable(PdfPTable main, PdfPTable add, int[] borderarray, int[] paddingarray) {
        PdfPCell cell = new PdfPCell(add);
        cell.setBorder(Rectangle.NO_BORDER);
        if (borderarray != null && borderarray.length >= 4) {
            cell.setBorderWidthTop(borderarray[0]);
            cell.setBorderWidthBottom(borderarray[1]);
            cell.setBorderWidthLeft(borderarray[2]);
            cell.setBorderWidthRight(borderarray[3]);
        }
        if (paddingarray != null && paddingarray.length >= 4) {
            cell.setPaddingTop(paddingarray[0]);
            cell.setPaddingBottom(paddingarray[1]);
            cell.setPaddingLeft(paddingarray[2]);
            cell.setPaddingRight(paddingarray[3]);
        }
        main.addCell(cell);
        return cell;
    }

    protected PdfPTable createDateLine(Integer alignment) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        ConsultationLetterDto.Request req = letter.request();
        String dateValue = "1".equals(req.patientWillBook())
                ? getResource("pwb")
                : nullToEmpty(req.referralDate());
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(getResource("msgDate") + " " + dateValue, font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(alignment == null ? Element.ALIGN_RIGHT : alignment);
        table.addCell(cell);
        return table;
    }

    protected PdfPTable createConsultationRequestHeader(Integer alignment) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(getResource("consultationRequestHeader"), boldFontHeading));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(alignment == null ? Element.ALIGN_CENTER : alignment);
        cell.setPaddingTop(4f);
        cell.setPaddingBottom(4f);
        table.addCell(cell);
        return table;
    }

    @Deprecated
    private PdfPTable createLogoHeader() {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        ConsultationLetterDto.Images images = letter.images();
        if (!images.logoRequested()) {
            return table;
        }
        float maxWidth = PageSize.LETTER.getWidth() * 0.5f;
        byte[] suppliedLogo = images.logo();
        if (suppliedLogo != null) {
            if (!addImage(table, suppliedLogo, maxWidth, LOGO_MAX_HEIGHT)) {
                omissions.add(Omission.LOGO);
            }
            return table;
        }
        File logoFile = images.logoFile();
        if (logoFile != null) {
            try {
                byte[] fileBytes = Files.readAllBytes(logoFile.toPath());
                if (!addImage(table, fileBytes, maxWidth, LOGO_MAX_HEIGHT)) {
                    omissions.add(Omission.LOGO);
                }
            } catch (IOException e) {
                logger.error("Failed to read consultation letterhead logo ({})", e.getClass().getSimpleName());
                omissions.add(Omission.LOGO);
            }
        }
        return table;
    }

    private static boolean addImage(PdfPTable pdfPTable, byte[] bytes, float width, float height) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try {
            Image image = Image.getInstance(bytes);
            image.scaleToFit(width, height);
            PdfPCell cell = new PdfPCell(image);
            cell.setBorder(Rectangle.NO_BORDER);
            pdfPTable.addCell(cell);
            return true;
        } catch (IOException | RuntimeException e) {
            logger.error("Unable to render embedded consultation image ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    protected void addImage(PdfPTable pdfPTable, String filename, float width, float height) {
        if (filename == null || filename.isBlank()) {
            return;
        }
        try {
            byte[] bytes = Files.readAllBytes(new File(filename).toPath());
            addImage(pdfPTable, bytes, width, height);
        } catch (IOException e) {
            logger.error("Unable to read image file ({})", e.getClass().getSimpleName());
        }
    }

    protected PdfPTable createReplyHeader(Integer alignment) {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);
        ConsultationLetterDto.Request req = letter.request();
        String replyText;
        if ("1".equals(req.patientWillBook())) {
            replyText = getResource("msgPleaseReplyPatient");
        } else if (req.appointmentInstructionsLookup()) {
            replyText = nullToEmpty(req.appointmentInstructionsLabel());
        } else if (req.multisites()) {
            replyText = "Please reply";
        } else {
            String clinicName = nullToEmpty(letter.letterhead().clinicName());
            replyText = getResource("msgPleaseReplyPart1") + " " + clinicName + " "
                    + getResource("msgPleaseReplyPart2");
        }
        PdfPCell cell = new PdfPCell(PdfFonts.phrase(replyText, heading));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setHorizontalAlignment(alignment == null ? Element.ALIGN_CENTER : alignment);
        cell.setPaddingBottom(6f);
        table.addCell(cell);
        return table;
    }

    private PdfPTable createClinicInfoHeader() {
        ConsultationLetterDto.Letterhead lh = letter.letterhead();
        PdfPTable infoTable = new PdfPTable(1);
        infoTable.setWidthPercentage(100f);

        String displayName = !isBlank(lh.name()) ? lh.name() : nullToEmpty(lh.clinicName());
        PdfPCell nameCell = new PdfPCell(PdfFonts.phrase(displayName, boldFontHeading));
        nameCell.setBorder(Rectangle.NO_BORDER);
        infoTable.addCell(nameCell);

        String addressText;
        if (!isBlank(lh.address())) {
            addressText = divy(lh.address());
        } else {
            StringBuilder sb = new StringBuilder();
            if (!isBlank(lh.clinicAddress())) {
                sb.append(lh.clinicAddress().trim());
            }
            String city = nullToEmpty(lh.clinicCity()).trim();
            String province = nullToEmpty(lh.clinicProvince()).trim();
            String postal = nullToEmpty(lh.clinicPostal()).trim();
            StringBuilder cityLine = new StringBuilder();
            if (!city.isEmpty()) {
                cityLine.append(city);
            }
            if (!province.isEmpty()) {
                if (cityLine.length() > 0) {
                    cityLine.append(", ");
                }
                cityLine.append(province).append(".");
            }
            if (!postal.isEmpty()) {
                if (cityLine.length() > 0) {
                    cityLine.append(" ");
                }
                cityLine.append(postal);
            }
            if (cityLine.length() > 0) {
                if (sb.length() > 0) {
                    sb.append("\n");
                }
                sb.append(cityLine);
            }
            addressText = sb.toString();
        }
        if (!addressText.isEmpty()) {
            PdfPCell addrCell = new PdfPCell(PdfFonts.phrase(addressText, font));
            addrCell.setBorder(Rectangle.NO_BORDER);
            infoTable.addCell(addrCell);
        }

        String phoneText = !isBlank(lh.phone()) ? lh.phone() : nullToEmpty(lh.clinicPhone());
        String faxText = !isBlank(lh.fax()) ? lh.fax() : nullToEmpty(lh.clinicFax());
        StringBuilder contactLine = new StringBuilder();
        if (!phoneText.isBlank()) {
            contactLine.append(getResource("msgPhone")).append(" ").append(phoneText.trim());
        }
        if (!faxText.isBlank()) {
            if (contactLine.length() > 0) {
                contactLine.append("   ");
            }
            contactLine.append(getResource("msgFax")).append(" ").append(faxText.trim());
        }
        if (contactLine.length() > 0) {
            PdfPCell contactCell = new PdfPCell(PdfFonts.phrase(contactLine.toString(), font));
            contactCell.setBorder(Rectangle.NO_BORDER);
            infoTable.addCell(contactCell);
        }

        if (letter.images().logoRequested()) {
            PdfPTable logoTable = createLogoHeader();
            if (logoTable.size() > 0) {
                PdfPTable wrapper = new PdfPTable(2);
                wrapper.setWidthPercentage(100f);
                addToTable(wrapper, logoTable, false);
                addToTable(wrapper, infoTable, false);
                return wrapper;
            }
        }
        return infoTable;
    }

    private PdfPTable createSpecialistTable() {
        PdfPTable table = new PdfPTable(new float[] {1f, 2f});
        table.setWidthPercentage(100f);

        ConsultationLetterDto.Specialist sp = letter.specialist();
        ConsultationLetterDto.Request req = letter.request();

        addLabeledRow(table, getResource("msgConsultant"), sp == null ? "" : nullToEmpty(sp.name()));
        addLabeledRow(table, getResource("msgUrgency"), resolveUrgencyLabel(req.urgency()));
        addLabeledRow(table, getResource("msgService"), nullToEmpty(req.serviceName()));
        addLabeledRow(table, getResource("msgPhone"), sp == null ? "" : nullToEmpty(sp.phone()));
        addLabeledRow(table, getResource("msgFax"), sp == null ? "" : nullToEmpty(sp.fax()));
        addLabeledRow(table, getResource("msgAddr"), sp == null ? "" : divy(sp.address()));

        if (ectConsultationFaxForm != null) {
            Set<FaxRecipient> copies = ectConsultationFaxForm.getCopiedTo();
            if (copies != null && !copies.isEmpty()) {
                boolean first = true;
                for (FaxRecipient copy : copies) {
                    if (copy == null) {
                        continue;
                    }
                    PhoneNumber contact = FaxDestination.storedContact(copy.getRawFax());
                    String formattedFax = contact == null ? nullToEmpty(copy.getRawFax()) : contact.toString();
                    String copyText = (nullToEmpty(copy.getName()) + " " + formattedFax).trim();
                    addLabeledRow(table, first ? "Fax Copy(s) to:" : "", copyText);
                    first = false;
                }
            }
        }
        return table;
    }

    private PdfPTable createPatientTable() {
        PdfPTable table = new PdfPTable(new float[] {1.1f, 2f});
        table.setWidthPercentage(100f);

        ConsultationLetterDto.Patient pt = letter.patient();
        addLabeledRow(table, getResource("msgPat"), nullToEmpty(pt.name()));
        addLabeledRow(table, getResource("msgAddr"), divy(pt.address()));
        addLabeledRow(table, getResource("msgPhone"), nullToEmpty(pt.phone()));
        if (!isBlank(pt.cellPhone())) {
            addLabeledRow(table, getResource("msgCellPhone"), pt.cellPhone());
        }
        if (!isBlank(pt.workPhone())) {
            addLabeledRow(table, getResource("msgWPhone"), pt.workPhone());
        }
        if (!isBlank(pt.email())) {
            addLabeledRow(table, getResource("msgEmail"), pt.email());
        }
        addLabeledRow(table, getResource("msgBirth"), nullToEmpty(pt.dateOfBirth()) + " (y/m/d)");
        addLabeledRow(table, getResource("msgSex"), nullToEmpty(pt.sex()));

        StringBuilder healthCard = new StringBuilder();
        if (!isBlank(pt.healthCardType())) {
            healthCard.append("(").append(pt.healthCardType().trim()).append(") ");
        }
        healthCard.append(nullToEmpty(pt.healthNumber()));
        if (!isBlank(pt.healthCardVersion())) {
            healthCard.append(" ").append(pt.healthCardVersion().trim());
        }
        addLabeledRow(table, getResource("msgCard"), healthCard.toString().trim());
        addLabeledRow(table, getResource("msgChart"), nullToEmpty(pt.chartNumber()));

        if (!"1".equals(letter.request().patientWillBook())) {
            addLabeledRow(table, getResource("msgappDate"), nullToEmpty(pt.appointmentDate()));
            addLabeledRow(table, getResource("msgTime"),
                    formatAppointmentTime(pt.appointmentHour(), pt.appointmentMinute(), pt.appointmentPm()));
        }
        return table;
    }

    private PdfPTable createConsultDetailTable() {
        PdfPTable table = new PdfPTable(1);
        table.setWidthPercentage(100f);

        ConsultationLetterDto.Clinical clinical = letter.clinical();
        addClinicalSection(table, getResource("msgReason"), nullToEmpty(clinical.reason()));

        if (getlen(clinical.clinicalInformation()) > 1) {
            addClinicalSection(table, getResource("msgClinicalInfom"), clinical.clinicalInformation());
        }
        if (getlen(clinical.concurrentProblems()) > 0) {
            String title = isBlank(clinical.concurrentProblemsTitle())
                    ? getResource("msgSigProb")
                    : clinical.concurrentProblemsTitle();
            addClinicalSection(table, title, clinical.concurrentProblems());
        }
        if (getlen(clinical.currentMedications()) > 1) {
            String title = isBlank(clinical.currentMedicationsTitle())
                    ? getResource("msgCurrMed")
                    : clinical.currentMedicationsTitle();
            addClinicalSection(table, title, clinical.currentMedications());
        }
        if (getlen(clinical.allergies()) > 1) {
            addClinicalSection(table, getResource("msgAllergies"), clinical.allergies());
        }
        return table;
    }

    private void addClinicalSection(PdfPTable table, String headerText, String bodyText) {
        PdfPCell headerCell = setInfoCell(new PdfPCell(), headerText, boldFontHeading);
        headerCell.setPaddingTop(6f);
        table.addCell(headerCell);

        PdfPCell bodyCell = setDataCell(new PdfPCell(), divy(bodyText));
        bodyCell.setPaddingBottom(4f);
        table.addCell(bodyCell);
    }

    private void addSignature(PdfPTable pdfPTable) {
        ConsultationLetterDto.Images images = letter.images();
        if (!images.signatureRequested()) {
            return;
        }
        byte[] sigBytes = images.signature();
        if (sigBytes == null || sigBytes.length == 0) {
            if (request != null) {
                throw new SignatureRenderingException("Signature image bytes are missing", null);
            }
            omissions.add(Omission.SIGNATURE);
            return;
        }
        try {
            Image scaled = createScaledSignatureImage(sigBytes);
            PdfPTable sigTable = createRightAlignedSignatureTable(
                    getResource("msgSignature"), scaled, font);
            addToTable(pdfPTable, sigTable, false);
        } catch (IOException | RuntimeException e) {
            if (request != null) {
                throw new SignatureRenderingException("Unable to decode consultation signature image", e);
            }
            logger.warn("Unable to render consultation signature in request-free letter ({})",
                    e.getClass().getSimpleName());
            omissions.add(Omission.SIGNATURE);
        }
    }

    static Image createScaledSignatureImage(byte[] signatureImage) throws BadElementException, IOException {
        Image image = Image.getInstance(signatureImage);
        float widthPercent = scalePercentToFit(image.getPlainWidth(), SIGNATURE_IMAGE_MAX_WIDTH);
        float heightPercent = scalePercentToFit(image.getPlainHeight(), SIGNATURE_IMAGE_MAX_HEIGHT);
        float scale = Math.min(SIGNATURE_IMAGE_SCALE_PERCENT, Math.min(widthPercent, heightPercent));
        image.scalePercent(scale);
        return image;
    }

    private static float scalePercentToFit(float sourceSize, float maxSize) {
        if (sourceSize <= 0f) {
            return SIGNATURE_IMAGE_SCALE_PERCENT;
        }
        return maxSize * 100f / sourceSize;
    }

    private static PdfPTable createRightAlignedSignatureTable(
            String signatureLabel, Image image, Font signatureFont) {
        PdfPTable row = new PdfPTable(SIGNATURE_ROW_WIDTHS);
        row.setWidthPercentage(100f);
        row.addCell(createSignatureSpacerCell());

        PdfPTable rightBox = new PdfPTable(1);
        rightBox.setWidthPercentage(100f);

        PdfPCell labelCell = new PdfPCell(PdfFonts.phrase(signatureLabel, signatureFont));
        labelCell.setBorder(Rectangle.NO_BORDER);
        labelCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        labelCell.setPaddingTop(SIGNATURE_TOP_PADDING);
        labelCell.setPaddingBottom(SIGNATURE_LABEL_BOTTOM_PADDING);
        rightBox.addCell(labelCell);

        PdfPCell imgCell = new PdfPCell(image);
        imgCell.setBorder(Rectangle.NO_BORDER);
        imgCell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        rightBox.addCell(imgCell);

        PdfPCell container = new PdfPCell(rightBox);
        container.setBorder(Rectangle.NO_BORDER);
        row.addCell(container);
        return row;
    }

    private static PdfPCell createSignatureSpacerCell() {
        PdfPCell spacer = new PdfPCell(new Phrase(""));
        spacer.setBorder(Rectangle.NO_BORDER);
        return spacer;
    }

    @SuppressWarnings("java:S1168")
    static byte[] resolveSignatureBytes(
            byte[] signatureImageOverride,
            String signatureImageId,
            String expectedDemographicNo,
            DigitalSignatureManager mgr) {
        if (signatureImageOverride != null && signatureImageOverride.length > 0) {
            return signatureImageOverride.clone();
        }
        if (signatureImageId == null || signatureImageId.isBlank()) {
            return null;
        }
        int parsedSignatureId;
        try {
            parsedSignatureId = Integer.parseInt(signatureImageId.trim());
        } catch (NumberFormatException e) {
            throw new SignatureRenderingException("Non-numeric consultation signature ID", e);
        }
        int expectedDemoId;
        try {
            if (expectedDemographicNo == null || expectedDemographicNo.isBlank()) {
                throw new SignatureRenderingException("Missing consultation patient demographic ID", null);
            }
            expectedDemoId = Integer.parseInt(expectedDemographicNo.trim());
        } catch (NumberFormatException e) {
            throw new SignatureRenderingException("Invalid consultation patient demographic ID", e);
        }
        if (mgr == null) {
            throw new SignatureRenderingException("DigitalSignatureManager is unavailable", null);
        }
        DigitalSignature metadata;
        try {
            metadata = mgr.getDigitalSignatureMetadata(parsedSignatureId);
        } catch (RuntimeException e) {
            throw new SignatureRenderingException("Failed loading consultation signature metadata", e);
        }
        if (metadata == null
                || metadata.getModuleType() != ModuleType.CONSULTATION
                || metadata.getDemographicId() == null
                || metadata.getDemographicId().intValue() != expectedDemoId) {
            throw new SignatureRenderingException("Consultation signature failed ownership verification", null);
        }
        DigitalSignature full;
        try {
            full = mgr.getDigitalSignature(parsedSignatureId);
        } catch (RuntimeException e) {
            throw new SignatureRenderingException("Failed loading consultation signature image", e);
        }
        if (full == null || full.getSignatureImage() == null || full.getSignatureImage().length == 0) {
            throw new SignatureRenderingException("Consultation signature image is empty", null);
        }
        return full.getSignatureImage();
    }

    static String formatAppointmentTime(
            String appointmentHour, String appointmentMinute, String appointmentPm) {
        if (appointmentHour == null || appointmentHour.isBlank()) {
            return "";
        }
        String rawHour = appointmentHour.trim();
        String rawMin = appointmentMinute == null ? "" : appointmentMinute.trim();
        String rawPm = appointmentPm == null ? "" : appointmentPm.trim();

        Integer parsedHour = numberInRange(rawHour, 1, 12);
        Integer parsedMin = rawMin.isEmpty() ? null : numberInRange(rawMin, 0, 59);

        StringBuilder result = new StringBuilder();
        if (parsedHour != null && parsedMin != null) {
            result.append(parsedHour).append(':').append(String.format(Locale.ROOT, "%02d", parsedMin));
        } else if (parsedHour != null && rawMin.isEmpty()) {
            result.append(parsedHour);
        } else {
            result.append(rawHour);
            if (!rawMin.isEmpty()) {
                result.append(':').append(rawMin);
            }
        }
        if (!rawPm.isEmpty()) {
            result.append(' ').append(rawPm);
        }
        return result.toString();
    }

    private static Integer numberInRange(String value, int min, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return (parsed >= min && parsed <= max) ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static boolean shouldRenderSignature(
            boolean suppressSignature, byte[] signatureImageOverride, String signatureImageId) {
        if (suppressSignature) {
            return false;
        }
        if (signatureImageOverride != null && signatureImageOverride.length > 0) {
            return true;
        }
        return signatureImageId != null && !signatureImageId.isBlank();
    }

    private PdfPTable createReferringPracAndMRPDetailTable() {
        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100f);
        ConsultationLetterDto.Footer footer = letter.footer();

        if (footer.printReferringPractitioner()) {
            String data = formatProviderWithBilling(
                    footer.referringPractitioner(), footer.referringNumber());
            table.addCell(setFooterCell(new PdfPCell(), getResource("msgAssociated2"), data));
        } else {
            table.addCell(createSignatureSpacerCell());
        }

        if (footer.printFamilyDoctor()) {
            String data = formatProviderWithBilling(
                    footer.familyDoctor(), footer.familyDoctorNumber());
            table.addCell(setFooterCell(new PdfPCell(), getResource("msgFamilyDoc2"), data));
        } else {
            table.addCell(createSignatureSpacerCell());
        }
        return table;
    }

    private static String formatProviderWithBilling(String name, String billingNumber) {
        String cleanName = nullToEmpty(name).trim();
        String cleanBilling = nullToEmpty(billingNumber).trim();
        if (cleanBilling.isEmpty()) {
            return cleanName;
        }
        return cleanName + " (" + cleanBilling + ")";
    }

    private void addLabeledRow(PdfPTable table, String label, String value) {
        table.addCell(setInfoCell(new PdfPCell(), label));
        table.addCell(setDataCell(new PdfPCell(), value));
    }

    private String resolveUrgencyLabel(String urgencyCode) {
        if (urgencyCode == null) {
            return "";
        }
        return switch (urgencyCode.trim()) {
            case "1" -> getResource("msgUrgent");
            case "2" -> getResource("msgNUrgent");
            case "3" -> getResource("msgReturn");
            default -> "";
        };
    }

    private PdfPCell setDataCell(PdfPCell cell, String phrase) {
        cell.setPhrase(PdfFonts.phrase(nullToEmpty(phrase), font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2f);
        return cell;
    }

    private PdfPCell setInfoCell(PdfPCell cell, String phrase) {
        return setInfoCell(cell, phrase, font);
    }

    private PdfPCell setInfoCell(PdfPCell cell, String phrase, Font labelFont) {
        cell.setPhrase(PdfFonts.phrase(nullToEmpty(phrase), labelFont));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(2f);
        return cell;
    }

    private PdfPCell setFooterCell(PdfPCell cell, String info, String data) {
        Phrase combined = new Phrase("", font);
        PdfFonts.addText(combined, nullToEmpty(info) + " ", font);
        PdfFonts.addText(combined, nullToEmpty(data), font);
        cell.setPhrase(combined);
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(3f);
        return cell;
    }

    private String getResource(String key) {
        if (oscarR == null) {
            Locale locale = letter != null ? letter.locale()
                    : (request != null && request.getLocale() != null ? request.getLocale() : Locale.ENGLISH);
            oscarR = ConsultationLabsNotIncluded.bundle(locale);
        }
        String fullKey = RESOURCE_PREFIX + key;
        return oscarR.containsKey(fullKey) ? oscarR.getString(fullKey) : key;
    }

    private int getlen(String str) {
        return str == null ? 0 : str.length();
    }

    private String divy(String str) {
        if (str == null) {
            return "";
        }
        String replaced = BR_TAG_PATTERN.matcher(str).replaceAll("\n");
        return replaced.replace("&nbsp;", " ");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
