/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.webserv.rest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Calendar;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.DemographicExt.DemographicProperty;
import io.github.carlos_emr.carlos.commn.model.enumerator.CppCode;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.managers.DemographicExtensionNotFoundException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.NoteManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.webserv.rest.conversion.AllergyConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ConversionException;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicContactFewConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DemographicConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.MeasurementConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProfessionalSpecialistConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.ProviderConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.WaitingListNameConverter;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.OscarSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicContactFewTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SORTDIR;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SORTMODE;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProfessionalSpecialistTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.ProviderTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.StatusValueTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.WaitingListNameTo1;
import io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteConflict;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;


/**
 * Defines a service contract for main operations on demographic.
 */
@Path("/demographics")
@Component("demographicService")
@Consumes(MediaType.APPLICATION_JSON)
// XML stays first so a request without an explicit Accept keeps the representation the
// XML-only AbstractServiceImpl contract gave legacy callers; JSON is negotiated, not default.
@Produces({MediaType.APPLICATION_XML, MediaType.APPLICATION_JSON})
public class DemographicService extends AbstractServiceImpl {

    private enum IncludeType {
        ALLERGIES("allergies", "_allergy", Set.of("AllergiesAndAdverseReactions")),
        MEASUREMENTS("measurements", "_measurement", Set.of("CareElements")),
        // This route returns CPP histories and explicitly excludes Concerns below.
        NOTES("notes", "_casemgmt.notes", Set.of("PersonalHistory", "FamilyHistory", "PastHealth", "RiskFactors", "AlertsAndSpecialNeeds")),
        MEDICATIONS("medications", "_rx", Set.of("MedicationsAndTreatments")),
        CONTACTS("contacts", null, Set.of());

        private final String value;
        private final String securityObject;
        private final Set<String> sourceCategories;

        IncludeType(String value, String securityObject, Set<String> sourceCategories) {
            this.value = value;
            this.securityObject = securityObject;
            this.sourceCategories = sourceCategories;
        }

    public String getValue() {
            return value;
        }
    }

    public enum MeasurementType {
        HEIGHT("ht"),
        WEIGHT("wt");

        private final String abbreviation;

        MeasurementType(String abbreviation) {
            this.abbreviation = abbreviation;
        }

        public String getAbbreviation() {
            return abbreviation;
        }
    }


    @Autowired
    private DemographicManager demographicManager;

    @Autowired
    private ContactDao contactDao;

    @Autowired
    private AllergyManager allergyManager;

    @Autowired
    private MeasurementManager measurementManager;

    @Autowired
    private WaitingListDao waitingListDao;

    @Autowired
    private WaitingListNameDao waitingListNameDao;

    @Autowired
    private NoteManager noteManager;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private RxManager rxManager;

    @Autowired
    private SecUserRoleDao secUserRoleDao;

    @Autowired
    private ProfessionalSpecialistDao specialistDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    private final CdsLegacyProjectionService projections;
    private final DemographicDao updateRecords;

    /** Retained for Java callers constructing the existing projection-aware resource. */
    public DemographicService(CdsLegacyProjectionService projections) {
        this(projections, null);
    }

    @Autowired
    public DemographicService(CdsLegacyProjectionService projections, DemographicDao updateRecords) {
        this.projections = java.util.Objects.requireNonNull(projections);
        this.updateRecords = updateRecords;
    }

    private DemographicConverter demoConverter = new DemographicConverter();
    private DemographicContactFewConverter demoContactFewConverter = new DemographicContactFewConverter();

    private DemographicContactFewTo1 patientContact(LoggedInInfo info, DemographicContact relation, int contactId)
            throws ConversionException {
        Demographic contact = demographicManager.getDemographic(info, contactId);
        DemographicExt preference = demographicManager.getDemographicExt(info, contactId, "phone_preference");
        DemographicExt cell = demographicManager.getDemographicExt(info, contactId, "demo_cell");
        return demoContactFewConverter.getAsTransferObject(relation, contact,
                preference == null ? null : preference.getValue(), cell == null ? null : cell.getValue());
    }
    private WaitingListNameConverter waitingListNameConverter = new WaitingListNameConverter();
    private ProviderConverter providerConverter = new ProviderConverter();
    private ProfessionalSpecialistConverter specialistConverter = new ProfessionalSpecialistConverter();

