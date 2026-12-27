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
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.Address;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.AddressStructured;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.DateFullOrPartial;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.Demographics;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.HealthCard;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PatientRecord;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PersonNameSimple;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PersonNameStandard;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PhoneNumber;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PostalZipCode;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportContent;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportFormat;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.TransactionInformation;
import jakarta.xml.bind.JAXBElement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.XMLGregorianCalendar;

/**
 * Null-safe domain view over an unmarshalled OntarioMD HRM 1.1.2 {@link OmdCds} XML payload.
 *
 * <p>Safely handles optional {@code <HealthCard>}, optional {@code <Address>} ({@code <Formatted>}
 * or {@code <Structured>} with optional {@code <PostalZipCode>}), empty {@code <ReportsReceived>}
 * or {@code <OBRContent>} lists, partial dates ({@link DatatypeConstants#FIELD_UNDEFINED}),
 * 8-digit CNO {@code DeliverToUserID} values (length up to 9), and binary attachments.</p>
 *
 * @since 2026-12-19
 */
public class HRMReport {

    private final OmdCds documentRoot;
    private final String fileLocation;
    private final Demographics demographics;
    private final ReportsReceived firstReport;
    private final int reportCount;
    private final TransactionInformation firstTransaction;

    /**
     * Immutable view of one {@code <OBRContent>} accompanying observation block.
     *
     * @param subClass        String accompanying subclass code
     * @param mnemonic        String accompanying mnemonic
     * @param description     String accompanying description
     * @param observationTime Calendar optional resolved observation timestamp
     */
    public record AccompanyingObservation(
            String subClass,
            String mnemonic,
            String description,
            Calendar observationTime) {
    }

    /**
     * The date of a report as the hospital wrote it.
     *
     * @param start   Calendar the first moment of that date
     * @param partial String the year ({@code "2018"}) or the month ({@code "2018-07"}) when the hospital gave no day,
     *                otherwise {@code null}
     */
    public record StatedDate(Calendar start, String partial) {
    }

    /**
     * Immutable parsed patient address supporting both {@code <Formatted>} and {@code <Structured>}.
     *
     * @param addressLines List of non-blank address lines
     * @param city         String city or {@code ""}
     * @param province     String country subdivision / province code or {@code ""}
     * @param postalCode   String postal or zip code or {@code ""}
     */
    public record ParsedAddress(
            List<String> addressLines,
            String city,
            String province,
            String postalCode) {
    }

    /**
     * Constructs an {@link HRMReport} wrapping an unmarshalled OntarioMD {@link OmdCds} tree.
     *
     * @param documentRoot OmdCds unmarshalled root element
     * @param fileLocation String resolved path to the XML file on disk (optional)
     */
    public HRMReport(OmdCds documentRoot, String fileLocation) {
        this.documentRoot = documentRoot;
        this.fileLocation = fileLocation;
        PatientRecord record = documentRoot == null ? null : documentRoot.getPatientRecord();
        this.demographics = record == null ? null : record.getDemographics();
        List<ReportsReceived> reports = record == null ? null : record.getReportsReceived();
        this.reportCount = reports == null ? 0 : reports.size();
        this.firstReport = reportCount == 0 ? null : reports.get(0);
        List<TransactionInformation> transactions = record == null ? null : record.getTransactionInformation();
        this.firstTransaction = (transactions == null || transactions.isEmpty()) ? null : transactions.get(0);
    }

    /**
     * Returns a defensive copy of the binary attachment bytes when present, or {@code null}.
     *
     * @return byte[] binary report payload or {@code null}
     */
    public byte[] getBinaryContent() {
        ReportContent content = firstReport == null ? null : firstReport.getContent();
        byte[] media = content == null ? null : content.getMedia();
        return media == null ? null : media.clone();
    }

    /**
     * Formats the patient's date of birth as {@code YYYY-MM-DD} when year, month, and day
     * are all defined; returns {@code ""} when absent or partial.
     *
     * @return String formatted {@code YYYY-MM-DD} date of birth, or {@code ""}
     */
    public String getDateOfBirthAsString() {
        DateFullOrPartial dob = demographics == null ? null : demographics.getDateOfBirth();
        XMLGregorianCalendar cal = extractBestCalendar(dob);
        if (cal == null) {
            return "";
        }
        int year = cal.getYear();
        int month = cal.getMonth();
        int day = cal.getDay();
        if (year == DatatypeConstants.FIELD_UNDEFINED
                || month == DatatypeConstants.FIELD_UNDEFINED
                || day == DatatypeConstants.FIELD_UNDEFINED) {
            return "";
        }
        return String.format(Locale.ROOT, "%d-%02d-%02d", year, month, day);
    }

