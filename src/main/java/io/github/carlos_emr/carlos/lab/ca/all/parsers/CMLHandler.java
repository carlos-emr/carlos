/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2025.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * CMLHandler.java
 *
 * Created on June 4, 2007, 11:19 AM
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
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils;
import io.github.carlos_emr.carlos.lab.ca.all.util.ObservationTime;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.Type;
import ca.uhn.hl7v2.model.v23.datatype.CX;
import ca.uhn.hl7v2.model.v23.datatype.FT;
import ca.uhn.hl7v2.model.v23.datatype.XCN;
import ca.uhn.hl7v2.model.v23.message.ORU_R01;
import ca.uhn.hl7v2.model.v23.segment.OBR;
import ca.uhn.hl7v2.parser.EncodingCharacters;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;


/**
 *
 * @author wrighd
 */
public class CMLHandler implements MessageHandler {

    ORU_R01 msg = null;
    private final Map<FT, String> displayedNotes = new IdentityHashMap<>();
    Logger logger = MiscUtils.getLogger();

    /** Creates a new instance of CMLHandler */
    public CMLHandler(){
    }

    @Override
    public void init(String hl7Body) throws HL7Exception {
        displayedNotes.clear();
        Parser p = new PipeParser() {
            @Override
            public void parse(Type field, String wire, EncodingCharacters encoding) throws HL7Exception {
                super.parse(field, wire, encoding);
                // HAPI passes null for an empty repetition between two note values.
                if (field instanceof FT note && wire != null && wire.contains(".br")) {
                    // Keep display markers out of the original message and its encoded form.
                    var displayed = new FT(note.getMessage());
                    // The display marker itself can contain a sender's field delimiters.
                    String marker = getParserConfiguration().getEscaping().escape("<br />", encoding);
                    super.parse(displayed, noteBreaks(wire, encoding.getEscapeCharacter(), marker), encoding);
                    displayedNotes.put(note, displayed.getValue());
                }
            }
        };
        p.setValidationContext(new NoValidation());
        msg = (ORU_R01) p.parse(hl7Body.replaceAll( "\n", "\r\n" ));
    }

    /**
     * Read whole escape sequences before HAPI decodes them. A literal {@code \.br\}
     * entered in a note arrives as {@code \E\.br\E\}, two escaped backslashes.
     */
    private static String noteBreaks(String wire, char escape, String marker) {
        StringBuilder result = new StringBuilder(wire.length());
        int copied = 0;
        int start = wire.indexOf(escape);
        while (start >= 0) {
            int end = wire.indexOf(escape, start + 1);
            if (end < 0) {
                // Preserve an unfinished break. Leave other delimiters alone:
                // HAPI may use the last one to close an escape after malformed text.
                if (start + 4 == wire.length() && wire.startsWith(".br", start + 1)) {
                    result.append(wire, copied, start).append(escape).append('E').append(escape);
                    copied = start + 1;
                }
                break;
            }
            if (end == start + 4 && wire.startsWith(".br", start + 1)) {
                result.append(wire, copied, start).append(marker);
                copied = end + 1;
            }
            // A stray opener can share a delimiter with the next break. Keep
            // all other complete sequences paired and let HAPI decode them.
            char code = wire.charAt(start + 1);
            boolean paired = ".CMXZ".indexOf(code) >= 0
                    || (end == start + 2 && "FSTREHN".indexOf(code) >= 0);
            boolean sharedBreak = !paired && wire.startsWith(".br", end + 1)
                    && (end + 4 == wire.length() || wire.charAt(end + 4) == escape);
            start = sharedBreak ? end : wire.indexOf(escape, end + 1);
        }
        return result.append(wire, copied, wire.length()).toString();
    }

    private String commentText(FT[] comments) {
        return Arrays.stream(comments).map(note -> displayedNotes.getOrDefault(note, note.getValue()))
                .filter(text -> text != null && !text.isEmpty())
                .collect(Collectors.joining("\n"));
    }

    @Override
    public String getMsgType(){
        return("CML");
    }

    @Override
    public String getMsgDate(){
        try {
            //return(formatDateTime(msg.getMSH().getDateTimeOfMessage().getTimeOfAnEvent().getValue()));
            return(formatDateTime(msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getObservationDateTime().getTimeOfAnEvent().getValue()));
        } catch (Exception e) {
            logger.error("Could not retrieve message date", e);
            return("");
        }
    }

