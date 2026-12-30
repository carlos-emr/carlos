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
 * GDMLHandler.java
 *
 * Created on June 7, 2007, 12:00 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.nio.charset.StandardCharsets;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.commons.codec.binary.Base64;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.v23.datatype.XCN;
import ca.uhn.hl7v2.model.v23.group.ORU_R01_OBSERVATION;
import ca.uhn.hl7v2.model.v23.group.ORU_R01_ORDER_OBSERVATION;
import ca.uhn.hl7v2.model.v23.message.ORU_R01;
import ca.uhn.hl7v2.model.v23.segment.OBR;
import ca.uhn.hl7v2.model.v23.segment.OBX;
import ca.uhn.hl7v2.model.v23.segment.PID;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;

/**
 * @author wrighd
 */
public class GDMLHandler implements MessageHandler {

    private static final java.util.regex.Pattern DISPLAY_TIMESTAMP = java.util.regex.Pattern.compile(
            "([0-9]{8}(?:[0-9]{2}){0,3})(?:\\.[0-9]{1,4})?(?:[+-][0-9]{4})?");
    Logger logger = MiscUtils.getLogger();
    ORU_R01 msg = null;
    ArrayList<String> headers = null;
    HashMap<OBR, ArrayList<OBX>> obrSegMap = null;
    ArrayList<OBR> obrSegKeySet = null;
    /**
     * The order group each entry of {@link #obrSegKeySet} came from, at the same index.
     *
     * <p>{@link #init(String)} merges the related deliveries, so request index {@code i} runs across
     * those deliveries while {@link #msg} retains the selected report's metadata. Per-request or
     * per-result values (comments, long names, priority) must come
     * from here, never from {@code msg.getRESPONSE().getORDER_OBSERVATION(i)}: on a report that
     * arrived in more than one message that lookup returned another request's comments, or none
     * (issue #6925, BUG-D09-01).</p>
     */
    ArrayList<ORU_R01_ORDER_OBSERVATION> orderObservations = null;

    private Integer storedReportId;

    /** A stored delivery could not be loaded or interpreted, so a single-message fallback would be incomplete. */
    static final class IncompleteHistoryException extends HL7Exception {
        private static final long serialVersionUID = 1L;

        private IncompleteHistoryException(Exception cause) {
            super("Could not read the complete Dynacare result history", cause);
        }
    }

    /** Keep the stored chart context available to configured parsers that delegate to the public initializer. */
    void init(String hl7Body, Integer selectedLab) throws HL7Exception {
        storedReportId = selectedLab;
        try {
            init(hl7Body);
        } finally {
            storedReportId = null;
        }
    }

    private static Parser deliveryParser() {
        Parser parser = new PipeParser();
        parser.setValidationContext(new NoValidation());
        return parser;
    }

    /** The list date comes from the selected message, independently of merged observations. */
    static String selectedServiceDate(String hl7Body) {
        GDMLHandler selected = new GDMLHandler();
        try {
            selected.msg = (ORU_R01) deliveryParser().parse(hl7Body.replaceAll("\n", "\r\n"));
            return selected.getServiceDate();
        } catch (HL7Exception invalid) {
            selected.logger.warn("Cannot read the service date of a Dynacare delivery");
            return null;
        }
    }

    @Override
    public void init(String hl7Body) throws HL7Exception {
        Integer selectedLab = storedReportId;
        Parser p = deliveryParser();
        msg = (ORU_R01) p.parse(hl7Body.replaceAll("\n", "\r\n"));
        var ownPid = msg.getRESPONSE().getPATIENT().getPID();
        List<String> labs;
        try {
            labs = getMatchingGDMLLabsByAccessionNo(hl7Body, selectedLab);
        } catch (RuntimeException unavailable) {
            throw new IncompleteHistoryException(unavailable);
        }
        Map<ObservationKey, List<OBX>> previousResults = new HashMap<>();
        supersededResults.clear();
        headers = new ArrayList<String>();
        obrSegMap = new LinkedHashMap<OBR, ArrayList<OBX>>();
        obrSegKeySet = new ArrayList<OBR>();
        orderObservations = new ArrayList<ORU_R01_ORDER_OBSERVATION>();

        for (String body : labs) {
            if (hl7Body.equals(body)) {
                addObservations(msg, previousResults);
            } else {
                try {
                    var historical = (ORU_R01) p.parse(body.replaceAll("\n", "\r\n"));
                    if (selectedLab != null || sameUnroutedPatient(ownPid, historical.getRESPONSE().getPATIENT().getPID())) {
                        addObservations(historical, previousResults);
                    }
                } catch (HL7Exception | RuntimeException unreadable) {
                    throw new IncompleteHistoryException(unreadable);
                }
            }
        }
    }

