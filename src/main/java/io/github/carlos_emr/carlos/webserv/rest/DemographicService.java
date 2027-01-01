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
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.utility.ContactIds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Calendar;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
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
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes;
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
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;


/**
 * Defines a service contract for main operations on demographic.
 */
@Component("demographicService")
// XML stays first so a request without an explicit Accept keeps the representation the
// XML-only AbstractServiceImpl contract gave legacy callers; JSON is negotiated, not default.
@RequestMapping(value = "/demographics",
        consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = {MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_JSON_VALUE})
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
    private DemographicExtDao updateExtras;

    @Autowired
    private PhoneOriginalDao phoneOriginalDao;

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
    private WaitingListService waitingListService;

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
            throw new RestHttpException(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Unauthorized"));
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", action, null)) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.FORBIDDEN).body("Access Denied"));
        }
        return loggedInInfo;
    }

    /** Record-level privilege check — enforces patient-specific access control. */
    private LoggedInInfo requireDemographicPrivilege(String action, Integer demographicNo) {
        LoggedInInfo actor = requireDemographicModule(action, demographicNo);
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.requireChart(actor, securityInfoManager, demographicNo);
        return actor;
    }

    private LoggedInInfo requireDemographicModule(String action, Integer demographicNo) {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        if (loggedInInfo == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Unauthorized"));
        }
        if (demographicNo == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Missing demographic identifier"));
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", action, demographicNo)) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.FORBIDDEN).body("Access Denied"));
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
     * @throws RestBadRequestException if pagination is negative or the limit exceeds the DAO maximum
     */
    @GetMapping
    public OscarSearchResponse<DemographicTo1> getAllDemographics(
            @RequestParam(value = "offset", required = false) Integer offset,
            @RequestParam(value = "limit", required = false) Integer limit) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r");
        if ((offset != null && offset < 0)
                || (limit != null && (limit < 0 || limit > DemographicDao.MAX_SEARCH_RESULT_SIZE))) {
            throw new RestBadRequestException("Invalid demographic list pagination");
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
    @GetMapping(value = "/{dataId}", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    public DemographicTo1 getDemographicData(@PathVariable("dataId") Integer id,
            @RequestParam(value = "includes[]", required = false) List<String> include) throws PatientDirectiveException {
        List<String> effectiveInclude = include == null ? Collections.emptyList() : include;
        LoggedInInfo loggedInInfo = requireDemographicModule("r", id);
        // Query parameters are bound independently of the servlet parameter map.
        if (getHttpServletRequest().getAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS) instanceof OAuthScopes.DemographicAccess access) {
            String denial = access.denialReason(effectiveInclude);
            if (denial != null) {
                throw new RestHttpException(ResponseEntity.status(HttpStatus.FORBIDDEN).body(denial));
            }
        }
        Set<String> categories = authorizeIncludedClinicalCategories(loggedInInfo, id, effectiveInclude);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.NOT_FOUND).body("Demographic record not found: " + id));
        }
        if (!categories.isEmpty()) projections.requireRestSupported(id, categories);
        return buildDemographicTo1(loggedInInfo, demo, id, effectiveInclude);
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
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo))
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
                    providerTo1s.add(providerConverter.getAsNamedOnly(provider));
                }
            }
            result.setDoctors(providerTo1s);
        }

        List<SecUserRole> nurseRoles = secUserRoleDao.getSecUserRolesByRoleName("nurse");
        providerTo1s = new ArrayList<>();
        if (nurseRoles != null) {
            for (SecUserRole nurse : nurseRoles) {
                Provider provider = providerDao.getProvider(nurse.getProviderNo());
                if (provider != null) {
                    providerTo1s.add(providerConverter.getAsNamedOnly(provider));
                }
            }
            result.setNurses(providerTo1s);
        }

        List<SecUserRole> midwifeRoles = secUserRoleDao.getSecUserRolesByRoleName("midwife");
        providerTo1s = new ArrayList<>();
        if (midwifeRoles != null) {
            for (SecUserRole midwife : midwifeRoles) {
                Provider provider = providerDao.getProvider(midwife.getProviderNo());
                if (provider != null) {
                    providerTo1s.add(providerConverter.getAsNamedOnly(provider));
                }
            }
            result.setMidwives(providerTo1s);
        }

        List<DemographicContact> demoContacts = demographicManager.getDemographicContacts(loggedInInfo, id);
        if (demoContacts != null) {
            List<DemographicContactFewTo1> demographicContactFewTo1s = new ArrayList<>();
            List<DemographicContactFewTo1> demographicContactFewTo1Pros = new ArrayList<>();
            for (DemographicContact demoContact : demoContacts) {
                String target = demoContact.getContactId();
                Integer contactId = ContactIds.numeric(target);
                if (target == null || target.isBlank()
                        || (contactId == null && demoContact.getType() != DemographicContact.TYPE_PROVIDER)) continue;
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
                        Provider contactP = providerDao.getProvider(target);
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

        if (rosterStatusList != null) {
            List<StatusValueTo1> rosterValues = new ArrayList<>();
            for (String rs : rosterStatusList) {
                StatusValueTo1 value = new StatusValueTo1(rs);
                rosterValues.add(value);
            }
            result.setRosterStatusList(rosterValues);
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
            List<Measurement> measurements = new ArrayList<>(measurementManager.getLatestMeasurementsByDemographicIdObservedAfter(
                    loggedInInfo, demo.getDemographicNo(), calendar.getTime()));
            //Just send most recent height and weight
            if (!heights.isEmpty() && !measurements.contains(heights.get(0))) {
                measurements.add(heights.get(0));
            }
            if (!weights.isEmpty() && !measurements.contains(weights.get(0))) {
                measurements.add(weights.get(0));
            }
            result.setMeasurements(new MeasurementConverter().getAllAsTransferObjects(loggedInInfo, measurements));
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
    @GetMapping(value = "/basic/{dataId}", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    public DemographicTo1 getBasicDemographicData(@PathVariable("dataId") Integer id,
            @RequestParam(value = "includes[]", required = false) List<String> includes) throws PatientDirectiveException {
        List<String> effectiveIncludes = includes == null ? Collections.emptyList() : includes;
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r", id);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.NOT_FOUND).body("Demographic record not found: " + id));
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

        if (rosterStatusList != null) {
            List<StatusValueTo1> rosterValues = new ArrayList<>();
            for (String rs : rosterStatusList) {
                StatusValueTo1 value = new StatusValueTo1(rs);
                rosterValues.add(value);
            }
            result.setRosterStatusList(rosterValues);
        }

        // If the contacts are included add Demographic Contacts to the basic results (relationships/healthcareteam/etc)
        if (effectiveIncludes.contains(IncludeType.CONTACTS.getValue())) {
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

                    String target = demoContact.getContactId();
                    Integer contactId = ContactIds.numeric(target);
                    if (target == null || target.isBlank()
                            || (contactId == null && demoContact.getType() != DemographicContact.TYPE_PROVIDER)) continue;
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
                            Provider contactP = providerDao.getProvider(target);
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
    @GetMapping(value = "/summary/{demographicNo}", produces = MediaType.APPLICATION_JSON_VALUE)
    public DemographicTo1 getDemographicSummary(@PathVariable("demographicNo") Integer demographicNo) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r", demographicNo);
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        if (demographic == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.NOT_FOUND).body("Demographic record not found: " + demographicNo));
        }
        DemographicExt demographicExt = demographicManager.getDemographicExt(loggedInInfo, demographicNo, DemographicProperty.demo_cell);
        DemographicTo1 result = demoConverter.getAsTransferObject(loggedInInfo, demographic);
        if (demographicExt != null) {
            result.setCellPhone(io.github.carlos_emr.carlos.phone.PhoneWire.shown(demographicExt.getValue()));
        }

        return result;
    }

    /**
     * Creates a patient with a server-assigned number. Use PUT to update an existing patient.
     *
     * @param data Detailed demographic data to be saved
     * @return Returns the saved demographic data
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @org.springframework.transaction.annotation.Transactional
    public DemographicTo1 createDemographicData(@RequestBody(required = false) DemographicTo1 data) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("w");
        if (data == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Request body is required"));
        }
        if (data.getAdmissionProgramId() != null && data.getAdmissionProgramId() != 0) {
            throw new RestHttpException(HttpStatus.GONE.value(), "Legacy CAISI admissions have been retired");
        }
        // The shared converter also serves PUT. Passing a patient number through it here
        // would let the DAO merge an existing record during a create.
        if (data.getDemographicNo() != null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.TEXT_PLAIN)
                    .body("Omit demographicNo when creating a patient. Use PUT to update an existing patient."));
        }
        Demographic demographic = demoConverter.getAsDomainObject(loggedInInfo, data);
        refuseFieldLengthErrors(demographic.validateFieldLengths(false));
        var phones = new RestPatientPhones(demographic, loggedInInfo.getLoggedInProviderNo(), List.of());
        phones.apply(new Demographic(), data);
        validateFieldLengths(demographic);
        try {
            demographicManager.createDemographic(loggedInInfo, demographic, data.getAdmissionProgramId());
            phones.record(phoneOriginalDao);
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
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @org.springframework.transaction.annotation.Transactional
    public DemographicTo1 updateDemographicData(@RequestBody(required = false) DemographicTo1 data) {
        if (data == null || data.getDemographicNo() == null) {
            requireDemographicPrivilege("u");
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST).body("Request body with demographicNo is required"));
        }
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("u", data.getDemographicNo());
        Demographic demographic = demoConverter.getAsDomainObject(loggedInInfo, data);
        // Reject the whole request before custom fields or waiting-list entries can be changed.
        validateFieldLengths(demographic, data);
        var phones = applyIdentifierWritePolicy(loggedInInfo, data, demographic);
        validateFieldLengths(demographic);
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
            phones.record(phoneOriginalDao);
        } catch (RuntimeException failure) {
            throw extensionWriteFailure(failure);
        }

        return demoConverter.getAsTransferObject(loggedInInfo, demographic);
    }

    private static boolean hasSubmittedWaitingList(DemographicTo1 data) {
        return data.getWaitingListID() != null && data.getWaitingListID() != 0;
    }

    private boolean updateWaitingListNote(DemographicTo1 data) {
        try {
            return waitingListService.change(data.getWaitingListID(), data.getDemographicNo(), data.getWaitingListNote(), null);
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
        return new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON).body(error), failure);
    }

    /** HTTP 409 with a JSON error code: the request no longer matches what is stored. Rolls the update back. */
    private static RestHttpException staleRequest(String code, String message) {
        return new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON).body(ErrorResponse.of(code, message)));
    }

    /** Resolve omitted identifiers under the row lock before related records are changed. */
    private RestPatientPhones applyIdentifierWritePolicy(LoggedInInfo info, DemographicTo1 data, Demographic demographic) {
        var profile = io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.current();
        // Retained for callers using the legacy 1-arg constructor; Spring always injects updateRecords.
        DemographicDao records = updateRecords != null ? updateRecords
                : SpringUtils.getBean(DemographicDao.class);
        // Hold the existing row while preserving identifiers absent from a minimized response.
        Demographic previous;
        try {
            previous = profile == io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.PRESERVE_HIDDEN_IDENTIFIERS
                    ? records.findFreshForUpdate(data.getDemographicNo()) : records.findForUpdate(data.getDemographicNo());
        } catch (RuntimeException failure) {
            if (io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteConflict.isConflict(failure)) {
                throw new RestHttpException(ResponseEntity.status(HttpStatus.CONFLICT)
                        .body("Patient record changed; reload before retrying"));
            }
            throw failure;
        }
        if (previous == null) throw new RestNotFoundException();
        var phones = new RestPatientPhones(demographic, info.getLoggedInProviderNo(),
                updateExtras.getDemographicExtByDemographicNo(data.getDemographicNo()));
        phones.apply(previous, data);
        if (profile == io.github.carlos_emr.carlos.webserv.rest.util.DemographicWriteProfile.PRESERVE_HIDDEN_IDENTIFIERS) {
            if (data.getSin() == null) demographic.setSin(previous.getSin());
            if (data.getHin() == null) demographic.setHin(previous.getHin());
        }
        return phones;
    }

    private static void validateFieldLengths(Demographic demographic) {
        refuseFieldLengthErrors(demographic.validateFieldLengths());
    }

    /**
     * The update also writes the custom fields and, when a list is named, the waiting-list note;
     * both are VARCHAR(255) and are checked with the patient row before anything is written (#5869).
     */
    private static void validateFieldLengths(Demographic demographic, DemographicTo1 data) {
        List<String> errors = new ArrayList<>(demographic.validateFieldLengths(false));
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
            throw new RestHttpException(ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .contentType(MediaType.TEXT_PLAIN).body(String.join("; ", errors)));
        }
    }

    /**
     * Deletes demographic information.
     *
     * @param id Id of the demographic data to be deleted
     * @return Returns the deleted demographic data
     */
    @DeleteMapping("/{dataId}")
    public DemographicTo1 deleteDemographicData(@PathVariable("dataId") Integer id) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("d", id);
        Demographic demo = demographicManager.getDemographic(loggedInInfo, id);
        if (demo == null) {
            throw new RestHttpException(ResponseEntity.status(HttpStatus.NOT_FOUND).body("Demographic record not found: " + id));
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
    @GetMapping(value = "/quickSearch", produces = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<DemographicSearchResult> search(@RequestParam(value = "query", required = false) String query) {
        LoggedInInfo loggedInInfo = requireDemographicPrivilege("r");

        AbstractSearchResponse<DemographicSearchResult> response = new AbstractSearchResponse<DemographicSearchResult>();

        List<DemographicSearchResult> results = new ArrayList<DemographicSearchResult>();

        if (query == null) {
            return response;
        }

        DemographicSearchRequest req = new DemographicSearchRequest();
        req.setActive(true);
        req.setOutOfDomain(true);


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

    @PostMapping(value = "/search",
            produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public AbstractSearchResponse<DemographicSearchResult> searchRequest(@RequestBody(required = false) ObjectNode json,
            @RequestParam(value = "startIndex", defaultValue = "0") String startIndex,
            @RequestParam(value = "itemsToReturn", defaultValue = "10") String itemsToReturn) {
        // Integer query binding reports malformed numbers as 404. Parse here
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
            throw new RestBadRequestException("Invalid patient search pagination");
        }
        DemographicSearchRequest req = convertFromJSON(json);
        req.setOutOfDomain(true);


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
        if (json == null) throw new RestBadRequestException("Patient search body is required");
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
            if (!params.isObject()) throw new RestBadRequestException("Invalid patient search sorting");
            Pattern namePattern = Pattern.compile("sorting\\[(\\w+)\\]");
            var fields = params.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                Matcher nameMatcher = namePattern.matcher(field.getKey());
                if (nameMatcher.matches()) {
                    req.setSortMode(searchEnum(SORTMODE.class, nameMatcher.group(1), null));
                    String direction = searchText(field.getValue());
                    if (direction == null) throw new RestBadRequestException("Invalid patient search sorting");
                    req.setSortDir(searchEnum(SORTDIR.class, direction, null));
                } else if (field.getKey().startsWith("sorting[")) {
                    throw new RestBadRequestException("Invalid patient search sorting");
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
            throw new RestBadRequestException("Invalid patient search pagination");
        }
    }

    private static String searchText(JsonNode value) {
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw new RestBadRequestException("Patient search text must be a string");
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
        throw new RestBadRequestException("Invalid patient search boolean option");
    }

    private static <E extends Enum<E>> E searchEnum(Class<E> type, String value, E fallback) {
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException _) {
            // Do not echo submitted values: search requests may contain patient information.
            throw new RestBadRequestException("Invalid patient search option");
        }
    }

}
