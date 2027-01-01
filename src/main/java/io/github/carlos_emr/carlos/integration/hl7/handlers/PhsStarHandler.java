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


package io.github.carlos_emr.carlos.integration.hl7.handlers;

import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.PatientPhoneCompanions;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExtArchive;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.demographic.FamilyDoctorColumn;
import io.github.carlos_emr.carlos.integration.hl7.model.PatientId;
import io.github.carlos_emr.carlos.integration.hl7.model.StaffId;
import io.github.carlos_emr.carlos.lab.ca.all.util.Hl7Utils;
import io.github.carlos_emr.carlos.utility.Hl7XmlMessageValidator;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.CarlosProperties;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.parser.GenericParser;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.util.Terser;
import ca.uhn.hl7v2.validation.impl.NoValidation;

public class PhsStarHandler extends BasePhsStarHandler {

    Logger logger = MiscUtils.getLogger();

    private final DemographicDao demographicDao;
    private final OscarAppointmentDao appointmentDao;
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final ProviderDao providerDao;
    private final ProgramDao programDao;
    private final PlatformTransactionManager transactionManager;
    private final DemographicExtDao demographicExtDao;
    private final DemographicArchiveDao demographicArchiveDao;
    private final DemographicExtArchiveDao demographicExtArchiveDao;
    private final ProfessionalSpecialistDao professionalSpecialistDao;
    private final PhoneOriginalDao phoneOriginalDao;
    private final ProviderPreferenceDao providerPreferenceDao;

    /** An update names a patient who is not on file. Nothing was changed; it can be applied once the patient is added. */
    public static final class PatientNotOnFileException extends HL7Exception {
        PatientNotOnFileException() {
            super("The patient of the message is not on file");
        }
    }

    /**
     * Creates a stateful handler for one PHS/STAR message backed by the supplied DAOs and transaction manager.
     *
     * @param demographicDao DemographicDao patient DAO
     * @param appointmentDao OscarAppointmentDao appointment DAO
     * @param appointmentArchiveDao AppointmentArchiveDao appointment archive DAO
     * @param providerDao ProviderDao provider DAO
     * @param programDao ProgramDao program DAO
     * @param transactionManager PlatformTransactionManager transaction manager
     * @param demographicExtDao DemographicExtDao patient extension DAO
     * @param demographicArchiveDao DemographicArchiveDao patient archive DAO
     * @param demographicExtArchiveDao DemographicExtArchiveDao patient extension archive DAO
     * @param professionalSpecialistDao ProfessionalSpecialistDao specialist DAO
     * @param phoneOriginalDao PhoneOriginalDao phone archive DAO
     * @param providerPreferenceDao ProviderPreferenceDao provider preference DAO
     */
    public PhsStarHandler(DemographicDao demographicDao,
                          OscarAppointmentDao appointmentDao,
                          AppointmentArchiveDao appointmentArchiveDao,
                          ProviderDao providerDao,
                          ProgramDao programDao,
                          PlatformTransactionManager transactionManager,
                          DemographicExtDao demographicExtDao,
                          DemographicArchiveDao demographicArchiveDao,
                          DemographicExtArchiveDao demographicExtArchiveDao,
                          ProfessionalSpecialistDao professionalSpecialistDao,
                          PhoneOriginalDao phoneOriginalDao,
                          ProviderPreferenceDao providerPreferenceDao) {
        this.demographicDao = demographicDao;
        this.appointmentDao = appointmentDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.providerDao = providerDao;
        this.programDao = programDao;
        this.transactionManager = transactionManager;
        this.demographicExtDao = demographicExtDao;
        this.demographicArchiveDao = demographicArchiveDao;
        this.demographicExtArchiveDao = demographicExtArchiveDao;
        this.professionalSpecialistDao = professionalSpecialistDao;
        this.phoneOriginalDao = phoneOriginalDao;
        this.providerPreferenceDao = providerPreferenceDao;
    }


    /**
     * Find a patient in the database.
     * <p>
     * This method uses the internal ids and matches based on (in order) MRN, Temporary MRN, Health Card.
     *
     * @param internalIds
     * @return Integer
     * @throws HL7Exception Usually for bad data, or missing internal id segment.
     */
    protected Integer doKeyMatching(Map<String, PatientId> internalIds) throws HL7Exception {
        logger.debug("executing patient key match algorithm");

        //search by MRN
        logger.debug("Searching by MRN");
        PatientId mrn = internalIds.get("MR");
        if (mrn != null) {
            logger.debug("MRN found in message");
            List<Demographic> records = demographicDao.getClientsByChartNo(mrn.getId());
            if (records.size() == 1) {
                return records.get(0).getDemographicNo();
            } else if (records.size() > 1) {
                throw new HL7Exception("Multiple records match the supplied MRN");
            }
        }

        //search by Temporary MRN
        logger.debug("Searching by Temporary MRN");
        PatientId tmr = internalIds.get("TMR");
        if (tmr != null) {
            logger.debug("Temporary MRN found in message");
            OtherId otherId = OtherIdManager.searchTable(OtherIdManager.DEMOGRAPHIC, "TMR", internalIds.get("TMR").getId());
            if (otherId != null) {
                return Integer.parseInt(otherId.getTableId());
            }
        }

        //search by health card
        logger.debug("Searching by Health Card");
        PatientId hc = internalIds.get("JHN");
        if (hc != null) {
            logger.debug("Health Card found in message");
            List<Demographic> records = demographicDao.getClientsByHealthCard(hc.getId(), hc.getAuthority());
            if (records.size() == 1) {
                return records.get(0).getDemographicNo();
            } else if (records.size() > 1) {
                // Do NOT log or embed the health card number / authority (PHI) — including in the
                // exception message, which propagates into logs and error surfaces.
                logger.debug("Found multiple demographics matching the provided health card");
                throw new HL7Exception("Found multiple demographic records matching the provided health card");
            }
        }

        logger.debug("Found nothing. Done searching");
        return null;
    }