    private void addObservations(ORU_R01 delivery, Map<ObservationKey, List<OBX>> previousResults) throws HL7Exception {
        Map<ObservationKey, List<OBX>> deliveryResults = new HashMap<>();
        var response = delivery.getRESPONSE();
        for (int i = 0; i < response.getORDER_OBSERVATIONReps(); i++) {
            var order = response.getORDER_OBSERVATION(i);
            OBR obr = order.getOBR();
            var observations = obrSegMap.computeIfAbsent(obr, ignored -> new ArrayList<>());
            for (int j = 0; j < order.getOBSERVATIONReps(); j++) {
                OBX obx = order.getOBSERVATION(j).getOBX();
                observations.add(obx);
                ObservationKey key = ObservationKey.of(obr, obx);
                if (key != null) deliveryResults.computeIfAbsent(key, ignored -> new ArrayList<>()).add(obx);
            }
            obrSegKeySet.add(obr);
            orderObservations.add(order);
            String header = getString(obr.getUniversalServiceIdentifier().getAlternateIdentifier().getValue());
            if (!headers.contains(header)) headers.add(header);
        }
        deliveryResults.forEach((key, results) -> {
            List<OBX> previous = previousResults.put(key, results);
            if (previous != null) supersededResults.addAll(previous);
        });
    }

    /** Before the chart is confirmed, require the source's date of birth and exact primary XPN (PID-5). */
    private static boolean sameUnroutedPatient(PID incoming, PID previous) throws HL7Exception {
        String birth = incoming.getDateOfBirth().getTimeOfAnEvent().getValue();
        var name = incoming.getPatientName(0);
        return hasIdentityValue(birth) && birth.equals(previous.getDateOfBirth().getTimeOfAnEvent().getValue())
                && (hasIdentityValue(name.getFamilyName().getValue()) || hasIdentityValue(name.getGivenName().getValue()))
                && name.encode().equals(previous.getPatientName(0).encode())
                && Objects.equals(incoming.getSex().getValue(), previous.getSex().getValue());
    }

    private static boolean hasIdentityValue(String value) {
        // HL7 v2 uses two quotes to explicitly clear a value.
        return value != null && !value.isBlank() && !"\"\"".equals(value);
    }

    private final Set<OBX> supersededResults = new HashSet<>();

    /** Preserve historical results for display; file the latest delivery of an identified observation. */
    public boolean isCurrentMeasurement(int order, int result) {
        return !supersededResults.contains(observation(order, result).getOBX());
    }

    // An omitted OBX-14 inherits the collection time. OBR-22 is a report status change
    // time used for display only and can change when the lab sends a correction.
    private static String observationTime(OBR order, OBX result) throws HL7Exception {
        String observed = result.getDateTimeOfTheObservation().getTimeOfAnEvent().getValue();
        return hasIdentityValue(observed) ? observed : order.getObservationDateTime().getTimeOfAnEvent().getValue();
    }

