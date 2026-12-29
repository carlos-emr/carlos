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
package io.github.carlos_emr.carlos.commn.hl7.v2;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import io.github.carlos_emr.carlos.utility.LogSafe;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.appt.ApptData;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.v23.message.ADT_A04;
import ca.uhn.hl7v2.model.v23.segment.EVN;
import ca.uhn.hl7v2.model.v23.segment.MSH;
import ca.uhn.hl7v2.model.v23.segment.PID;
import ca.uhn.hl7v2.model.v23.segment.PV1;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;

/**
 * Class HL7A04Data
 */
public class HL7A04Data {

    private static final Logger logger = MiscUtils.getLogger();
    private CarlosProperties oscarProperties = CarlosProperties.getInstance();

    private ApptData appData;
    private ClinicData clinicData;
    private List programs;
    private String[] demoData;
    private String message;
    private String fileName;


    /**
     * Constructor
     */
    public HL7A04Data() {
    }

    /**
     * Constructor
     */
    public HL7A04Data(Demographic demograph) {
        this.setDemographicData(demograph);
    }

    /**
     * Constructor
     */
    /*
	public HL7A04Data(oscar.oscarDemographic.data.DemographicData.Demographic demograph) {
		this.setDemographicData(demograph);
	}
	*/

    /**
     * Constructor
     */
    public HL7A04Data(Demographic demograph, ApptData appData, ClinicData clinicData, List programs) {
        this.setDemographicData(demograph);
        this.setAppData(appData);
        this.setClinicData(clinicData);
        this.setPrograms(programs);
    }

    /**
     * Constructor
     */
    public HL7A04Data(Demographic demograph, ApptData appData, ClinicData clinicData) {
        this.setDemographicData(demograph);
        this.setAppData(appData);
        this.setClinicData(clinicData);
    }

    /**
     * Constructor
     */
    /*
	public HL7A04Data( oscar.oscarDemographic.data.DemographicData.Demographic demograph, ApptData appData, ClinicData clinicData) throws HL7Exception {
        this.setDemographicData(demograph);
        this.setAppData(appData);
        this.setClinicData(clinicData);
    }
    */

    /**
     *
     */
	/*
	public void setDemographicData(oscar.oscarDemographic.data.DemographicData.Demographic demograph) {
		this.demoData = new String[6];
		
		this.demoData[0] = demograph.getDemographicNo();
        this.demoData[1] = demograph.getLastName();
        this.demoData[2] = demograph.getFirstName();
        this.demoData[3] = demograph.getDob();
        this.demoData[4] = demograph.getSex();
        this.demoData[5] = demograph.getChartNo();
	}
	*/

    /**
     *
     */
    public void setDemographicData(Demographic demograph) {
        this.demoData = new String[6];

        this.demoData[0] = demograph.getDemographicNo().toString();
        this.demoData[1] = demograph.getLastName();
        this.demoData[2] = demograph.getFirstName();
        this.demoData[3] = demograph.getBirthDayAsString().replaceAll("-", "");
        this.demoData[4] = demograph.getSex();
        this.demoData[5] = demograph.getChartNo();
    }

    /**
     *
     */
    public void setAppData(ApptData appData) {
        this.appData = appData;
    }

    /**
     *
     */
    public void setClinicData(ClinicData clinicData) {
        this.clinicData = clinicData;
    }

    /**
     *
     */
    public void setPrograms(List programs) {
        this.programs = programs;
    }