    /**
     * Create a new demographic (patient) record.
     * This also saves the Temporary MRN into the OtherId table.
     *
     * @throws HL7Exception
     */
    private Integer createDemographic() throws HL7Exception {
        return writeMessage(this::createPatient);
    }

    @FunctionalInterface
    private interface MessageWrite<T> {
        T write() throws HL7Exception;
    }

    /** These handlers are constructed per message outside Spring's transactional proxies. */
    private <T> T writeMessage(MessageWrite<T> write) throws HL7Exception {
        var transaction = new TransactionTemplate(transactionManager);
        try {
            return transaction.execute(status -> {
                try {
                    return write.write();
                } catch (HL7Exception invalid) {
                    throw new IllegalStateException("Invalid HL7 field", invalid);
                }
            });
        } catch (IllegalStateException failure) {
            if (failure.getCause() instanceof HL7Exception invalid) throw invalid;
            throw failure;
        }
    }

    private Integer createPatient() throws HL7Exception {
        logger.info("creating new patient record for");
        Demographic demo = new Demographic();
        demo.setLastName(getLastName());
        demo.setFirstName(getFirstName());
        demo.setAddress(getAddress());
        Date dob = this.convertToDate(getDateOfBirth());
        if (dob != null) {
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            demo.setBirthDay(cal);
        }
        demo.setCity(getCity());
        demo.setPatientStatus("AC");
        var home = MachinePhoneInput.read("hl7", "demographic", "phone", demo.phoneAsNumber().stored(), extractXtnPhone(13), null);
        var work = MachinePhoneInput.read("hl7", "demographic", "phone2", demo.phone2AsNumber().stored(), extractXtnPhone(14), null);
        if (home.changed()) demo.setPhone(home.normalized());
        if (work.changed()) demo.setPhone2(work.normalized());
        demo.setPostal(getPostalCode());
        demo.setProvince(getProvince());
        demo.setSex(getSex());
        demo.setDateJoined(new Date());
        demo.setEffDate(new Date());

        if (CarlosProperties.getInstance().hasProperty("DEFAULT_PHS_PROVIDER")) {
            demo.setProviderNo(CarlosProperties.getInstance().getProperty("DEFAULT_PHS_PROVIDER"));
        }

        //set MRN
        Map<String, PatientId> internalIds = this.extractInternalPatientIds();
        if (internalIds.get("MR") != null) {
            demo.setChartNo(internalIds.get("MR").getId());
        }

        //set Health Card #
        PatientId hc = internalIds.get("JHN");
        if (hc != null) {
            demo.setHin(hc.getId());
            demo.setHcType(hc.getAuthority());
            String ver = this.getHealthCardVer();
            if (ver != null) {
                demo.setVer(ver);
            }
            String renew = this.getHealthCardRenewDate();
            if (renew != null) {
                Date tmp = this.convertToDate(renew);
                demo.setHcRenewDate(tmp);
            }
        }

        String referralDoctor = primaryPractitionerReferral();
        if (referralDoctor != null) {
            demo.setFamilyDoctor(referralDoctor);
        }
        //save
        demographicDao.saveClient(demo);
        PatientPhoneCompanions.record(demographicExtDao, phoneOriginalDao, demo.getDemographicNo(),
                demo.getProviderNo(), null, List.of(home, work));

        Integer demographicNo = demo.getDemographicNo();

        //save temporary MRN if available
        PatientId tempMrn = internalIds.get("TMR");
        if (tempMrn != null) {
            OtherIdManager.saveIdDemographic(demographicNo, "TMR", tempMrn.getId());
        }

        return demographicNo;
    }

    /**
     * Update demographic (patient) record.
     *
     * @param demographicNo
     * @throws HL7Exception
     */
    private void updateDemographic(Integer demographicNo) throws HL7Exception {
        writeMessage(() -> {
            updatePatient(demographicNo);
            return null;
        });
    }

    private void updatePatient(Integer demographicNo) throws HL7Exception {
        Demographic demo = demographicDao.findFreshForUpdate(demographicNo);
        if (demo == null) {
            logger.error("couldn't find the patient record to update");
            throw new HL7Exception("Could not find the record to update");
        }

        archiveReplacedVersion(demo);

        // Update the details the message carries. The patient status is the clinic's own and stays as it
        // is: an update of a deceased or moved patient does not make the patient active.
        // A chart cannot do without a name and a birth date, so the null of HL7 does not delete them.
        if (!getLastName().isBlank()) demo.setLastName(getLastName());
        if (!getFirstName().isBlank()) demo.setFirstName(getFirstName());
        if (!getDateOfBirth().isBlank()) {
            Date dob = this.convertToDate(getDateOfBirth());
            if (dob != null) {
                Calendar cal = Calendar.getInstance();
                cal.setTime(dob);
                demo.setBirthDay(cal);
            }
        }
        updateAddress(demo);
        var home = MachinePhoneInput.read("hl7", "demographic", "phone", demo.phoneAsNumber().stored(),
                sentPhone(13, demo.phoneAsNumber().stored()), null);
        var work = MachinePhoneInput.read("hl7", "demographic", "phone2", demo.phone2AsNumber().stored(),
                sentPhone(14, demo.phone2AsNumber().stored()), null);
        if (home.changed()) demo.setPhone(home.normalized());
        if (work.changed()) demo.setPhone2(work.normalized());
        String sex = sentValue("/.PID-8");
        if (sex != null) demo.setSex(sex);

        // The message names the referral doctor only. Keep the family doctor the record already
        // holds beside it, while it fits (OSCAR 19 dropped it here, as its own TODO said).
        String referralDoctor = primaryPractitionerReferral();
        if (referralDoctor != null) {
            demo.setFamilyDoctor(referralDoctor
                    + FamilyDoctorColumn.storedFamilyDoctorElement(demo.getFamilyDoctor(), referralDoctor));
        }

        //set MRN
        Map<String, PatientId> internalIds = this.extractInternalPatientIds();
        if (internalIds.get("MR") != null) {
            demo.setChartNo(internalIds.get("MR").getId());
        }

        //set Health Card #
        PatientId hc = internalIds.get("JHN");
        if (hc != null) {
            demo.setHin(hc.getId());
            if (hc.getAuthority() != null) {
                demo.setHcType(hc.getAuthority());
            }
            String ver = this.getHealthCardVer();
            if (ver != null) {
                demo.setVer(ver);
            }
            String renew = this.getHealthCardRenewDate();
            if (renew != null) {
                Date tmp = this.convertToDate(renew);
                if (tmp != null || HL7_NULL.equals(renew)) {
                    demo.setHcRenewDate(tmp);
                }
            }
        }

        //save
        demographicDao.saveClient(demo);
        PatientPhoneCompanions.record(demographicExtDao, phoneOriginalDao, demo.getDemographicNo(),
                demo.getProviderNo(), null, List.of(home, work));

        //save temporary MRN; one that is already stored is kept, another one replaces it
        PatientId tempMrn = internalIds.get("TMR");
        if (tempMrn != null) {
            OtherIdManager.saveIdDemographic(demographicNo, "TMR", tempMrn.getId());
        }

    }