    // HL7 identifies a result within its order by OBX-3 and OBX-4. Distinct specimens, panels
    // and observation times are independent. Repeated observations in one message all survive.
    private record ObservationKey(String placer, String filler, String panel, String collected,
                                  String identifier, String codingSystem, String subId, String observed) {
        private static final java.util.regex.Pattern FULL_TIMESTAMP = java.util.regex.Pattern.compile(
                "([0-9]{14})(?:\\.([0-9]{1,4}))?([+-][0-9]{4})?");
        private static final java.time.format.DateTimeFormatter HL7_SECONDS = java.time.format.DateTimeFormatter
                .ofPattern("uuuuMMddHHmmss").withResolverStyle(java.time.format.ResolverStyle.STRICT);

        static ObservationKey of(OBR order, OBX result) throws HL7Exception {
            var test = result.getObservationIdentifier();
            String identifier = test.getIdentifier().getValue();
            if (identifier == null || identifier.isBlank()) return null;
            // GDML also puts expanded test labels in OBX-3.3 (see getOBXNameLong).
            // A label such as "Glucose fasting" extends "Glucose" without changing its code.
            String system = test.getNameOfCodingSystem().getValue();
            String name = test.getText().getValue();
            if (system != null && hasIdentityValue(name) && system.startsWith(name + " ")) system = null;
            return new ObservationKey(order.getPlacerOrderNumber(0).encode(), order.getFillerOrderNumber().encode(),
                    order.getUniversalServiceIdentifier().getIdentifier().getValue(),
                    canonicalTime(order.getObservationDateTime().getTimeOfAnEvent().getValue()),
                    identifier, system, result.getObx4_ObservationSubID().getValue(),
                    canonicalTime(observationTime(order, result)));
        }

        private static String canonicalTime(String value) {
            if (value == null) return null;
            var match = FULL_TIMESTAMP.matcher(value);
            if (!match.matches()) return value;
            try {
                var time = java.time.LocalDateTime.parse(match.group(1), HL7_SECONDS);
                if (match.group(2) != null) {
                    time = time.withNano(Integer.parseInt((match.group(2) + "000000000").substring(0, 9)));
                }
                // A local time is kept separate from zoned times and less precise source values.
                return match.group(3) == null ? time.toString()
                        : time.toInstant(java.time.ZoneOffset.of(match.group(3))).toString();
            } catch (java.time.DateTimeException malformed) {
                return value;
            }
        }
    }

    /**
     * Methods to get information about the Observation Request
     */
    public int getOBRCount() {
        return (obrSegMap.size());
    }

    public int getOBXCount(int i) {
        return ((obrSegMap.get(obrSegKeySet.get(i))).size());
    }

    public String getOBRName(int i) {
        return ((obrSegKeySet.get(i)).getUniversalServiceIdentifier().getText().getValue());
    }

    public String getOBRIdentifier(int i) {
        return ((obrSegKeySet.get(i)).getUniversalServiceIdentifier().getCe1_Identifier().getValue());
    }

    public String getTimeStamp(int i, int j) {
        try {
            String ret = observationTime(obrSegKeySet.get(i), observation(i, j).getOBX());
            if (!hasIdentityValue(ret)) {
                ret = (obrSegKeySet.get(i)).getResultsRptStatusChngDateTime().getTimeOfAnEvent().getValue();
            }
            return (formatDateTime(getString(ret)));
        } catch (Exception e) {
            logger.error("Exception retrieving timestamp", e);
            return ("");
        }
    }

    public boolean isOBXAbnormal(int i, int j) {
        String abnormalFlag = MessageHandler.effectiveFlag(getOBXAbnormalFlag(i, j));
        if (abnormalFlag.equals("") || abnormalFlag.equals("N"))
            return (false);
        else
            return (true);
    }


    public String getOBXAbnormalFlag(int i, int j) {

        try {

            return MessageHandler.abnormalFlags(observation(i, j).getOBX().getAbnormalFlags());
        } catch (Exception e) {
            logger.error("Exception retrieving abnormal flag", e);
            return ("");
        }
    }

    public String getObservationHeader(int i, int j) {
        try {
            return (getString((obrSegKeySet.get(i)).getUniversalServiceIdentifier().getAlternateIdentifier().getValue()));
        } catch (Exception e) {
            logger.error("Exception gettin header", e);
            return ("");
        }
    }

    public String getOBXIdentifier(int i, int j) {

        try {

            Segment obxSeg = ((obrSegMap.get(obrSegKeySet.get(i))).get(j));
            String ident = getString(getComponent(obxSeg, 3, 0, 1));

            return (ident);
        } catch (Exception e) {
            logger.error("error returning obx identifier", e);
            return ("");
        }
    }


    public String getOBXValueType(int i, int j) {
        String ret = "";
        try {
            OBX obxSeg = (obrSegMap.get(obrSegKeySet.get(i))).get(j);
            ret = obxSeg.getValueType().getValue();
        } catch (Exception e) {
            logger.error("Error returning OBX name", e);
        }

        return ret;
    }

    /** A comment row (value type FT) has no name; the views print its text elsewhere or as plain text. */
    @Override
    public boolean isOBXNameWithheld(int i, int j) {
        return "FT".equals(getOBXValueType(i, j));
    }