    /**
     * Returns the complete {@code DeliverToUserID} without truncation (supporting both
     * 6-digit CPSO and 8-digit CNO identifiers up to 9 characters).
     *
     * @return String recipient practitioner identifier or {@code null}
     */
    public String getDeliverToUserId() {
        return firstTransaction == null ? null : firstTransaction.getDeliverToUserID();
    }

    /**
     * Returns the report file extension and version string, or {@code null}.
     *
     * @return String file extension (e.g., {@code ".txt"}, {@code ".pdf"}) or {@code null}
     */
    public String getFileExtension() {
        return firstReport == null ? null : firstReport.getFileExtensionAndVersion();
    }

    /**
     * Returns the clinical report class string (e.g., {@code "Diagnostic Imaging Report"}),
     * or {@code null} when absent.
     *
     * @return String first report class value or {@code null}
     */
    public String getFirstReportClass() {
        if (firstReport == null || firstReport.getClazz() == null) {
            return null;
        }
        return firstReport.getClazz().value();
    }

    /**
     * Returns Base64-encoded binary content when {@link #isBinary()} and binary media is
     * non-null, otherwise returns the text content (or {@code null} when absent).
     *
     * @return String report text or Base64-encoded binary content, or {@code null}
     */
    public String getFirstReportTextContent() {
        ReportContent content = firstReport == null ? null : firstReport.getContent();
        if (content == null) {
            return null;
        }
        if (isBinary()) {
            byte[] media = content.getMedia();
            return media != null ? Base64.getEncoder().encodeToString(media) : null;
        }
        return content.getTextContent();
    }

    /**
     * Returns the patient's gender code string or {@code null} when absent.
     *
     * @return String gender code or {@code null}
     */
    public String getGender() {
        if (demographics == null || demographics.getGender() == null) {
            return null;
        }
        return demographics.getGender().value();
    }

    /**
     * Returns the patient's health card number, or {@code ""} when {@code <HealthCard>} is absent.
     *
     * @return String health card number or {@code ""}
     */
    public String getHCN() {
        HealthCard hc = demographics == null ? null : demographics.getHealthCard();
        return hc == null || hc.getNumber() == null ? "" : hc.getNumber();
    }

    /**
     * Returns the patient's health card version code, or {@code ""} when absent.
     *
     * @return String health card version code or {@code ""}
     */
    public String getHCNVersion() {
        HealthCard hc = demographics == null ? null : demographics.getHealthCard();
        return hc == null || hc.getVersion() == null ? "" : hc.getVersion();
    }

    /**
     * Returns the patient's legal first name, or {@code ""} when absent.
     *
     * @return String legal first name or {@code ""}
     */
    public String getLegalFirstName() {
        PersonNameStandard names = demographics == null ? null : demographics.getNames();
        PersonNameStandard.LegalName legal = names == null ? null : names.getLegalName();
        PersonNameStandard.LegalName.FirstName first = legal == null ? null : legal.getFirstName();
        return first == null || first.getPart() == null ? "" : first.getPart().trim();
    }

    /**
     * Returns the patient's legal last name, or {@code ""} when absent.
     *
     * @return String legal last name or {@code ""}
     */
    public String getLegalLastName() {
        PersonNameStandard names = demographics == null ? null : demographics.getNames();
        PersonNameStandard.LegalName legal = names == null ? null : names.getLegalName();
        PersonNameStandard.LegalName.LastName last = legal == null ? null : legal.getLastName();
        return last == null || last.getPart() == null ? "" : last.getPart().trim();
    }

    /**
     * Returns the comma-safely formatted legal name ({@code "<last>, <first>"}, single
     * non-blank part without stray commas, or {@code ""}).
     *
     * @return String formatted legal name
     */
    public String getLegalName() {
        return formatLastCommaFirst(getLegalLastName(), getLegalFirstName());
    }

    /**
     * Returns the {@code MessageUniqueID} from {@code <TransactionInformation>}, or {@code null}.
     *
     * @return String message unique ID or {@code null}
     */
    public String getMessageUniqueId() {
        return firstTransaction == null ? null : firstTransaction.getMessageUniqueID();
    }

    /**
     * Returns the report result status code (e.g. {@code "S"}, {@code "P"}, {@code "C"}, {@code "D"}).
     *
     * @return String result status or {@code null}
     */
    public String getResultStatus() {
        return firstReport == null ? null : firstReport.getResultStatus();
    }

    /**
     * Returns the author physician name formatted cleanly as {@code "<first> <last>"}
     * (or single non-blank part, or {@code ""}).
     *
     * @return String sending author name
     */
    public String getSendingAuthor() {
        PersonNameSimple author = firstReport == null ? null : firstReport.getAuthorPhysician();
        if (author == null) {
            return "";
        }
        String first = safeTrim(author.getFirstName());
        String last = safeTrim(author.getLastName());
        if (first.isEmpty()) {
            return last;
        }
        if (last.isEmpty()) {
            return first;
        }
        return first + " " + last;
    }

