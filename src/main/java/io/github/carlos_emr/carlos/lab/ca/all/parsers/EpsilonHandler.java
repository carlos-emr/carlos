/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.util.ArrayList;
import java.time.YearMonth;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import ca.uhn.hl7v2.HL7Exception;
import io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.v23.group.ORU_R01_ORDER_OBSERVATION;
import ca.uhn.hl7v2.model.v23.group.ORU_R01_RESPONSE;
import ca.uhn.hl7v2.model.v23.message.ORU_R01;
import ca.uhn.hl7v2.model.v23.segment.OBR;
import ca.uhn.hl7v2.model.v23.segment.OBX;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Parser for Epsilon / MedHealth ({@code EPSILON}) HL7 v2.3 ORU^R01 lab messages.
 *
 * <p>Epsilon parses the message as a structured {@link ORU_R01} and reads most values from that
 * typed model (this class's {@code msg}, which hides {@link DefaultGenericHandler#msg}). Accessors
 * it inherits unchanged ({@code getOBRCount}, {@code getOBXCount}, {@code getOBXValueType},
 * {@code getOBXIdentifier}, the embedded-document accessors, the patient getters, ...) read the
 * superclass's {@code msg}, {@code terser} and {@code obrGroups}, so {@link #init(String)} fills
 * those from the same parsed message. Without them the lab views and the CDS export saw no OBR
 * groups and uploads failed on the patient name (#4124).</p>
 *
 * <p>Only the first {@code RESPONSE} (patient) group is exposed, as every other accessor here
 * reads {@code msg.getRESPONSE()}; the uploader stores one message per PID
 * ({@code Utilities.separateMessages}), so a stored lab has a single patient group.</p>
 *
 * @since 2026-02-03
 */
public class EpsilonHandler extends DefaultGenericHandler {
    private ORU_R01 msg = null;
    private static Logger logger = MiscUtils.getLogger();

    public String getString(String s) {
        return s != null ? s : "";
    }

    /**
     * Formats an HL7 {@code TS} value like the other generic handlers ({@code yyyy-MM-dd HH:mm:ss},
     * truncated to the precision sent), which is what the lab views show and what
     * {@code MessageUploader} expects. Fractional seconds and a timezone
     * offset, which v2.3 allows after the date and time, are dropped first (see
     * {@link #timestampDigits(String)}). A value that is not a valid {@code TS}, or that the shared
     * formatter still cannot read, is returned trimmed rather than dropped, as this handler always
     * returned it raw.
     */
    @Override
    public String formatDateTime(String s) {
        if (s == null || s.trim().isEmpty()) {
            return "";
        }
        String digits = timestampDigits(s);
        if (digits.isEmpty()) {
            return s.trim();
        }
        try {
            String formatted = super.formatDateTime(digits);
            return formatted.isEmpty() ? s.trim() : formatted;
        } catch (RuntimeException unreadable) {
            return s.trim();
        }
    }

    /**
     * HL7 v2.3 {@code TS}: {@code YYYY[MM[DD[HH[MM[SS[.S[S[S[S]]]]]]]]][+/-ZZZZ]}. Only a value that
     * matches it whole, with every field in range, is normalised, so a malformed one
     * ({@code 201204garbage}, {@code 202613011200}) is never read as a different valid date.
     */
    private static final Pattern HL7_TIMESTAMP =
            Pattern.compile("(\\d{4}(?:\\d{2}){0,5})(?:\\.\\d{1,4})?(?:[+-]\\d{4})?");

    /**
     * The {@code YYYY[MM[DD[HH[MM[SS]]]]]} digits of an HL7 v2.3 {@code TS} value, without the
     * fractional seconds and offset the shared {@code yyyyMMddHHmmss} pattern cannot read; empty
     * when the whole value is not a valid {@code TS}, so callers keep it as sent.
     */
    static String timestampDigits(String ts) {
        if (ts == null) {
            return "";
        }
        Matcher matcher = HL7_TIMESTAMP.matcher(ts.trim());
        if (!matcher.matches()) {
            return "";
        }
        String digits = matcher.group(1);
        // The shared formatter parses leniently (month 13 rolls into next year), so an
        // out-of-range field would become a different, valid-looking clinical date.
        return isValidDateTime(digits) ? digits : "";
    }

    /** Whether each field present in {@code YYYY[MM[DD[HH[MM[SS]]]]]} is in range, the day for its month. */
    private static boolean isValidDateTime(String digits) {
        int year = Integer.parseInt(digits.substring(0, 4));
        if (digits.length() >= 6) {
            int month = Integer.parseInt(digits.substring(4, 6));
            if (month < 1 || month > 12) {
                return false;
            }
            if (digits.length() >= 8 && !YearMonth.of(year, month).isValidDay(Integer.parseInt(digits.substring(6, 8)))) {
                return false;
            }
        }
        return field(digits, 8, 23) && field(digits, 10, 59) && field(digits, 12, 59);
    }

    /** Whether the two-digit field at {@code start}, when present, is at most {@code max}. */
    private static boolean field(String digits, int start, int max) {
        return digits.length() < start + 2 || Integer.parseInt(digits.substring(start, start + 2)) <= max;
    }

    @Override
    public String getMsgType() {
        return "EPSILON";
    }

    @Override
    public void init(String hl7Body) throws HL7Exception {
        if (hl7Body.startsWith("MSH")) {
            int index = 0;
            for (int i = 0; i < 11; i++)
                index = hl7Body.indexOf('|', index + 1);
            int tmp = index + 1;
            String tmph = hl7Body.substring(0, tmp);
            index = hl7Body.indexOf('|', index + 1);
            if (hl7Body.substring(tmp, index).trim().length() == 0)
                hl7Body = tmph + "2.3" + hl7Body.substring(index);
        }
        Parser p = new PipeParser();
        p.setValidationContext(new NoValidation());
        msg = (ORU_R01) p.parse(hl7Body.replaceAll("\n", "\r\n"));

        // The inherited accessors read the superclass's message, terser and OBR/OBX groups.
        // DefaultGenericHandler builds its groups by walking the root of a flat message, which a
        // structured ORU_R01 does not have, so build them from the typed groups instead.
        super.msg = msg;
        terser = new Terser(msg);
        // The inherited comment and NTE lookups read the segment names built here, not in super.init.
        segmentNames = GenericSegmentNames.of(terser.getFinder().getRoot());
        obrGroups = new ArrayList<ArrayList<Segment>>();
        ORU_R01_RESPONSE response = msg.getRESPONSE();
        for (int i = 0; i < response.getORDER_OBSERVATIONReps(); i++) {
            ORU_R01_ORDER_OBSERVATION order = response.getORDER_OBSERVATION(i);
            ArrayList<Segment> obxSegs = new ArrayList<Segment>();
            for (int j = 0; j < order.getOBSERVATIONReps(); j++) {
                obxSegs.add(order.getOBSERVATION(j).getOBX());
            }
            obrGroups.add(obxSegs);
        }
    }

    /**
     * OBR-4 text (falling back to the identifier) of the {@code i}th order. The inherited version
     * looks up {@code OBR2}, {@code OBR3}, ... at the root of a flat message, which a structured
     * ORU_R01 does not have.
     */
    @Override
    public String getOBRName(int i) {
        try {
            OBR obr = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBR();
            String name = getString(Terser.get(obr, 4, 0, 2, 1)).trim();
            return name.isEmpty() ? getString(Terser.get(obr, 4, 0, 1, 1)).trim() : name;
        } catch (Exception e) {
            return "";
        }
    }

    /** OBR-4 identifier of the {@code i}th order; see {@link #getOBRName(int)}. */
    @Override
    public String getOBRIdentifier(int i) {
        try {
            return getString(Terser.get(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBR(), 4, 0, 1, 1)).trim();
        } catch (Exception e) {
            return "";
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String getOBXResultStatus(int i, int j) {
        String status = "";
        try {
            status = getString(msg.getRESPONSE().getORDER_OBSERVATION(i)
                    .getOBSERVATION(j).getOBX().getObservResultStatus()
                    .getValue());
            if (status.equalsIgnoreCase("I"))
                status = "Pending";
            else if (status.equalsIgnoreCase("F"))
                status = "Final";
        } catch (Exception e) {
            logger.error("Error retrieving obx result status", e);
            return status;
        }
        return status;
    }

    @Override
    public String getOrderStatus() {
        try {
            return (getString(msg.getRESPONSE().getORDER_OBSERVATION(0)
                    .getOBR().getResultStatus().getValue()));
        } catch (Exception e) {
            return ("");
        }
    }

    @Override
    public String getMsgPriority() {
        try {
            return msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR()
                    .getPriority().getValue();
        } catch (RuntimeException e) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(e);
            return ("");
        }
    }

    @Override
    public String getServiceDate() {
        try {
            return (formatDateTime(getString(Terser.get(msg.getRESPONSE()
                    .getORDER_OBSERVATION(0).getOBR(), 6, 0, 1, 1))));
        } catch (Exception e) {
            return ("");
        }
    }

    @Override
    public boolean isOBXAbnormal(int i, int j) {
        // HL7 table 0078: an empty flag or N is normal, as in DefaultGenericHandler. The uploader
        // marks the whole report abnormal from this, so N (or repeated N~N) must not count.
        String flag = MessageHandler.effectiveFlag(getOBXAbnormalFlag(i, j));
        return !flag.isEmpty() && !flag.equals("N");
    }

    @Override
    public String getAccessionNum() {
        String accessionNum = "";
        try {
            accessionNum = getString(msg.getRESPONSE().getORDER_OBSERVATION(0)
                    .getOBR().getPlacerOrderNumber(0).getEntityIdentifier()
                    .getValue());
            if (msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR()
                    .getFillerOrderNumber().getEntityIdentifier().getValue() != null) {
                accessionNum = accessionNum
                        + (accessionNum != null && accessionNum.trim().length() > 0 ? ", " : "")
                        + getString(msg.getRESPONSE().getORDER_OBSERVATION(0)
                        .getOBR().getFillerOrderNumber()
                        .getEntityIdentifier().getValue());
            }
            return (accessionNum);
        } catch (Exception e) {
            logger.error("Could not return accession number", e);
            return ("");
        }
    }

    @Override
    public String getObservationHeader(int i, int j) {
        try {

            return getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservationIdentifier().getText().getValue()).trim();

        } catch (Exception e) {
            return ("");
        }
    }

    @Override
    public String getTimeStamp(int i, int j) {
        try {
            return (formatDateTime(getString(msg.getRESPONSE()
                    .getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX()
                    .getDateTimeOfTheObservation().getTimeOfAnEvent()
                    .getValue())));
        } catch (Exception e) {
            return ("");
        }
    }

    String delimiter = "  ";
    char bl = ' ';

    public String getAuditLine(String procDate, String procTime, String logId,
                               String formStatus, String formType, String accession, String hcNum,
                               String hcVerCode, String patientName, String orderingClient,
                               String messageDate, String messageTime) {
        logger.info("Getting Audit Line");

        return getPaddedString(procDate, 11, bl) + delimiter
                + getPaddedString(procTime, 8, bl) + delimiter
                + getPaddedString(logId, 7, bl) + delimiter
                + getPaddedString(formStatus, 1, bl) + delimiter
                + getPaddedString(formType, 1, bl) + delimiter
                + getPaddedString(accession, 9, bl) + delimiter
                + getPaddedString(hcNum, 10, bl) + delimiter
                + getPaddedString(hcVerCode, 2, bl) + delimiter
                + getPaddedString(patientName, 61, bl) + delimiter
                + getPaddedString(orderingClient, 8, bl) + delimiter
                + getPaddedString(messageDate, 11, bl) + delimiter
                + getPaddedString(messageTime, 8, bl) + "\n\r";

    }

    String getPaddedString(String originalString, int length, char paddingChar) {
        StringBuilder str = new StringBuilder(length);
        str.append(originalString);

        for (int i = str.length(); i < length; i++) {
            str.append(paddingChar);
        }

        return str.substring(0, length);
    }

    public String getHealthNumVersion() {
        try {
            return (getString(Terser.get(msg.getRESPONSE().getPATIENT()
                    .getPID(), 4, 0, 2, 1)));
        } catch (HL7Exception e) {
            return "";
        }
    }

    @Override
    public String getMsgDate() {
        try {
            return formatDateTime(msg.getMSH().getDateTimeOfMessage().getTimeOfAnEvent().getValue());
        } catch (Exception e) {
            logger.error("Error of parsing message date :", e);
        }
        return "";
    }

    public Date getMsgDateAsDate() {
        Date date = null;
        try {
            // getMsgDate() is formatted for display; parse the digits of the raw MSH-7 value.
            date = getDateTime(timestampDigits(msg.getMSH().getDateTimeOfMessage().getTimeOfAnEvent().getValue()));
        } catch (Exception e) {
            logger.error("Error of parsing message date :", e);
        }
        return date;
    }

    private Date getDateTime(String plain) {
        String dateFormat = "yyyyMMddHHmmss";
        dateFormat = dateFormat.substring(0, plain.length());
        Date date = UtilDateUtilities.StringToDate(plain, dateFormat);
        return date;
    }

    public String getUnescapedName() {
        return getLastName() + "^" + getFirstName() + "^" + getMiddleName();
    }

    private String getMiddleName() {
        return (getString(msg.getRESPONSE().getPATIENT().getPID()
                .getMotherSMaidenName().getMiddleInitialOrName().getValue()));
    }

    @Override
    public String getPatientLocation() {
        return (getString(msg.getMSH().getSendingApplication().getNamespaceID().getValue()));
    }


    @Override
    public String audit() {
        return "";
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
            OBX obxSeg = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
            if ((obxSeg.getValueType().getValue() != null) && (!obxSeg.getValueType().getValue().equals("FT")))
                ret = getString(obxSeg.getObservationIdentifier().getText().getValue());
        } catch (Exception e) {
            logger.error("Error returning OBX name", e);
        }

        return ret;
    }

    public String getOBXResult(int i, int j) {

        String result = "";
        try {

            Terser terser = new Terser(msg);
            result = TextObservationValue.read(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX(), this::getString);

            // format the result
            if (result.endsWith("."))
                result = result.substring(0, result.length() - 1);

        } catch (Exception e) {
            logger.error("Exception returning result", e);
        }
        return result;
    }


    public String getOBXComment(int i, int j, int k) {
        String comment = "";
        try {
            k++;

            Terser terser = new Terser(msg);
            OBX obxSeg = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
            comment = Terser.get(obxSeg, 7, k, 1, 1);
            if (comment == null)
                comment = Terser.get(obxSeg, 7, k, 2, 1);

        } catch (Exception e) {
            logger.error("Cannot return comment", e);
        }
        return comment.replaceAll("\\\\\\.br\\\\", "<br />");
    }

    public String getOBRComment(int i, int j) {
        String comment = "";

        // update j to the number of the comment not the index of a comment array
        j++;
        try {
            Terser terser = new Terser(msg);

            int obxCount = getOBXCount(i);
            int count = 0;
            int l = 0;
            OBX obxSeg = null;

            while (l < obxCount && count < j) {

                obxSeg = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
                if (getString(obxSeg.getValueType().getValue()).equals("FT")) {
                    count++;
                }
                l++;

            }
            l--;

            int k = 0;
            String nextComment = Terser.get(obxSeg, 5, k, 1, 1);
            while (nextComment != null) {
                comment = comment + nextComment.replaceAll("\\\\\\.br\\\\", "<br />");
                k++;
                nextComment = Terser.get(obxSeg, 5, k, 1, 1);
            }

        } catch (Exception e) {
            logger.error("getOBRComment error", e);
            comment = "";
        }
        if (comment.equals(getOBXResult(i, j))) comment = "";
        return comment;
    }

    public int getOBRCommentCount(int i) {
        int count = 0;
        try {
            for (int j = 0; j < getOBXCount(i); j++) {
                if (getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getValueType().getValue()).equals("FT"))
                    count++;
            }
        } catch (Exception e) {
            logger.error("Error getting OBRCommentCount");
        }


        return count;

    }

    /**
     * Retrieve the possible segment headers from the OBX fields
     */
    public ArrayList<String> getHeaders() {
        int i, j;

        ArrayList<String> headers = new ArrayList<String>();
        String currentHeader;
        try {
            for (i = 0; i < msg.getRESPONSE().getORDER_OBSERVATIONReps(); i++) {

                for (j = 0; j < msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATIONReps(); j++) {
                    // only check the obx segment for a header if it is one that will be displayed
                    try {
                        // Never null: the viewer compares every header with the test code of each row.
                        currentHeader = getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j)
                                .getOBX().getObservationIdentifier().getIdentifier().getValue());
                    } catch (Exception ex) {
                        currentHeader = "";
                    }

                    if (!headers.contains(currentHeader)) {
                        headers.add(currentHeader);
                    }
                    //  }

                }

            }
            return (headers);
        } catch (Exception e) {
            logger.error("Could not create header list", e);

            return (null);
        }
    }


}
