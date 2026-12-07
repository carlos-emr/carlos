/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.ProviderScopeResolver;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic.PatientStatus;
import io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import io.github.carlos_emr.carlos.commn.dao.projection.DemographicName;
import io.github.carlos_emr.carlos.demographic.dto.DemographicListItemDTO;
import io.github.carlos_emr.carlos.utility.DemographicContactCreator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.util.StringUtils;

import java.util.*;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Will provide access to demographic data, as well as closely related data such
 * as
 * extensions (DemographicExt), merge data, archive data, etc.
 * <p>
 * Future Use: Add privacy, sec, and consent profiles
 */
@Service
public class DemographicManagerImpl implements DemographicManager {

    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private DemographicExtDao demographicExtDao;
    @Autowired
    private DemographicCustDao demographicCustDao;
    @Autowired
    private DemographicContactDao demographicContactDao;

    @Autowired
    private DemographicArchiveDao demographicArchiveDao;
    @Autowired
    private DemographicExtArchiveDao demographicExtArchiveDao;
    @Autowired
    private DemographicCustArchiveDao demographicCustArchiveDao;

    @Autowired
    private DemographicMergedDao demographicMergedDao;


    @Autowired
    private AdmissionDao admissionDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    AppManager appManager;

    @Autowired
    private ContactSpecialtyDao contactSpecialtyDao;

    @Autowired
    PatientConsentManager patientConsentManager;

    @Autowired
    ConsentDao consentDao;

    @Autowired
    ProgramManager2 programManager2;

    @Autowired
    ProviderManager2 providerManager;

    @Autowired
    AppointmentManager appointmentManager;

    @Autowired(required = false)
    private ProviderDataDao providerDataDao;

    private Optional<Set<String>> resolveAllowedProviders(LoggedInInfo loggedInInfo) {
        return ProviderScopeResolver.resolveAllowedProviderNos(
                securityInfoManager,
                () -> providerDataDao != null ? providerDataDao : SpringUtils.getBean(ProviderDataDao.class),
                loggedInInfo,
                false,
                IsPropertiesOn::isMultisitesEnable);
    }

    private void requireDemographicInScope(LoggedInInfo loggedInInfo, Demographic demographic) {
        Optional<Set<String>> allowed = resolveAllowedProviders(loggedInInfo);
        if (allowed.isPresent() && demographic != null
                && !ProviderScopeResolver.isProviderInScope(allowed, demographic.getProviderNo())) {
            throw new SecurityException("Patient record access denied");
        }
    }

    private void requirePatientIdInScope(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (demographicId == null) {
            return;
        }
        Optional<Set<String>> allowed = resolveAllowedProviders(loggedInInfo);
        if (allowed.isPresent()) {
            Demographic demographic = demographicDao.getDemographicById(demographicId);
            if (demographic != null
                    && !ProviderScopeResolver.isProviderInScope(allowed, demographic.getProviderNo())) {
                throw new SecurityException("Patient record access denied");
            }
        }
    }

    private Set<Integer> filterIdsByProviderScope(LoggedInInfo loggedInInfo,
                                                  Optional<Set<String>> allowed,
                                                  Collection<Integer> candidateIds) {
        if (candidateIds == null || candidateIds.isEmpty()) {
            return Set.of();
        }
        if (allowed.isEmpty()) {
            return new LinkedHashSet<>(candidateIds);
        }
        if (allowed.get().isEmpty()) {
            return Set.of();
        }
        List<Demographic> loaded = demographicDao.getDemographics(new ArrayList<>(new LinkedHashSet<>(candidateIds)));
        Set<Integer> permitted = new LinkedHashSet<>();
        if (loaded != null) {
            for (Demographic demo : loaded) {
                if (demo != null && demo.getDemographicNo() != null
                        && ProviderScopeResolver.isProviderInScope(allowed, demo.getProviderNo())) {
                    permitted.add(demo.getDemographicNo());
                }
            }
        }
        return permitted;
    }

    /**
	 *  Get the patient demographic profile.
	 *  This particular method also sets the Demographic.MRP and Demographic.nextAppointment
	 *  properties.
	 * @param loggedInInfo
	 * @param demographicId
	 * @return
	 * @throws PatientDirectiveException
	 */
     @Override
     public Demographic getDemographic(LoggedInInfo loggedInInfo, Integer demographicId) throws PatientDirectiveException {
        if (demographicId != null) {
            checkPrivilege(loggedInInfo, SecurityInfoManager.READ, demographicId);
        } else {
            checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        }
        Demographic demographic = demographicDao.getDemographicById(demographicId);
        requireDemographicInScope(loggedInInfo, demographic);
        if (demographic != null) {
			this.getMRP(loggedInInfo, demographic);
			this.getNextAppointmentDate(loggedInInfo, demographic);
		}
		return demographic;
     }

    /**
	 *  Get the patient demographic profile.
	 *  This particular method also sets the Demographic.MRP and Demographic.nextAppointment
	 *  properties.
	 * @param loggedInInfo
	 * @param demographicNo
	 * @return
	 * @throws PatientDirectiveException
	 */
    @Override
    public Demographic getDemographic(LoggedInInfo loggedInInfo, String demographicNo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Integer demographicId = null;
        try {
            demographicId = Integer.parseInt(demographicNo);
        } catch (NumberFormatException e) {
            return null;
        }
        return getDemographic(loggedInInfo, demographicId);
    }