    /**
     *
     */
    public boolean save() throws HL7Exception {
        if (this.message == null)
            this.generateA04MessageGuelph();

        logger.info("Creating HL7 A04 file");

        String saveDir = oscarProperties.getHL7A04BuildDirectory();

        // create HL7 A04 file
        try {
            File directory = PathValidationUtils.resolveConfiguredDirectory(saveDir, "HL7 A04 build directory");
            Files.createDirectories(directory.toPath());
            File outputFile = PathValidationUtils.validateGeneratedChildPath(this.fileName, directory);
            Files.writeString(outputFile.toPath(), this.message, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        } catch (IOException | SecurityException e) {
            logger.error("Unable to save HL7 A04 file: {}", LogSafe.exceptionTrace(e));
            return false;
        }

        logger.info("Successfully saved HL7 A04 file");

        return true;
    }

    /**
     *
     */
    public String getA04Message() throws HL7Exception {
        if (this.message == null)
            this.generateA04MessageGuelph();

        return this.message;
    }

    /**
     * generateA04MessageGuelph
     * <p>
     * Generates the encoded HL7 A04 message specific for St. Joe's Guelph
     *
     * @throws HL7Exception
     */
    public void generateA04MessageGuelph() throws HL7Exception {
        generateA04MessageGuelph(LocalDateTime.now(ZoneId.systemDefault()));
    }

    void generateA04MessageGuelph(LocalDateTime now) throws HL7Exception {
        if (this.demoData == null) {
            logger.error("ERROR while generating HL7 A04: Demographic data is null");
            throw new HL7Exception("Error generating HL7 A04: Demographic data is null");
        }

        // Make sure input is properly formatted
        for (int i = 0; i < demoData.length; i++)
            demoData[i] = (demoData[i] == null || demoData[i].trim().length() == 0 ? " " : demoData[i]);

        String currentDateTime = DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.ROOT).format(now);
        // HL7 v2.3 MSH-10 allows 20 characters. Use the same opaque identifier on disk.
        String controlId = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        this.fileName = controlId + ".txt";

        ADT_A04 adt = new ADT_A04();

        // MSH Segment
        MSH mshSegment = adt.getMSH();
        mshSegment.getFieldSeparator().setValue("|");
        mshSegment.getEncodingCharacters().setValue("^~\\&");
        mshSegment.getSendingApplication().getNamespaceID().setValue(oscarProperties.getHL7SendingApplication());
        mshSegment.getSendingFacility().getNamespaceID().setValue(oscarProperties.getHL7SendingFacility());
        mshSegment.getReceivingApplication().getNamespaceID().setValue(oscarProperties.getHL7ReceivingApplication());
        mshSegment.getReceivingFacility().getNamespaceID().setValue(oscarProperties.getHL7ReceivingFacility());
        mshSegment.getDateTimeOfMessage().getTimeOfAnEvent().setValue(currentDateTime);
        mshSegment.getMessageControlID().setValue(controlId);
        mshSegment.getProcessingID().getProcessingID().setValue("T");
        mshSegment.getMessageType().getMessageType().setValue("ADT");
        mshSegment.getMessageType().getTriggerEvent().setValue("A04");
        mshSegment.getVersionID().setValue("2.3");

        // EVN Segment
        EVN evn = adt.getEVN();
        evn.getEventTypeCode().setValue("A04");
        evn.getRecordedDateTime().getTimeOfAnEvent().setValue(currentDateTime);

        // PID Segment
        PID pid = adt.getPID();
        pid.getPid1_SetIDPatientID().setValue("1");

        pid.getPatientIDInternalID(0).getID().setValue("R_" + demoData[0]);

        pid.getPatientName(0).getFamilyName().setValue(demoData[1]);
        pid.getPatientName(0).getGivenName().setValue(demoData[2]);
        pid.getPatientName(0).getMiddleInitialOrName().setValue(" ");
        pid.getDateOfBirth().getTimeOfAnEvent().setValue(demoData[3]);
        pid.getSex().setValue(demoData[4]);


        if (appData != null) {
            // PV1 segment
            PV1 pv1 = adt.getPV1();

            // Leave absent PV1 values unset. A space is invalid in numeric and date fields.
            pv1.getSetIDPatientVisit().setValue("1");
            pv1.getPatientClass().setValue("R");
			
			/*
			if (clinicData != null) {
				pv1.getAssignedPatientLocation().getPointOfCare().setValue(clinicData.getClinicNo());	// clinic number
				pv1.getAssignedPatientLocation().getRoom().setValue(clinicData.getClinicName());		// clinic name
			}
			*/

            if (this.programs != null) {
                String programId = "";
                if (this.programs.size() > 0) {
                    Integer pId = (Integer) this.programs.get(0);
                    if (pId != null) {
                        programId = pId.toString();
                    }
                }
				
				/*
				for (int i=0; i < this.programs.size(); i++) {
					Integer programId = (Integer)this.programs.get(i);
					if (programId != null) {
						if (programIds.length() != 0)
							programIds += "-";
						programIds += programId.toString();
					}
					//pv1.getAssignedPatientLocation().getRoom().setValue( p.getName() ); // program name (not used anymore)
				}
				*/
                pv1.getAssignedPatientLocation().getPointOfCare().setValue(programId);    // program number
            }

            pv1.getAssignedPatientLocation().getBed().setValue(demoData[5]);    // demographic chart number

            pv1.getAttendingDoctor(0).getIDNumber().setValue(appData.getProviderNo());        // providers number

            // get the family doctor first and last name as seperate strings
            String familyDoctorFirstName = appData.getProviderFirstName();
            String familyDoctorLastName = appData.getProviderLastName();


            pv1.getAttendingDoctor(0).getFamilyName().setValue(familyDoctorLastName == null ? " " : familyDoctorLastName);
            pv1.getAttendingDoctor(0).getGivenName().setValue(familyDoctorFirstName == null ? " " : familyDoctorFirstName);

            pv1.getVisitNumber().getID().setValue("oscar" + demoData[0] + "-" + appData.getAppointment_no());

            String dateTime = appData.getAppointment_date().replace("-", "") + "" + appData.getStart_time().substring(0, 5).replace(":", "");

            pv1.getAdmitDateTime().getTimeOfAnEvent().setValue(dateTime);
        }

        Parser parser = new PipeParser();
        this.message = parser.encode(adt);
    }
}