    /**
     * Keeps the version of the patient's record that an update is about to replace, with the extension
     * rows (cell phone, telephone extensions) that the chart's history reads together with it.
     */
    private void archiveReplacedVersion(Demographic stored) {
        Long archiveId = demographicArchiveDao.archiveRecord(stored);
        for (DemographicExt extension : demographicExtDao
                .getDemographicExtByDemographicNo(stored.getDemographicNo())) {
            DemographicExtArchive archive = new DemographicExtArchive(extension);
            archive.setArchiveId(archiveId);
            demographicExtArchiveDao.saveEntity(archive);
        }
    }

    /**
     * Writes the parts of the address (PID-11) that the message carries and keeps the others. A null that
     * comes without any other part stands for the whole field and deletes the whole address. The chart holds
     * both street lines in one column, so a second line without the first does not replace what is there.
     */
    private void updateAddress(Demographic demo) {
        String street = sentValue("/.PID-11-1");
        String secondLine = sentValue("/.PID-11-2");
        String city = sentValue("/.PID-11-3");
        String province = sentValue("/.PID-11-4");
        String postal = sentValue("/.PID-11-5");
        if ("".equals(street) && secondLine == null && city == null && province == null && postal == null) {
            city = province = postal = "";
        }
        if (street != null || secondLine != null && StringUtils.isBlank(demo.getAddress())) {
            demo.setAddress(getAddress());
        }
        if (city != null) demo.setCity(city);
        if (province != null) demo.setProvince(province);
        if (postal != null) demo.setPostal(postal);
    }

    /**
     * What an update says about a value: {@code null} when the message leaves it out, which keeps the
     * stored one, and an empty text for the explicit null of HL7, which deletes it.
     */
    private String sentValue(String path) {
        try {
            String value = get(path);
            return value == null || value.isBlank() ? null : HL7_NULL.equals(value) ? "" : value;
        } catch (HL7Exception absent) {
            return null;
        } catch (RuntimeException absent) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(absent);
            return null;
        }
    }

    /** The telephone number of an update, or {@code stored} when the message leaves it out. */
    private String sentPhone(int field, String stored) throws HL7Exception {
        String sent = extractXtnPhone(field);
        return sent.isBlank() && sentValue("/.PID-" + field + "-1") == null ? stored : sent;
    }

    /**
     * @param demographicNo
     * @throws HL7Exception
     */
    private void createNewAppointment(Integer demographicNo) throws HL7Exception {
        Demographic demographic = demographicDao.getClientByDemographicNo(demographicNo);
        if (demographic == null) {
            logger.error("Unable to retrieve patient data..cannot make appointment");
            throw new HL7Exception("Unable to retrieve patient data..cannot make appointment");
        }
        //match providers - STAR id is linked from OtherId table
        Provider provider = null;
        OtherId otherId = OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", getApptPractitionerNo());
        if (otherId != null) {
            provider = providerDao.getProvider(otherId.getTableId());
        }
        if (provider == null) {
            logger.error("Unable to match providers..cannot make appointment");
            throw new HL7Exception("Unable to match appointment provider");
        }
        //create appt
        Appointment appt = new Appointment();
        appt.setAppointmentDate(getApptStartDate());
        appt.setCreateDateTime(new Date());
        appt.setCreator("PHS/STAR");
        appt.setDemographicNo(demographicNo);
        appt.setStartTime(getApptStartDate());
        appt.setEndTime(getApptEndDate(provider.getProviderNo()));
        appt.setLocation(getApptLocation());
        appt.setName(demographic.getFormattedName());
        appt.setProviderNo(provider.getProviderNo());
        appt.setType(getApptType());
        appt.setReason(getApptReason());


        //String programId = findProgram(getApptResourceUnit(),getProcedureName());
		/*
		String programId = findProgram2();
		Program p = null;
		if(programId != null) {
			p = programDao.getProgram(Integer.parseInt(programId));
			if(p != null) {
				appt.setProgramId(p.getId());
			} else {
				throw new HL7Exception("Unconfigured appointment resource unit");
			}
		}
		*/

        //TODO: fix the bug in schedule
        appt.setProgramId(0);

        appt.setNotes("");
        appt.setRemarks("");
        appt.setResources("");
        appt.setStatus("t");

        //if(appointmentDao.checkForConflict(appt)) {
        //	logger.error("Conflict");
        //	throw new HL7Exception("Unable to schedule this appointment due to conflict");
        //}

        //save it
        appointmentDao.persist(appt);

        //patbooking_id (alternate appt_id that relates to PHS/STAR)
        OtherIdManager.saveIdAppointment(appt.getId(), "patbooking_id", getApptPatBookingId());

        //Temporary Account number, and Account number
        Map<String, PatientId> internalIds = this.extractInternalPatientIds();
        PatientId tan = internalIds.get("TAN");
        if (tan != null) {
            OtherIdManager.saveIdAppointment(appt.getId(), "TAN", tan.getId());
        }
        PatientId an = internalIds.get("AN");
        if (an == null) {
            an = extractPatientAccountNumber();
        }
        if (an != null) {
            OtherIdManager.saveIdAppointment(appt.getId(), "AN", an.getId());
        }

    }

    /**
     * Reschedule an existing appointment. We match on Temporary Account Number or Account Number.
     *
     * @throws HL7Exception also when no appointment matches, so that the file can be sent again after its booking
     */
    public void rescheduleAppointment() throws HL7Exception {
        //find appointment by TAN or AN
        Map<String, PatientId> ids = this.extractInternalPatientIds();
        OtherId otherId = null;
        if (ids.get("TAN") != null) {
            otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "TAN", ids.get("TAN").getId());
        }
        if (ids.get("AN") != null) {
            otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", ids.get("AN").getId());
        }
        if (otherId == null && extractPatientAccountNumber() != null) {
            otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", extractPatientAccountNumber().getId());
        }
        if (otherId == null) {
            throw new HL7Exception("Could not find the appointment to reschedule");
        }

        Appointment appt = appointmentDao.find(Integer.valueOf(otherId.getTableId()));

        if (appt == null) {
            throw new HL7Exception("Could not load the appointment to reschedule");
        }

        Demographic demographic = demographicDao.getClientByDemographicNo(appt.getDemographicNo());

        //match providers - STAR id is linked from OtherId table
        Provider provider = null;
        OtherId pOtherId = OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", getApptPractitionerNo());
        if (pOtherId != null) {
            provider = providerDao.getProvider(pOtherId.getTableId());
        }
        if (provider == null) {
            logger.error("Unable to match providers..cannot make appointment");
            throw new HL7Exception("Unable to match appointment provider");
        }

