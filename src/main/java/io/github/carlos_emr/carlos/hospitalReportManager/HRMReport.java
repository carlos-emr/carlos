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
import java.util.List;
import javax.xml.datatype.XMLGregorianCalendar;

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
import org.apache.commons.lang3.StringUtils;

/**
 * Clean-room Tier B facade over an unmarshalled OntarioMD HRM 1.1.2 {@link OmdCds} message.
 *
 * <p>Implements Spec-Authorized Fixes {@code #6928} ({@code BUG-D10-05} null-safe optional
 * {@code <HealthCard>}, {@code <Address>} {@code <Formatted>} vs {@code <Structured>}, optional
 * {@code <PostalZipCode>}, empty {@code <ReportsReceived>}/{@code <OBRContent>} guards, and
 * full 9-character 8-digit CNO {@code DeliverToUserID} preservation).</p>
 *
 * @since 2026-12-18
 */
public class HRMReport {

    private final OmdCds documentRoot;
    private final String fileData;
    private String fileLocation;
    private Integer hrmDocumentId;
    private Integer hrmParentDocumentId;

    public HRMReport(OmdCds hrmReport) {
        this(hrmReport, null, null);
    }

    public HRMReport(OmdCds root, String hrmReportFileLocation, String fileData) {
        this.documentRoot = root;
        this.fileLocation = hrmReportFileLocation;
        this.fileData = fileData;
    }

    public OmdCds getDocumentRoot() {
        return documentRoot;
    }

    public String getFileData() {
        return fileData;
    }

    public String getFileLocation() {
        return fileLocation;
    }

    public void setFileLocation(String fileLocation) {
        this.fileLocation = fileLocation;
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

    public String getLegalName() {
        return getLegalLastName() + ", " + getLegalFirstName();
    }

    public String getLegalLastName() {
        PersonNameStandard.LegalName legalName = legalName();
        if (legalName == null || legalName.getLastName() == null) {
            return "";
        }
        return StringUtils.defaultString(legalName.getLastName().getPart());
    }

    public String getLegalFirstName() {
        PersonNameStandard.LegalName legalName = legalName();
        if (legalName == null || legalName.getFirstName() == null) {
            return "";
        }
        return StringUtils.defaultString(legalName.getFirstName().getPart());
    }

    public List<Integer> getDateOfBirth() {
        Demographics demo = demographics();
        if (demo == null) {
            return Collections.emptyList();
        }
        XMLGregorianCalendar cal = dateFP(demo.getDateOfBirth());
        if (cal == null) {
            return Collections.emptyList();
        }
        List<Integer> parts = new ArrayList<>(3);
        parts.add(cal.getYear());
        parts.add(cal.getMonth());
        parts.add(cal.getDay());
        return parts;
    }

    public String getDateOfBirthAsString() {
        return HrmReportDateFormatter.formatDateOfBirth(getDateOfBirth());
    }

    public String getHCN() {
        HealthCard hc = healthCard();
        return hc == null ? "" : StringUtils.defaultString(hc.getNumber());
    }

    public String getHCNVersion() {
        HealthCard hc = healthCard();
        return hc == null ? "" : StringUtils.defaultString(hc.getVersion());
    }

    public Calendar getHCNExpiryDate() {
        HealthCard hc = healthCard();
        if (hc == null || hc.getExpirydate() == null) {
            return null;
        }
        return hc.getExpirydate().toGregorianCalendar();
    }

    public String getHCNProvinceCode() {
        HealthCard hc = healthCard();
        return hc == null ? "" : StringUtils.defaultString(hc.getProvinceCode());
    }

    public String getGender() {
        Demographics demo = demographics();
        if (demo == null || demo.getGender() == null) {
            return "";
        }
        return demo.getGender().value();
    }

    public String getUniqueVendorIdSequence() {
        Demographics demo = demographics();
        return demo == null ? "" : StringUtils.defaultString(demo.getUniqueVendorIdSequence());
    }

    public String getAddressLine1() {
        Address addr = firstAddress();
        if (addr == null) {
            return "";
        }
        AddressStructured structured = addr.getStructured();
        if (structured == null) {
            return StringUtils.defaultString(addr.getFormatted());
        }
        return StringUtils.defaultString(structured.getLine1());
    }

    public String getAddressLine2() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : StringUtils.defaultString(structured.getLine2());
    }

