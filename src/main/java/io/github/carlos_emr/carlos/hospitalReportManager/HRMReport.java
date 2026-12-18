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
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.util.ArrayList;
import java.util.Base64;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.XMLGregorianCalendar;

import jakarta.xml.bind.JAXBElement;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.Address;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.AddressStructured;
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

/**
 * Null-safe domain wrapper over a validated OntarioMD HRM {@link OmdCds} XML payload.
 *
 * <p>Safely guards every optional XSD v1.1.2 element ({@code <HealthCard>}, {@code <Address>}
 * choice, {@code <PostalZipCode>}, {@code <ReportsReceived>}, {@code <OBRContent>}, partial
 * {@code <DateOfBirth>} with {@link DatatypeConstants#FIELD_UNDEFINED}, and structured
 * {@code <PhoneNumber>}) and preserves full 8-digit CNO {@code DeliverToUserID} values.</p>
 *
 * @since 2026-12-18
 */
public class HRMReport {

    private final OmdCds hrmReport;
    private String fileLocation;
    private final String fileData;
    private Integer hrmDocumentId;
    private Integer hrmParentDocumentId;

    public HRMReport(OmdCds hrmReport) {
        this(hrmReport, null, null);
    }

    public HRMReport(OmdCds root, String hrmReportFileLocation, String fileData) {
        this.hrmReport = root;
        this.fileLocation = hrmReportFileLocation;
        this.fileData = fileData;
    }

    public OmdCds getDocumentRoot() {
        return hrmReport;
    }

    public String getFileLocation() {
        return fileLocation;
    }

    public void setFileLocation(String fileLocation) {
        this.fileLocation = fileLocation;
    }

    public String getFileData() {
        return fileData;
    }

    public Integer getHrmDocumentId() {
        return hrmDocumentId;
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        this.hrmDocumentId = hrmDocumentId;
    }

    public Integer getHrmParentDocumentId() {
        return hrmParentDocumentId;
    }

    public void setHrmParentDocumentId(Integer hrmParentDocumentId) {
        this.hrmParentDocumentId = hrmParentDocumentId;
    }

    public String getLegalFirstName() {
        Demographics demo = demographics();
        if (demo == null || demo.getNames() == null || demo.getNames().getLegalName() == null) {
            return "";
        }
        PersonNameStandard.LegalName.FirstName fn = demo.getNames().getLegalName().getFirstName();
        return fn == null || fn.getPart() == null ? "" : fn.getPart();
    }

    public String getLegalLastName() {
        Demographics demo = demographics();
        if (demo == null || demo.getNames() == null || demo.getNames().getLegalName() == null) {
            return "";
        }
        PersonNameStandard.LegalName.LastName ln = demo.getNames().getLegalName().getLastName();
        return ln == null || ln.getPart() == null ? "" : ln.getPart();
    }

    public String getLegalName() {
        return formatLastCommaFirst(getLegalLastName(), getLegalFirstName());
    }

    public List<Integer> getDateOfBirth() {
        Demographics demo = demographics();
        if (demo == null) {
            return Collections.emptyList();
        }
        XMLGregorianCalendar cal = HrmReportDateFormatter.extractXmlCalendar(demo.getDateOfBirth());
        if (cal == null) {
            return Collections.emptyList();
        }
        int year = cal.getYear();
        int month = cal.getMonth();
        int day = cal.getDay();
        if (year == DatatypeConstants.FIELD_UNDEFINED
                || month == DatatypeConstants.FIELD_UNDEFINED
                || day == DatatypeConstants.FIELD_UNDEFINED) {
            return Collections.emptyList();
        }
        return List.of(year, month, day);
    }

    public String getDateOfBirthAsString() {
        Demographics demo = demographics();
        return demo == null ? "" : HrmReportDateFormatter.formatIsoFullDate(demo.getDateOfBirth());
    }

    public String getHCN() {
        HealthCard hc = healthCard();
        return hc == null || hc.getNumber() == null ? "" : hc.getNumber();
    }

    public String getHCNVersion() {
        HealthCard hc = healthCard();
        return hc == null || hc.getVersion() == null ? "" : hc.getVersion();
    }

    public String getHCNProvinceCode() {
        HealthCard hc = healthCard();
        return hc == null || hc.getProvinceCode() == null ? "" : hc.getProvinceCode();
    }

    public Calendar getHCNExpiryDate() {
        HealthCard hc = healthCard();
        return hc == null ? null : HrmReportDateFormatter.toGregorianOrNull(hc.getExpirydate());
    }

    public String getGender() {
        Demographics demo = demographics();
        return demo == null || demo.getGender() == null ? "" : safe(demo.getGender().value());
    }

    public String getUniqueVendorIdSequence() {
        Demographics demo = demographics();
        return demo == null ? "" : safe(demo.getUniqueVendorIdSequence());
    }