//		String programId = findProgram(getApptResourceUnit(),getProcedureName());
        // Resolve and validate the program first: its HL7Exception must fire before anything is
        // archived or changed, or the archive would gain a version that was never replaced.
        String programId = findProgram2();
        Program p = null;
        if (programId != null) {
            p = programDao.getProgram(Integer.parseInt(programId));
            if (p == null) {
                throw new HL7Exception("Unconfigured appointment resource unit");
            }
        }

        // Refuses a duration the message cannot mean, so it too comes before the archive.
        Date end = getApptEndDate(provider.getProviderNo());

        // Keep the replaced version in appointmentArchive before moving the appointment (issue #4589).
        appointmentArchiveDao.archiveAppointment(appt);

        appt.setProviderNo(provider.getProviderNo());
        appt.setAppointmentDate(getApptStartDate());
        appt.setStartTime(getApptStartDate());
        appt.setEndTime(end);
        appt.setLocation(getApptLocation());
        appt.setType(getApptType());
        appt.setReason(getApptReason());
        if (p != null) {
            appt.setProgramId(p.getId());
        }
        //TODO: fix the bug in schedule
        appt.setProgramId(0);


        //if(appointmentDao.checkForConflict(appt)) {
        //	logger.error("Conflict");
        //	throw new HL7Exception("Unable to schedule this appointment due to conflict");
        //}

        appointmentDao.merge(appt);


    }

    /**
     * Update the appointment status, when the message matches an appointment. A patient can arrive and
     * leave without a booking, so a message that matches none is not a failure.
     *
     * @param newStatus
     * @throws HL7Exception
     */
    public void updateAppointmentStatus(String newStatus) throws HL7Exception {
        updateAppointmentStatus(newStatus, false);
    }

    private void updateAppointmentStatus(String newStatus, boolean bookingRequired) throws HL7Exception {
        //find appt by TAN/AN
        PatientId id = this.getTemporaryAccountNumber();
        Map<String, PatientId> ids = this.extractInternalPatientIds();
        OtherId otherId = null;
        if (id != null) {
            otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "TAN", id.getId());
        } else {
            if (ids.get("TAN") != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "TAN", ids.get("TAN").getId());
            }
            if (ids.get("AN") != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", ids.get("AN").getId());
            }
            if (otherId == null && extractPatientAccountNumber() != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", extractPatientAccountNumber().getId());
            }
        }


        Appointment appt = otherId == null ? null : appointmentDao.find(Integer.parseInt(otherId.getTableId()));

        if (appt == null) {
            if (bookingRequired) {
                throw new HL7Exception("Could not find the appointment whose status changes");
            }
            logger.warn("Could not find the appointment whose status changes");
            return;
        }

        // Archive the version being replaced, before the status changes (issue #4589).
        appointmentArchiveDao.archiveAppointment(appt);
        appt.setStatus(newStatus);

        appointmentDao.merge(appt);
    }

    public void updateAppointmentAccountNumber() throws HL7Exception {
        OtherId otherId = null;
        PatientId id = getTemporaryAccountNumber();
        Map<String, PatientId> ids = this.extractInternalPatientIds();

        if (id != null) {
            otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "TAN", id.getId());
        } else {
            //find appt by TAN or AN
            if (ids.get("TAN") != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "TAN", ids.get("TAN").getId());
            }
            if (ids.get("AN") != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", ids.get("AN").getId());
            }
            if (otherId == null && extractPatientAccountNumber() != null) {
                otherId = OtherIdManager.searchTable(OtherIdManager.APPOINTMENT, "AN", extractPatientAccountNumber().getId());
            }
        }

        if (otherId == null) {
            logger.warn("Could not find appt to reschedule");
            return;
        }

        Appointment appt = appointmentDao.find(Integer.parseInt(otherId.getTableId()));

        if (appt == null) {
            logger.warn("couldn't load up the appt");
            return;
        }
        if (getAccountNumber() != null) {
            OtherIdManager.saveIdAppointment(appt.getId(), "AN", getAccountNumber().getId());
        }
        if (ids.get("AN") != null) {
            OtherIdManager.saveIdAppointment(appt.getId(), "AN", getAccountNumber().getId());
        }
    }

    /**
     * MFI - Master File Identification
     * MFE - Master File Entry
     * STF - Staff Identification
     * PRA - Practitioner Detail
     * ZST - <unknown>
     * ZRA - <unknown>
     *
     * @throws HL7Exception
     */
    public void handleStaffMasterFile() throws HL7Exception {
        writeMessage(() -> {
            writeStaff();
            return null;
        });
    }

    private void writeStaff() throws HL7Exception {
        //MFI section is pretty straightforward., don't think we need these values.
        String mfIdentifierId = this.extractOrEmpty("MFI-1-1");
        String mfIdentifierText = this.extractOrEmpty("MFI-1-2");
        String mfIdentifierCodeSys = this.extractOrEmpty("MFI-1-3");
        String mfIdentifierAltId = this.extractOrEmpty("MFI-1-4");
        String mfIdentifierAltText = this.extractOrEmpty("MFI-1-5");
        String mfIdentifierAltCodeSys = this.extractOrEmpty("MFI-1-6");
        String fileLevelEventCode = this.extractOrEmpty("MFI-3");
        String effectiveDateTime = this.extractOrEmpty("MFI-5");
        String responseLevelCode = this.extractOrEmpty("MFI-6");


        String recordLevelEventCode = this.extractOrEmpty("/MF_STAFF/MFE-1");    //handle only MAD/MUP

        if (recordLevelEventCode.equals("MDL")) {
            //delete event.
            logger.warn("Received an MFN delete..ignoring.");
            return;
        }

        String recordEffectiveDateTime = this.extractOrEmpty("/MF_STAFF/MFE-3"); //assume now
        String practId = this.extractOrEmpty("/MF_STAFF/MFE-4-1"); //use 1st comp. to insert/update.pri key

        //staff segment - the meat of the info.
        String stfPractId = this.extractOrEmpty("/MF_STAFF/STF-1");    //same as practId .. or should be.
        Map<String, StaffId> staffIds = this.extractStaffIds();
        String lastName = this.extractOrEmpty("/MF_STAFF/STF-3-1");
        String firstName = this.extractOrEmpty("/MF_STAFF/STF-3-2");
        String middleName = this.extractOrEmpty("/MF_STAFF/STF-3-3");
        String staffType = this.extractOrEmpty("/MF_STAFF/STF-4");         //eg. MD
        String active = this.extractOrEmpty("/MF_STAFF/STF-7"); //eg. 'A' or 'I'

        //repetition
        //(905)555-1212X1234^WPN^PH^^^905^5551212^1234
        //[NNN] [(999)]999-9999 [X99999] [B99999] [C any text] ^ <telecommunication use code (ID)> ^ <telecommunication equipment type (ID)> ^ <email address (ST)> ^ <county code (NM)> ^ <area/city code (NM)> ^ <phone number (NM) ^ <extension (NM)> ^ <any text (st)>
        String phone = null;
        String fax = null;

        int repetitions = t.getSegment("/MF_STAFF/STF").getField(10).length;
        for (int x = 0; x < repetitions; x++) {
            String path = "/MF_STAFF/STF-10(" + x + ")-";
            String typeCode = extractOrEmpty(path + "3");
            if ("PH".equals(typeCode)) phone = extractXtnPhone(path);
            if ("FX".equals(typeCode)) fax = extractXtnPhone(path);
        }

        //repetitive
        String address = this.extractOrEmpty("/MF_STAFF/STF-11-1");
        String address2 = this.extractOrEmpty("/MF_STAFF/STF-11-2");
        String city = this.extractOrEmpty("/MF_STAFF/STF-11-3");
        String province = this.extractOrEmpty("/MF_STAFF/STF-11-4");
        String postal = this.extractOrEmpty("/MF_STAFF/STF-11-5");
        String country = this.extractOrEmpty("/MF_STAFF/STF-11-6");
        String type = this.extractOrEmpty("/MF_STAFF/STF-11-7"); //H,O,M

        String jobCode = this.extractOrEmpty("/MF_STAFF/STF-19");    //MD

        //practitioner - do we need this?
        String praPractId = this.extractOrEmpty("/MF_STAFF/PRA-1-1"); //should be same as pract_id
        //specialty = 1&FAMILY PRACTITIONER&99H62&1&FAMILY PRACTITIONER&99SPC
        String praSpecialty = this.extractOrEmpty("/MF_STAFF/PRA-5-1-2"); //should be same as pract_id


        //logger.info("mfId="+mfId);
        ProfessionalSpecialist specialist = null;
        specialist = professionalSpecialistDao.getByReferralNo(practId);
        if (specialist == null) {
            //insert
            specialist = new ProfessionalSpecialist();
            specialist.setReferralNo(practId);
        }
        //update fields
        specialist.setLastName(lastName);
        specialist.setFirstName(firstName);
        specialist.setSpecialtyType(praSpecialty);
        specialist.setStreetAddress(address + "\n" + address2 + "\n" + city + " " + province + "\n" + postal + "\n" + country);
        var telephone = MachinePhoneInput.read("hl7", "professionalSpecialists", "phone",
                specialist.phoneNumberAsNumber().stored(), phone, country);
        var facsimile = MachinePhoneInput.read("hl7", "professionalSpecialists", "fax",
                specialist.faxNumberAsNumber().stored(), fax, country);
        if (telephone.changed()) specialist.setPhoneNumber(telephone.normalized());
        if (facsimile.changed()) specialist.setFaxNumber(facsimile.normalized());
        String previous = specialist.getAnnotation();
        var inputs = List.of(telephone, facsimile);
        String annotation = MachinePhoneInput.append(previous, inputs);
        if (!java.util.Objects.equals(annotation, previous)) specialist.applyIntakeAnnotation(annotation);
        if (specialist.getId() == null) professionalSpecialistDao.persist(specialist);
        else professionalSpecialistDao.merge(specialist);
        var rows = new java.util.ArrayList<PhoneOriginalRow>();
        telephone.archive(rows, specialist.getId(), specialist.getPhoneNumber() == null
                ? null : specialist.phoneNumberAsNumber().stored(), false);
        facsimile.archive(rows, specialist.getId(), specialist.getFaxNumber() == null
                ? null : specialist.faxNumberAsNumber().stored(), false);
        MachinePhoneInput.archiveNote(rows, specialist.getId(), previous, annotation, inputs);
        if (!rows.isEmpty()) phoneOriginalDao.save(rows, specialist.getId().toString());
    }


    public void updatePrimaryPhysician(int demographicNo) {
        String attendingId = this.getAttendingId();
        if (attendingId.length() > 0) {
            OtherId otherId = OtherIdManager.searchTable(OtherIdManager.PROVIDER, "STAR", attendingId);
            if (otherId != null) {
                String providerNo = otherId.getTableId();
                Demographic d = demographicDao.getClientByDemographicNo(demographicNo);
                if (d != null) {
                    d.setProviderNo(providerNo);
                    demographicDao.saveClient(d);
                }
            } else {
                logger.warn("Attending not found in oscar");
            }
        }

    }

    /**
     * This method is the entry point.
     * <p>
     * Logic to choose which message type we have, and to handle it.
     */
    public void init(String hl7Body) throws HL7Exception {
        init(hl7Body, null, null);
    }

    public void init(String hl7Body, LoggedInInfo actor, String ipAddress) throws HL7Exception {
        Parser p = new GenericParser();
        p.setValidationContext(new NoValidation());
        String message = hl7Body.replace("\n", "\r\n");
        // GenericParser also reads HL7 v2 XML. Refuse a DOCTYPE before HAPI sees it: HAPI 2.x no
        // longer loads external entities or DTDs, but it still expands internal entities.
        Hl7XmlMessageValidator.requireNoDocumentType(p, message);
        msg = p.parse(message);

        t = new Terser(msg);
        String msgType = t.get("/MSH-9-1");
        String triggerEvent = t.get("/MSH-9-2");
        String controlId = t.get("/MSH-10-1");

        logger.info("Processing incoming PHS/STAR message");

        //ADT A14 is PENDING ADMIT
        if (msgType.equals("ADT") && triggerEvent.equals("A14")) {
            logger.info("Pending Admit");
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            if (demographicNo == null) {
                createDemographic();
            }
        }

        //ADT A08 is UPDATE PATIENT INFORMATION, ADT A31 UPDATE PERSON INFORMATION
        if (msgType.equals("ADT") && (triggerEvent.equals("A08") || triggerEvent.equals("A31"))) {
            logger.info("Update Patient/Person Information");

            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            if (demographicNo == null) {
                logger.warn("PHS/STAR update not applied: the patient is not on file");
                throw new PatientNotOnFileException();
            }
            updateDemographic(demographicNo);
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }

        //SIU S12 is NEW APPOINTMENT
        if (msgType.equals("SIU") && triggerEvent.equals("S12")) {
            logger.info("Schedule a new appointment");

            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            if (demographicNo == null) {
                // A duration the booking is refused for must not leave a new patient behind.
                statedMinutes(extractOrEmpty("/SCH-9-1"));
                demographicNo = createDemographic();
            }

            createNewAppointment(demographicNo);
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }

        //SIU S13 is RESCHEDULED APPOINTMENT
        if (msgType.equals("SIU") && triggerEvent.equals("S13")) {
            logger.info("Reschedule Appointment");
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            rescheduleAppointment();
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }

        //SIU S14 is CHANGED APPOINTMENT
        if (msgType.equals("SIU") && triggerEvent.equals("S14")) {
            logger.info("Change Appointment");
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            rescheduleAppointment();
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }


        //ADT A27 is CANCEL PENDING ADMIT - don't do anything? (happens with an S15)
        if (msgType.equals("ADT") && triggerEvent.equals("A27")) {
            logger.info("cancel pending admit");
        }


        //SIU S15 is CANCEL APPOINTMENT status='C'
        if (msgType.equals("SIU") && triggerEvent.equals("S15")) {
            logger.info("cancel appointment");
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            updateAppointmentStatus("C", true);
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }


        //ADT A04 is REGISTER A PATIENT
        if (msgType.equals("ADT") && triggerEvent.equals("A04")) {
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            if (demographicNo == null) {
                logger.warn("PHS/STAR update not applied: the patient is not on file");
                throw new PatientNotOnFileException();
            }
            updateDemographic(demographicNo);
            updateAppointmentAccountNumber();
            updateAppointmentStatus("H");
            //updatePrimaryPhysician(demographicNo);
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }


        //ADT A03 is DISCHARGE A PATIENT (they are done!).
        if (msgType.equals("ADT") && triggerEvent.equals("A03")) {
            Integer demographicNo = this.doKeyMatching(extractInternalPatientIds());
            updateAppointmentStatus("E");
            logPatientMessage(actor, ipAddress, controlId, msgType, triggerEvent, demographicNo);
        }

        //MFN M02 is Master file - staff practitioner
        if (msgType.equals("MFN") && triggerEvent.equals("M02")) {
            handleStaffMasterFile();
        }

    }


    /////////// GETTERS ////////////////

    // A path that starts with "/." finds a segment that HAPI may have filed in a group; see get(String).
    // It can also move the Terser there, so the paths that follow it must be absolute.


    public String getAddress() {
        try {
            String address1 = this.extractOrEmpty("/.PID-11-1");
            String address2 = this.extractOrEmpty("/.PID-11-2");
            return (address1 + " " + address2).trim();
        } catch (Exception e) {
            return "";
        }
    }

    public String getCity() {
        try {
            String var = this.extractOrEmpty("/.PID-11-3");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getProvince() {
        try {
            String var = this.extractOrEmpty("/.PID-11-4");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getPostalCode() {
        try {
            String var = this.extractOrEmpty("/.PID-11-5");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getCountry() {
        try {
            String var = this.extractOrEmpty("/.PID-11-6");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getPhone() {
        try {
            String var = extractXtnPhone(13);
            return var;
        } catch (HL7Exception e) {
            return "";
        }
    }

    public String getBusinessPhone() {
        try {
            String var = extractXtnPhone(14);
            return var;
        } catch (HL7Exception e) {
            return "";
        }
    }

    public String getDateOfBirth() {
        try {
            String var = this.extractOrEmpty("/.PID-7-1");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public PatientId getAccountNumber() {
        try {
            String id = get("/.PID-18-1");
            String authority = get("/.PID-18-4");
            String typeId = get("/.PID-18-5");

            if (id == null || authority == null)
                return null;

            return new PatientId(id, authority, typeId);
        } catch (Exception e) {
            return null;
        }
    }

    public PatientId getTemporaryAccountNumber() {
        try {
            String id = get("/.PV1-50-1");
            String authority = get("/.PV1-50-4");
            String typeId = get("/.PV1-50-5");

            if (id == null || authority == null || typeId == null) {
                //try insurance way
                id = t.get("/INSURANCE/PV1-50-1");
                authority = t.get("/INSURANCE/PV1-50-4");
                typeId = t.get("/INSURANCE/PV1-50-5");
                if (id == null || authority == null || typeId == null) {
                    return null;
                }
            }

            return new PatientId(id, authority, typeId);
        } catch (Exception e) {
            return null;
        }
    }

    public String getApptPractitionerNo() {
        try {
            String var = this.extractOrEmpty("/.AIP-3-1");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public Date getApptStartDate() {

        try {
            String startTimeStr = t.get("/SCH-11-4");
            Date startTime = this.convertToDate(startTimeStr);
            return startTime;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * The last minute of the appointment.
     *
     * @param providerNo the appointment's provider: a message that states no duration, or 0, takes one slot of
     *                   that provider's schedule
     * @throws HL7Exception for a negative duration, which would end the visit before it starts
     */
    public Date getApptEndDate(String providerNo) throws HL7Exception {
        Date startDate = getApptStartDate();
        String aptDuration = null;
        String aptDurationUnit = null;

        try {
            aptDuration = extractOrEmpty("/SCH-9-1");
            aptDurationUnit = t.get("/SCH-10-1");
        } catch (Exception e) {
            return null;
        }

        int minutes = statedMinutes(aptDuration);
        if (minutes == 0) {
            minutes = ProviderPreference.slotMinutes(providerPreferenceDao.find(providerNo));
        }

        Calendar cal = Calendar.getInstance();
        cal.setTime(startDate);
        cal.add(Calendar.MINUTE, minutes - 1);

        return cal.getTime();
    }

    /** The minutes a message states in SCH-9, or 0 when it states none. */
    private static int statedMinutes(String duration) throws HL7Exception {
        int minutes = duration.isBlank() ? 0 : Integer.parseInt(duration);
        if (minutes < 0) {
            throw new HL7Exception("The appointment duration is negative");
        }
        return minutes;
    }

    public String getApptLocation() {
        try {
            String var = this.extractOrEmpty("/.AIL-3-9");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getApptPatBookingId() {
        try {
            String var = this.extractOrEmpty("/SCH-2(1)-1");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getApptReason() {
        try {
            String var = this.extractOrEmpty("/SCH-7-1");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getApptType() {
        try {
            String var = this.extractOrEmpty("/SCH-8-2");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getApptResourceUnit() {
        try {
            String var = this.extractOrEmpty("/SCH-5-2");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getSex() {
        try {
            String var = this.extractOrEmpty("/.PID-8");
            return var;
        } catch (Exception e) {
            return "";
        }
    }

    public String getFirstName() {
        try {
            String firstName = this.extractOrEmpty("/.PID-5-2");
            return firstName;
        } catch (Exception e) {
            return "";
        }
    }

    public String getMiddleName() {
        try {
            String middleName = this.extractOrEmpty("/.PID-5-3");
            //"" populating middleName on update
            if (middleName.equals("\"\"")) {
                middleName = "";
            }
            return middleName;
        } catch (Exception e) {
            return "";
        }
    }

    public String getLastName() {
        try {
            String lastName = this.extractOrEmpty("/.PID-5-1");
            return lastName;
        } catch (Exception e) {
            return "";
        }
    }


    /** The PD1-4 (primary care provider) number, or {@code ""}; see {@link #primaryPractitioner}. */
    public String getPrimaryPractitionerId() {
        return primaryPractitioner(1);
    }

    /** The PD1-4 family name, from the PD1 that gave the number; see {@link #primaryPractitioner}. */
    public String getPrimaryPractitionerLastName() {
        return primaryPractitioner(2);
    }

    /** The PD1-4 given name, from the PD1 that gave the number; see {@link #primaryPractitioner}. */
    public String getPrimaryPractitionerFirstName() {
        return primaryPractitioner(3);
    }

    /**
     * A component of PD1-4, the patient's primary care provider, which the handler writes as the
     * referral doctor. It is read from the PD1 that HAPI files under the INSURANCE group, where a
     * PD1 sent after the insurance segments lands, and all three components come from that one
     * segment. OSCAR 19 read the names from the PD1 in its standard place, which such a message
     * leaves empty, so the referral doctor's name was written as ", ".
     *
     * <p>A PD1 in its standard place has never been written: OSCAR 19's number getter found it and
     * returned nothing, and this keeps that. Writing it would start replacing, on every update, the
     * referral doctor that a clinic whose feed sends one there keeps by hand and bills referrals
     * with, so it is a change of behaviour to decide on its own, not a repair.
     *
     * @param component 1 for the number, 2 for the family name, 3 for the given name
     * @return the component, or {@code ""} when the message names no practitioner this handler writes
     */
    private String primaryPractitioner(int component) {
        if (!fieldOrEmpty("/PD1-4-1").isEmpty()) {
            return "";
        }
        return fieldOrEmpty("/INSURANCE/PD1-4-1").isEmpty() ? "" : fieldOrEmpty("/INSURANCE/PD1-4-" + component);
    }

    /** A field of the message, or {@code ""} when the message's structure has no such place. */
    private String fieldOrEmpty(String path) {
        try {
            return extractOrEmpty(path);
        } catch (HL7Exception absent) {
            return "";
        } catch (RuntimeException absent) {
            Hl7Utils.rethrowUnlessHl7AccessFailure(absent);
            return "";
        }
    }

    /**
     * The {@code <rdohip>} and {@code <rd>} elements of the family doctor column, from PD1-4, or
     * {@code null} when there are none to write: the message names no practitioner this handler
     * writes, or the practitioner does not fit the column. The column holds
     * {@link Demographic#FAMILY_DOCTOR_MAX_LENGTH} characters and a longer value fails the whole
     * patient save, so a practitioner who does not fit is left out, with a warning, and the rest of
     * the patient's details are still saved.
     */
    private String primaryPractitionerReferral() {
        if (getPrimaryPractitionerId().isEmpty()) {
            return null;
        }
        String referralDoctor = "<rdohip>" + getPrimaryPractitionerId() + "</rdohip><rd>"
                + getPrimaryPractitionerLastName() + ", " + getPrimaryPractitionerFirstName() + "</rd>";
        if (!FamilyDoctorColumn.fits(referralDoctor)) {
            logger.warn("PHS/STAR primary care provider does not fit the family doctor column; the referral doctor was not written");
            return null;
        }
        return referralDoctor;
    }

    protected void logPatientMessage(LoggedInInfo actor, String ipAddress, String messageId,
                                     String type, String event, int demographicNo) {
        String code = type.matches("[A-Z0-9]{3}") && event.matches("[A-Z0-9]{3}") ? type + "^" + event : "HL7";
        String correlation = StringUtils.left(messageId, 80);
        LogAction.addLog(actor == null ? null : actor.getLoggedInProviderNo(), "incoming_hl7", code,
                correlation, ipAddress, Integer.toString(demographicNo), null);
    }

    //PV1-7
    public String getAttendingId() {
        try {
            String var = this.extractOrEmpty("/PV1-7-1");
            if (var != null && var.length() > 0) {
                return var;
            }
        } catch (Exception e) {/*swallow exception*/}

        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-7-1");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }

    public String getAttendingLastName() {
        try {
            String var = this.extractOrEmpty("/PV1-7-2");
            return var;
        } catch (Exception e) {/*swallow exception*/}
        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-7-2");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }

    public String getAttendingFirstName() {
        try {
            String var = this.extractOrEmpty("/PV1-7-3");
            return var;
        } catch (Exception e) {/*swallow exception*/}
        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-7-3");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }


    //PV1-17
    public String getAdmittingId() {
        try {
            String var = this.extractOrEmpty("/PV1-17-1");
            return var;
        } catch (Exception e) {/*swallow exception*/}
        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-17-1");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }

    public String getAdmittingLastName() {
        try {
            String var = this.extractOrEmpty("/PV1-17-2");
            return var;
        } catch (Exception e) {/*swallow exception*/}
        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-17-2");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }

    public String getAdmittingFirstName() {
        try {
            String var = this.extractOrEmpty("/PV1-17-3");
            return var;
        } catch (Exception e) {/*swallow exception*/}
        try {
            String var = this.extractOrEmpty("/INSURANCE/PV1-17-3");
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }

    public String getProcedureName() {
        try {
            String var = this.extractOrEmpty("/.AIS-3-1");
            return var;
        } catch (Exception e) {/*swallow exception*/}

        return new String();

    }

    private String findProgram2() {
        //service = pv1-10
        //patient_type = pv1-18
        //location= pv2-23-3
        String service = null;
        String patientType = null;
        String location = null;

        service = getValueAndTryGroup("/PV1-10", "INSURANCE");
        patientType = getValueAndTryGroup("/PV1-18", "INSURANCE");
        location = getValueAndTryGroup("/PV2-23-3", "INSURANCE");


        if (service.length() == 0 || patientType.length() == 0 || location.length() == 0) {
            logger.warn("Did not have all information to determine program");
            return null;
        }

        String programId = readProgramMappingFile(service, patientType, location);


        return programId;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private String readProgramMappingFile(String service, String patientType, String location) {
        String filename = CarlosProperties.getInstance().getProperty("phs_star.program_file");
        if (filename == null) {
            logger.warn("Cannot lookup program. Config file not found");
            return null;
        }
        InputStream is = null;

        try {
            is = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(filename)));

            if (is != null) {
                XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                XmlDocument doc = null;
                try {
                    doc = parser.parse(is);
                } catch (Exception e) {
                    logger.error("Error: {}", LogSafe.exceptionTrace(e));
                    return null;
                }

                XmlElement root = doc.getRootElement();
                @SuppressWarnings("unchecked")
                List<XmlElement> items = root.getChildren();
                for (int i = 0; i < items.size(); i++) {
                    XmlElement e = items.get(i);
                    if (e.getName().equals("mapping")) {
                        String service1 = e.getAttributeValue("service");
                        String patientType1 = e.getAttributeValue("patientType");
                        String location1 = e.getAttributeValue("location");

                        if (service1.equals(service) && patientType1.equals(patientType) && location1.equals(location)) {
                            return e.getAttributeValue("programId");
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("error: {}", LogSafe.exceptionTrace(e));
        } finally {
            if (is != null) {
                try {
                    is.close();
                } catch (IOException e) {
                    logger.error("error: {}", LogSafe.exceptionTrace(e));
                }
            }
        }
        return null;
    }

    public String getValueAndTryGroup(String path, String group) {
        try {
            String var = this.extractOrEmpty(path);
            if (var != null && var.length() > 0) {
                return var;
            }
        } catch (Exception e) {/*swallow exception*/}

        try {
            String var = this.extractOrEmpty("/" + group + path);
            return var;
        } catch (Exception ee) {/*swallow exception*/}
        return new String();

    }
}