    public String getOBXName(int i, int j) {
        String ret = "";
        try {
            // leave the name blank if the value type is 'FT' this is because it
            // is a comment, if the name is blank the obx segment will not be displayed
            OBX obxSeg = (obrSegMap.get(obrSegKeySet.get(i))).get(j);
            if (!obxSeg.getValueType().getValue().equals("FT"))
                ret = getString(obxSeg.getObservationIdentifier().getText().getValue());
        } catch (Exception e) {
            logger.error("Error returning OBX name", e);
        }

        return ret;
    }


    public String getOBXNameLong(int i, int j) {
        String ret = "";
        try {
            ret = getString(observation(i, j).getOBX().getObservationIdentifier().getComponent(2).toString());
        } catch (Exception e) {
            logger.error("Error returning OBX test name", e);
        }

        return ret;
    }

    /** The OBX segment for the {@link MessageHandler} ED.5/ED.4 accessors; see {@link EdObservationValue}. */
    @Override
    public Segment getOBXSegment(int i, int j) throws Exception {
        return obrSegMap.get(obrSegKeySet.get(i)).get(j);
    }

    public String getOBXResult(int i, int j) {

        String result = "";
        try {

            Segment obx = getOBXSegment(i, j);
            result = TextObservationValue.read(obx, repetition -> getComponent(obx, 5, repetition, 1), this::getString);

            // format the result
            if (result.endsWith("."))
                result = result.substring(0, result.length() - 1);

        } catch (Exception e) {
            logger.error("Exception returning result", e);
        }
        return result;
    }