    public String getAddressLine1() {
        Address addr = firstAddress();
        if (addr == null) {
            return "";
        }
        AddressStructured structured = addr.getStructured();
        if (structured == null) {
            return safe(addr.getFormatted());
        }
        return safe(structured.getLine1());
    }

    public String getAddressLine2() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : safe(structured.getLine2());
    }

    public String getAddressCity() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : safe(structured.getCity());
    }

    public String getCountrySubDivisionCode() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : safe(structured.getCountrySubdivisionCode());
    }

    public String getPostalCode() {
        AddressStructured structured = firstStructuredAddress();
        PostalZipCode pzc = structured == null ? null : structured.getPostalZipCode();
        return pzc == null ? "" : safe(pzc.getPostalCode());
    }

    public String getZipCode() {
        AddressStructured structured = firstStructuredAddress();
        PostalZipCode pzc = structured == null ? null : structured.getPostalZipCode();
        return pzc == null ? "" : safe(pzc.getZipCode());
    }

    public String getPhoneNumber() {
        Demographics demo = demographics();
        if (demo == null || demo.getPhoneNumber() == null || demo.getPhoneNumber().isEmpty()) {
            return "";
        }
        PhoneNumber phone = demo.getPhoneNumber().get(0);
        if (phone == null || phone.getContent() == null || phone.getContent().isEmpty()) {
            return "";
        }
        String unstructured = null;
        String areaCode = null;
        String exchange = null;
        String number = null;
        String extension = null;
        for (JAXBElement<String> el : phone.getContent()) {
            if (el == null || el.getValue() == null || el.getValue().isBlank()) {
                continue;
            }
            String localName = el.getName() == null ? "" : el.getName().getLocalPart();
            String val = el.getValue().trim();
            switch (localName) {
                case "phoneNumber" -> unstructured = val;
                case "areaCode" -> areaCode = val;
                case "exchange" -> exchange = val;
                case "number" -> number = val;
                case "extension" -> extension = val;
                default -> {
                    if (unstructured == null) {
                        unstructured = val;
                    }
                }
            }
        }
        if (unstructured != null) {
            return unstructured;
        }
        StringBuilder sb = new StringBuilder();
        appendPhonePart(sb, areaCode, "-");
        appendPhonePart(sb, exchange, "-");
        appendPhonePart(sb, number, "-");
        if (extension != null) {
            if (!sb.isEmpty()) {
                sb.append(" x");
            }
            sb.append(extension);
        }
        return sb.toString();
    }

    public String getEnrollmentStatus() {
        Demographics demo = demographics();
        return demo == null ? "" : safe(demo.getEnrollmentStatus());
    }

    public String getPersonStatus() {
        Demographics demo = demographics();
        return demo == null || demo.getPersonStatusCode() == null
                ? "" : safe(demo.getPersonStatusCode().value());
    }

    public String getFirstReportClass() {
        ReportsReceived report = firstReport();
        return report == null || report.getClazz() == null ? "" : safe(report.getClazz().value());
    }

    public String getFirstReportSubClass() {
        ReportsReceived report = firstReport();
        return report == null ? null : report.getSubClass();
    }

    public Calendar getFirstReportEventTime() {
        ReportsReceived report = firstReport();
        return report == null ? null : HrmReportDateFormatter.toCalendar(report.getEventDateTime());
    }

    public String getMediaType() {
        ReportsReceived report = firstReport();
        return report == null || report.getMedia() == null ? "" : safe(report.getMedia().value());
    }

    public boolean isBinary() {
        ReportsReceived report = firstReport();
        return report != null && report.getFormat() == ReportFormat.BINARY;
    }

    public String getFileExtension() {
        ReportsReceived report = firstReport();
        return report == null ? "" : safe(report.getFileExtensionAndVersion());
    }

    public byte[] getBinaryContent() {
        ReportsReceived report = firstReport();
        ReportContent content = report == null ? null : report.getContent();
        return content == null ? null : content.getMedia();
    }

    public String getFirstReportTextContent() {
        ReportsReceived report = firstReport();
        ReportContent content = report == null ? null : report.getContent();
        if (content == null) {
            return null;
        }
        if (isBinary()) {
            byte[] binary = content.getMedia();
            return binary == null ? null : Base64.getEncoder().encodeToString(binary);
        }
        return content.getTextContent();
    }

    public String getSendingAuthor() {
        ReportsReceived report = firstReport();
        PersonNameSimple author = report == null ? null : report.getAuthorPhysician();
        if (author == null) {
            return "";
        }
        String first = safe(author.getFirstName()).trim();
        String last = safe(author.getLastName()).trim();
        if (first.isEmpty()) {
            return last;
        }
        if (last.isEmpty()) {
            return first;
        }
        return first + " " + last;
    }

    public String getSendingFacilityId() {
        ReportsReceived report = firstReport();
        return report == null ? "" : safe(report.getSendingFacility());
    }

    public String getSendingFacilityReportNo() {
        ReportsReceived report = firstReport();
        return report == null ? "" : safe(report.getSendingFacilityReportNumber());
    }

    public String getResultStatus() {
        ReportsReceived report = firstReport();
        return report == null ? "" : safe(report.getResultStatus());
    }

    public List<List<Object>> getAccompanyingSubclassList() {
        ReportsReceived report = firstReport();
        if (report == null || report.getOBRContent() == null || report.getOBRContent().isEmpty()) {
            return Collections.emptyList();
        }
        List<List<Object>> result = new ArrayList<>(report.getOBRContent().size());
        for (ReportsReceived.OBRContent obr : report.getOBRContent()) {
            if (obr == null) {
                continue;
            }
            List<Object> row = new ArrayList<>(5);
            row.add(obr.getAccompanyingSubClass());
            row.add(obr.getAccompanyingMnemonic());
            row.add(obr.getAccompanyingDescription());
            Calendar obsCal = HrmReportDateFormatter.toCalendar(obr.getObservationDateTime());
            if (obsCal != null) {
                Date obsDate = HrmReportDateFormatter.toDate(obsCal);
                row.add(obsDate);
                row.add(HrmReportDateFormatter.formatCalendar(obsCal));
            }
            result.add(row);
        }
        return result;
    }

    public String getFirstAccompanyingSubClass() {
        ReportsReceived report = firstReport();
        if (report == null || report.getOBRContent() == null || report.getOBRContent().isEmpty()) {
            return null;
        }
        ReportsReceived.OBRContent firstObr = report.getOBRContent().get(0);
        return firstObr == null ? null : firstObr.getAccompanyingSubClass();
    }

    public String getFirstAccompanyingSubClassDateTime() {
        ReportsReceived report = firstReport();
        if (report == null || report.getOBRContent() == null || report.getOBRContent().isEmpty()) {
            return "";
        }
        ReportsReceived.OBRContent firstObr = report.getOBRContent().get(0);
        if (firstObr == null) {
            return "";
        }
        Calendar obsCal = HrmReportDateFormatter.toCalendar(firstObr.getObservationDateTime());
        return HrmReportDateFormatter.formatCalendar(obsCal);
    }

    public String getMessageUniqueId() {
        TransactionInformation tx = firstTransaction();
        return tx == null ? "" : safe(tx.getMessageUniqueID());
    }

    public String getDeliverToUserId() {
        TransactionInformation tx = firstTransaction();
        return tx == null ? "" : safe(tx.getDeliverToUserID());
    }

    public String getDeliverToUserIdFirstName() {
        TransactionInformation tx = firstTransaction();
        PersonNameSimple provider = tx == null ? null : tx.getProvider();
        return provider == null ? "" : safe(provider.getFirstName());
    }

    public String getDeliverToUserIdLastName() {
        TransactionInformation tx = firstTransaction();
        PersonNameSimple provider = tx == null ? null : tx.getProvider();
        return provider == null ? "" : safe(provider.getLastName());
    }

    public String getDeliveryToUserIdFormattedName() {
        return formatLastCommaFirst(getDeliverToUserIdLastName(), getDeliverToUserIdFirstName());
    }

    private PatientRecord patientRecord() {
        return hrmReport == null ? null : hrmReport.getPatientRecord();
    }

    private Demographics demographics() {
        PatientRecord pr = patientRecord();
        return pr == null ? null : pr.getDemographics();
    }

    private HealthCard healthCard() {
        Demographics demo = demographics();
        return demo == null ? null : demo.getHealthCard();
    }

    private Address firstAddress() {
        Demographics demo = demographics();
        if (demo == null || demo.getAddress() == null || demo.getAddress().isEmpty()) {
            return null;
        }
        return demo.getAddress().get(0);
    }

    private AddressStructured firstStructuredAddress() {
        Address addr = firstAddress();
        return addr == null ? null : addr.getStructured();
    }

    private ReportsReceived firstReport() {
        PatientRecord pr = patientRecord();
        if (pr == null || pr.getReportsReceived() == null || pr.getReportsReceived().isEmpty()) {
            return null;
        }
        return pr.getReportsReceived().get(0);
    }

    private TransactionInformation firstTransaction() {
        PatientRecord pr = patientRecord();
        if (pr == null || pr.getTransactionInformation() == null || pr.getTransactionInformation().isEmpty()) {
            return null;
        }
        return pr.getTransactionInformation().get(0);
    }

    private static String formatLastCommaFirst(String last, String first) {
        String cleanLast = safe(last).trim();
        String cleanFirst = safe(first).trim();
        if (cleanLast.isEmpty() && cleanFirst.isEmpty()) {
            return "";
        }
        if (cleanLast.isEmpty()) {
            return cleanFirst;
        }
        if (cleanFirst.isEmpty()) {
            return cleanLast;
        }
        return cleanLast + ", " + cleanFirst;
    }

    private static void appendPhonePart(StringBuilder sb, String part, String sep) {
        if (part != null && !part.isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(sep);
            }
            sb.append(part);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
