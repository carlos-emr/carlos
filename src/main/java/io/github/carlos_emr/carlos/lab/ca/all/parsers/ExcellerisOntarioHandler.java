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


/*
 * PATHL7Handler.java
 *
 * Created on June 4, 2007, 1:17 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.parsers;


import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Variable;
import ca.uhn.hl7v2.model.v231.datatype.CX;
import ca.uhn.hl7v2.model.v231.datatype.ST;
import ca.uhn.hl7v2.model.v231.datatype.XCN;
import ca.uhn.hl7v2.model.v231.datatype.XPN;
import ca.uhn.hl7v2.model.v231.group.ORU_R01_PIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI;
import ca.uhn.hl7v2.model.v231.message.ORU_R01;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


public class ExcellerisOntarioHandler implements MessageHandler {

    Logger logger = MiscUtils.getLogger();
    ORU_R01 msg = null;

    private String hl7Body;

    private static List<String> labDocuments = Arrays.asList("BCCACSP", "BCCASMP", "BLOODBANKT",
            "CELLPATH", "CELLPATHR", "DIAG IMAGE", "MICRO3T",
            "MICROGCMT", "MICROGRT", "MICROBCT", "TRANSCRIP", "NOTIF");

    public static final String VIHARTF = "CELLPATHR";

    /** Two double quotes are HL7's way to say that a field has no value. */
    private static final String HL7_NULL = "\"\"";

    public static enum OBX_DATA_TYPES {NM, ST, CE, TX, FT} // Numeric, String, Coded Element, Text, String

    // OBR-25
    /*
     * the value "C" supersedes all others and the mimimum requirement is that the overall report status be displayed as "Corrected."
     * the value "A" or "I" supersedes "F" or Completed and the requirement is that the overall report status be displayed as "Pending" or "Partial."
     */
    public enum OrderStatus {
        CORRECTED("C", "Corrected"),
        PENDING("I", "Pending"),
        PARTIAL_RESULTS("A", "Partial"),
        PRELIMINARY("P", "Preliminary"),
        COMPLETED("F", "Completed"),
        RETRANSMITTED("R", "Retransmitted"),
        DELETED("X", "Cancelled");

        private final String code;
        private final String description;

        OrderStatus(String code, String description) {
            this.code = code;
            this.description = description;
        }

        public String getCode() { return code; }
        public String getDescription() { return description; }
    }

    /** Creates a new instance */
    public ExcellerisOntarioHandler() {
    }

    public void init(String hl7Body) throws HL7Exception {
        this.hl7Body = hl7Body;
        Parser p = new PipeParser();
        p.setValidationContext(new NoValidation());
        var parsed = p.parse(hl7Body.replace("\r\n", "\r").replace('\n', '\r').replace("\\.Zt\\", "\t"));
        // Reading stays as tolerant as it was before the upload checks below existed: a report
        // stored by an earlier release (or copied from OSCAR 19) must still open in the viewer and
        // file from recovery even if it would not be admitted today.
        if (!(parsed instanceof ORU_R01 report)) {
            throw new HL7Exception("ExcellerisON requires an ORU R01 v2.3.1 report");
        }
        msg = report;
    }

    /**
     * The checks a NEW upload must pass before it is stored: MSH-9 is {@code ORU^R01} (HAPI picks
     * the structure from MSH-9.3 alone, so an {@code ADT^A01^ORU_R01} message would otherwise
     * parse as a lab report), the report names exactly one patient and at least one order, and a
     * collection time (OBR-7), when any is sent, can be read from at least one order.
     * Not applied when a stored report is read again.
     *
     * @throws HL7Exception naming the failed check, without message content
     */
    public void requireUploadableReport() throws HL7Exception {
        var terser = new ca.uhn.hl7v2.util.Terser(msg);
        String type = terser.get("/MSH-9-1");
        String event = terser.get("/MSH-9-2");
        if (!"ORU".equals(type) || !"R01".equals(event)) {
            throw new HL7Exception("ExcellerisON accepts only ORU^R01 reports");
        }
        if (msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTIReps() != 1
                || msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTIReps() == 0) {
            throw new HL7Exception("ExcellerisON requires one patient and at least one order in a report");
        }
        // Stored without a report date, the report would be listed under the time of its envelope.
        if (getServiceDate().isEmpty()) {
            for (int i = 0; i < getOBRCount(); i++) {
                if (!sentObservationDate(i).isEmpty()) {
                    throw new HL7Exception("ExcellerisON requires an HL7 date and time in OBR-7");
                }
            }
        }
    }

    public String getHl7Body() {
        return hl7Body;
    }

    public void setHl7Body(String hl7Body) {
        this.hl7Body = hl7Body;
    }

    public String getMsgType() {
        return ("ExcellerisON");
    }

    public String getMsgPriority() {
        return ("");
    }


    //MSH-7 (ex 20180213045636-0800)
    public String getMsgDate() {
        return (formatDateTime(getString(msg.getMSH().getDateTimeOfMessage().getTimeOfAnEvent().getValue())));
    }


    public String getAlternativePatientIdentifier() {
        CX[] alternateList = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPid4_AlternatePatientIDPID();
        if (alternateList != null && alternateList.length > 0) {
            CX item = alternateList[0];
            return getString(item.getCx1_ID().getValue());
        }
        return "";
    }

    public String getPatientName() {
        return (getFirstName() + " " + getMiddleName() + " " + getLastName());
    }

    //PID-5-1
    public String getFirstName() {
        XPN[] names = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPatientName();
        if (names.length > 0) {
            return (getString(names[0].getGivenName().getValue()));
        }
        return "";
    }

    //PID-5-3
    public String getMiddleName() {
        XPN[] names = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPatientName();
        if (names.length > 0) {
            return (getString(names[0].getMiddleInitialOrName().getValue()));
        }
        return "";
    }

    //PID-5-0
    public String getLastName() {
        XPN[] names = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPatientName();
        if (names.length > 0) {
            return (getString(names[0].getFamilyLastName().getFamilyName().getValue()));
        }
        return "";
    }

    //PID-7
    public String getDOB(){
        try{
            String born = DefaultGenericHandler.birthDateAsSent(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPid7_DateTimeOfBirth().getTimeOfAnEvent().getValue());
            // The patient search does not compare UNKNOWN, so it stands only for a birth date that was not sent.
            return born.isEmpty() ? "UNKNOWN" : born;
        }catch(Exception e){
            return("UNKNOWN");
        }
    }

    public String getAge(){
        String age = "UNKNOWN";
        String dob = getDOB();
        // The parser of dates would read "10-05-1980" as a day in the year 10.
        if (!dob.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return age;
        }
        String service = getServiceDate();
        try {
            // Some examples
            DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            java.util.Date birthDate = formatter.parse(dob);
            java.util.Date serviceDate = formatter.parse(service);
            age = UtilDateUtilities.calcAgeAtDate(birthDate, serviceDate);
        } catch (ParseException e) {
            logger.error("Could not get age: {}", LogSafe.exceptionTrace(e));

        }
        return age;
    }

    //PID-8
    public String getSex() {
        return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getSex().getValue()));
    }

    //(PID-3-11) 1111111111^^^^JHN^^^^ON&Ontario&HL70347^^AB
    public String getHealthNum() {
        return getHealthNum(true);
    }

    /** Returns PID-3.1 alone so callers can recognize placeholders before the version is appended. */
    public String getHealthNumWithoutVersion() {
        return getHealthNum(false);
    }

    private String getHealthNum(boolean includeVersion) {
        CX[] data = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPid3_PatientIdentifierList();
        if (data.length > 0) {
            CX cx = data[0];
            String hin = cx.getCx1_ID().getValue();
            if (hin == null || hin.isBlank()) return "";
            if (!includeVersion) return getString(hin);
            String ver = "";
            if (cx.getExtraComponents() != null && cx.getExtraComponents().numComponents() == 5) {
                Variable v = cx.getExtraComponents().getComponent(4);
                ver = v.getData().toString();
            }

            return (getString(hin + ver));
        }
        return "";

    }


    //PID-13, comma separated list
    public String getHomePhone() {
        String phone = "";
        int i = 0;
        try {
            while (!getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue()).equals("")) {
                if (i == 0) {
                    phone = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue());
                } else {
                    phone = phone + ", " + getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue());
                }
                i++;
            }
            return (phone);
        } catch (Exception e) {
            logger.error("Could not return phone number", e);

            return ("");
        }
    }

    //PID-14
    public String getWorkPhone() {
        String phone = "";
        int i = 0;
        try {
            while (!getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue()).equals("")) {
                if (i == 0) {
                    phone = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue());
                } else {
                    phone = phone + ", " + getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getPIDPD1NK1NTEPV1PV2().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue());
                }
                i++;
            }
            return (phone);
        } catch (Exception e) {
            logger.error("Could not return phone number", e);

            return ("");
        }
    }

    //MSH-4 ???
    public String getPatientLocation() {
        var facility = msg.getMSH().getSendingFacility();
        String universal = getString(facility.getHd2_UniversalID().getValue());
        return universal.isEmpty() ? getString(facility.getHd1_NamespaceID().getValue()) : universal;
    }


    //ORC-3
    //Order ID of lab performing tests (accession number-test code-tiebreaker)
    public String getAccessionNum() {
        try {

            String str = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getORC().getFillerOrderNumber().getEntityIdentifier().getValue();

            String accessionNum = getString(str);

            // String[] nums = accessionNum.split("-");
            // if (nums.length == 3){
            //     return nums[0];
            // }else if (nums.length == 5){
            //     return nums[0]+"-"+nums[1]+"-"+nums[2];
            // }else{


            //     if(nums.length>1)
            //         return nums[0]+"-"+nums[1];
            //     else
            //         return "";
            // }

            return accessionNum;
        }catch(Exception e){
            logger.error("Could not return accession number", e);

            return ("");
        }
    }


    public int getOBRCount() {


        return (msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTIReps());
    }

    //OBR-4 TestCode^TestName
    public String getOBRName(int i) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getObr4_UniversalServiceID().getText().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    public String getOBRIdentifier(int i) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getObr4_UniversalServiceID().getCe1_Identifier().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    /** All reported OBR-24 values, in wire order. Report headings are grouped separately for display. */
    public String getDiscipline() {
        java.util.StringJoiner sections = new java.util.StringJoiner("/");
        for (int i = 0; i < getOBRCount(); i++) {
            String section = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i)
                    .getOBR().getObr24_DiagnosticServSectID().getValue();
            // An absent OBR-24 is skipped; a present one is kept as sent, whitespace-only included.
            if (section != null && !section.isEmpty()) sections.add(section);
        }
        return sections.toString();
    }

    /** Ontario also sends standard LOINC codes with an unspecified OBX-3 coding system. */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an HL7 coding-system code (LN/LOINC); it only selects a mapping dictionary, never an authorization decision.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an HL7 coding-system code (LN/LOINC); it only selects a mapping dictionary, never an authorization decision")
    public boolean permitsSharedLoinc(int order, int observation) {
        String system = getString(getOBXSegment(order, observation).getObservationIdentifier().getNameOfCodingSystem().getValue());
        return system.isEmpty() || "LN".equalsIgnoreCase(system) || "LOINC".equalsIgnoreCase(system)
                || "2.16.840.1.113883.6.1".equals(system);
    }

    //OBR-24
    //Laboratory Section Codes; expanded names available
    public String getObservationHeader(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getObr24_DiagnosticServSectID().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }


    public int getOBRCommentCount(int i) {
        try {
            int segments = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getNTEReps();
            return segments == 1 && getOBRComment(i, 0).isEmpty() ? 0 : segments;
        } catch (Exception e) {
            return (0);
        }
    }

    //NTE-3 for OBR group
    public String getOBRComment(int i, int j) {
        try {
            return (MessageHandler.commentText(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getNTE(j).getComment()));
        } catch (Exception e) {
            return ("");
        }
    }

    //OBR-7: the earliest collection time that any order of the report gives
    public String getServiceDate(){
        String earliestServiceDate = "";
        for (int i = 0; i < getOBRCount(); i++) {
            String date = getObservationDate(i);
            if (!date.isEmpty() && (earliestServiceDate.isEmpty() || date.compareTo(earliestServiceDate) < 0)) {
                earliestServiceDate = date;
            }
        }
        return earliestServiceDate;
    }

    //OBR-6
    public String getRequestDate(int i) {
        try {
            return (formatDateTime(getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getRequestedDateTime().getTimeOfAnEvent().getValue())));
        } catch (Exception e) {
            return ("");
        }
    }

    /**
     * OBR-22: when the status of the report last changed.
     *
     * @return the latest time that any order gives; when none can be read, the text as it was sent,
     *         because an unusual time must never keep a result from being shown
     */
    public String getReportStatusChangeDate() {
        String latest = "";
        String unreadable = "";
        for (int i = 0; i < getOBRCount(); i++) {
            String sent;
            try {
                sent = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getResultsRptStatusChngDateTime().getTimeOfAnEvent().getValue());
            } catch (Exception e) {
                sent = "";
            }
            String shown = formatDateTime(sent);
            if (shown.compareTo(latest) > 0) {
                latest = shown;
            } else if (shown.isEmpty() && unreadable.isEmpty() && !HL7_NULL.equals(sent)) {
                unreadable = sent;
            }
        }
        return latest.isEmpty() ? unreadable : latest;
    }

    //OBR-25
    /*
    * I = pending
    * P = preliminary
    * A = partial results
    * F = complete
    * R = retransmitted
    * C = corrected
    * X = deleted (available on request; not always preceded by non-X OBRs in an earlier transmission)
    *
    * @see io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler#getOrderStatus()
    */
    public String getOrderStatus(){
    	Set<String> orderStatusSet = new HashSet<>();
        String orderStatus = "";
        try{
        	for(int x=0;x<msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTIReps();x++) {
        		ORU_R01_PIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI items =  msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI(x);
        		for(int y=0;y<items.getORCOBRNTEOBXNTECTIReps();y++) {
        			String status = items.getORCOBRNTEOBXNTECTI(y).getOBR().getResultStatus().getValue();
        			if(status == null) { continue; }
                    orderStatusSet.add(status);
        		}

        	}

            /*
             * the value "C" supersedes all others and the mimimum requirement is that the overall report status be displayed as "Corrected."
             * the value "A" or "I" supersedes "F" or Completed and the requirement is that the overall report status be displayed as "Pending" or "Partial."
             */
            for (OrderStatus status : OrderStatus.values()) {
                if (!orderStatusSet.contains(status.getCode())) { continue; }

                orderStatus = status.getDescription();
                if (status.equals(OrderStatus.CORRECTED)) {
                    orderStatus = checkForDualStatus(orderStatusSet);
                }
                return orderStatus;
            }
        }catch(Exception e){
            return orderStatus;
        }

        return "N/A";
    }

    /**
     * Checks for dual statuses where one of the statuses is 'Corrected'.
     *
     * @param orderStatusSet A set of status codes to check.
     * @return A string combining another status with 'Corrected', or just 'Corrected' if no match is found.
     */
    public String checkForDualStatus(Set<String> orderStatusSet) {
        String correctedStatus = OrderStatus.CORRECTED.getDescription();

        for (OrderStatus status : OrderStatus.values()) {
            if (status.equals(OrderStatus.CORRECTED)) { continue; }
            if (orderStatusSet.contains(status.getCode())) {
                return status.getDescription() + "/" + correctedStatus;
            }
        }

        return correctedStatus;
    }

    /*
     * All Reports/Tests that contain an OBR.25 value of "I", "P", and "C" need to be individually identified on the report display.
     */
    public String getOrderStatus(int y) {
        String statusDescription = "";
        try {
            String status = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(y).getOBR().getResultStatus().getValue());

            for (OrderStatus orderStatus : OrderStatus.values()) {
                if (status.equals(orderStatus.getCode())) {
                    switch (orderStatus) {
                        case PENDING:
                            statusDescription = "Results are pending...";
                            break;
                        case PRELIMINARY:
                        case CORRECTED:
                        case DELETED:
                            statusDescription = orderStatus.getDescription();
                            break;
                        default:
                            break;
                    }
                }
            }
        } catch (Exception e) {
            //
        }
        return statusDescription;
    }

    public Optional<OrderStatus> getOrderStatusEnum(int y) {
        try {
            String status = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(y).getOBR().getResultStatus().getValue());
            for (OrderStatus orderStatus : OrderStatus.values()) {
                if (!status.equals(orderStatus.getCode())) { continue; }
                return Optional.of(orderStatus);
            }
        } catch (Exception e) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    //OBR-16
    public String getClientRef() {
        String docNum = "";
        int i = 0;
        try {
            while (!getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i).getIDNumber().getValue()).equals("")) {
                if (i == 0) {
                    docNum = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i).getIDNumber().getValue());
                } else {
                    docNum = docNum + ", " + getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i).getIDNumber().getValue());
                }
                i++;
            }
            return (docNum);
        } catch (Exception e) {
            logger.error("Could not return doctor id numbers", e);

            return ("");
        }
    }

    //OBR-16
    public String getDocName() {
        String docName = "";
        int i = 0;
        try {
            while (!getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i)).equals("")) {
                if (i == 0) {
                    docName = getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i));
                } else {
                    docName = docName + ", " + getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(i));
                }
                i++;
            }
            return (docName);
        } catch (Exception e) {
            logger.error("Could not return doctor names", e);

            return ("");
        }
    }

    //OBR-28
    public String getCCDocs() {
        String docName = "";
        int i = 0;
        try {
            while (!getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getResultCopiesTo(i)).equals("")) {
                if (i == 0) {
                    docName = getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getResultCopiesTo(i));
                } else {
                    docName = docName + ", " + getFullDocName(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getResultCopiesTo(i));
                }
                i++;
            }
            return (docName);
        } catch (Exception e) {
            logger.error("Could not return cc'ed doctors", e);

            return ("");
        }
    }

    //OBR-16
    public ArrayList<String> getDocNums() {
        ArrayList<String> docNums = new ArrayList<String>();
        String id;
        int i;

        try {
            String providerId = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getOrderingProvider(0).getIDNumber().getValue();
            docNums.add(providerId);

            i = 0;
            while ((id = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(0).getOBR().getResultCopiesTo(i).getIDNumber().getValue()) != null) {
                if (!id.equals(providerId))
                    docNums.add(id);
                i++;
            }
        } catch (Exception e) {
            logger.error("Could not return doctor nums", e);

        }

        return (docNums);
    }


    /*
     *  OBX METHODS
     */
    public int getOBXCount(int i) {
        var order = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i);
        int count = order.getOBXNTEReps();
        // An NTE-only group has an empty OBX. OBX-3.2 is optional on a real observation.
        try {
            if (count == 1 && order.getOBXNTE(0).getOBX().isEmpty()) return 0;
        } catch (HL7Exception malformed) {
            throw new IllegalStateException("Could not read Ontario observation", malformed);
        }
        return count;
    }

    //OBX-3
    public String getOBXIdentifier(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getObservationIdentifier().getIdentifier().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    //OBX-2
    public String getOBXValueType(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getValueType().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    //OBX-3
    public String getOBXName(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getObservationIdentifier().getText().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }


    public String getOBXNameLong(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getObservationIdentifier().getText().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    /** The OBX segment for the {@link MessageHandler} ED.5/ED.4 accessors; see {@link EdObservationValue}. */
    @Override
    public ca.uhn.hl7v2.model.v231.segment.OBX getOBXSegment(int i, int j) {
        return msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX();
    }

    public String getOBXResult(int i, int j) {
        try {
            return TextObservationValue.read(getOBXSegment(i, j), this::getString);
        } catch (Exception e) {
            return ("");
        }
    }

    /**
     * Get the sub id for this obx line
     */
    //OBX-4
    public String getOBXSubId( int i, int j ) {
        try{
            return(getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getObx4_ObservationSubID().getValue() ) );
        }catch(Exception e){
            return "";
        }
    }

    //OBX-4 + OBX-5
    public String getOBXSubIdWithObservationValue(int i, int j) {
        try{
            String subId = getOBXSubId(i, j);
            String observationResult = getOBXResult(i, j);
            return subId + ") " + observationResult;
        }catch(Exception e){
            return "";
        }
    }

    /**
     * The OBX-4 sub-ID label followed by an embedded text document, in the same
     * {@code "<subId>) <value>"} shape as {@link #getOBXSubIdWithObservationValue(int, int)}, so a
     * numbered or grouped ED observation declared as text (ED.4 {@code A}) keeps its
     * {@code A)}, {@code B)} label. The value is {@link #getOBXEmbeddedDocumentText(int, int)}:
     * ED.5 when present, otherwise the OBX-5.1 result {@code getOBXSubIdWithObservationValue}
     * shows.
     *
     * @param i the OBR group index
     * @param j the OBX index within the group
     * @return the labelled text, in the {@code <br />} marker form of the other result accessors
     * @since 2026-10-01
     */
    public String getOBXSubIdWithEmbeddedDocumentText(int i, int j) {
        return getOBXSubId(i, j) + ") " + getOBXEmbeddedDocumentText(i, j);
    }

    //OBX-7
    public String getOBXReferenceRange(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getReferencesRange().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    //OBX-6
    public String getOBXUnits(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getUnits().getIdentifier().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    //OBX-11
    public String getOBXResultStatus(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getObx11_ObservationResultStatus().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public int getOBXFinalResultCount() {
        int obrCount = getOBRCount();
        int obxCount;
        int count = 0;
        for (int i = 0; i < obrCount; i++) {
            obxCount = getOBXCount(i);
            for (int j = 0; j < obxCount; j++) {
                String status = getOBXResultStatus(i, j);
                if (status.equalsIgnoreCase("F") || status.equalsIgnoreCase("C"))
                    count++;
            }
        }


        String orderStatus = getOrderStatus();
        // getOrderStatus returns descriptions, including "Partial/Corrected".
        String corrected = OrderStatus.CORRECTED.getDescription();
        if (corrected.equals(orderStatus) || orderStatus.endsWith("/" + corrected)) {
            count += 150;
        } else if (OrderStatus.COMPLETED.getDescription().equals(orderStatus)) {
            count += 100;
        }

        return count;
    }

    /**
     * OBR-7 of one order: when its specimen was collected.
     *
     * @return the time as it is displayed, empty when the order has none that can be read
     */
    public String getObservationDate(int i) {
        return formatDateTime(sentObservationDate(i));
    }

    private String sentObservationDate(int i) {
        try {
            String sent = getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBR().getObservationDateTime().getTimeOfAnEvent().getValue());
            return HL7_NULL.equals(sent) ? "" : sent;
        } catch (Exception e) {
            return ("");
        }
    }

    //OBX-14, which a laboratory may leave empty when the time of the order (OBR-7) holds for the result
    public String getTimeStamp(int i, int j) {
        String own;
        try {
            own = formatDateTime(getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getDateTimeOfTheObservation().getTimeOfAnEvent().getValue()));
        } catch (Exception e) {
            own = "";
        }
        return own.isEmpty() ? getObservationDate(i) : own;
    }

    public boolean isOBXAbnormal(int i, int j) {
        String flag = MessageHandler.effectiveFlag(getOBXAbnormalFlag(i, j));
        return !flag.isEmpty() && !"N".equals(flag);
    }

    public String getOBXAbnormalFlag(int i, int j) {
        try {
            var obx = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX();
            return MessageHandler.abnormalFlags(obx.getAbnormalFlags());
        } catch (Exception e) {
            logger.error("Error retrieving obx abnormal flag: {}", LogSafe.exceptionTrace(e));
            return ("");
        }
    }

    public int getOBXCommentCount(int i, int j) {
        try {
            int segments = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getNTEReps();
            return segments == 1 && getOBXComment(i, j, 0).isEmpty() ? 0 : segments;
        } catch (Exception e) {
            return (0);
        }
    }

    public String getOBXComment(int i, int j, int k) {
        try {
            return (MessageHandler.commentText(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getNTE(k).getComment()));
        } catch (Exception e) {
            return ("");
        }
    }

    //5687^LifeLabs&100 International Blvd.&&Toronto&Ontario&M9W 6J6&Canada&B
    public String getLabLicenseNo(int i, int j) {
        try {
            return (getString(msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getProducerSID().getCe1_Identifier().getValue()));
        } catch (Exception e) {
            logger.error("Error retrieving obx abnormal flag", e);
            return ("");
        }
    }


    public String getLabLicenseName(int i, int j) {
        try {
            String licenseNo = getLabLicenseNo(i, j);

            ST field = msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTI(i).getOBXNTE(j).getOBX().getProducerSID().getCe2_Text();

            StringBuilder s = new StringBuilder();
            s.append(licenseNo);
            s.append(" - ");
            s.append(field.getValue());
            for (int x = 0; x < field.getExtraComponents().numComponents(); x++) {
                if (field.getExtraComponents().getComponent(x).getData() != null && field.getExtraComponents().getComponent(x).getData().toString() != null &&
                        field.getExtraComponents().getComponent(x).getData().toString().length() > 0 && !"null".equals(field.getExtraComponents().getComponent(x).getData().toString())) {
                    s.append(" " + field.getExtraComponents().getComponent(x).getData());
                }
            }
            return s.toString();
        } catch (Exception e) {
            logger.error("Error retrieving obx abnormal flag", e);
            return ("");
        }
    }


    /**
     * Retrieve the possible segment headers from the OBX fields
     */
    public ArrayList<String> getHeaders() {
        int i;
        int k = 0;

        ArrayList<String> headers = new ArrayList<String>();
        String currentHeader;

        try {
            for (i = 0; i < msg.getPIDPD1NK1NTEPV1PV2ORCOBRNTEOBXNTECTI().getORCOBRNTEOBXNTECTIReps(); i++) {

                currentHeader = getObservationHeader(i, 0);
                if (!headers.contains(currentHeader)) {
                    headers.add(currentHeader);
                }

            }
            return (headers);
        } catch (Exception e) {
            logger.error("Could not create header list", e);

            return (null);
        }

    }

    public String audit() {
        return "";
    }

    /*
     *  END OF PUBLIC METHODS
     */


    private String getFullDocName(XCN docSeg) {
        String docName = "";

        if (docSeg.getPrefixEgDR().getValue() != null)
            docName = docSeg.getPrefixEgDR().getValue();

        if (docSeg.getGivenName().getValue() != null) {
            if (docName.equals("")) {
                docName = docSeg.getGivenName().getValue();
            } else {
                docName = docName + " " + docSeg.getGivenName().getValue();
            }
        }
        if (docSeg.getMiddleInitialOrName().getValue() != null)
            docName = docName + " " + docSeg.getMiddleInitialOrName().getValue();
        if (docSeg.getFamilyLastName().getFamilyName().getValue() != null)
            docName = docName + " " + docSeg.getFamilyLastName().getFamilyName().getValue();
        if (docSeg.getSuffixEgJRorIII().getValue() != null)
            docName = docName + " " + docSeg.getSuffixEgJRorIII().getValue();
        if (docSeg.getDegreeEgMD().getValue() != null)
            docName = docName + " " + docSeg.getDegreeEgMD().getValue();

        return (docName);
    }


    private String formatDateTime(String plain) {
        return ObservationTime.display(plain);
    }

    private String getString(String retrieve) {
        if (retrieve != null) {
            return (retrieve.trim().replaceAll("\\\\\\.br\\\\", "<br />"));
        } else {
            return ("");
        }
    }

    public String getFillerOrderNumber() {
        return "";
    }

    public String getNteForOBX(int i, int j) {

        return "";
    }

    /*
     * Checks to see if the PATHL7 lab is an unstructured document or a VIHA RTF pathology report
     * labs that fall into any of these categories have certain requirements per Excelleris
     */
    public boolean unstructuredDocCheck(String header) {
        return (labDocuments.contains(header));
    }

    public boolean vihaRtfCheck(String header) {
        return (header.equals(VIHARTF));
    }

    public String getNteForPID() {

        return "";
    }

    /**
     * If the first OBX segment is presenting a textual report and the lab type is
     * not in the unstructured (PATH or ITS) lab types.
     */
    public boolean isReportData() {
        return (OBX_DATA_TYPES.TX.name().equals(getOBXValueType(0, 0))
                || OBX_DATA_TYPES.FT.name().equals(getOBXValueType(0, 0)));
    }

    //for OMD validation
    public boolean isTestResultBlocked(int i, int j) {
        return false;
    }

}