    @Override
    public String getMsgPriority(){
        return("");
    }

    /**
     *  Methods to get information about the Observation Request
     */
    @Override
    public int getOBRCount(){
        return(msg.getRESPONSE().getORDER_OBSERVATIONReps());
    }

    @Override
    public int getOBXCount(int i){
        try{
            return(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATIONReps());
        }catch(Exception e){
            return(0);
        }
    }

    @Override
    public String getOBRName(int i){
        return getObrField(i, obr -> obr.getUniversalServiceIdentifier().getText().getValue());
    }

    @Override
    public String getOBRIdentifier(int i){
        return getObrField(i, obr -> obr.getUniversalServiceIdentifier().getCe1_Identifier().getValue());
    }

    @Override
    public String getTimeStamp(int i, int j){
        // OBX-14 belongs to this result. Only a missing time can inherit OBR-7.
        // Substituting the order time for a malformed observation could change the day.
        String observed = j >= 0 && j < getOBXCount(i) ? getObxField(i, j, 14, 1) : "";
        if (!observed.isEmpty()) return formatDateTime(observed);
        return formatDateTime(getObrField(i, obr -> obr.getObservationDateTime().getTimeOfAnEvent().getValue()));
    }

    @Override
    public boolean isOBXAbnormal(int i, int j) {
        return MessageHandler.isAbnormalFlag(MessageHandler.effectiveFlag(getOBXAbnormalFlag(i, j)));
    }

    @Override
    public String getOBXAbnormalFlag(int i, int j){
        try{
            return MessageHandler.abnormalFlags(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getAbnormalFlags());
        }catch(Exception e){
            return("");
        }
    }