    public String getOBXReferenceRange(int i, int j) {
        String ret = "";
        try {

            OBX obxSeg = (obrSegMap.get(obrSegKeySet.get(i))).get(j);

            // If the units are not specified use the formatted reference range
            // which will usually contain the units as well

            if (getOBXUnits(i, j).equals(""))
                ret = getString(getComponent(obxSeg, 7, 0, 2));

            // may have to fall back to original reference range if the second
            // component is empty
            if (ret.equals("")) {
                ret = getString(obxSeg.getReferencesRange().getValue());
                if (!ret.equals("")) {
                    // format the reference range if using the unformatted one
                    String[] ranges = ret.split("-");
                    for (int k = 0; k < ranges.length; k++) {
                        if (ranges[k].endsWith("."))
                            ranges[k] = ranges[k].substring(0, ranges[k].length() - 1);
                    }

                    if (ranges.length > 1) {
                        if (ranges[0].contains(">") || ranges[0].contains("<"))
                            ret = ranges[0] + "= " + ranges[1];
                        else
                            ret = ranges[0] + " - " + ranges[1];
                    } else if (ranges.length == 1) {
                        ret = ranges[0] + " -";
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Exception retrieving reception range", e);
        }
        return ret.replaceAll("\\\\\\.br\\\\", "");
    }

    public String getOBXUnits(int i, int j) {
        String ret = "";
        try {
            OBX obxSeg = (obrSegMap.get(obrSegKeySet.get(i))).get(j);
            ret = getString(obxSeg.getUnits().getIdentifier().getValue());

            // if there are no units specified check the formatted reference
            // range for the units
            if (ret.equals("")) {
                ret = getString(getComponent(obxSeg, 7, 0, 2));

                // only display units from the formatted reference range if they
                // have not already been displayed as the reference range
                if (ret.contains("-") || ret.contains("<") || ret.contains(">") || ret.contains("NEGATIVE"))
                    ret = "";
            }
        } catch (Exception e) {
            logger.error("Exception retrieving units", e);
        }
        return ret.replaceAll("\\\\\\.br\\\\", "");
    }

    public String getOBXResultStatus(int i, int j) {
        try {

            // result status is stored in the wrong field.... i think
            return (getString(((obrSegMap.get(obrSegKeySet.get(i))).get(j)).getNatureOfAbnormalTest().getValue()));
        } catch (Exception e) {
            logger.error("Exception retrieving results status", e);
            return ("");
        }
    }

    public int getOBXFinalResultCount() {
        int obrCount = getOBRCount();
        int count = 0;
        for (int i = 0; i < obrCount; i++) {
            //note - this is assuming every returned OBX is FINAL in GDML labs (which is understood to be the case)
            count += getOBXCount(i);
        }

        return count;
    }

    /**
     * Retrieve the possible segment headers from the OBX fields
     */
    public ArrayList<String> getHeaders() {
        return headers;
    }

    /**
     * Methods to get information from observation notes
     */
    public int getOBRCommentCount(int i) {
        int count = 0;

        for (int j = 0; j < getOBXCount(i); j++) {
            if (getString(((obrSegMap.get(obrSegKeySet.get(i))).get(j)).getValueType().getValue()).equals("FT"))
                count++;
        }

        return count;

    }

    public String getOBRComment(int i, int j) {
        String comment = "";

        // update j to the number of the comment not the index of a comment array
        j++;
        try {
            int obxCount = getOBXCount(i);
            int count = 0;
            int l = 0;
            OBX obxSeg = null;

            while (l < obxCount && count < j) {

                obxSeg = (obrSegMap.get(obrSegKeySet.get(i))).get(l);
                if (getString(obxSeg.getValueType().getValue()).equals("FT")) {
                    count++;
                }
                l++;

            }
            l--;

            int k = 0;

            String nextComment = getComponent(obxSeg, 5, k, 1);

            while (nextComment != null) {
                comment = comment + getString(nextComment).replaceAll("\\\\\\.br\\\\", "<br />");
                k++;
                nextComment = getComponent(obxSeg, 5, k, 1);
            }

        } catch (Exception e) {
            logger.error("getOBRComment error", e);
            comment = "";
        }
        return comment;
    }

    /**
     * Methods to get information from observation notes
     */
/*
    public int getOBXCommentCount(int i, int j){
        int count = 0;
        try{
            String comment = "";
            OBX obxSeg = ( obrSegMap.get(obrSegKeySet.get(i))).get(j);
            while(comment != null){
                count++;
                comment = Terser.get(obxSeg,7,count,1,1);
                if (comment == null)
                    comment = Terser.get(obxSeg,7,count,2,1);
            }
            count--;

        }catch(Exception e){
            logger.error("Exception retrieving obx comment count", e);
            count = 0;
        }
        return count;
    }

    public String getOBXComment(int i, int j, int k){
        String comment = "";
        try{
            k++;

            OBX obxSeg = ( obrSegMap.get(obrSegKeySet.get(i))).get(j);
            comment = getComponent(obxSeg, 7, k, 1);
            if (comment == null)
                comment = getComponent(obxSeg, 7, k, 2);

        }catch(Exception e){
            logger.error("Cannot return comment", e);
        }
        return getString(comment).replaceAll("\\\\\\.br\\\\", "<br />");
    }
  */
    public int getOBXCommentCount(int i, int j) {
        try {
            int segments = observation(i, j).getNTEReps();
            return segments == 1 && getOBXComment(i, j, 0).isEmpty() ? 0 : segments;
        } catch (Exception e) {
            return (0);
        }
    }

    public String getOBXComment(int i, int j, int k) {
        try {
            return (MessageHandler.commentText(observation(i, j).getNTE(k).getComment()));
        } catch (Exception e) {
            return ("");
        }
    }

    /**
     * The result group behind request {@code i}, result {@code j} of the merged report, in
     * whichever stored message carried it.
     *
     * @param i request index across every merged message, as counted by {@link #getOBRCount()}
     * @param j result index within that request
     * @return the group holding the result's OBX and its NTE comments
     */
    private ORU_R01_OBSERVATION observation(int i, int j) {
        return orderObservations.get(i).getOBSERVATION(j);
    }


    /**
     * Methods to get information about the patient
     */
    public String getPatientName() {
        return (getFirstName() + " " + getLastName());
    }

    public String getFirstName() {
        return (getString(msg.getRESPONSE().getPATIENT().getPID().getPatientName(0).getGivenName().getValue()));
    }

    public String getLastName() {
        return (getString(msg.getRESPONSE().getPATIENT().getPID().getPatientName(0).getFamilyName().getValue()));
    }

    public String getDOB() {
        try {
            return DefaultGenericHandler.birthDateAsSent(msg.getRESPONSE().getPATIENT().getPID().getDateOfBirth().getTimeOfAnEvent().getValue());
        } catch (Exception e) {
            logger.error("Exception retrieving DOB", e);
            return ("");
        }
    }

    public String getAge() {
        String age = "N/A";
        String dob = getDOB();
        // The parser of dates would read "10-05-1980" as a day in the year 10.
        if (!dob.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return age;
        }
        try {
            // Some examples
            DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            java.util.Date dobDate = formatter.parse(dob);
            java.util.Date serviceDate = formatter.parse(getServiceDate());
            age = UtilDateUtilities.calcAgeAtDate(dobDate, serviceDate);
        } catch (ParseException e) {
            logger.error("Could not get age: {}", LogSafe.exceptionTrace(e));

        }
        return age;
    }

    public String getSex() {
        return (getString(msg.getRESPONSE().getPATIENT().getPID().getSex().getValue()));
    }

    public String getHealthNum() {
        return (getString(msg.getRESPONSE().getPATIENT().getPID().getPatientIDExternalID().getID().getValue()));
    }

    public String getHomePhone() {
        String phone = "";
        int i = 0;
        try {
            while (!getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue()).equals("")) {
                if (i == 0) {
                    phone = getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue());
                } else {
                    phone = phone + ", " + getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue());
                }
                i++;
            }
            return (phone);
        } catch (Exception e) {
            logger.error("Could not return phone number", e);

            return ("");
        }
    }