    public String getAddressCity() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : StringUtils.defaultString(structured.getCity());
    }

    public String getCountrySubDivisionCode() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? "" : StringUtils.defaultString(structured.getCountrySubdivisionCode());
    }

    public String getPostalCode() {
        PostalZipCode pzc = firstPostalZipCode();
        return pzc == null ? "" : StringUtils.defaultString(pzc.getPostalCode());
    }

    public String getZipCode() {
        PostalZipCode pzc = firstPostalZipCode();
        return pzc == null ? "" : StringUtils.defaultString(pzc.getZipCode());
    }

    public String getPhoneNumber() {
        Demographics demo = demographics();
        if (demo == null) {
            return "";
        }
        List<PhoneNumber> phones = demo.getPhoneNumber();
        if (phones == null || phones.isEmpty() || phones.get(0) == null) {
            return "";
        }
        List<JAXBElement<String>> content = phones.get(0).getContent();
        if (content == null || content.isEmpty() || content.get(0) == null) {
            return "";
        }
        return StringUtils.defaultString(content.get(0).getValue());
    }

    public String getEnrollmentStatus() {
        Demographics demo = demographics();
        return demo == null ? "" : StringUtils.defaultString(demo.getEnrollmentStatus());
    }

    public String getPersonStatus() {
        Demographics demo = demographics();
        if (demo == null || demo.getPersonStatusCode() == null) {
            return "";
        }
        return demo.getPersonStatusCode().value();
    }

    public boolean isBinary() {
        ReportsReceived report = firstReport();
        return report != null && ReportFormat.BINARY.equals(report.getFormat());
    }

    public String getFileExtension() {
        ReportsReceived report = firstReport();
        return report == null ? "" : StringUtils.defaultString(report.getFileExtensionAndVersion());
    }

    public String getFirstReportTextContent() {
        ReportsReceived report = firstReport();
        if (report == null || report.getContent() == null) {
            return null;
        }
        if (isBinary()) {
            byte[] binary = getBinaryContent();
            return binary == null ? null : Base64.getEncoder().encodeToString(binary);
        }
        return report.getContent().getTextContent();
    }

    public byte[] getBinaryContent() {
        ReportsReceived report = firstReport();
        if (report == null) {
            return null;
        }
        ReportContent content = report.getContent();
        return content == null ? null : content.getMedia();
    }

    public String getFirstReportClass() {
        ReportsReceived report = firstReport();
        if (report == null || report.getClazz() == null) {
            return "";
        }
        return report.getClazz().value();
    }

    public String getFirstReportSubClass() {
        ReportsReceived report = firstReport();
        return report == null ? null : report.getSubClass();
    }

    public Calendar getFirstReportEventTime() {
        ReportsReceived report = firstReport();
        if (report == null) {
            return null;
        }
        XMLGregorianCalendar cal = dateFP(report.getEventDateTime());
        return cal == null ? null : cal.toGregorianCalendar();
    }

    public String getMediaType() {
        ReportsReceived report = firstReport();
        if (report == null || report.getMedia() == null) {
            return "";
        }
        return report.getMedia().value();
    }

    public List<String> getFirstReportAuthorPhysician() {
        ReportsReceived report = firstReport();
        if (report == null || report.getAuthorPhysician() == null) {
            return Collections.emptyList();
        }
        PersonNameSimple author = report.getAuthorPhysician();
        String lastName = author.getLastName();
        String firstName = author.getFirstName();
        List<String> result = new ArrayList<>();
        if (lastName != null) {
            String[] lastParts = lastName.split("\\^");
            if (lastParts.length == 7) {
                result.add(lastParts[0]);
                result.add(lastParts[1]);
                result.add(lastParts[2]);
                result.add(lastParts[3]);
                result.add(lastParts[6]);
                return result;
            }
            Collections.addAll(result, lastParts);
        }
        if (firstName != null) {
            Collections.addAll(result, firstName.split("\\^"));
        }
        return result;
    }

    public String getSendingAuthor() {
        ReportsReceived report = firstReport();
        if (report == null || report.getAuthorPhysician() == null) {
            return "";
        }
        PersonNameSimple author = report.getAuthorPhysician();
        String first = StringUtils.trimToEmpty(author.getFirstName());
        String last = StringUtils.trimToEmpty(author.getLastName());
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
        return report == null ? "" : StringUtils.defaultString(report.getSendingFacility());
    }

    public String getSendingFacilityReportNo() {
        ReportsReceived report = firstReport();
        return report == null ? "" : StringUtils.defaultString(report.getSendingFacilityReportNumber());
    }

    public String getResultStatus() {
        ReportsReceived report = firstReport();
        return report == null ? "" : StringUtils.defaultString(report.getResultStatus());
    }

    public List<List<Object>> getAccompanyingSubclassList() {
        ReportsReceived report = firstReport();
        if (report == null) {
            return Collections.emptyList();
        }
        List<ReportsReceived.OBRContent> obrList = report.getOBRContent();
        if (obrList == null || obrList.isEmpty()) {
            return Collections.emptyList();
        }
        List<List<Object>> result = new ArrayList<>(obrList.size());
        for (ReportsReceived.OBRContent obr : obrList) {
            if (obr == null) {
                continue;
            }
            List<Object> entry = new ArrayList<>(5);
            entry.add(obr.getAccompanyingSubClass());
            entry.add(obr.getAccompanyingMnemonic());
            entry.add(obr.getAccompanyingDescription());
            XMLGregorianCalendar obsCal = dateFP(obr.getObservationDateTime());
            if (obsCal != null) {
                Calendar gregorian = obsCal.toGregorianCalendar();
                entry.add(gregorian.getTime());
                entry.add(HrmReportDateFormatter.formatObservationDate(gregorian));
            }
            result.add(entry);
        }
        return result;
    }

    public String getFirstAccompanyingSubClassDateTime() {
        ReportsReceived.OBRContent firstObr = firstObrContent();
        if (firstObr == null) {
            return "";
        }
        XMLGregorianCalendar obsCal = dateFP(firstObr.getObservationDateTime());
        if (obsCal == null) {
            return "";
        }
        return HrmReportDateFormatter.formatObservationDate(obsCal.toGregorianCalendar());
    }

    public String getFirstAccompanyingSubClass() {
        ReportsReceived.OBRContent firstObr = firstObrContent();
        return firstObr == null ? null : firstObr.getAccompanyingSubClass();
    }

    public String getMessageUniqueId() {
        TransactionInformation tx = firstTransactionInfo();
        return tx == null ? null : tx.getMessageUniqueID();
    }

    public String getDeliverToUserId() {
        TransactionInformation tx = firstTransactionInfo();
        return tx == null ? null : tx.getDeliverToUserID();
    }

    public String getDeliverToUserIdFirstName() {
        PersonNameSimple provider = deliverToProvider();
        return provider == null ? "" : StringUtils.defaultString(provider.getFirstName());
    }

    public String getDeliverToUserIdLastName() {
        PersonNameSimple provider = deliverToProvider();
        return provider == null ? "" : StringUtils.defaultString(provider.getLastName());
    }

    public String getDeliveryToUserIdFormattedName() {
        String last = getDeliverToUserIdLastName();
        String first = getDeliverToUserIdFirstName();
        if (last.isEmpty() && first.isEmpty()) {
            return "";
        }
        return last + ", " + first;
    }

    XMLGregorianCalendar dateFP(DateFullOrPartial dfp) {
        return HrmReportDateFormatter.selectCalendar(dfp);
    }

    private PatientRecord patientRecord() {
        return documentRoot == null ? null : documentRoot.getPatientRecord();
    }

    private Demographics demographics() {
        PatientRecord record = patientRecord();
        return record == null ? null : record.getDemographics();
    }

    private PersonNameStandard.LegalName legalName() {
        Demographics demo = demographics();
        if (demo == null || demo.getNames() == null) {
            return null;
        }
        return demo.getNames().getLegalName();
    }

    private HealthCard healthCard() {
        Demographics demo = demographics();
        return demo == null ? null : demo.getHealthCard();
    }

    private Address firstAddress() {
        Demographics demo = demographics();
        if (demo == null) {
            return null;
        }
        List<Address> addresses = demo.getAddress();
        if (addresses == null || addresses.isEmpty()) {
            return null;
        }
        return addresses.get(0);
    }

    private AddressStructured firstStructuredAddress() {
        Address addr = firstAddress();
        return addr == null ? null : addr.getStructured();
    }

    private PostalZipCode firstPostalZipCode() {
        AddressStructured structured = firstStructuredAddress();
        return structured == null ? null : structured.getPostalZipCode();
    }

    private ReportsReceived firstReport() {
        PatientRecord record = patientRecord();
        if (record == null) {
            return null;
        }
        List<ReportsReceived> reports = record.getReportsReceived();
        if (reports == null || reports.isEmpty()) {
            return null;
        }
        return reports.get(0);
    }

    private ReportsReceived.OBRContent firstObrContent() {
        ReportsReceived report = firstReport();
        if (report == null) {
            return null;
        }
        List<ReportsReceived.OBRContent> obrList = report.getOBRContent();
        if (obrList == null || obrList.isEmpty()) {
            return null;
        }
        return obrList.get(0);
    }

    private TransactionInformation firstTransactionInfo() {
        PatientRecord record = patientRecord();
        if (record == null) {
            return null;
        }
        List<TransactionInformation> txList = record.getTransactionInformation();
        if (txList == null || txList.isEmpty()) {
            return null;
        }
        return txList.get(0);
    }

    private PersonNameSimple deliverToProvider() {
        TransactionInformation tx = firstTransactionInfo();
        return tx == null ? null : tx.getProvider();
    }
}