    @Override
    public Demographic getDemographicWithExt(LoggedInInfo loggedInInfo, Integer demographicId) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Demographic result = getDemographic(loggedInInfo, demographicId);
        if (result != null) {
            List<DemographicExt> demoExts = getDemographicExts(loggedInInfo, demographicId);
            if (demoExts != null && !demoExts.isEmpty()) {
                DemographicExt[] demoExtArray = demoExts.toArray(new DemographicExt[demoExts.size()]);
                result.setExtras(demoExtArray);
            }
        }
        return result;
    }

    @Override
    public String getDemographicFormattedName(LoggedInInfo loggedInInfo, Integer demographicId) {
        Demographic result = getDemographic(loggedInInfo, demographicId);
        String name = null;
        if (result != null) {
            name = result.getLastName() + ", " + result.getFirstName();
        }

        return (name);
    }

    @Override
    public Map<Integer, String> getDemographicFormattedNames(LoggedInInfo loggedInInfo,
                                                            Collection<Integer> demographicIds) {
        Set<Integer> ids = new LinkedHashSet<>(demographicIds);
        ids.remove(null);
        ids.remove(0);
        // Check every patient before reading any names. Keep the patient-specific
        // privilege path (including directives/session effects), rather than a global check.
        if (!ids.isEmpty() && !securityInfoManager.hasDemographicReadPrivileges(loggedInInfo, ids)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (!ids.isEmpty() && allowedProviders.isPresent()) {
            Set<Integer> inScope = filterIdsByProviderScope(loggedInInfo, allowedProviders, ids);
            if (!inScope.containsAll(ids)) {
                throw new SecurityException("Patient record access denied");
            }
        }
        Map<Integer, String> names = new HashMap<>();
        if (!ids.isEmpty()) {
            for (DemographicName patient : demographicDao.getDemographicNames(ids)) {
                names.put(patient.demographicNo(), patient.formattedName());
            }
        }
        return names;
    }

    @Override
    public Map<Integer, String> getReadableDemographicFormattedNames(LoggedInInfo loggedInInfo,
                                                                    Collection<Integer> demographicIds) {
        Set<Integer> ids = new LinkedHashSet<>(demographicIds);
        ids.remove(null);
        ids.remove(0);
        Map<Integer, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        // The patient-specific decision for each ID. Only the readable ones reach the name query.
        Set<Integer> readable = securityInfoManager.getReadableDemographicIds(loggedInInfo, ids);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (allowedProviders.isPresent()) {
            readable = filterIdsByProviderScope(loggedInInfo, allowedProviders, readable);
        }
        for (Integer id : readable) {
            // Readable but possibly without a demographic row: present, with no name.
            names.put(id, "");
        }
        if (!readable.isEmpty()) {
            for (DemographicName patient : demographicDao.getDemographicNames(readable)) {
                names.put(patient.demographicNo(), patient.formattedName());
            }
        }
        return names;
    }

    @Override
    public String getDemographicEmail(LoggedInInfo loggedInInfo, Integer demographicId) {
        Demographic result = getDemographic(loggedInInfo, demographicId);
        String email = null;
        if (result != null) {
            email = result.getEmail();
        }
        return (email);
    }


    @Override
    public List<Demographic> searchDemographicByName(LoggedInInfo loggedInInfo, String searchString, int startIndex,
                                                     int itemsToReturn) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<Demographic> results = readableSearchPage(loggedInInfo, startIndex, itemsToReturn,
                (offset, size) -> demographicDao.searchDemographicByNameString(searchString, offset, size),
                Demographic::getDemographicNo);

        if (logger.isDebugEnabled()) {
            logger.debug("Demographic name search returned {} permitted rows", results.size());
        }

        // --- log action ---
        for (Demographic demographic : results) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchDemographicByName result",
                    "demographicId=" + demographic.getDemographicNo());
        }

        return (results);
    }

    @Override
    public List<Demographic> getActiveDemographicAfter(LoggedInInfo loggedInInfo, Date afterDateExclusive) {
        // lastDate format: yyyy-MM-dd HH:mm:ss
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        List<Demographic> results = demographicDao.getActiveDemographicAfter(afterDateExclusive);
        if (results != null) {
            List<Demographic> permitted = new ArrayList<>();
            for (int start = 0; start < results.size(); start += DemographicDao.MAX_SEARCH_RESULT_SIZE) {
                List<Demographic> batch = results.subList(start,
                        Math.min(results.size(), start + DemographicDao.MAX_SEARCH_RESULT_SIZE));
                Set<Integer> readable = securityInfoManager.getReadableDemographicIds(loggedInInfo,
                        batch.stream().map(Demographic::getDemographicNo).toList());
                for (Demographic patient : batch) {
                    if (readable.contains(patient.getDemographicNo())
                            && ProviderScopeResolver.isProviderInScope(allowedProviders, patient.getProviderNo())) {
                        permitted.add(patient);
                    }
                }
            }
            results = permitted;
        }

        // --- log action ---
        if (results != null) {
            for (Demographic item : results) {
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getActiveDemographicAfter(date)",
                        "id=" + item.getId());
            }
        }

        return results;
    }

    @Override
    public List<DemographicExt> getDemographicExts(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, id);
        List<DemographicExt> result = null;

        result = demographicExtDao.getDemographicExtByDemographicNo(id);

        // --- log action ---
        if (result != null) {
            for (DemographicExt item : result) {
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicExts",
                        "id=" + item.getId() + "(" + id.toString() + ")");
            }
        }

        return result;
    }

    @Override
    public DemographicExt getDemographicExt(LoggedInInfo loggedInInfo, Integer demographicNo,
                                            DemographicExt.DemographicProperty key) {
        return getDemographicExt(loggedInInfo, demographicNo, key.name());
    }

    @Override
    public DemographicExt getDemographicExt(LoggedInInfo loggedInInfo, Integer demographicNo, String key) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, demographicNo);
        DemographicExt result = null;
        result = demographicExtDao.getDemographicExt(demographicNo, key);

        // --- log action ---
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicExt(demographicNo, key)",
                    "id=" + result.getId() + "(" + demographicNo + ")");
        }
        return result;
    }

    @Override
    public DemographicCust getDemographicCust(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, id);
        DemographicCust result = null;
        result = demographicCustDao.find(id);
        return result;
    }

    /**
     * Saves a patient's custom fields (alert, notes, nurse, resident, midwife) and, when they differ
     * from the stored ones, archives the stored ones first. The archive row, the saved row and the
     * audit row are one transaction: a failure leaves none of them. Called from a transaction that
     * is already open, such as the REST demographic update, it joins that one.
     *
     * <p>{@code demoCust} must be the caller's own copy of the fields. Inside a transaction the row
     * returned by {@link #getDemographicCust} is the stored row itself, and changing it in place
     * leaves no previous values to compare or archive; such a call is refused.</p>
     *
     * @param loggedInInfo {@link LoggedInInfo} the acting provider; must hold write access to the demographic security object
     * @param demoCust {@link DemographicCust} the custom fields to save, keyed by the patient's demographic number
     * @throws IllegalArgumentException if {@code demoCust} is the stored row itself, changed in place
     */
    @Override
    @Transactional
    public void createUpdateDemographicCust(LoggedInInfo loggedInInfo, DemographicCust demoCust) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        if (demoCust != null) {
            requirePatientIdInScope(loggedInInfo, demoCust.getId());
            if (demographicCustDao.contains(demoCust)) {
                // Fail loudly: a managed row is the very object the lookup below returns, so comparing
                // it with itself always finds it unchanged and the previous values would be
                // overwritten without an archive row and without an error.
                throw new IllegalArgumentException("Custom fields must be saved from a copy, not from the stored row.");
            }
            // Archive previous demoCust
            DemographicCust prevCust = demographicCustDao.find(demoCust.getId());
            if (prevCust != null) {
                if (!(Objects.equals(prevCust.getAlert(), demoCust.getAlert())
                        && Objects.equals(prevCust.getMidwife(), demoCust.getMidwife())
                        && Objects.equals(prevCust.getNurse(), demoCust.getNurse())
                        && Objects.equals(prevCust.getResident(), demoCust.getResident())
                        && Objects.equals(prevCust.getNotes(), demoCust.getNotes()))) {
                    demographicCustArchiveDao.archiveDemographicCust(prevCust);
                }
            }

            demographicCustDao.merge(demoCust);
        }

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.createUpdateDemographicCust",
                "id=" + demoCust.getId());
    }

    @Override
    public List<DemographicContact> getDemographicContacts(LoggedInInfo loggedInInfo, Integer id, String category) {
        requirePatientIdInScope(loggedInInfo, id);
        List<DemographicContact> result = null;

        result = demographicContactDao.findByDemographicNoAndCategory(id, category);

        // --- log action ---
        if (result != null) {
            for (DemographicContact item : result) {
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicContacts",
                        "id=" + item.getId() + "(" + id.toString() + ")");
            }
        }
        return result;
    }

    @Override
    public List<DemographicContact> getDemographicContacts(LoggedInInfo loggedInInfo, Integer id) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, id);
        List<DemographicContact> result = null;
        result = demographicContactDao.findActiveByDemographicNo(id);

        // --- log action ---
        if (result != null) {
            for (DemographicContact item : result) {
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicContacts",
                        "id=" + item.getId() + "(" + id.toString() + ")");
            }
        }
        return result;
    }

    /**
     * Returns a list of all the internal providers assigned to this demographic.
     */
    @Override
    public List<Provider> getDemographicMostResponsibleProviders(LoggedInInfo loggedInInfo, int demographicNo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, demographicNo);
        List<DemographicContact> demographicContacts = demographicContactDao
                .findAllByDemographicNoAndCategoryAndType(demographicNo, "professional", 0);
        ProviderManager2 providerManager = SpringUtils.getBean(ProviderManager2.class);
        List<Provider> providerList = null;

        for (DemographicContact demographicContact : demographicContacts) {
            Provider provider = providerManager.getProvider(loggedInInfo, demographicContact.getContactId());
            if (providerList == null) {
                providerList = new ArrayList<Provider>();
            }
            if (provider != null) {
                providerList.add(provider);
            }
        }

        if (providerList == null) {
            providerList = Collections.emptyList();
        }

        return providerList;
    }

    /**
     * Regex allowlist for {@link #getDemographicsNameRangeByProvider}: accepts only
     * simple character-range expressions of the form {@code ^[X-Y]} where X and Y
     * are single ASCII letters (e.g. {@code ^[A-M]}). This prevents ReDoS from
     * a caller supplying an unbounded or catastrophic regex pattern.
     */
    private static final Pattern SAFE_NAME_RANGE_REGEX = Pattern.compile("^\\^\\[[A-Za-z]-[A-Za-z]\\]$");

    @Override
    // FindSecBugs IMPROPER_UNICODE: report-name ordering is not an authorization identity. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Locale.ROOT case mapping for an ASCII A-Z report range; not a security or authorization decision")
    public List<Demographic> getDemographicsNameRangeByProvider(LoggedInInfo loggedInInfo, Provider provider,
                                                                String regex) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        if (provider == null || provider.getProviderNo() == null || regex == null) {
            return new ArrayList<>(); // Return an empty list if provider or regex is null
        }

        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (!ProviderScopeResolver.isProviderInScope(allowedProviders, provider.getProviderNo())) {
            return new ArrayList<>();
        }

        // Reject any regex that is not a simple letter-range expression (e.g. "^[A-M]").
        // This prevents ReDoS: an attacker cannot supply patterns like "^(a+)+$".
        if (!SAFE_NAME_RANGE_REGEX.matcher(regex).matches()) {
            logger.warn("getDemographicsNameRangeByProvider: rejected unsafe regex pattern");
            return new ArrayList<>();
        }

        // Validate that the character range is not reversed (e.g. "^[Z-A]").
        char rangeStart = Character.toUpperCase(regex.charAt(2));
        char rangeEnd = Character.toUpperCase(regex.charAt(4));
        if (rangeStart > rangeEnd) {
            logger.warn("getDemographicsNameRangeByProvider: rejected reversed character range");
            return new ArrayList<>();
        }

        List<Demographic> demographicList = demographicDao.getDemographicByProvider(provider.getProviderNo());
        /*
         * A reluctant method to sort the results due to the lack of REGEX functions
         * in the outdated Demographic Hibernate Template.
         * Upgrading DemographicDao to JPA is not tenable at this time.
         * However, it needs to be done eventually.
         */
        List<Demographic> demographicFilterList = new ArrayList<>();
        if (demographicList != null && !demographicList.isEmpty()) {
            for (Demographic demographic : demographicList) {
                String lastName = demographic.getLastName();
                if (lastName != null && !lastName.isEmpty()) {
                    // The only accepted expression is an anchored one-letter range.
                    // Compare its bounds directly rather than compiling client-derived regex.
                    char first = lastName.toUpperCase(java.util.Locale.ROOT).charAt(0);
                    if (first >= rangeStart && first <= rangeEnd) {
                        demographicFilterList.add(demographic);
                    }
                }
            }
        }
        return readableDemographics(loggedInInfo, allowedProviders, demographicFilterList);
    }

    @Override
    public List<Demographic> getDemographicsByProvider(LoggedInInfo loggedInInfo, Provider provider) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (provider == null || !ProviderScopeResolver.isProviderInScope(allowedProviders, provider.getProviderNo())) {
            return new ArrayList<>();
        }
        return readableDemographics(loggedInInfo, allowedProviders, demographicDao.getDemographicByProvider(provider.getProviderNo(), true));
    }

    /**
     * Creates the patient, its program admission and its extensions in one transaction: if any
     * write fails (for example an extension that collides on the per-patient key), nothing is kept.
     * Each extension is linked to the new patient's demographic number, replacing any number the
     * caller supplied, and any extension {@code id} the caller supplied is discarded, so a create
     * request can neither orphan an extension nor re-point an existing extension row.
     *
     * @param loggedInInfo {@link LoggedInInfo} the acting provider; must hold write access to the demographic security object
     * @param demographic {@link Demographic} the new patient, with optional extras; its demographic number is assigned on save
     * @param admissionProgramId {@link Integer} the program the patient is admitted to
     * @throws IllegalArgumentException if the birth date on the demographic cannot be parsed
     */
    @Override
    @Transactional
    public void createDemographic(LoggedInInfo loggedInInfo, Demographic demographic, Integer admissionProgramId) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        try {
            demographic.getBirthDay();
        } catch (Exception e) {
            // Callers may log this exception: neither the message nor a cause may contain patient data.
            throw new IllegalArgumentException("Invalid birth date.");
        }

        demographic.setPatientStatus(PatientStatus.AC.name());
        demographic.setFamilyDoctor("<rdohip></rdohip><rd></rd>");
        demographic.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        demographicDao.save(demographic);

        Admission admission = new Admission();
        admission.setClientId(demographic.getDemographicNo());
        admission.setProgramId(admissionProgramId);
        admission.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        admission.setAdmissionDate(new Date());
        admission.setAdmissionStatus(Admission.STATUS_CURRENT);
        admission.setAdmissionNotes("");

        admissionDao.saveAdmission(admission);

        if (demographic.getExtras() != null) {
            for (DemographicExt ext : demographic.getExtras()) {
                // Create-only: a client-supplied id would make saveEntity merge (update) an existing row.
                ext.setId(null);
                ext.setDemographicNo(demographic.getDemographicNo());
                createExtension(loggedInInfo, ext);
            }
        }

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.createDemographic",
                "new id is =" + demographic.getDemographicNo());

    }

    /**
     * Updates a patient as one transaction: the archive copy of the stored row, the patient row,
     * each extension with its own archive copy, and the audit rows are saved all together or not
     * at all (issue #5298). A caller that already has a transaction open, such as the REST update
     * with its custom fields and waiting-list entry, has these writes join it.
     *
     * <p>The stored merge links are kept whatever the caller supplied, and the row is attributed
     * to the signed-in provider. The audit rows are written in the same transaction, so a failed
     * update leaves no record claiming that it happened.</p>
     *
     * <p>The extensions are written in the order given. A change to a stored extension is executed
     * as it is saved, as the insert of a new one is, so a refusal by the database (for example a key
     * the patient already holds) is thrown by this call and not by the caller's commit, and a later
     * extension may take a key an earlier one gave up.</p>
     *
     * <p>Pass a copy of the patient, not the stored row changed in place: a caller already inside
     * a transaction holds the stored row itself, and the archive would then record the new values
     * (see {@code DemographicProviderReassignmentService}).</p>
     *
     * <p>Every extension is saved under this patient, whatever patient number it carries, and a
     * stored extension (one with an id) must already be this patient's. The check runs before the
     * first write: the caller holds update access to this patient only, and an id or a patient
     * number taken from a request must not reach into another chart.</p>
     *
     * @param loggedInInfo {@link LoggedInInfo} the acting provider; must hold update access to the demographic security object
     * @param demographic {@link Demographic} the patient's new values, with optional extras; must name an existing patient
     * @throws IllegalArgumentException if the birth date cannot be parsed or the patient does not exist
     * @throws DemographicExtensionNotFoundException if an extension names a stored row that is not this patient's
     */
    @Override
    @Transactional
    public void updateDemographic(LoggedInInfo loggedInInfo, Demographic demographic) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);
        try {
            demographic.getBirthDay();
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid birth date.");
        }

        // Archive previous demo
        Demographic prevDemo = demographicDao.getDemographicById(demographic.getDemographicNo());
        requireDemographicInScope(loggedInInfo, prevDemo);
        requireDemographicInScope(loggedInInfo, demographic);
        // Before the first write, so an update that is refused here has changed neither chart.
        bindExtensionsToPatient(demographic);
        demographicArchiveDao.archiveRecord(prevDemo);

        // retain merge info
        demographic.setSubRecord(prevDemo.getSubRecord());

        // save current demo
        demographic.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        demographicDao.save(demographic);

        if (demographic.getExtras() != null) {
            for (DemographicExt ext : demographic.getExtras()) {
                boolean storedExtension = ext.isPersistent();
                updateExtension(loggedInInfo, ext);
                if (storedExtension) {
                    // A new extension row is inserted as it is saved, but the UPDATE of a stored one
                    // waits for the next flush, which would otherwise be the commit of whichever
                    // transaction this command joined. The database can refuse it (a key the patient
                    // already holds violates uk_demo_ext_single_value), and a refusal at the commit
                    // reaches the caller after its own code has finished: the REST update then answers
                    // 500 instead of the conflict it documents. Executing it here also keeps the writes
                    // in the order given, so a later extension can take the key this one gave up.
                    demographicExtDao.flush();
                }
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.updateDemographic ext",
                        extensionAuditData(ext));
            }
        }

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.updateDemographic",
                "demographicNo=" + demographic.getDemographicNo());

    }

    /**
     * Ties every submitted extension to the patient being updated.
     *
     * <p>An extension carries its own patient number and, for a stored row, an id, and both come
     * from the caller: the REST converter keeps what the client sent. Trusted as they are, the id
     * would let an update of one patient re-point and overwrite another patient's row, and the
     * number would create a row in another patient's chart.</p>
     */
    private void bindExtensionsToPatient(Demographic demographic) {
        if (demographic.getExtras() == null) {
            return;
        }
        Integer patient = demographic.getDemographicNo();
        for (DemographicExt ext : demographic.getExtras()) {
            if (ext.isPersistent()) {
                DemographicExt stored = demographicExtDao.find(ext.getId());
                // One answer for a row that is gone and for another patient's row: the refusal must
                // not tell a caller which ids exist elsewhere.
                if (stored == null || !Objects.equals(patient, stored.getDemographicNo())) {
                    throw new DemographicExtensionNotFoundException();
                }
            }
            ext.setDemographicNo(patient);
        }
    }

    /**
     * Exact match is by firstname, lastname, gender, dob, and hin. Return value is
     * null if more than 1 exact match is returned.
     *
     * @param loggedInInfo
     * @param demographic
     * @return
     */
    @Override
    public Demographic findExactMatchToDemographic(LoggedInInfo loggedInInfo, Demographic demographic) {
        Calendar dateOfBirth = Calendar.getInstance();
        dateOfBirth.set(Integer.parseInt(demographic.getYearOfBirth()), Integer.parseInt(demographic.getMonthOfBirth()),
                Integer.parseInt(demographic.getDateOfBirth()));
        List<Demographic> exactmatch = searchDemographicsByAttributes(
                loggedInInfo,
                demographic.getHin(),
                demographic.getFirstName(),
                demographic.getLastName(),
                Gender.valueOf(demographic.getSex()),
                dateOfBirth,
                null,
                null,
                null,
                null,
                null,
                0,
                2);

        if (exactmatch != null && exactmatch.size() == 1) {
            return exactmatch.get(0);
        }

        return null;
    }

    /**
     * fuzzy match is by lastname and dob
     *
     * @param loggedInInfo
     * @param demographic
     * @return
     */
    @Override
    public List<Demographic> findFuzzyMatchToDemographic(LoggedInInfo loggedInInfo, Demographic demographic) {
        return getDemographicWithLastFirstDOB(loggedInInfo, demographic.getLastName(), demographic.getFirstName(),
                demographic.getYearOfBirth(), demographic.getMonthOfBirth(), demographic.getDateOfBirth());
    }

    @Override
    public void addDemographic(LoggedInInfo loggedInInfo, Demographic demographic) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        try {
            demographic.getBirthDay();
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid birth date.");
        }

        // save current demo
        demographic.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        demographicDao.save(demographic);

        if (demographic.getExtras() != null) {
            for (DemographicExt ext : demographic.getExtras()) {
                updateExtension(loggedInInfo, ext);
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.addDemographic ext",
                        extensionAuditData(ext));
            }
        }

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.addDemographic",
                "demographicNo=" + demographic.getDemographicNo());

    }

    @Override
    public void createExtension(LoggedInInfo loggedInInfo, DemographicExt ext) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        if (ext != null) {
            requirePatientIdInScope(loggedInInfo, ext.getDemographicNo());
        }
        demographicExtDao.saveEntity(ext);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.createExtension", extensionAuditData(ext));
    }

    @Override
    public void updateExtension(LoggedInInfo loggedInInfo, DemographicExt ext) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.UPDATE);
        if (ext != null) {
            requirePatientIdInScope(loggedInInfo, ext.getDemographicNo());
        }
        archiveExtension(ext);
        demographicExtDao.saveEntity(ext);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.updateExtension", extensionAuditData(ext));
    }

    /** Identifies the extension field and saved row without recording its clinical value. */
    private static String extensionAuditData(DemographicExt ext) {
        return "id=" + ext.getId() + ";key=" + io.github.carlos_emr.carlos.utility.LogSafe.sanitize(ext.getKey());
    }

    @Override
    public void archiveExtension(DemographicExt ext) {
        // TODO: this needs a loggedInInfo
        if (ext != null && ext.getId() != null) {
            DemographicExt prevExt = demographicExtDao.find(ext.getId());
            if (!(ext.getKey().equals(prevExt.getKey()) && Objects.equals(ext.getValue(), prevExt.getValue()))) {
                demographicExtArchiveDao.archiveDemographicExt(prevExt);
            }
        }
    }

    @Override
    public void createUpdateDemographicContact(LoggedInInfo loggedInInfo, DemographicContact demoContact) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        if (demoContact != null) {
            requirePatientIdInScope(loggedInInfo, demoContact.getDemographicNo());
        }

        demographicContactDao.merge(demoContact);

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.createUpdateDemographicContact",
                "id=" + demoContact.getId());
    }

    @Override
    public void deleteDemographic(LoggedInInfo loggedInInfo, Demographic demographic) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        requireDemographicInScope(loggedInInfo, demographic);

        demographicArchiveDao.archiveRecord(demographic);
        demographic.setPatientStatus(Demographic.PatientStatus.DE.name());
        demographic.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        demographicDao.save(demographic);

        for (DemographicExt ext : getDemographicExts(loggedInInfo, demographic.getDemographicNo())) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.deleteDemographic ext",
                    extensionAuditData(ext));
            deleteExtension(loggedInInfo, ext);
        }

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.deleteDemographic",
                "demographicNo=" + demographic.getDemographicNo());
    }

    @Override
    public void deleteExtension(LoggedInInfo loggedInInfo, DemographicExt ext) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        if (ext != null) {
            requirePatientIdInScope(loggedInInfo, ext.getDemographicNo());
        }
        archiveExtension(ext);
        demographicExtDao.removeDemographicExt(ext.getId());

        // --- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.removeDemographicExt", extensionAuditData(ext));
    }

    @Override
    @Transactional
    public void mergeDemographics(LoggedInInfo loggedInInfo, Integer parentId, List<Integer> children) {
        authorizeMergeParticipants(loggedInInfo, parentId, children);
        lockMergeParticipants(parentId, children);
        children = new ArrayList<>(new LinkedHashSet<>(children));
        // Reject before the first write: merging a record into itself, or involving a record that is already
        // merged into another, can close a loop in demographic_merged that getHead cannot resolve.
        if (parentId == null || !demographicMergedDao.findCurrentByDemographicNo(parentId).isEmpty()) {
            throw new IllegalArgumentException("Merge target must be an existing head record");
        }
        for (Integer child : children) {
            if (child == null || child.equals(parentId)
                    || !demographicMergedDao.findCurrentByDemographicNo(child).isEmpty()) {
                throw new IllegalArgumentException("Merge source must be a head record other than the target");
            }
        }
        for (Integer child : children) {
            DemographicMerged dm = new DemographicMerged();
            dm.setDemographicNo(child);
            dm.setMergedTo(parentId);
            dm.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
            dm.setLastUpdateDate(new Date());
            demographicMergedDao.persist(dm);

            // --- log action ---
            LogAction.addLogStrict(loggedInInfo, "DemographicManager.mergeDemographics", null, null, Integer.toString(dm.getDemographicNo()), "id=" + dm.getId());
        }

    }

    @Override
    @Transactional
    public void unmergeDemographics(LoggedInInfo loggedInInfo, Integer parentId, List<Integer> children) {
        authorizeMergeParticipants(loggedInInfo, parentId, children);
        lockMergeParticipants(parentId, children);
        // Inspect every unique pair before the first write: a stale pair cannot partially change a batch.
        List<DemographicMerged> active = new ArrayList<>();
        for (Integer childId : new LinkedHashSet<>(children)) {
            List<DemographicMerged> links = demographicMergedDao.findActiveByParentAndChildIds(parentId, childId);
            if (links.isEmpty()) throw new DemographicMergeConflictException();
            active.addAll(links);
        }
        Date now = new Date();
        for (DemographicMerged dm : active) {
            dm.setDeleted(1);
            dm.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
            dm.setLastUpdateDate(now);
            demographicMergedDao.merge(dm);
            LogAction.addLogStrict(loggedInInfo, "DemographicManager.unmergeDemographics", null, null,
                    Integer.toString(dm.getDemographicNo()), "id=" + dm.getId());
        }
    }

    private void authorizeMergeParticipants(LoggedInInfo loggedInInfo, Integer parentId, List<Integer> children) {
        if (parentId == null || children == null || children.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Merge participants must be patient records");
        }
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        var ids = new TreeSet<Integer>(children);
        ids.add(parentId);
        for (Integer id : ids) {
            checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE, id);
            requirePatientIdInScope(loggedInInfo, id);
        }
    }

    /** Lock the same patients in the same order before inspecting merge heads. */
    private void lockMergeParticipants(Integer parentId, List<Integer> children) {
        if (parentId == null || children == null || children.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Merge participants must be patient records");
        }
        var ids = new TreeSet<Integer>(children);
        ids.add(parentId);
        for (Integer id : ids) {
            if (!demographicDao.lockForMerge(id)) {
                throw new IllegalArgumentException("Merge participant does not exist");
            }
        }
    }

    @Override
    public Long getActiveDemographicCount(LoggedInInfo loggedInInfo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        long count = 0;
        int offset = 0;
        while (true) {
            if (allowedProviders.isPresent()) {
                List<Demographic> batch = demographicDao.getActiveDemographics(offset, DemographicDao.MAX_SEARCH_RESULT_SIZE);
                Set<Integer> readable = securityInfoManager.getReadableDemographicIds(loggedInInfo,
                        batch.stream().map(Demographic::getDemographicNo).toList());
                for (Demographic patient : batch) {
                    if (readable.contains(patient.getDemographicNo())
                            && ProviderScopeResolver.isProviderInScope(allowedProviders, patient.getProviderNo())) {
                        count++;
                    }
                }
                if (batch.size() < DemographicDao.MAX_SEARCH_RESULT_SIZE) break;
                offset = Math.addExact(offset, batch.size());
            } else {
                List<Integer> ids = demographicDao.getActiveDemographicIds(offset, DemographicDao.MAX_SEARCH_RESULT_SIZE);
                count += securityInfoManager.getReadableDemographicIds(loggedInInfo, ids).size();
                if (ids.size() < DemographicDao.MAX_SEARCH_RESULT_SIZE) break;
                offset = Math.addExact(offset, ids.size());
            }
        }
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getActiveDemographicCount", "");
        return count;
    }

    @Override
    public List<Demographic> getActiveDemographics(LoggedInInfo loggedInInfo, int offset, int limit) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (offset < 0 || limit < 0 || limit > DemographicDao.MAX_SEARCH_RESULT_SIZE) {
            throw new IllegalArgumentException("Invalid demographic list pagination");
        }
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        int requested = limit == 0 ? DemographicDao.MAX_SEARCH_RESULT_SIZE : limit;
        List<Demographic> result = new ArrayList<>();
        int scanOffset = 0;
        long accessibleIndex = 0;
        while (result.size() < requested) {
            List<Demographic> batch = demographicDao.getActiveDemographics(scanOffset,
                    DemographicDao.MAX_SEARCH_RESULT_SIZE);
            Set<Integer> readable = securityInfoManager.getReadableDemographicIds(loggedInInfo,
                    batch.stream().map(Demographic::getDemographicNo).toList());
            for (Demographic patient : batch) {
                if (readable.contains(patient.getDemographicNo())
                        && ProviderScopeResolver.isProviderInScope(allowedProviders, patient.getProviderNo())
                        && accessibleIndex++ >= offset) {
                    result.add(patient);
                    if (result.size() == requested) break;
                }
            }
            if (batch.size() < DemographicDao.MAX_SEARCH_RESULT_SIZE) break;
            scanOffset = Math.addExact(scanOffset, batch.size());
        }
        for (Demographic patient : result) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getActiveDemographics result",
                    "demographicNo=" + patient.getDemographicNo());
        }
        return result;
    }

    /**
     * Gets all merged demographic for the specified parent record ID
     *
     * @param parentId ID of the parent demographic record
     * @return Returns all merged demographic records for the specified parent id.
     */
    @Override
    public List<DemographicMerged> getMergedDemographics(LoggedInInfo loggedInInfo, Integer parentId) {
        requirePatientIdInScope(loggedInInfo, parentId);
        List<DemographicMerged> result = demographicMergedDao.findCurrentByMergedTo(parentId);

        if (result != null) {
            for (DemographicMerged d : result) {
                // --- log action ---
                LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getMergedDemogrpaphics result",
                        "demographicNo=" + d.getDemographicNo());
            }

        }

        return result;
    }





    /**
     * @deprecated there should be a generic call for getDemographicExt(Integer
     * demoId, String key) instead. Then the caller should assemble what
     * it needs from the demographic and ext call itself.
     */
    @Deprecated
    @Override
    public String getDemographicWorkPhoneAndExtension(LoggedInInfo loggedInInfo, Integer demographicNo) {

        Demographic result = demographicDao.getDemographicById(demographicNo);
        requireDemographicInScope(loggedInInfo, result);
        String workPhone = result.getPhone2();
        if (workPhone != null && workPhone.length() > 0) {
            String value = demographicExtDao.getValueForDemoKey(demographicNo, "wPhoneExt");
            if (value != null && value.length() > 0) {
                workPhone += "x" + value;
            }
        }

        // --- log action ---
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicWorkPhoneAndExtension",
                    "demographicId=" + result.getDemographicNo() + "result=" + workPhone);
        }

        return (workPhone);
    }

    /**
     * @see DemographicDao for parameter details
     */
    @Override
    public List<Demographic> searchDemographicsByAttributes(LoggedInInfo loggedInInfo, String hin, String firstName,
                                                            String lastName, Gender gender, Calendar dateOfBirth, String city, String province, String phone,
                                                            String email, String alias, int startIndex, int itemsToReturn) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        List<Demographic> results = readableSearchPage(loggedInInfo, startIndex, itemsToReturn,
                (offset, size) -> demographicDao.findByAttributes(hin, firstName, lastName, gender, dateOfBirth, city,
                        province, phone, email, alias, offset, size), Demographic::getDemographicNo);

        // log all items read
        for (Demographic d : results) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchDemographicsByAttributes result",
                    "demographicNo=" + d.getDemographicNo());
        }

        return (results);
    }

    /** Applies the public offset to permitted rows and continues past wholly blocked raw pages. */
    private <T> List<T> readableSearchPage(LoggedInInfo actor, int offset, int limit,
            java.util.function.BiFunction<Integer, Integer, List<T>> fetch,
            java.util.function.Function<T, Integer> patientId) {
        if (offset < 0 || limit < 0) {
            throw new IllegalArgumentException("Invalid demographic search pagination");
        }
        if (limit == 0) return List.of(); // Existing search operations return an empty zero-size page.
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(actor);
        int batchSize = Math.min(limit, DemographicDao.MAX_SEARCH_RESULT_SIZE);
        List<T> results = new ArrayList<>();
        long accessible = 0;
        int rawOffset = 0;
        while (results.size() < limit) {
            List<T> page = fetch.apply(rawOffset, batchSize);
            List<Integer> pageIds = page.stream().map(patientId).toList();
            Set<Integer> readable = securityInfoManager.getReadableDemographicIds(actor, pageIds);
            Set<Integer> inScopeIds = allowedProviders.isPresent()
                    ? filterPageRowIdsByProviderScope(actor, allowedProviders, page, patientId, readable)
                    : readable;
            for (T row : page) {
                if (inScopeIds.contains(patientId.apply(row)) && accessible++ >= offset) {
                    results.add(row);
                    if (results.size() == limit) break;
                }
            }
            if (page.size() < batchSize) break;
            rawOffset = Math.addExact(rawOffset, page.size());
        }
        return results;
    }

    private <T> Set<Integer> filterPageRowIdsByProviderScope(
            LoggedInInfo actor,
            Optional<Set<String>> allowedProviders,
            List<T> page,
            java.util.function.Function<T, Integer> patientId,
            Set<Integer> readable) {
        if (allowedProviders.isEmpty() || readable.isEmpty()) {
            return readable;
        }
        if (allowedProviders.get().isEmpty()) {
            return Set.of();
        }
        Set<Integer> directPermitted = new LinkedHashSet<>();
        List<Integer> needLookup = new ArrayList<>();
        for (T row : page) {
            Integer id = patientId.apply(row);
            if (!readable.contains(id)) {
                continue;
            }
            if (row instanceof Demographic demo) {
                if (ProviderScopeResolver.isProviderInScope(allowedProviders, demo.getProviderNo())) {
                    directPermitted.add(id);
                }
            } else {
                needLookup.add(id);
            }
        }
        if (!needLookup.isEmpty()) {
            directPermitted.addAll(filterIdsByProviderScope(actor, allowedProviders, needLookup));
        }
        return directPermitted;
    }

    @Override
    public List<String> getPatientStatusList() {
        return demographicDao.search_ptstatus();
    }

    @Override
    public List<String> getRosterStatusList() {
        return demographicDao.getRosterStatuses();
    }

    @Override
    public List<DemographicSearchResult> searchPatients(LoggedInInfo loggedInInfo,
                                                        DemographicSearchRequest searchRequest, int startIndex, int itemsToReturn) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (itemsToReturn > DemographicDao.MAX_SEARCH_RESULT_SIZE) {
            throw new IllegalArgumentException("Requested demographic search page is too large");
        }
        List<DemographicSearchResult> results = readableSearchPage(loggedInInfo, startIndex, itemsToReturn,
                (offset, size) -> demographicDao.searchPatients(loggedInInfo, searchRequest, offset, size),
                DemographicSearchResult::getDemographicNo);

        // Rows keep their health card number: search clients confirm a patient by it. Patients the
        // caller may not read were already left out above.
        for (DemographicSearchResult demographic : results) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchPatients result",
                    "demographicId=" + demographic.getDemographicNo());
        }

        return results;
    }

    @Override
    public int searchPatientsCount(LoggedInInfo loggedInInfo, DemographicSearchRequest searchRequest) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        int count = 0;
        int offset = 0;
        while (true) {
            List<DemographicSearchResult> page = demographicDao.searchPatients(loggedInInfo, searchRequest,
                    offset, DemographicDao.MAX_SEARCH_RESULT_SIZE);
            Set<Integer> readable = securityInfoManager.getReadableDemographicIds(loggedInInfo,
                    page.stream().map(DemographicSearchResult::getDemographicNo).toList());
            Set<Integer> permitted = allowedProviders.isPresent()
                    ? filterIdsByProviderScope(loggedInInfo, allowedProviders, readable)
                    : readable;
            for (DemographicSearchResult row : page) {
                if (permitted.contains(row.getDemographicNo())) count = Math.addExact(count, 1);
            }
            if (page.size() < DemographicDao.MAX_SEARCH_RESULT_SIZE) return count;
            offset = Math.addExact(offset, page.size());
        }
    }

    /**
     * @programId can be null for all/any program
     */
    @Override
    public List<Integer> getAdmittedDemographicIdsByProgramAndProvider(LoggedInInfo loggedInInfo, Integer programId,
                                                                       String providerNo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));

        List<Integer> demographicIds = admissionDao.getAdmittedDemographicIdByProgramAndProvider(programId, providerNo);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getAdmittedDemographicIdsByProgramAndProvider",
                "programId=" + programId + ", providerNo=" + providerNo);

        return readableItems(loggedInInfo, demographicIds, java.util.function.Function.identity());
    }


    @Override
    public List<Demographic> getDemographics(LoggedInInfo loggedInInfo, List<Integer> demographicIds) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));

        if (!securityInfoManager.hasDemographicReadPrivileges(loggedInInfo, demographicIds)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        List<Demographic> demographics = demographicDao.getDemographics(demographicIds);
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(loggedInInfo);
        if (allowedProviders.isPresent() && demographics != null) {
            for (Demographic demographic : demographics) {
                if (demographic != null
                        && !ProviderScopeResolver.isProviderInScope(allowedProviders, demographic.getProviderNo())) {
                    throw new SecurityException("Patient record access denied");
                }
            }
        }

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographics",
                "demographicIds=" + demographicIds);

        return (demographics);
    }

    @Override
    public List<Demographic> searchDemographic(LoggedInInfo loggedInInfo, String searchStr) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));

        List<Demographic> demographics = demographicDao.searchDemographic(searchStr);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchDemographic", "searchStr=" + searchStr);

        return readableDemographics(loggedInInfo, resolveAllowedProviders(loggedInInfo), demographics);
    }

    @Override
    public List<Demographic> getActiveDemosByHealthCardNo(LoggedInInfo loggedInInfo, String hcn, String hcnType) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));

        List<Demographic> demographics = demographicDao.getActiveDemosByHealthCardNo(hcn, hcnType);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getActiveDemosByHealthCardNo",
                "hcn=" + hcn + ", hcnType=" + hcnType);

        return readableDemographics(loggedInInfo, resolveAllowedProviders(loggedInInfo), demographics);
    }

    @Override
    public List<Integer> getMergedDemographicIds(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));
        requirePatientIdInScope(loggedInInfo, demographicNo);

        List<Integer> ids = demographicDao.getMergedDemographics(demographicNo);

        LogAction.addLogStrict(loggedInInfo, "DemographicManager.getMergedDemographics", null, null,
                demographicNo == null ? null : demographicNo.toString(), "demographicNo=" + demographicNo);

        return ids;
    }

    @Override
    public List<Demographic> getDemosByChartNo(LoggedInInfo loggedInInfo, String chartNo) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));

        List<Demographic> demographics = demographicDao.getClientsByChartNo(chartNo);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getActiveDemosByChartNo", "chartNo=" + chartNo);

        return readableDemographics(loggedInInfo, resolveAllowedProviders(loggedInInfo), demographics);
    }

    @Override
    public List<Demographic> searchByHealthCard(LoggedInInfo loggedInInfo, String hin) {
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<Demographic> demographics = demographicDao.searchByHealthCard(hin);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchByHealthCard", "hin=" + hin);

        return readableDemographics(loggedInInfo, resolveAllowedProviders(loggedInInfo), demographics);
    }

    @Override
    public Demographic getDemographicByNamePhoneEmail(LoggedInInfo loggedInInfo, String firstName, String lastName,
                                                      String hPhone, String wPhone, String email) {
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        Demographic demographic = demographicDao.getDemographicByNamePhoneEmail(firstName, lastName, hPhone, wPhone,
                email);

        if (demographic != null) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, demographic.getDemographicNo())
                    || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographic.getDemographicNo())
                    || !ProviderScopeResolver.isProviderInScope(resolveAllowedProviders(loggedInInfo), demographic.getProviderNo())) {
                return null;
            }
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicByNamePhoneEmail",
                    "id found=" + demographic.getDemographicNo());
        }

        return (demographic);
    }

    @Override
    public List<Demographic> getDemographicWithLastFirstDOB(LoggedInInfo loggedInInfo, String lastname,
                                                            String firstname, String year_of_birth, String month_of_birth, String date_of_birth) {
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);

        List<Demographic> results = demographicDao.getDemographicWithLastFirstDOB(lastname, firstname, year_of_birth,
                month_of_birth, date_of_birth);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicWithLastFirstDOB", "");

        return readableDemographics(loggedInInfo, resolveAllowedProviders(loggedInInfo), results);
    }

    @Override
    public List<Integer> getDemographicNumbersByMidwifeNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String midwifeNumber,
            final String lastNameRegex) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return readableItems(loggedInInfo, demographicExtDao.getDemographicNumbersByDemographicExtKeyAndProviderNumberAndDemographicLastNameRegex(
                DemographicExtKey.MIDWIFE,
                midwifeNumber,
                lastNameRegex), java.util.function.Function.identity());
    }

    @Override
    public List<Integer> getDemographicNumbersByNurseNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String nurseNumber,
            final String lastNameRegex) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return readableItems(loggedInInfo, demographicExtDao.getDemographicNumbersByDemographicExtKeyAndProviderNumberAndDemographicLastNameRegex(
                DemographicExtKey.NURSE,
                nurseNumber,
                lastNameRegex), java.util.function.Function.identity());
    }

    @Override
    public List<Integer> getDemographicNumbersByResidentNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String residentNumber,
            final String lastNameRegex) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return readableItems(loggedInInfo, demographicExtDao.getDemographicNumbersByDemographicExtKeyAndProviderNumberAndDemographicLastNameRegex(
                DemographicExtKey.RESIDENT,
                residentNumber,
                lastNameRegex), java.util.function.Function.identity());
    }

    @Override
    public List<DemographicExt> getMultipleMidwifeForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String midwifeNumber) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return demographicExtDao.getMultipleDemographicExtKeyForDemographicNumbersByProviderNumber(
                DemographicExtKey.MIDWIFE,
                demographicNumbers,
                midwifeNumber);
    }

    @Override
    public List<DemographicExt> getMultipleNurseForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String nurseNumber) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return demographicExtDao.getMultipleDemographicExtKeyForDemographicNumbersByProviderNumber(
                DemographicExtKey.NURSE,
                demographicNumbers,
                nurseNumber);
    }

    @Override
    public List<DemographicExt> getMultipleResidentForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String residentNumber) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        return demographicExtDao.getMultipleDemographicExtKeyForDemographicNumbersByProviderNumber(
                DemographicExtKey.RESIDENT,
                demographicNumbers,
                residentNumber);
    }

    /**
     * Update a patient's consent status.
     *
     * @param loggedInInfo
     * @param demographic_no
     * @param consentType
     * @param consented
     */
    @Override
    public void updatePatientConsent(LoggedInInfo loggedInInfo, int demographic_no, String consentType,
                                     boolean consented) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.WRITE);
        requirePatientIdInScope(loggedInInfo, demographic_no);

        ConsentType patientConsentType = patientConsentManager.getConsentType(consentType);
        patientConsentManager.setConsent(loggedInInfo, demographic_no, patientConsentType.getId(), consented);
    }

    @Override
    public List<DemographicContact> findSDMByDemographicNo(LoggedInInfo loggedInInfo, int demographicNo) {
        if (loggedInInfo == null)
            throw (new SecurityException("user not logged in?"));
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, demographicNo);
        List<DemographicContact> results = demographicContactDao.findSDMByDemographicNo(demographicNo);

        LogAction.addLog(loggedInInfo, "DemographicManager.findSDMByDemographicNo", null, null, "" + demographicNo,
                null);

        return results;
    }

    /**
     * Checks to see if this patient has consented to the given consent type
     */
    @Override
    public boolean isPatientConsented(LoggedInInfo loggedInInfo, int demographic_no, String consentType) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        requirePatientIdInScope(loggedInInfo, demographic_no);

        ConsentType patientConsentType = patientConsentManager.getConsentType(consentType);
        return patientConsentManager.hasPatientConsented(demographic_no, patientConsentType);
    }

    @Override
    public void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", privilege, null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    @Override
    public void checkPrivilege(LoggedInInfo loggedInInfo, String privilege, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", privilege, demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
    }

    /**
     * Returns a list of type DemographicContacts that are associated to this
     * demographic number.
     * DemographicContact.details returns a Contact object that contains the
     * detailed info of each contact.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @return DemographicContacts
     */
    @Override
    public List<DemographicContact> getHealthCareTeam(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null) {
            return null;
        }

        // only professional contacts here.
        List<DemographicContact> demographicContacts = getDemographicContacts(loggedInInfo, demographicNo,
                DemographicContact.CATEGORY_PROFESSIONAL);
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getHealthCareTeam", demographicNo + "");

        return DemographicContactCreator.addContactDetailsToDemographicContact(demographicContacts);
    }

    @Override
    public List<Object[]> getArchiveMeta(LoggedInInfo loggedInInfo, Integer demographicNo) {
        requirePatientIdInScope(loggedInInfo, demographicNo);
        List<Object[]> archiveMeta = demographicArchiveDao.findMetaByDemographicNo(demographicNo);

        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getArchiveMeta", "" + demographicNo);

        return archiveMeta;
    }

    /**
     * Find the providers designated as the primary or most responsible practitioner
     * for this patient.
     * If the MRP is not indicated this method will return the first available
     * internal providers.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @return DemographicContact
     */
    @Override
    public DemographicContact getMostResponsibleProviderFromHealthCareTeam(LoggedInInfo loggedInInfo,
                                                                           Integer demographicNo) {

        if (demographicNo == null) {
            return null;
        }

        DemographicContact mrp = null;
        List<DemographicContact> demographicContacts = getHealthCareTeam(loggedInInfo, demographicNo);

        for (DemographicContact demographicContact : demographicContacts) {
            if (demographicContact.isMrp()) {
                mrp = demographicContact;
            }
        }

        // can be removed if annoying. This is a back up for when the MRP is
        // not indicated.
        if (mrp == null) {
            for (DemographicContact demographicContact : demographicContacts) {
                if (demographicContact.getType() == 0) {
                    mrp = demographicContact;
                }
            }
        }

        return DemographicContactCreator.addContactDetailsToDemographicContact(mrp);
    }

    /**
     * Get Health Care Team Member by a specific role.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @param role          (can be an numeric string or alpha string)
     * @return
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public DemographicContact getHealthCareMemberbyRole(LoggedInInfo loggedInInfo, Integer demographicNo, String role) {
        if (demographicNo == null) {
            return null;
        }

        if (role == null) {
            role = "";
        }

        ContactSpecialty contactSpecialty = null;
        String roleId = "";
        DemographicContact contact = null;
        String contactRole = "";

        if (StringUtils.isNumeric(role)) {
            contactSpecialty = contactSpecialtyDao.find(Integer.parseInt(role));
            if (contactSpecialty != null) {
                role = contactSpecialty.getSpecialty();
                roleId = role;
            }
        } else {
            contactSpecialty = contactSpecialtyDao.findBySpecialty(role.trim());
            if (contactSpecialty != null) {
                roleId = contactSpecialty.getId() + "";
            }
        }

        List<DemographicContact> demographicContacts = getHealthCareTeam(loggedInInfo, demographicNo);

        for (DemographicContact demographicContact : demographicContacts) {
            contactRole = demographicContact.getRole();
            if (role.equalsIgnoreCase(contactRole) || roleId.equalsIgnoreCase(contactRole)) {
                contact = demographicContact;
            }
        }

        return DemographicContactCreator.addContactDetailsToDemographicContact(contact);
    }

    @Override
    public DemographicContact getHealthCareMemberbyId(LoggedInInfo loggedInInfo, Integer demographicContactId) {
        if (demographicContactId == null) {
            return null;
        }

        DemographicContact contact = demographicContactDao.find(demographicContactId);
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getHealthCareMemberbyId",
                demographicContactId + "");
        MiscUtils.getLogger().debug("Health Care Contact found." + contact);
        return DemographicContactCreator.addContactDetailsToDemographicContact(contact);
    }

    /**
     * Returns all of the demographics personal contacts.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @return
     */
    @Override
    public List<DemographicContact> getPersonalEmergencyContacts(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null) {
            return null;
        }

        List<DemographicContact> demographicContacts = getDemographicContacts(loggedInInfo, demographicNo,
                DemographicContact.CATEGORY_PERSONAL);

        return DemographicContactCreator.addContactDetailsToDemographicContact(demographicContacts);
    }

    /**
     * Get personal contact info with the contact id.
     *
     * @param loggedInInfo
     * @return
     */
    @Override
    public DemographicContact getPersonalEmergencyContactById(LoggedInInfo loggedInInfo, Integer demographicContactId) {

        if (demographicContactId == null) {
            return null;
        }

        DemographicContact contact = demographicContactDao.find(demographicContactId);
        LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getPersonalEmergencyContactById",
                demographicContactId + "");
        return DemographicContactCreator.addContactDetailsToDemographicContact(contact);
    }

    /**
     * These are contacts which are marked as emergency contacts.
     *
     * @param loggedInInfo
     * @param demographicNo
     * @return
     */
    @Override
    public List<DemographicContact> getEmergencyContacts(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null) {
            return null;
        }

        List<DemographicContact> demographicContacts = getPersonalEmergencyContacts(loggedInInfo, demographicNo);
        List<DemographicContact> emergencyContacts = new ArrayList<DemographicContact>();
        for (DemographicContact demographicContact : demographicContacts) {
            if (Boolean.parseBoolean(demographicContact.getEc())) {
                emergencyContacts
                        .add(DemographicContactCreator.addContactDetailsToDemographicContact(demographicContact));
            }
        }
        return emergencyContacts;
    }

    @Override
    public Provider getMRP(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return getDemographic(loggedInInfo, demographicNo).getMrp();
    }

    @Override
    public Provider getMRP(LoggedInInfo loggedInInfo, Demographic demographic) {
        String providerNo = demographic.getProviderNo();
        Provider mrp = null;
        if (providerNo != null && !providerNo.isEmpty()) {
            mrp = providerManager.getProvider(loggedInInfo, providerNo);
        }

        if (mrp == null) {
            DemographicContact demographicContact = getMostResponsibleProviderFromHealthCareTeam(loggedInInfo, demographic.getDemographicNo());
            String contactId = null;
            if (demographicContact != null && DemographicContact.TYPE_PROVIDER == demographicContact.getType()) {
                contactId = demographicContact.getContactId();
            }
            if (contactId != null && !contactId.isEmpty()) {
                mrp = providerManager.getProvider(loggedInInfo, contactId);
            }
        }
        demographic.setMrp(mrp);
        return mrp;
    }

    @Override
    public String getNextAppointmentDate(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return appointmentManager.getNextAppointmentDate(demographicNo);
    }

    @Override
    public String getNextAppointmentDate(LoggedInInfo loggedInInfo, Demographic demographic) {
        String appointmentString = getNextAppointmentDate(loggedInInfo, demographic.getDemographicNo());
        demographic.setNextAppointment(appointmentString);
        return appointmentString;
    }

    // --- DTO projection methods ---

    /** {@inheritDoc} */
    @Override
    public DemographicHeaderDTO getDemographicHeader(LoggedInInfo loggedInInfo, Integer demographicId) {
        if (demographicId == null) {
            checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
            return null;
        }
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ, demographicId);
        requirePatientIdInScope(loggedInInfo, demographicId);
        DemographicHeaderDTO result = demographicDao.getDemographicHeader(demographicId);
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.getDemographicHeader",
                    "demographicId=" + result.getDemographicNo());
        }
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public List<DemographicListItemDTO> searchDemographicDTOs(LoggedInInfo loggedInInfo, String searchString,
                                                              int startIndex, int itemsToReturn) {
        checkPrivilege(loggedInInfo, SecurityInfoManager.READ);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        List<DemographicListItemDTO> results = readableSearchPage(loggedInInfo, startIndex, itemsToReturn,
                (offset, size) -> demographicDao.searchDemographicDTOByName(
                        searchString, size, offset, providerNo, false),
                DemographicListItemDTO::getDemographicNo);

        // --- log action ---
        for (DemographicListItemDTO dto : results) {
            LogAction.addLogSynchronous(loggedInInfo, "DemographicManager.searchDemographicDTOs result",
                    "demographicId=" + dto.getDemographicNo());
        }

        return results;
    }

    private List<Demographic> readableDemographics(LoggedInInfo actor,
                                                   Optional<Set<String>> allowedProviders,
                                                   List<Demographic> rows) {
        List<Demographic> readable = readableItems(actor, rows, Demographic::getDemographicNo);
        if (allowedProviders.isEmpty()) {
            return readable;
        }
        List<Demographic> permitted = new ArrayList<>();
        for (Demographic patient : readable) {
            if (ProviderScopeResolver.isProviderInScope(allowedProviders, patient.getProviderNo())) {
                permitted.add(patient);
            }
        }
        return permitted;
    }

    /** Apply the same readonly chart policy to nonpaged patient/ID discovery paths. */
    private <T> List<T> readableItems(LoggedInInfo actor, List<T> rows,
            java.util.function.Function<T, Integer> patientId) {
        if (rows == null) throw new IllegalStateException("Patient discovery returned no collection");
        Optional<Set<String>> allowedProviders = resolveAllowedProviders(actor);
        List<T> result = new ArrayList<>();
        for (int start = 0; start < rows.size();) {
            int end = start + Math.min(DemographicDao.MAX_SEARCH_RESULT_SIZE, rows.size() - start);
            List<T> batch = rows.subList(start, end);
            List<Integer> ids = batch.stream().map(patientId).toList();
            if (ids.contains(null)) throw new IllegalStateException("Patient discovery returned a row without an ID");
            Set<Integer> readable = securityInfoManager.getReadableDemographicIds(actor, ids);
            Set<Integer> permitted = allowedProviders.isPresent()
                    ? filterPageRowIdsByProviderScope(actor, allowedProviders, batch, patientId, readable)
                    : readable;
            for (T row : batch) if (permitted.contains(patientId.apply(row))) result.add(row);
            start = end;
        }
        return result;
    }

}