    public String getWorkPhone() {
        String phone = "";
        int i = 0;
        try {
            while (!getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue()).equals("")) {
                if (i == 0) {
                    phone = getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue());
                } else {
                    phone = phone + ", " + getString(msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue());
                }
                i++;
            }
            return (phone);
        } catch (Exception e) {
            logger.error("Could not return phone number", e);

            return ("");
        }
    }

    public String getPatientLocation() {
        try {
            if (msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getObr39_CollectorSCommentReps() != 0) {
                return (getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getObr39_CollectorSComment(0).getCe1_Identifier().getValue()));
            }
        } catch (RuntimeException e) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(e);
            logger.error("Error", e);
        }
        return (getString(msg.getMSH().getSendingFacility().getNamespaceID().getValue()));
    }

    public String getServiceDate() {
        try {
            return (formatDateTime(getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getObservationDateTime().getTimeOfAnEvent().getValue())));
        } catch (Exception e) {
            logger.error("Exception retrieving service date", e);
            return ("");
        }
    }

    public String getRequestDate(int i) {
        try {
            String ret = (obrSegKeySet.get(i)).getRequestedDateTime().getTimeOfAnEvent().getValue();
            return (formatDateTime(getString(ret)));
        } catch (Exception e) {
            logger.error("Exception retrieving request date", e);
            return ("");
        }
    }

    public String getOrderStatus() {
        // gdml won't send pending labs... they'll send only the final parts of the
        // labs
        return ("F");
    }

    public String getClientRef() {
        /*String docNum = "";
        int i=0;
        try{
            while(!getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i).getIDNumber().getValue()).equals("")){
                if (i==0){
                    docNum = getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i).getIDNumber().getValue());
                }else{
                    docNum = docNum + ", " + getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i).getIDNumber().getValue());
                }
                i++;
            }
            return(docNum);
        }catch(Exception e){
            logger.error("Could not return doctor id numbers", e);

            return("");
        }*/
        try {
            return (getString(msg.getRESPONSE().getPATIENT().getPID().getPatientIDInternalID(0).getAssigningAuthority().getNamespaceID().getValue()));
        } catch (Exception e) {
            logger.error("Could not return accession num: ", e);
            return ("");
        }
    }

    public String getAccessionNum() {
        try {
            return (getString(msg.getRESPONSE().getPATIENT().getPID().getPatientIDInternalID(0).getID().getValue()));
        } catch (Exception e) {
            logger.error("Could not return accession num: ", e);
            return ("");
        }
    }

    public String getDocName() {
        String docName = "";
        int i = 0;
        try {
            while (!getFullDocName(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i)).equals("")) {
                if (i == 0) {
                    docName = getFullDocName(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i));
                } else {
                    docName = docName + ", " + getFullDocName(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i));
                }
                i++;
            }
            return (docName);
        } catch (Exception e) {
            logger.error("Could not return doctor names", e);

            return ("");
        }
    }

    public String getCCDocs() {

        String docNames = "";

        try {
            Terser terser = new Terser(msg);

            String givenName = terser.get("/.ZDR(0)-4-1");
            String middleName = terser.get("/.ZDR(0)-4-3");
            String familyName = terser.get("/.ZDR(0)-4-2");

            int i = 1;
            while (givenName != null) {

                if (i == 1)
                    docNames = givenName;
                else
                    docNames = docNames + ", " + givenName;

                if (middleName != null)
                    docNames = docNames + " " + middleName;
                if (familyName != null)
                    docNames = docNames + " " + familyName;

                givenName = terser.get("/.ZDR(" + i + ")-4-1");
                middleName = terser.get("/.ZDR(" + i + ")-4-3");
                familyName = terser.get("/.ZDR(" + i + ")-4-2");

                i++;
            }

            return (docNames);

        } catch (Exception e) {
            //ignore error... it will occur when the zdr segment is not present
            //logger.error("Could not retrieve cc'd docs", e);
            return ("");
        }

    }

    public ArrayList<String> getDocNums() {
        String docNum = "";
        ArrayList<String> nums = new ArrayList<String>();
        int i = 0;
        try {

            //requesting client number
            docNum = msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i).getIDNumber().getValue();
            if (docNum != null) {
                nums.add(docNum);
            }

            //cc'd docs numbers
            Terser terser = new Terser(msg);
            String num = terser.get("/.ZDR(0)-3-1");
            i = 1;
            while (num != null) {
                if (!num.equals(docNum))
                    nums.add(num);
                num = terser.get("/.ZDR(" + i + ")-3-1");
                i++;
            }

        } catch (Exception e) {
            //ignore error... it will occur when the zdr segment is not present
            //logger.error("Could not return numbers", e);
        }

        return (nums);
    }

    public String audit() {
        return "";
    }

    public String getFillerOrderNumber() {
        return "";
    }

    public String getNteForOBX(int i, int j) {
        return "";
    }

    public String getMsgType() {
        return ("GDML");
    }

    public String getMsgDate() {
        return (formatDateTime(msg.getMSH().getDateTimeOfMessage().getTimeOfAnEvent().getValue()));
    }

    public String getMsgPriority() {
        String priority = "R";
        for (int i = 0; i < getOBRCount(); i++) {
            try {
                if (getString(obrSegKeySet.get(i).getPriority().getValue()).equals("S")) {
                    priority = "S";
                    break;
                }
            } catch (Exception e) {
                logger.error("Error finding priority", e);
            }
        }

        return priority;
    }


    private List<String> getMatchingGDMLLabsByAccessionNo(String hl7Body, Integer selectedLab) {
        // Match the date MessageUploader stores for grouping. MSH-7 is not a result's collection time.
        String serviceDate = getServiceDate();
        Date selectedDate = ObservationTime.parse(serviceDate.isEmpty() ? getMsgDate() : serviceDate);
        if (selectedDate == null) return List.of(hl7Body);
        var history = SpringUtils.getBean(Hl7TextInfoDao.class)
                .findGdmlHistory(getAccessionNum(), getPatientLocation(), getHealthNum(), selectedLab);
        Map<String, String> parts = new LinkedHashMap<>();
        for (var delivery : history) {
            String body = new String(java.util.Base64.getMimeDecoder().decode(delivery.encodedMessage()), StandardCharsets.UTF_8);
            Date date = ObservationTime.parse(delivery.observationDate());
            if (date != null && (date.before(selectedDate) ? UtilDateUtilities.getNumMonths(date, selectedDate)
                    : UtilDateUtilities.getNumMonths(selectedDate, date)) < 4) {
                parts.putIfAbsent(Hl7Utils.reportContentIdentity(body), body);
            }
        }
        // Keep transport retries at their first delivery, even with a fresh message time or control ID.
        // A genuinely new delivery contributes its observations after all prior deliveries.
        parts.putIfAbsent(Hl7Utils.reportContentIdentity(hl7Body), hl7Body);
        return List.copyOf(parts.values());
    }

    protected ArrayList<String> getMatchingGDMLLabs(String hl7Body) {
        Base64 base64 = new Base64(0);
        ArrayList<String> ret = new ArrayList<String>();
        int monthsBetween = 0;
        Hl7TextInfoDao hl7TextInfoDao = (Hl7TextInfoDao) SpringUtils.getBean(Hl7TextInfoDao.class);

        try {
            List<Hl7TextMessageInfo> matchingLabs = hl7TextInfoDao.getMatchingLabs(hl7Body);
            for (Hl7TextMessageInfo l : matchingLabs) {
                Date dateA = UtilDateUtilities.StringToDate(l.labDate_A, "yyyy-MM-dd hh:mm:ss");
                Date dateB = UtilDateUtilities.StringToDate(l.labDate_B, "yyyy-MM-dd hh:mm:ss");
                if (dateA.before(dateB)) {
                    monthsBetween = UtilDateUtilities.getNumMonths(dateA, dateB);
                } else {
                    monthsBetween = UtilDateUtilities.getNumMonths(dateB, dateA);
                }
                if (monthsBetween < 4) {
                    ret.add(new String(base64.decode(l.message.getBytes("ASCII")), "ASCII"));
                }
                if (l.lab_no_A == l.lab_no_B)
                    break;
            }


        } catch (Exception e) {
            logger.error("Exception in HL7 getMatchingLabs: ", e);
        }

        // if there have been no labs added to the database yet just return this
        // lab
        if (ret.size() == 0)
            ret.add(hl7Body);
        return ret;
    }

    private String getFullDocName(XCN docSeg) {
        String docName = "";

        if (docSeg.getPrefixEgDR().getValue() != null)
            docName = docSeg.getPrefixEgDR().getValue();

        if (docSeg.getGivenName().getValue() != null) {
            if (docName.equals(""))
                docName = docSeg.getGivenName().getValue();
            else
                docName = docName + " " + docSeg.getGivenName().getValue();

        }
        if (docSeg.getMiddleInitialOrName().getValue() != null) {
            if (docName.equals(""))
                docName = docSeg.getMiddleInitialOrName().getValue();
            else
                docName = docName + " " + docSeg.getMiddleInitialOrName().getValue();

        }
        if (docSeg.getFamilyName().getValue() != null) {
            if (docName.equals(""))
                docName = docSeg.getFamilyName().getValue();
            else
                docName = docName + " " + docSeg.getFamilyName().getValue();

        }
        if (docSeg.getSuffixEgJRorIII().getValue() != null) {
            if (docName.equals(""))
                docName = docSeg.getSuffixEgJRorIII().getValue();
            else
                docName = docName + " " + docSeg.getSuffixEgJRorIII().getValue();
        }
        if (docSeg.getDegreeEgMD().getValue() != null) {
            if (docName.equals(""))
                docName = docSeg.getDegreeEgMD().getValue();
            else
                docName = docName + " " + docSeg.getDegreeEgMD().getValue();
        }

        return (docName);
    }


    private String formatDateTime(String plain) {
        if (plain == null || plain.trim().equals("")) return "";
        var timestamp = DISPLAY_TIMESTAMP.matcher(plain.trim());
        if (!timestamp.matches()) return "";
        String displayed = timestamp.group(1);

        String dateFormat = "yyyyMMddHHmmss";
        dateFormat = dateFormat.substring(0, displayed.length());
        String stringFormat = "yyyy-MM-dd HH:mm:ss";
        stringFormat = stringFormat.substring(0, stringFormat.lastIndexOf(dateFormat.charAt(dateFormat.length() - 1)) + 1);

        Date date = UtilDateUtilities.StringToDate(displayed, dateFormat);
        return UtilDateUtilities.DateToString(date, stringFormat);
    }

    private String getString(String retrieve) {
        if (retrieve != null) {
            return (retrieve.trim());
        } else {
            return ("");
        }
    }

    private String getComponent(Segment seg, int i, int j, int k) throws HL7Exception {
        //track "&" in field and process accordingly, & = sub-component separator in HL7
        String field = Terser.get(seg, i, j, k, 1);

        if (field != null) {
            int subIndex = 2;
            String nextSub = Terser.get(seg, i, j, k, subIndex);

            while (nextSub != null) {
                field += "&" + getString(nextSub);
                nextSub = Terser.get(seg, i, j, k, ++subIndex);
            }
        }
        return field;
    }

    /** The remarks about the patient as a whole: NTE-3 of each note after the PID segment, numbered, one to a line. */
    public String getNteForPID() {
        try {
            var patient = msg.getRESPONSE().getPATIENT();
            List<String> remarks = new ArrayList<>();
            for (int i = 0; i < patient.getNTEReps(); i++) {
                String remark = MessageHandler.commentText(patient.getNTE(i).getComment()).trim();
                if (!remark.isEmpty()) remarks.add((remarks.size() + 1) + "-" + remark);
            }
            return String.join("<br />", remarks);
        } catch (Exception e) {
            logger.error("Could not generate nte segment for patient", e);
            return "";
        }
    }

    /*
     * for OMD validation (imported files)
     */
    public boolean isTestResultBlocked(int i, int j) {
        try {
            Segment obxSeg = ((obrSegMap.get(obrSegKeySet.get(i))).get(j));
            String status = getString(getComponent(obxSeg, 13, 0, 1));

            return "BLOCKED".equals(status);
        } catch (Exception e) {
            logger.error("error returning obx identifier", e);
            return false;
        }
    }

}