    /** Object-level privilege check — no patient-specific restriction. */
    private LoggedInInfo requireDemographicPrivilege(String action) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (loggedInInfo == null) {
            throw new WebApplicationException(Response.status(Response.Status.UNAUTHORIZED).entity("Unauthorized").build());
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", action, null)) {
            throw new WebApplicationException(Response.status(Response.Status.FORBIDDEN).entity("Access Denied").build());
        }
        return loggedInInfo;
    }

    /** Record-level privilege check — enforces patient-specific access control. */
    private LoggedInInfo requireDemographicPrivilege(String action, Integer demographicNo) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (loggedInInfo == null) {
            throw new WebApplicationException(Response.status(Response.Status.UNAUTHORIZED).entity("Unauthorized").build());
        }
        if (demographicNo == null) {
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST).entity("Missing demographic identifier").build());
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", action, demographicNo)) {
            throw new WebApplicationException(Response.status(Response.Status.FORBIDDEN).entity("Access Denied").build());
        }
        return loggedInInfo;
    }


    /**
     * Finds all demographics.
     * <p/>
     * A null or zero offset starts at the first row; a null or zero limit uses the DAO
     * maximum (500). Negative values and limits above the maximum are rejected with HTTP 400.
     *
     * Rows and totals include only active patients the caller may read. Offset and limit
     * apply to that permitted set, so restricted rows cannot create premature empty pages.
     *
     * @param offset First permitted active patient to return
     * @param limit Maximum number of permitted patients to return
     * @return Permitted active demographics with an authorized total.
     * @throws BadRequestException if pagination is negative or the limit exceeds the DAO maximum
     */
    @GET
    public OscarSearchResponse<DemographicTo1> getAllDemographics(@QueryParam("offset") Integer offset, @QueryParam("limit") Integer limit) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r");
        if ((offset != null && offset < 0)
                || (limit != null && (limit < 0 || limit > DemographicDao.MAX_SEARCH_RESULT_SIZE))) {
            throw new BadRequestException("Invalid demographic list pagination");
        }
        OscarSearchResponse<DemographicTo1> result = new OscarSearchResponse<DemographicTo1>();

        if (offset == null) {
            offset = 0;
        }
        if (limit == null) {
            limit = 0;
        }

        result.setLimit(limit);
        result.setOffset(offset);
        result.setTotal(demographicManager.getActiveDemographicCount(loggedInInfo).intValue());

        for (Demographic demo : demographicManager.getActiveDemographics(loggedInInfo, offset, limit)) {
            result.getContent().add(demoConverter.getAsTransferObject(loggedInInfo, demo));
        }

        return result;
    }

    /**
     * Gets detailed demographic data.
     *
     * @param id Id of the demographic to get data for
     * @return Returns data for the demographic provided
     */
    @GET
    @Path("/{dataId}")
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DemographicTo1 getDemographicData(@PathParam("dataId") Integer id, @QueryParam("includes[]") List<String> include) throws PatientDirectiveException {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r", id);
        Set<String> categories = authorizeIncludedClinicalCategories(loggedInInfo, id, include);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND).entity("Demographic record not found: " + id).build());
        }
        if (!categories.isEmpty()) projections.requireRestSupported(id, categories);
        return buildDemographicTo1(loggedInInfo, demo, id, include);
    }

    /** Authorize every requested clinical category before any patient or provenance read. */
    private Set<String> authorizeIncludedClinicalCategories(LoggedInInfo loggedInInfo, Integer demographicNo, List<String> includes) {
        Set<String> categories = new LinkedHashSet<>();
        for (IncludeType type : IncludeType.values()) {
            if (includes.contains(type.value) && !type.sourceCategories.isEmpty()) {
                if (!securityInfoManager.hasPrivilege(loggedInInfo, type.securityObject, "r", demographicNo.toString()))
                    throw new SecurityException("missing required sec object (" + type.securityObject + ")");
                categories.addAll(type.sourceCategories);
            }
        }
        if (!categories.isEmpty() && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo))
            throw new SecurityException("Access Denied");
        return Set.copyOf(categories);
    }

    private DemographicTo1 buildDemographicTo1(LoggedInInfo loggedInInfo, Demographic demo, Integer id, List<String> include) {
        List<DemographicExt> demoExts = demographicManager.getDemographicExts(loggedInInfo, id);
        if (demoExts != null && !demoExts.isEmpty()) {
            DemographicExt[] demoExtArray = demoExts.toArray(new DemographicExt[demoExts.size()]);
            demo.setExtras(demoExtArray);
        }

        DemographicTo1 result = demoConverter.getAsTransferObject(loggedInInfo, demo);

        DemographicCust demoCust = demographicManager.getDemographicCust(loggedInInfo, id);
        if (demoCust != null) {
            result.setNurse(demoCust.getNurse());
            result.setResident(demoCust.getResident());
            result.setMidwife(demoCust.getMidwife());
            result.setNotes(demoCust.getNotes());
        }

        List<WaitingList> waitingList = waitingListDao.search_wlstatus(id);
        if (waitingList != null && !waitingList.isEmpty()) {
            WaitingList wl = waitingList.get(0);
            result.setWaitingListID(wl.getListId());
            result.setWaitingListNote(wl.getNote());
            result.setOnWaitingListSinceDate(wl.getOnListSince());
        }

        List<WaitingListName> waitingListNames = waitingListNameDao.findAll(null, null);
        if (waitingListNames != null) {
            List<WaitingListNameTo1> waitingListNameTo1s = new ArrayList<>();
            for (WaitingListName waitingListName : waitingListNames) {
                if (waitingListName.getIsHistory().equals("Y")) continue;

                waitingListNameTo1s.add(waitingListNameConverter.getAsTransferObject(loggedInInfo, waitingListName));
            }
            result.setWaitingListNames(waitingListNameTo1s);
        }

        List<ProfessionalSpecialist> referralDocs = specialistDao.findAll();
        if (referralDocs != null) {
            List<ProfessionalSpecialistTo1> professionalSpecialistTo1s = new ArrayList<>();
            for (ProfessionalSpecialist referralDoc : referralDocs) {
                if (referralDoc != null) {
                    professionalSpecialistTo1s.add(specialistConverter.getAsTransferObject(loggedInInfo, referralDoc));
                }
            }
            result.setReferralDoctors(professionalSpecialistTo1s);
        }

        List<SecUserRole> doctorRoles = secUserRoleDao.getSecUserRolesByRoleName("doctor");
        List<ProviderTo1> providerTo1s = new ArrayList<>();
        if (doctorRoles != null) {
            for (SecUserRole doctor : doctorRoles) {
                Provider provider = providerDao.getProvider(doctor.getProviderNo());
                if (provider != null) {
                    providerTo1s.add(providerConverter.getAsTransferObject(loggedInInfo, provider));
                }
            }
            result.setDoctors(providerTo1s);
        }

        List<SecUserRole> nurseRoles = secUserRoleDao.getSecUserRolesByRoleName("nurse");
        providerTo1s.clear();
        if (nurseRoles != null) {
            for (SecUserRole nurse : nurseRoles) {
                Provider provider = providerDao.getProvider(nurse.getProviderNo());
                if (provider != null) {
                    providerTo1s.add(providerConverter.getAsTransferObject(loggedInInfo, provider));
                }
            }
            result.setNurses(providerTo1s);
        }

        List<SecUserRole> midwifeRoles = secUserRoleDao.getSecUserRolesByRoleName("midwife");
        providerTo1s.clear();
        if (midwifeRoles != null) {
            for (SecUserRole midwife : midwifeRoles) {
                Provider provider = providerDao.getProvider(midwife.getProviderNo());
                if (provider != null) {
                    providerTo1s.add(providerConverter.getAsTransferObject(loggedInInfo, provider));
                }
            }
            result.setMidwives(providerTo1s);
        }

        List<DemographicContact> demoContacts = demographicManager.getDemographicContacts(loggedInInfo, id);
        if (demoContacts != null) {
            List<DemographicContactFewTo1> demographicContactFewTo1s = new ArrayList<>();
            List<DemographicContactFewTo1> demographicContactFewTo1Pros = new ArrayList<>();
            for (DemographicContact demoContact : demoContacts) {
                Integer contactId = Integer.valueOf(demoContact.getContactId());
                DemographicContactFewTo1 demoContactTo1 = new DemographicContactFewTo1();

                if (demoContact.getCategory().equals(DemographicContact.CATEGORY_PERSONAL)) {
                    if (demoContact.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
                        demoContactTo1 = patientContact(loggedInInfo, demoContact, contactId);
                    } else if (demoContact.getType() == DemographicContact.TYPE_CONTACT) {
                        Contact contactC = contactDao.find(contactId);
                        demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactC);
                    }
                    demographicContactFewTo1s.add(demoContactTo1);
                } else if (demoContact.getCategory().equals(DemographicContact.CATEGORY_PROFESSIONAL)) {
                    if (demoContact.getType() == DemographicContact.TYPE_PROVIDER) {
                        Provider contactP = providerDao.getProvider(contactId.toString());
                        demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactP);
                    } else if (demoContact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
                        ProfessionalSpecialist contactS = specialistDao.find(contactId);
                        demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactS);
                    }
                    demographicContactFewTo1Pros.add(demoContactTo1);
                }
            }
            result.setDemoContacts(demographicContactFewTo1s);
            result.setDemoContactPros(demographicContactFewTo1Pros);
        }

        List<String> patientStatusList = demographicManager.getPatientStatusList();
        List<String> rosterStatusList = demographicManager.getRosterStatusList();
        List<StatusValueTo1> statusValueTo1s = new ArrayList<>();
        if (patientStatusList != null) {
            for (String ps : patientStatusList) {
                StatusValueTo1 value = new StatusValueTo1(ps);
                statusValueTo1s.add(value);
            }
            result.setPatientStatusList(statusValueTo1s);
        }

        statusValueTo1s.clear();
        if (rosterStatusList != null) {
            for (String rs : rosterStatusList) {
                StatusValueTo1 value = new StatusValueTo1(rs);
                statusValueTo1s.add(value);
            }
            result.setRosterStatusList(statusValueTo1s);
        }

        if (include.contains(IncludeType.ALLERGIES.getValue())) {
            result.setAllergies(new AllergyConverter().getAllAsTransferObjects(loggedInInfo, allergyManager.getActiveAllergies(loggedInInfo, demo.getDemographicNo())));
        }

        if (include.contains(IncludeType.MEASUREMENTS.getValue())) {
            List<String> heightType = new ArrayList<>();
            heightType.add(MeasurementType.HEIGHT.getAbbreviation());
            List<String> weightType = new ArrayList<>();
            weightType.add(MeasurementType.WEIGHT.getAbbreviation());
            List<Measurement> heights = measurementManager.getMeasurementByType(loggedInInfo, demo.getDemographicNo(), heightType);
            List<Measurement> weights = measurementManager.getMeasurementByType(loggedInInfo, demo.getDemographicNo(), weightType);
            Calendar calendar = Calendar.getInstance();
            calendar.add(Calendar.YEAR, -3);
            List<Measurement> measurements = measurementManager.getLatestMeasurementsByDemographicIdObservedAfter(loggedInInfo, demo.getDemographicNo(), calendar.getTime());
            //Just send most recent height and weight
            if (!heights.isEmpty() && !measurements.contains(heights.get(0))) {
                measurements.add(heights.get(0));
            }
            if (!weights.isEmpty() && !measurements.contains(weights.get(0))) {
                measurements.add(weights.get(0));
            }
            result.setMeasurements(new MeasurementConverter().getAllAsTransferObjects(loggedInInfo, new ArrayList<>(measurements)));
        }

        if (include.contains(IncludeType.NOTES.getValue())) {
            // Avoid sending out 'concerns' as it is too sensitive to pass
            List<String> cppCodeList = CppCode.toStringList();
            cppCodeList.remove(CppCode.CONCERNS.getCode());
            result.setEncounterNotes(noteManager.getActiveCppNotes(loggedInInfo, demo.getDemographicNo(), cppCodeList.toArray(new String[0])));
        }

        if (include.contains(IncludeType.MEDICATIONS.getValue())) {
            List<String> singleLineMedications = rxManager.getCurrentSingleLineMedications(loggedInInfo, demo.getDemographicNo());
            result.setMedicationSummary(singleLineMedications);
        }

        return result;
    }

    /**
     * Gets basic demographic data.
     *
     * @param id       Id of the demographic to get data for
     * @param includes An array of strings that include additional information in the returned data
     *                 Possible includes are:
     *                 - contacts = includes the DemographicContacts in the results
     * @return Returns data for the demographic provided
     */
    @GET
    @Path("/basic/{dataId}")
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DemographicTo1 getBasicDemographicData(@PathParam("dataId") Integer id, @QueryParam("includes[]") List<String> includes) throws PatientDirectiveException {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r", id);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND).entity("Demographic record not found: " + id).build());
        }

        List<DemographicExt> demoExts = demographicManager.getDemographicExts(loggedInInfo, id);
        if (demoExts != null && !demoExts.isEmpty()) {
            DemographicExt[] demoExtArray = demoExts.toArray(new DemographicExt[demoExts.size()]);
            demo.setExtras(demoExtArray);
        }

        DemographicTo1 result = demoConverter.getAsTransferObject(loggedInInfo, demo);

        DemographicCust demoCust = demographicManager.getDemographicCust(loggedInInfo, id);
        if (demoCust != null) {
            result.setNurse(demoCust.getNurse());
            result.setResident(demoCust.getResident());
            //result.setAlert(demoCust.getBookingAlert());
            result.setMidwife(demoCust.getMidwife());
            result.setNotes(demoCust.getNotes());
        }

        List<WaitingList> waitingList = waitingListDao.search_wlstatus(id);
        if (waitingList != null && !waitingList.isEmpty()) {
            WaitingList wl = waitingList.get(0);
            result.setWaitingListID(wl.getListId());
            result.setWaitingListNote(wl.getNote());
            result.setOnWaitingListSinceDate(wl.getOnListSince());
        }

        List<String> patientStatusList = demographicManager.getPatientStatusList();
        List<String> rosterStatusList = demographicManager.getRosterStatusList();
        List<StatusValueTo1> statusValueTo1s = new ArrayList<>();
        if (patientStatusList != null) {
            for (String ps : patientStatusList) {
                StatusValueTo1 value = new StatusValueTo1(ps);
                statusValueTo1s.add(value);
            }
            result.setPatientStatusList(statusValueTo1s);
        }

        statusValueTo1s.clear();
        if (rosterStatusList != null) {
            for (String rs : rosterStatusList) {
                StatusValueTo1 value = new StatusValueTo1(rs);
                statusValueTo1s.add(value);
            }
            result.setRosterStatusList(statusValueTo1s);
        }

        // If the contacts are included add Demographic Contacts to the basic results (relationships/healthcareteam/etc)
        if (includes.contains(IncludeType.CONTACTS.getValue())) {
            List<DemographicContact> demoContacts = demographicManager.getDemographicContacts(loggedInInfo, id);
            if (demoContacts != null) {
                List<DemographicContactFewTo1> demographicContactFewTo1s = new ArrayList<>();
                List<DemographicContactFewTo1> demographicContactFewTo1Pros = new ArrayList<>();
                for (DemographicContact demoContact : demoContacts) {
                    // Check if 'demoContact' has given consent to be contacted;
                    // if not, skip sharing 'demoContact'.
                    if (!demoContact.isConsentToContact()) {
                        continue;
                    }

                    Integer contactId = Integer.valueOf(demoContact.getContactId());
                    DemographicContactFewTo1 demoContactTo1 = new DemographicContactFewTo1();

                    if (demoContact.getCategory().equals(DemographicContact.CATEGORY_PERSONAL)) {
                        if (demoContact.getType() == DemographicContact.TYPE_DEMOGRAPHIC) {
                            demoContactTo1 = patientContact(loggedInInfo, demoContact, contactId);
                        } else if (demoContact.getType() == DemographicContact.TYPE_CONTACT) {
                            Contact contactC = contactDao.find(contactId);
                            demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactC);
                        }
                        demographicContactFewTo1s.add(demoContactTo1);
                    } else if (demoContact.getCategory().equals(DemographicContact.CATEGORY_PROFESSIONAL)) {
                        if (demoContact.getType() == DemographicContact.TYPE_PROVIDER) {
                            Provider contactP = providerDao.getProvider(contactId.toString());
                            demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactP);
                        } else if (demoContact.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
                            ProfessionalSpecialist contactS = specialistDao.find(contactId);
                            demoContactTo1 = demoContactFewConverter.getAsTransferObject(demoContact, contactS);
                        }
                        demographicContactFewTo1Pros.add(demoContactTo1);
                    }
                }
                result.setDemoContacts(demographicContactFewTo1s);
                result.setDemoContactPros(demographicContactFewTo1Pros);
            }
        }
        return result;
    }

    /**
     * Returns a shorter summary of the Demographic profile.
     * Reduces bandwidth and processing time.
     */
    @GET
    @Path("/summary/{demographicNo}")
    @Produces({MediaType.APPLICATION_JSON})
    public DemographicTo1 getDemographicSummary(@PathParam("demographicNo") Integer demographicNo) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r", demographicNo);
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        if (demographic == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND).entity("Demographic record not found: " + demographicNo).build());
        }
        DemographicExt demographicExt = demographicManager.getDemographicExt(loggedInInfo, demographicNo, DemographicProperty.demo_cell);
        DemographicTo1 result = demoConverter.getAsTransferObject(loggedInInfo, demographic);
        if (demographicExt != null) {
            result.setAlternativePhone(demographicExt.getValue());
        }

        return result;
    }

    /**
     * Saves demographic information.
     *
     * @param data Detailed demographic data to be saved
     * @return Returns the saved demographic data
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    public DemographicTo1 createDemographicData(DemographicTo1 data) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("w");
        if (data == null) {
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST).entity("Request body is required").build());
        }
        Demographic demographic = demoConverter.getAsDomainObject(loggedInInfo, data);
        validateFieldLengths(demographic);
        try {
            demographicManager.createDemographic(loggedInInfo, demographic, data.getAdmissionProgramId());
        } catch (RuntimeException failure) {
            throw extensionWriteFailure(failure);
        }
        return demoConverter.getAsTransferObject(loggedInInfo, demographic);
    }

    /**
     * Updates demographic information as one command (issue #5298).
     *
     * <p>Everything this method writes is one transaction, committed together or not at all: the
     * custom fields and their archive copy, the waiting-list entry, the archive copy of the stored
     * patient, the patient row, each extension with its archive copy, and the audit rows the
     * manager writes for them. The patient row is locked first, so the identifiers kept from the
     * stored row are the committed ones. A request refused for missing privilege, an invalid
     * field, or a failed write changes nothing.</p>
     *
     * <p>These refusals are answered HTTP 409 with a JSON error code, and likewise change nothing:
     * {@code WAITING_LIST_ENTRY_NOT_FOUND} when the patient has no current entry on the waiting list the
     * request names, {@code WAITING_LIST_CHANGED} when the database refuses a conflicting list update,
     * {@code DEMOGRAPHIC_EXTENSION_NOT_FOUND} when an extension id is not one of
     * this patient's stored extensions, and {@code DUPLICATE_DEMOGRAPHIC_EXTENSION_KEY} when the
     * database refuses a second extension with a key the patient already holds. Every extension
     * is saved under this patient, whatever patient number it carries.</p>
     *
     * <p>One record is deliberately outside that transaction: the web-service access log row
     * ({@code WebServiceLoggingAdvice}), which is written after the transaction has ended so that a
     * failed request is still recorded.</p>
     *
     * @param data Detailed demographic data to be updated
     * @return Returns the updated demographic data
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
    @org.springframework.transaction.annotation.Transactional
    public DemographicTo1 updateDemographicData(DemographicTo1 data) {
        if (data == null || data.getDemographicNo() == null) {
            requireDemographicPrivilege("u");
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST).entity("Request body with demographicNo is required").build());
        }
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("u", data.getDemographicNo());
        Demographic demographic = demoConverter.getAsDomainObject(loggedInInfo, data);
        // Reject the whole request before custom fields or waiting-list entries can be changed.
        validateFieldLengths(demographic, data);
        List<PhoneOriginalRow> phoneOriginals = applyIdentifierWritePolicy(loggedInInfo, data, demographic);
        //update demographiccust
        if (data.getNurse() != null || data.getResident() != null || data.getAlert() != null || data.getMidwife() != null || data.getNotes() != null) {
            // The stored row used to be read here and changed in place. Inside this transaction that
            // row is the managed one the manager compares the new values with, so the comparison
            // found nothing changed and the previous custom fields were overwritten without being
            // archived. The new values now go in an object of their own; the read privilege that
            // read required is still checked.
            demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
            DemographicCust demoCust = new DemographicCust();
            demoCust.setId(data.getDemographicNo());
            demoCust.setNurse(data.getNurse());
            demoCust.setResident(data.getResident());
            demoCust.setAlert(data.getAlert());
            demoCust.setMidwife(data.getMidwife());
            demoCust.setNotes(data.getNotes());
            demographicManager.createUpdateDemographicCust(loggedInInfo, demoCust);
        }

        //update waitingList (0 is the form's "no list" value, which the helper skips)
        if (hasSubmittedWaitingList(data) && !updateWaitingListNote(data)) {
            // The patient has no current entry on the list this request names, typically because
            // it was removed after the client loaded the form (a removal keeps the entry as
            // history, which does not count). Saving the rest and answering success would drop
            // the note silently, or put the patient back on the list; refusing rolls back the
            // custom fields saved above.
            throw staleRequest("WAITING_LIST_ENTRY_NOT_FOUND",
                    "The patient has no current entry on the submitted waiting list; reload before retrying.");
        }

        try {
            demographicManager.updateDemographic(loggedInInfo, demographic);
            if (!phoneOriginals.isEmpty()) {
                io.github.carlos_emr.carlos.utility.SpringUtils.getBean(PhoneOriginalDao.class)
                        .save(phoneOriginals, demographic.getDemographicNo().toString());
            }
        } catch (RuntimeException failure) {
            throw extensionWriteFailure(failure);
        }

        return demoConverter.getAsTransferObject(loggedInInfo, demographic);
    }

    private static boolean hasSubmittedWaitingList(DemographicTo1 data) {
        return data.getWaitingListID() != null && data.getWaitingListID() != 0;
    }

    private static boolean updateWaitingListNote(DemographicTo1 data) {
        try {
            return WLWaitingListUtil.updateCurrentWaitingListRecord(data.getWaitingListID().toString(),
                    data.getWaitingListNote(), data.getDemographicNo().toString(), null);
        } catch (RuntimeException failure) {
            if (DemographicWriteConflict.isConflict(failure)) {
                throw staleRequest("WAITING_LIST_CHANGED", "The waiting list changed; reload before retrying.");
            }
            throw failure;
        }
    }

    private static RuntimeException extensionWriteFailure(RuntimeException failure) {
        if (failure instanceof DemographicExtensionNotFoundException) {
            // The manager refused before its first write, and the transaction rolls back what this
            // method saved before calling it. The message names neither the id nor another patient.
            return staleRequest("DEMOGRAPHIC_EXTENSION_NOT_FOUND",
                    "A submitted extension is not a stored extension of this patient; reload before retrying.");
        }
        if (!DemographicWriteConflict.isDuplicateExtensionKey(failure)) {
            return failure;
        }
        ErrorResponse error = ErrorResponse.of(
                "DUPLICATE_DEMOGRAPHIC_EXTENSION_KEY", "The request would create a duplicate demographic extension key.");
        return new WebApplicationException(failure, Response.status(Response.Status.CONFLICT)
                .type(MediaType.APPLICATION_JSON).entity(error).build());
    }

    /** HTTP 409 with a JSON error code: the request no longer matches what is stored. Rolls the update back. */
    private static WebApplicationException staleRequest(String code, String message) {
        return new WebApplicationException(Response.status(Response.Status.CONFLICT)
                .type(MediaType.APPLICATION_JSON).entity(ErrorResponse.of(code, message)).build());
    }

    /** Resolve omitted identifiers under the row lock before related records are changed. */
    private List<PhoneOriginalRow> applyIdentifierWritePolicy(LoggedInInfo info, DemographicTo1 data, Demographic demographic) {
        var profile = io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.current();
        DemographicDao records = updateRecords != null ? updateRecords
                : io.github.carlos_emr.carlos.utility.SpringUtils.getBean(DemographicDao.class);
        // Hold the existing row while preserving identifiers absent from a minimized response.
        Demographic previous;
        try {
            previous = profile == io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.PRESERVE_HIDDEN_IDENTIFIERS
                    ? records.findFreshForUpdate(data.getDemographicNo()) : records.findForUpdate(data.getDemographicNo());
        } catch (RuntimeException failure) {
            if (io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteConflict.isConflict(failure)) {
                throw new WebApplicationException(Response.status(Response.Status.CONFLICT)
                        .entity("Patient record changed; reload before retrying").build());
            }
            throw failure;
        }
        if (previous == null) throw new WebApplicationException(Response.Status.NOT_FOUND);
        List<PhoneOriginalRow> phoneOriginals = applyPhoneUpdate(info, demographic, previous, data);
        if (profile == io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.PRESERVE_HIDDEN_IDENTIFIERS) {
            if (data.getSin() == null) demographic.setSin(previous.getSin());
            if (data.getHin() == null) demographic.setHin(previous.getHin());
        }
        return phoneOriginals;
    }

    private record PostedPatientPhone(String value, PhoneReading marked) {}

    private static PostedPatientPhone readPostedPhone(String stored, String posted) {
        // Complete REST responses can echo the display or the physical number in a later PUT.
        if (PhoneColumn.unchanged(stored, posted, PhoneFieldKind.PATIENT_PHONE)) {
            return new PostedPatientPhone(posted, null);
        }
        var reading = PhoneNumberParser.read(posted,
                PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.MACHINE));
        return reading.markedPreferred() ? new PostedPatientPhone(reading.number().stored(), reading)
                : new PostedPatientPhone(posted, null);
    }

    private static List<PhoneOriginalRow> applyPhoneUpdate(LoggedInInfo info, Demographic demographic,
                                                           Demographic previous, DemographicTo1 data) {
        var home = readPostedPhone(previous.phoneAsNumber().stored(), data.getPhone());
        var work = readPostedPhone(previous.phone2AsNumber().stored(), data.getAlternativePhone());
        demographic.applyPhoneUpdate(previous, home.value(), work.value());
        List<PhoneOriginalRow> originals = new ArrayList<>();
        boolean multiple = home.marked() != null && work.marked() != null;
        if (home.marked() != null) originals.add(markedOriginal("phone", data.getPhone(), home.marked(), multiple));
        if (work.marked() != null) originals.add(markedOriginal("phone2", data.getAlternativePhone(), work.marked(), multiple));
        if (!originals.isEmpty()) saveMachinePreference(info, demographic, multiple ? "" : home.marked() != null ? "home" : "work");
        return originals;
    }

    private static PhoneOriginalRow markedOriginal(String field, String submitted, PhoneReading reading, boolean multiple) {
        var detail = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        detail.put("markedPreferred", true);
        if (multiple) detail.put("multiplePreferred", true);
        if (reading.movedText() != null) detail.put("movedText", reading.movedText());
        String fix = reading.fix() == null ? null : reading.fix().name();
        return new PhoneOriginalRow(null, "machine", fix == null ? "formatted" : "typo-fixed", "demographic",
                field, null, submitted, reading.number().stored(), fix, detail.toString());
    }

    private static void saveMachinePreference(LoggedInInfo info, Demographic demographic, String preferred) {
        // Apply the extra with the patient under the existing manager's transaction and history.
        var dao = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(DemographicExtDao.class);
        String key = "phone_preference";
        var old = dao.getLatestDemographicExt(demographic.getDemographicNo(), key);
        if (old != null && !key.equals(old.getKey())) return;
        DemographicExt[] submitted = demographic.getExtras();
        if (submitted != null) {
            for (DemographicExt ext : submitted) {
                if (key.equals(ext.getKey())) {
                    if (old != null && ext.getId() == null) ext.setId(old.getId());
                    ext.setValue(preferred);
                    return;
                }
            }
        }
        var updated = new DemographicExt(old == null ? null : old.getId(), info.getLoggedInProviderNo(),
                demographic.getDemographicNo(), key, preferred);
        if (old != null) updated.setHidden(old.isHidden());
        var extras = new ArrayList<DemographicExt>();
        if (submitted != null) extras.addAll(java.util.Arrays.asList(submitted));
        extras.add(updated);
        demographic.setExtras(extras.toArray(DemographicExt[]::new));
    }

    private static void validateFieldLengths(Demographic demographic) {
        refuseFieldLengthErrors(demographic.validateFieldLengths());
    }

    /**
     * The update also writes the custom fields and, when a list is named, the waiting-list note;
     * both are VARCHAR(255) and are checked with the patient row before anything is written (#5869).
     */
    private static void validateFieldLengths(Demographic demographic, DemographicTo1 data) {
        List<String> errors = new ArrayList<>(demographic.validateFieldLengths());
        DemographicCust posted = new DemographicCust();
        posted.setNurse(data.getNurse());
        posted.setResident(data.getResident());
        posted.setAlert(data.getAlert());
        posted.setMidwife(data.getMidwife());
        errors.addAll(posted.validateFieldLengths());
        if (hasSubmittedWaitingList(data)) {
            errors.addAll(WaitingList.validateNoteLength(data.getWaitingListNote()));
        }
        refuseFieldLengthErrors(errors);
    }

    private static void refuseFieldLengthErrors(List<String> errors) {
        if (!errors.isEmpty()) {
            // The validator names fields and limits; it never includes submitted patient values.
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST)
                    .type(MediaType.TEXT_PLAIN).entity(String.join("; ", errors)).build());
        }
    }

    /**
     * Deletes demographic information.
     *
     * @param id Id of the demographic data to be deleted
     * @return Returns the deleted demographic data
     */
    @DELETE
    @Path("/{dataId}")
    public DemographicTo1 deleteDemographicData(@PathParam("dataId") Integer id) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("w", id);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND).entity("Demographic record not found: " + id).build());
        }
        DemographicTo1 result = buildDemographicTo1(loggedInInfo, demo, id, Collections.emptyList());
        demographicManager.deleteDemographic(loggedInInfo, demo);
        return result;
    }

    /**
     * Search demographics - used by navigation of OSCAR webapp
     * <p>
     * Currently supports LastName[,FirstName] and address searches.
     *
     * @param query the search query string
     * @return Returns search results for demographics matching the query
     */
    @GET
    @Path("/quickSearch")
    @Produces("application/json")
    public AbstractSearchResponse<DemographicSearchResult> search(@QueryParam("query") String query) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r");

        AbstractSearchResponse<DemographicSearchResult> response = new AbstractSearchResponse<DemographicSearchResult>();

        List<DemographicSearchResult> results = new ArrayList<DemographicSearchResult>();

        if (query == null) {
            return response;
        }

        DemographicSearchRequest req = new DemographicSearchRequest();
        req.setActive(true);
        //caisi
        boolean outOfDomain = true;
        if (CarlosProperties.getInstance().getProperty("ModuleNames", "").indexOf("Caisi") != -1) {
            outOfDomain = false;
        }
        req.setOutOfDomain(outOfDomain);


        if (query.startsWith("addr:")) {
            req.setMode(SEARCHMODE.Address);
            req.setKeyword(query.substring("addr:".length()));
        } else if (query.startsWith("chartNo:")) {
            req.setMode(SEARCHMODE.ChartNo);
            req.setKeyword(query.substring("chartNo:".length()));
        } else {
            req.setMode(SEARCHMODE.Name);
            req.setKeyword(query);
        }


        int count = demographicManager.searchPatientsCount(loggedInInfo, req);

        if (count > 0) {
            results = demographicManager.searchPatients(loggedInInfo, req, 0, 10);
            response.setContent(results);
            response.setTotal(count);
            response.setQuery(query);

        }


        return response;
    }

    @POST
    @Path("/search")
    @Produces("application/json")
    @Consumes("application/json")
    public AbstractSearchResponse<DemographicSearchResult> searchRequest(ObjectNode json,
            @DefaultValue("0") @QueryParam("startIndex") String startIndex,
            @DefaultValue("10") @QueryParam("itemsToReturn") String itemsToReturn) {
        // CXF's Integer query binding reports malformed numbers as 404. Parse here
        // so every invalid search option receives the same 400 client response.
        return search(json, searchInteger(startIndex, 0), searchInteger(itemsToReturn, 10));
    }

    /** Retains the typed entry point for existing Java callers of patient search. */
    public AbstractSearchResponse<DemographicSearchResult> search(ObjectNode json, Integer startIndex, Integer itemsToReturn) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r");

        AbstractSearchResponse<DemographicSearchResult> response = new AbstractSearchResponse<DemographicSearchResult>();

        int offset = startIndex == null ? 0 : startIndex;
        int limit = itemsToReturn == null ? 10 : itemsToReturn;
        if (offset < 0 || limit < 1 || limit > DemographicDao.MAX_SEARCH_RESULT_SIZE) {
            throw new BadRequestException("Invalid patient search pagination");
        }
        DemographicSearchRequest req = convertFromJSON(json);
        //caisi
        boolean outOfDomain = true;
        if (CarlosProperties.getInstance().getProperty("ModuleNames", "").indexOf("Caisi") != -1) {
            outOfDomain = false;
        }
        req.setOutOfDomain(outOfDomain);


        List<DemographicSearchResult> results = new ArrayList<DemographicSearchResult>();

        if (req.getKeyword() != null && !req.getKeyword().isEmpty()) {

            int count = demographicManager.searchPatientsCount(loggedInInfo, req);

            if (count > 0) {
                results = demographicManager.searchPatients(loggedInInfo, req, offset, limit);
                response.setContent(results);
                response.setTotal(count);
            }
        }

        return response;
    }

    private DemographicSearchRequest convertFromJSON(ObjectNode json) {
        if (json == null) throw new BadRequestException("Patient search body is required");
        DemographicSearchRequest req = new DemographicSearchRequest();
        req.setMode(searchEnum(SEARCHMODE.class, searchText(json.get("type")), SEARCHMODE.Name));
        JsonNode term = json.get("term");
        // Existing clients may submit numeric demographic/HIN/DOB keywords as JSON numbers.
        req.setKeyword(term != null && term.isNumber() ? term.asText() : searchText(term));
        req.setActive(searchBoolean(json.get("active")));
        // Domain visibility is derived from server configuration in search(), never the client.
        req.setOutOfDomain(searchBoolean(json.get("outofdomain")));
        JsonNode params = json.get("params");
        if (params != null && !params.isNull()) {
            if (!params.isObject()) throw new BadRequestException("Invalid patient search sorting");
            Pattern namePattern = Pattern.compile("sorting\\[(\\w+)\\]");
            var fields = params.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                Matcher nameMatcher = namePattern.matcher(field.getKey());
                if (nameMatcher.matches()) {
                    req.setSortMode(searchEnum(SORTMODE.class, nameMatcher.group(1), null));
                    String direction = searchText(field.getValue());
                    if (direction == null) throw new BadRequestException("Invalid patient search sorting");
                    req.setSortDir(searchEnum(SORTDIR.class, direction, null));
                } else if (field.getKey().startsWith("sorting[")) {
                    throw new BadRequestException("Invalid patient search sorting");
                }
            }
        }
        return req;
    }

    private static int searchInteger(String value, int fallback) {
        if (value == null) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException _) {
            throw new BadRequestException("Invalid patient search pagination");
        }
    }

    private static String searchText(JsonNode value) {
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw new BadRequestException("Patient search text must be a string");
        return value.textValue();
    }

    // These fixed boolean literals are request options, not identity or authorization comparisons.
    @edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Case-insensitive comparison of fixed boolean option literals preserves the REST contract; not an identity or authorization decision")
    private static boolean searchBoolean(JsonNode value) {
        if (value == null || value.isNull()) return false;
        // Preserve clients that send either a JSON boolean or its string equivalent.
        if (value.isBoolean()) return value.booleanValue();
        if (value.isTextual()) {
            if ("true".equalsIgnoreCase(value.textValue())) return true;
            if ("false".equalsIgnoreCase(value.textValue())) return false;
        }
        throw new BadRequestException("Invalid patient search boolean option");
    }

    private static <E extends Enum<E>> E searchEnum(Class<E> type, String value, E fallback) {
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException _) {
            // Do not echo submitted values: search requests may contain patient information.
            throw new BadRequestException("Invalid patient search option");
        }
    }

}