    /**
     * Returns the sending facility identifier, or {@code null}.
     *
     * @return String sending facility ID or {@code null}
     */
    public String getSendingFacilityId() {
        return firstReport == null ? null : firstReport.getSendingFacility();
    }

    /**
     * Returns the sending facility report number, or {@code null}.
     *
     * @return String sending facility report number or {@code null}
     */
    public String getSendingFacilityReportNo() {
        return firstReport == null ? null : firstReport.getSendingFacilityReportNumber();
    }

    /**
     * Returns {@code true} when the report carries binary media rather than plain text.
     *
     * @return boolean {@code true} for binary reports
     */
    public boolean isBinary() {
        if (firstReport == null) {
            return false;
        }
        if (firstReport.getFormat() == ReportFormat.BINARY) {
            return true;
        }
        ReportContent content = firstReport.getContent();
        return content != null && content.getMedia() != null && content.getTextContent() == null;
    }

    /**
     * Counts the reports in the message. The HRM schema allows any number, while every accessor of
     * this class reads the first one, so whoever shows the report must say when there are more.
     *
     * @return int number of {@code <ReportsReceived>} elements
     */
    public int getReportCount() {
        return reportCount;
    }

    // --- Internal clean-room accessors for Batch 3b & Batch 7 ---

    public OmdCds getDocumentRoot() {
        return documentRoot;
    }

    public String getFileLocation() {
        return fileLocation;
    }

    public String getFirstReportSubClass() {
        return firstReport == null ? null : firstReport.getSubClass();
    }

    public Calendar getFirstReportEventTime() {
        DateFullOrPartial event = firstReport == null ? null : firstReport.getEventDateTime();
        return toGregorianCalendar(event);
    }

    /**
     * Returns the date of the first report: for imaging and cardio-respiratory reports that of the first dated
     * accompanying observation, for other reports and when no observation is dated that of the event.
     *
     * @return StatedDate the date, or {@code null} when the hospital gave none
     */
    public StatedDate getStatedDate() {
        if (firstReport == null) {
            return null;
        }
        if (HRMReportParser.isImagingOrCardioClass(getFirstReportClass()) && firstReport.getOBRContent() != null) {
            for (ReportsReceived.OBRContent obr : firstReport.getOBRContent()) {
                StatedDate observed = obr == null ? null : statedDate(obr.getObservationDateTime());
                if (observed != null) {
                    return observed;
                }
            }
        }
        return statedDate(firstReport.getEventDateTime());
    }

    private static StatedDate statedDate(DateFullOrPartial dfp) {
        Calendar start = toGregorianCalendar(dfp);
        if (start == null) {
            return null;
        }
        XMLGregorianCalendar written = extractBestCalendar(dfp);
        String partial = null;
        if (written.getMonth() == DatatypeConstants.FIELD_UNDEFINED) {
            partial = String.format(Locale.ROOT, "%04d", written.getYear());
        } else if (written.getDay() == DatatypeConstants.FIELD_UNDEFINED) {
            partial = String.format(Locale.ROOT, "%04d-%02d", written.getYear(), written.getMonth());
        }
        return new StatedDate(start, partial);
    }

    public Calendar getFirstReportReceivedTime() {
        DateFullOrPartial received = firstReport == null ? null : firstReport.getReceivedDateTime();
        return toGregorianCalendar(received);
    }

    public String getRecipientDisplayName() {
        PersonNameSimple provider = firstTransaction == null ? null : firstTransaction.getProvider();
        if (provider == null) {
            return "";
        }
        return formatLastCommaFirst(safeTrim(provider.getLastName()), safeTrim(provider.getFirstName()));
    }

    public List<AccompanyingObservation> getAccompanyingObservations() {
        if (firstReport == null || firstReport.getOBRContent() == null || firstReport.getOBRContent().isEmpty()) {
            return Collections.emptyList();
        }
        List<AccompanyingObservation> observations = new ArrayList<>();
        for (ReportsReceived.OBRContent obr : firstReport.getOBRContent()) {
            if (obr == null) {
                continue;
            }
            observations.add(new AccompanyingObservation(
                    obr.getAccompanyingSubClass(),
                    obr.getAccompanyingMnemonic(),
                    obr.getAccompanyingDescription(),
                    toGregorianCalendar(obr.getObservationDateTime())));
        }
        return Collections.unmodifiableList(observations);
    }