    public String getOBXBlocked(int i, int j){
        try{
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getUserDefinedAccessChecks().getValue()));
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getObservationHeader(int i, int j){
        try{
            return (getString(Terser.get(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX(),4,0,1,1))+" "+
                    getString(Terser.get(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX(),4,0,2,1))+" "+
                    getString(Terser.get(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX(),4,0,3,1))).trim();
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getOBXIdentifier(int i, int j){
        try{
    		Segment obxSeg = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
    		String subIdent = Terser.get(obxSeg, 3, 0, 1, 2);
    		if(subIdent != null){ // GDML reports that staff typed in (ManualLabEntryService)
    			return getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservationIdentifier().getIdentifier().getValue())+"&"+subIdent;
    		}
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservationIdentifier().getIdentifier().getValue()));
        }catch(Exception e){
            return("");
        }
    }

    /**
     * The lab's revision time (OBR-22), empty when absent or unreadable. Collection/observation
     * times (OBR-7/OBX-14) and transport time (MSH-7) cannot date a correction.
     */
    public String getRevisionTimestamp(int obrIndex, int obxIndex) {
        try {
            Segment obr = msg.getRESPONSE().getORDER_OBSERVATION(obrIndex).getOBR();
            String revision = Terser.get(obr, 22, 0, 1, 1);
            return revision == null ? "" : revision;
        } catch (Exception unreadable) {
            return "";
        }
    }

    @Override
    public String getOBXValueType(int i, int j){
        try{
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getValueType().getValue()));
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getOBXName(int i, int j){
        try{
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservationIdentifier().getText().getValue()));
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getOBXNameLong(int i, int j){
        try{
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservationIdentifier().getComponent(2).toString()));
        }catch(Exception e){
            return("");
        }
    }

    /** The OBX segment for the {@link MessageHandler} ED.5/ED.4 accessors; see {@link EdObservationValue}. */
    @Override
    public Segment getOBXSegment(int i, int j) throws Exception {
        return msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX();
    }

    @Override
    public String getOBXResult(int i, int j){
        return Hl7Utils.safeHl7String(() -> TextObservationValue.read(getOBXSegment(i, j), this::getString));
    }

    @Override
    public String getOBXReferenceRange(int i, int j){
        return getObxField(i, j, 7, 1); // OBX-7: References Range
    }

    @Override
    public String getOBXUnits(int i, int j){
        return getObxField(i, j, 6, 1); // OBX-6: Units
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public String getOBXResultStatus(int i, int j){
        String status = "";
        try{
            status = getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getOBX().getObservResultStatus().getValue());
            if (status.equalsIgnoreCase("I"))
                status = "Pending";
            else if (status.equalsIgnoreCase("F"))
                status = "Final";
        }catch(Exception e){
            logger.error("Error retrieving obx result status", e);
            return status;
        }
        return status;
    }

    @Override
    public int getOBXFinalResultCount(){
        int obrCount = getOBRCount();
        int obxCount;
        int count = 0;
        for (int i=0; i < obrCount; i++){
            obxCount = getOBXCount(i);
            for (int j=0; j < obxCount; j++){
                String status = getOBXResultStatus(i, j);
                // HL7 C amends a final result; it is complete, not a preliminary observation.
                if ("Final".equals(status) || "F".equals(status) || "f".equals(status)
                        || "C".equals(status) || "c".equals(status))
                    count++;
            }
        }
        return count;
    }

    /**
     *  Retrieve the possible segment headers from the OBX fields
     */
    @Override
    public ArrayList<String> getHeaders(){
        int i;
        int j;

        ArrayList<String> headers = new ArrayList<String>();
        String currentHeader;
        try{
            for (i=0; i < msg.getRESPONSE().getORDER_OBSERVATIONReps(); i++){

                for (j=0; j < msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATIONReps(); j++){
                    // only check the obx segment for a header if it is one that will be displayed
                    if (!MessageHandler.displayName(this, i, j, "unnamed").isEmpty()) {
                        currentHeader = getObservationHeader(i, j);

                        if (!headers.contains(currentHeader)){
                            headers.add(currentHeader);
                        }
                    }

                }

            }
            return(headers);
        }catch(Exception e){
            logger.error("Could not create header list", e);

            return(null);
        }
    }

    /**
     *  Methods to get information from observation notes
     */
    @Override
    public int getOBRCommentCount(int i){
        try {
            return msg.getRESPONSE().getORDER_OBSERVATION(i).getNTEReps();
        } catch (RuntimeException unreadable) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(unreadable);
            return 0;
        }
    }

    @Override
    public String getOBRComment(int i, int j){
        return Hl7Utils.safeHl7String(() -> commentText(
                msg.getRESPONSE().getORDER_OBSERVATION(i).getNTE(j).getComment()));
    }

    /**
     *  Methods to get information from observation notes
     */
    @Override
    public int getOBXCommentCount(int i, int j){
        int count = 0;
        try {
            count = msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getNTEReps();

            // a bug in getNTEReps() causes it to return 1 instead of 0 so we check to make
            // sure there actually is a comment there
            if (count == 1){
                if (getOBXComment(i, j, 0).isEmpty())
                    count = 0;
            }

        } catch (Exception e) {
            logger.error("Error retrieving obx comment count", e);
        }
        return count;
    }

    @Override
    public String getOBXComment(int i, int j, int k){
        return Hl7Utils.safeHl7String(() -> commentText(
                msg.getRESPONSE().getORDER_OBSERVATION(i).getOBSERVATION(j).getNTE(k).getComment()));
    }


    /**
     *  Methods to get information about the patient
     */
    @Override
    public String getPatientName(){
        return(getFirstName()+" "+getLastName());
    }

    @Override
    public String getFirstName(){
        return(getString(msg.getRESPONSE().getPATIENT().getPID().getPatientName(0).getGivenName().getValue()));
    }

    @Override
    public String getLastName(){
        return(getString(msg.getRESPONSE().getPATIENT().getPID().getPatientName(0).getFamilyName().getValue()));
    }

    @Override
    public String getDOB(){
        try{
            return DefaultGenericHandler.birthDateAsSent(msg.getRESPONSE().getPATIENT().getPID().getDateOfBirth().getTimeOfAnEvent().getValue());
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getAge(){
        String age = "N/A";
        String dob = getDOB();
        // The parser of dates would read "10-05-1980" as a day in the year 10.
        if (!dob.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return age;
        }
        try {
            // Some examples
            DateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            java.util.Date date = formatter.parse(dob);
            age = UtilDateUtilities.calcAge(date);
        } catch (ParseException e) {
            logger.error("Could not get age: {}", LogSafe.exceptionTrace(e));

        }
        return age;
    }

    @Override
    public String getSex(){
        return(getString(msg.getRESPONSE().getPATIENT().getPID().getSex().getValue()));
    }

    @Override
    public String getHealthNum(){
    	//International Student HIN - https://sourceforge.net/p/oscarmcmaster/feature-requests/1003/
    	String value = getString(msg.getRESPONSE().getPATIENT().getPID().getAlternatePatientID().getID().getValue());
    	if(StringUtils.isNullOrEmpty(value) && msg.getRESPONSE().getPATIENT().getPID().getPatientIDExternalID() != null) {
    		if(msg.getRESPONSE().getPATIENT().getPID().getPatientIDExternalID().getID() != null) {
    			String tmp = getString(msg.getRESPONSE().getPATIENT().getPID().getPatientIDExternalID().getID().getValue());
    			if(tmp != null && tmp.startsWith("MU")) {
    				value = tmp.substring(2);
    			}
    		}
    	}
    	
        return(value);
    }

    /**
     * CML sends HIN^version^ON in PID-4 (see labs/HL7-CML/dummy.hl7), sometimes
     * omitting ON. CX.2 normally holds a check digit. Only accept a version
     * alongside its own HIN, never alongside the PID-2 fallback.
     */
    @Override
    public String getHealthNumVersion() {
        CX alternate = msg.getRESPONSE().getPATIENT().getPID().getAlternatePatientID();
        String number = getString(alternate.getID().getValue());
        String version = getString(alternate.getCheckDigit().getValue());
        String scheme = getString(alternate.getCodeIdentifyingTheCheckDigitSchemeEmployed().getValue());
        if (!scheme.isEmpty() && !"ON".equals(scheme)) {
            return "";
        }
        return number.matches("[0-9]{10}") && version.matches("[A-Za-z]{2}") ? version : "";
    }

    @Override
    public String getHomePhone(){
        return joinRepeatingPhoneFields(10, i ->
            msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberHome(i).get9999999X99999CAnyText().getValue()
        );
    }

    @Override
    public String getWorkPhone(){
        return joinRepeatingPhoneFields(10, i ->
            msg.getRESPONSE().getPATIENT().getPID().getPhoneNumberBusiness(i).get9999999X99999CAnyText().getValue()
        );
    }

    @Override
    public String getPatientLocation(){
        return(getString(msg.getMSH().getSendingFacility().getNamespaceID().getValue()));
    }

    @Override
    public String getServiceDate(){
        try{
            return(formatDateTime(getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getORC().getOrderEffectiveDateTime().getTimeOfAnEvent().getValue())));
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getRequestDate(int i){
        try{
            return(formatDateTime(getString(msg.getRESPONSE().getORDER_OBSERVATION(i).getOBR().getRequestedDateTime().getTimeOfAnEvent().getValue())));
        }catch(Exception e){
            return("");
        }
    }

    @Override
    public String getOrderStatus(){
        try{
            return(getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getORC().getOrderStatus().getValue()));
        }catch(Exception e){
            return("");
        }
    }

    /** Final observations can still accompany a cancellation. Only compare completed CML orders with OLIS. */
    public boolean canCompareOrderWithOlis(int i) {
        try {
            var order = msg.getRESPONSE().getORDER_OBSERVATION(i);
            var orc = order.getORC();
            // CML also sends result-only orders with no ORC or OBR status. Check each OBX separately.
            String orderStatus = getString(orc.getOrderStatus().getValue());
            String resultStatus = getString(order.getOBR().getResultStatus().getValue());
            if (!Set.of("", "NW", "RE").contains(getString(orc.getOrderControl().getValue()))
                    || !Set.of("", "F", "CM", "C").contains(orderStatus)
                    || !Set.of("", "F", "C").contains(resultStatus)) return false;
            // A correction to the order itself is not captured by comparing final observations.
            if ("C".equals(orderStatus) || "C".equals(resultStatus)) {
                return IntStream.range(0, getOBXCount(i)).anyMatch(j -> "C".equalsIgnoreCase(getOBXResultStatus(i, j)));
            }
            return true;
        } catch (RuntimeException unreadable) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(unreadable);
            return false;
        }
    }

    @Override
    public String getClientRef(){
        return joinRepeatingXcnFields(10,
            i -> msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i),
            xcn -> xcn.getIDNumber().getValue()
        );
    }

    @Override
    public String getAccessionNum(){
        String accessionNum = "";
        try{
            accessionNum = getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getORC().getPlacerOrderNumber(0).getEntityIdentifier().getValue());
            if(msg.getRESPONSE().getORDER_OBSERVATION(0).getORC().getFillerOrderNumber().getEntityIdentifier().getValue() != null){
                accessionNum = accessionNum+", "+getString(msg.getRESPONSE().getORDER_OBSERVATION(0).getORC().getFillerOrderNumber().getEntityIdentifier().getValue());
            }
            return(accessionNum);
        }catch(Exception e){
            logger.error("Could not return accession number", e);
            return("");
        }
    }

    @Override
    public String getDocName(){
        return joinRepeatingXcnFields(10,
            i -> msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(i),
            this::getFullDocName
        );
    }

    @Override
    public String getCCDocs(){
        return joinRepeatingXcnFields(10,
            i -> msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getResultCopiesTo(i),
            this::getFullDocName
        );
    }

    @Override
    public ArrayList<String> getDocNums(){
        ArrayList<String> docNums = new ArrayList<String>();
        String id;
        int i;

        try{
            String providerId = msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getOrderingProvider(0).getIDNumber().getValue();
            docNums.add(providerId);

            i=0;
            while((id = msg.getRESPONSE().getORDER_OBSERVATION(0).getOBR().getResultCopiesTo(i).getIDNumber().getValue()) != null){
                if (!id.equals(providerId))
                    docNums.add(id);
                i++;
            }
        }catch(Exception e){
            logger.error("Could not return doctor nums", e);

        }

        return(docNums);
    }

    @Override
    public String audit(){
        return "";
    }


    private String getFullDocName(XCN docSeg){
        String docName = "";

        if(docSeg.getPrefixEgDR().getValue() != null)
            docName = docSeg.getPrefixEgDR().getValue();

        if(docSeg.getGivenName().getValue() != null){
            if (docName.isEmpty())
                docName = docSeg.getGivenName().getValue();
            else
                docName = docName +" "+ docSeg.getGivenName().getValue();
        }
        if(docSeg.getMiddleInitialOrName().getValue() != null){
            if (docName.isEmpty())
                docName = docSeg.getMiddleInitialOrName().getValue();
            else
                docName = docName +" "+ docSeg.getMiddleInitialOrName().getValue();
        }
        if(docSeg.getFamilyName().getValue() != null){
            if (docName.isEmpty())
                docName = docSeg.getFamilyName().getValue();
            else
                docName = docName +" "+ docSeg.getFamilyName().getValue();
        }
        if(docSeg.getSuffixEgJRorIII().getValue() != null){
            if (docName.isEmpty())
                docName = docSeg.getSuffixEgJRorIII().getValue();
            else
                docName = docName +" "+ docSeg.getSuffixEgJRorIII().getValue();
        }
        if(docSeg.getDegreeEgMD().getValue() != null){
            if (docName.isEmpty())
                docName = docSeg.getDegreeEgMD().getValue();
            else
                docName = docName +" "+ docSeg.getDegreeEgMD().getValue();
        }

        return (docName);
    }


    protected String formatDateTime(String plain){
        if (plain == null || plain.trim().isEmpty()) return "";
        String trimmed = ObservationTime.serverDigits(plain.trim());
        // Acceptable lengths: 8 (yyyyMMdd), 10 (yyyyMMddHH), 12 (yyyyMMddHHmm), 14 (yyyyMMddHHmmss)
        if (!(trimmed.matches("\\d{8}") || trimmed.matches("\\d{10}") || trimmed.matches("\\d{12}") || trimmed.matches("\\d{14}"))) {
            // Unexpected format, return empty string or handle as needed
            return "";
        }
        String dateFormat;
        String stringFormat;
        switch (trimmed.length()) {
            case 8:
                dateFormat = "yyyyMMdd";
                stringFormat = "yyyy-MM-dd";
                break;
            case 10:
                dateFormat = "yyyyMMddHH";
                stringFormat = "yyyy-MM-dd HH";
                break;
            case 12:
                dateFormat = "yyyyMMddHHmm";
                stringFormat = "yyyy-MM-dd HH:mm";
                break;
            case 14:
                dateFormat = "yyyyMMddHHmmss";
                stringFormat = "yyyy-MM-dd HH:mm:ss";
                break;
            default:
                // Should not reach here due to regex check above
                return "";
        }
        try { io.github.carlos_emr.carlos.lab.service.CmlVersionPolicy.timestamp(trimmed); }
        catch (java.time.DateTimeException | IllegalArgumentException invalid) { return ""; }
        Date date = UtilDateUtilities.StringToDate(trimmed, dateFormat);
        return UtilDateUtilities.DateToString(date, stringFormat);
    }

    protected String getString(String retrieve){
        if (retrieve != null){
            return retrieve.replaceAll("^", " ").trim();
        }else{
            return("");
        }
    }

    /**
     * Generic helper to get an OBX field value using Terser notation.
     * Eliminates repetitive try-catch and null handling.
     *
     * @param obrIndex the ORDER_OBSERVATION index
     * @param obxIndex the OBSERVATION index within the ORDER_OBSERVATION
     * @param field the HL7 field number
     * @param component the component index (usually 1)
     * @return the field value as a trimmed string, or empty string if not found
     */
    private String getObxField(int obrIndex, int obxIndex, int field, int component) {
        return Hl7Utils.safeHl7String(() ->
            getString(Terser.get(
                msg.getRESPONSE().getORDER_OBSERVATION(obrIndex).getOBSERVATION(obxIndex).getOBX(),
                field, 0, component, 1))
        );
    }

    /**
     * Generic helper to get an OBR field value.
     *
     * @param obrIndex the ORDER_OBSERVATION index
     * @param fieldExtractor lambda to extract the specific field from OBR
     * @return the field value as a trimmed string, or empty string if not found
     */
    private String getObrField(int obrIndex, Function<OBR, String> fieldExtractor) {
        return Hl7Utils.safeHl7String(() ->
            getString(fieldExtractor.apply(msg.getRESPONSE().getORDER_OBSERVATION(obrIndex).getOBR()))
        );
    }

    /**
     * Functional interface for extracting XCN fields that may throw HL7Exception.
     */
    @FunctionalInterface
    private interface XcnExtractor {
        XCN apply(int index) throws HL7Exception;
    }

    /**
     * Join repeating XCN (extended composite name) fields like providers.
     *
     * @param maxReps maximum number of repetitions to check
     * @param fieldExtractor lambda to extract XCN field at index i (may throw HL7Exception)
     * @param nameExtractor lambda to convert XCN to display name
     * @return comma-separated string of names
     */
    private String joinRepeatingXcnFields(int maxReps,
            XcnExtractor fieldExtractor,
            Function<XCN, String> nameExtractor) {
        return IntStream.range(0, maxReps)
            .mapToObj(i -> Hl7Utils.safeHl7String(() -> {
                XCN xcn = fieldExtractor.apply(i);
                return nameExtractor.apply(xcn);
            }))
            .filter(s -> !s.isEmpty())
            .collect(Collectors.joining(", "));
    }

    /**
     * Functional interface for extracting phone fields that may throw HL7Exception.
     */
    @FunctionalInterface
    private interface PhoneExtractor {
        String apply(int index) throws HL7Exception;
    }

    /**
     * Join repeating phone/XTN fields by checking each repetition until empty.
     * Uses a stream approach to replace manual while loops.
     *
     * @param maxReps maximum number of repetitions to attempt (usually 10 is safe)
     * @param fieldExtractor lambda to extract phone field value at index i (may throw HL7Exception)
     * @return comma-separated string of phone numbers
     */
    private String joinRepeatingPhoneFields(int maxReps, PhoneExtractor fieldExtractor) {
        return IntStream.range(0, maxReps)
            .mapToObj(i -> Hl7Utils.safeHl7String(() -> getString(fieldExtractor.apply(i))))
            .filter(s -> !s.isEmpty())
            .collect(Collectors.joining(", "));
    }

    @Override
    public String getFillerOrderNumber(){
		return "";
	}

    @Override
    public String getNteForOBX(int i, int j){

    	return "";
    }

    @Override
    public String getNteForPID() {
        var patient = msg.getRESPONSE().getPATIENT();
        return IntStream.range(0, patient.getNTEReps())
                .mapToObj(i -> Hl7Utils.safeHl7String(() -> commentText(patient.getNTE(i).getComment())))
                .filter(note -> !note.isEmpty())
                .collect(Collectors.joining("\n"));
    }
    
    
    
    /*
     * for OMD validation (imported files)
     */
    @Override
    public boolean isTestResultBlocked(int i, int j){
        try{
            String status = getOBXBlocked(i, j);
            return "BLOCKED".equals(status);
            
        }catch(Exception e){
            logger.error("Error checking if test result is blocked", e);
            return false;
        }
    }
}