    public ParsedAddress getPrimaryAddress() {
        if (demographics == null || demographics.getAddress() == null || demographics.getAddress().isEmpty()) {
            return new ParsedAddress(List.of(), "", "", "");
        }
        Address addr = demographics.getAddress().get(0);
        if (addr == null) {
            return new ParsedAddress(List.of(), "", "", "");
        }
        if (addr.getStructured() != null) {
            AddressStructured s = addr.getStructured();
            List<String> lines = new ArrayList<>(3);
            addIfNonBlank(lines, s.getLine1());
            addIfNonBlank(lines, s.getLine2());
            addIfNonBlank(lines, s.getLine3());
            PostalZipCode pzc = s.getPostalZipCode();
            String postal = "";
            if (pzc != null) {
                postal = !safeTrim(pzc.getPostalCode()).isEmpty()
                        ? safeTrim(pzc.getPostalCode())
                        : safeTrim(pzc.getZipCode());
            }
            return new ParsedAddress(
                    Collections.unmodifiableList(lines),
                    safeTrim(s.getCity()),
                    safeTrim(s.getCountrySubdivisionCode()),
                    postal);
        }
        String formatted = safeTrim(addr.getFormatted());
        List<String> lines = formatted.isEmpty() ? List.of() : List.of(formatted);
        return new ParsedAddress(lines, "", "", "");
    }

    public String getPrimaryPhoneNumber() {
        if (demographics == null || demographics.getPhoneNumber() == null || demographics.getPhoneNumber().isEmpty()) {
            return "";
        }
        for (PhoneNumber phone : demographics.getPhoneNumber()) {
            String formatted = formatPhoneNumber(phone);
            if (!formatted.isEmpty()) {
                return formatted;
            }
        }
        return "";
    }

    static String formatPhoneNumber(PhoneNumber phone) {
        if (phone == null || phone.getContent() == null || phone.getContent().isEmpty()) {
            return "";
        }
        String direct = "";
        String areaCode = "";
        String exchange = "";
        String number = "";
        String extension = "";
        for (JAXBElement<String> el : phone.getContent()) {
            if (el == null || el.getName() == null || el.getValue() == null) {
                continue;
            }
            String local = el.getName().getLocalPart();
            String val = el.getValue().trim();
            if (val.isEmpty()) {
                continue;
            }
            if ("phoneNumber".equalsIgnoreCase(local)) {
                direct = val;
            } else if ("areaCode".equalsIgnoreCase(local)) {
                areaCode = val;
            } else if ("exchange".equalsIgnoreCase(local)) {
                exchange = val;
            } else if ("number".equalsIgnoreCase(local)) {
                number = val;
            } else if ("extension".equalsIgnoreCase(local)) {
                extension = val;
            }
        }
        if (!direct.isEmpty()) {
            return extension.isEmpty() ? direct : direct + " ext. " + extension;
        }
        StringBuilder sb = new StringBuilder();
        if (!areaCode.isEmpty()) {
            sb.append(areaCode);
        }
        if (!exchange.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append('-');
            }
            sb.append(exchange);
        }
        if (!number.isEmpty()) {
            if (!sb.isEmpty()) {
                sb.append('-');
            }
            sb.append(number);
        }
        if (!extension.isEmpty() && !sb.isEmpty()) {
            sb.append(" ext. ").append(extension);
        }
        return sb.toString();
    }

    static Calendar toGregorianCalendar(DateFullOrPartial dfp) {
        XMLGregorianCalendar cal = extractBestCalendar(dfp);
        if (cal == null) {
            return null;
        }
        if (cal.getYear() == DatatypeConstants.FIELD_UNDEFINED) {
            return null;
        }
        if (cal.getHour() == DatatypeConstants.FIELD_UNDEFINED) {
            // A date is not a moment: an offset beside it must not move it to the day before or after.
            return cal.toGregorianCalendar(TimeZone.getDefault(), Locale.ROOT, null);
        }
        return cal.toGregorianCalendar();
    }

    private static XMLGregorianCalendar extractBestCalendar(DateFullOrPartial dfp) {
        if (dfp == null) {
            return null;
        }
        if (dfp.getDateTime() != null) {
            return dfp.getDateTime();
        }
        if (dfp.getFullDate() != null) {
            return dfp.getFullDate();
        }
        if (dfp.getYearMonth() != null) {
            return dfp.getYearMonth();
        }
        return dfp.getYearOnly();
    }

    static String formatLastCommaFirst(String last, String first) {
        String l = safeTrim(last);
        String f = safeTrim(first);
        if (l.isEmpty()) {
            return f;
        }
        if (f.isEmpty()) {
            return l;
        }
        return l + ", " + f;
    }

    private static void addIfNonBlank(List<String> target, String value) {
        String trimmed = safeTrim(value);
        if (!trimmed.isEmpty()) {
            target.add(trimmed);
        }
    }

    private static String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
