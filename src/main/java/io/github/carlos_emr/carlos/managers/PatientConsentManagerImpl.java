/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.dao.ConsentTypeDao;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.log.LogAction;

/**
 * Manages the various consents required from patients for participation in specific programs
 * or to share health information with other providers.
 *
 * <p>Every method that changes a consent runs in a transaction, so the change and its audit entry are
 * saved together or not at all. Each of them says so itself: they also call one another directly.</p>
 */
@Service
public class PatientConsentManagerImpl implements PatientConsentManager {

    /**
     * Names the legacy unchecked denial without changing its message or REST mapping.
     * A SecurityException would select a different mapper and change the response contract.
     */
    private static final class ConsentPermissionException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private ConsentPermissionException() {
            super("Unauthorised Access. Object[_demographic]");
        }
    }

    @Autowired
    private ConsentDao consentDao;

    @Autowired
    private ConsentTypeDao consentTypeDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    public PatientConsentManagerImpl() {
        // default constructor.
    }

    /**
     * Set a patient consent based on the demographic, consent type and boolean consent.
     * The "consented" parameter will not accept NULL.
     * <p>
     * True = patient fully consents
     * False = patient has opted out (revoked)
     * <p>
     * This method first assumes that a Consent entry already exists for the given patient.
     * If a Consent exists: then the Consent will be set according to the given boolean parameter.
     * If a Consent does not exist: and the consented parameter is true - a new "consented" Consent will be added - a new
     * consent object will not be added if consented parameter is false.
     * <p>
     * This method sets the boolean "explicit" ( patient gave direct consent = true; patient consent was implied or assumed = false)
     * to a default TRUE.
     */
    @Transactional
    public void setConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId, boolean consented) {
        if (consented) {
            addConsent(loggedinInfo, demographic_no, consentTypeId, consented, Boolean.FALSE);
        } else {
            optoutConsent(loggedinInfo, demographic_no, consentTypeId);
        }
    }

    /**
     * Add a new Consent from a consenting patient by consentType id.
     * The given consent type id is cross checked in the available consentTypes.
     * This method first assumes that a Consent entry already exists for the given patient and
     * then updates it as required.
     * <p>
     * The default state for Consent is FALSE. This means that a patient is assume non-consenting until
     * a Consent is set. Therefore there is no need to set this if a patient has not expressed consent.
     * <p>
     * This method sets the boolean "explicit" ( patient gave direct consent = true; patient consent was implied or assumed = false)
     * to a default TRUE.
     * <p>
     * Sets default optout to FALSE.
     */
    @Transactional
    public void addConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId) {
        addConsent(loggedinInfo, demographic_no, consentTypeId, Boolean.TRUE);
    }

    @Transactional
    public void addConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId, boolean explicit) {
        addConsent(loggedinInfo, demographic_no, consentTypeId, explicit, Boolean.FALSE);
    }

    /**
     * Add a new Consent from a consenting patient by consentType id.
     * The given consent type id is cross checked in the available consentTypes.
     * The default state for Consent is FALSE. This means that a patient is assume non-consenting until
     * a Consent is set.
     * <p>
     * The extra parameter: explicit can be used to determine if this consent was implied (explicit=false) by the patient
     * or if the consent was explicit (explicit=true).  In most cases the patient will always be required to give
     * a verbal or written explicit consent.
     * <p>
     * The Explicit parameter will not accept a null value.
     * EXPLICIT CONSENT: patient gave direct consent. explicit = true;
     * IMPLIED CONSENT: patient consent was implied or assumed. explicit = false
     */
    @Transactional
    public boolean addConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId, boolean explicit, boolean optOut) {

        if (!securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.WRITE, demographic_no)) {
            throw new ConsentPermissionException();
        }

        return addEditConsentRecord(loggedinInfo, demographic_no, consentTypeId, explicit, optOut);

    }

    /**
     * Creates a new demographic consent record for the consent policy
     * identified by consentTypeId if one doesn't already exist, or updates
     * the existing demographic consent record if a record already does exist
     *
     * @param loggedinInfo   the user information for the current OSCAR user
     * @param demographic_no the demographic number of the patient
     * @param consentTypeId  the unique identifier of the consent form/policy
     * @param explicit       did the patient give explicit consent, or is consent implied?
     * @param optOut         is the patient refusing this consent policy/form or agreeing to it? A null value indicates the absence of a decision
     * @return true if the consent record was either added or updated, false otherwise
     */
    @Transactional
    public boolean addEditConsentRecord(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId, boolean explicit, boolean optOut) {
        if (!securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.WRITE, demographic_no)) {
            throw new ConsentPermissionException();
        }

        LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.createConsent", " Demographic: " + demographic_no);

        boolean addOrUpdateDbComplete = false;

        ConsentType consentType = getConsentTypeByConsentTypeId(consentTypeId);

        if (consentType != null && consentType.isActive() && !consentType.isRetiredProviderFilter()) {
            Consent consent = getConsentByDemographicAndConsentType(loggedinInfo, demographic_no, consentType);
            Date currentDate = null;
            String earlierChoice = consent == null ? "none" : choice(consent);

            if (consent == null) {
                consent = new Consent();
                consent.setConsentType(consentType);
                consent.setExplicit(explicit);
                consent.setDemographicNo(demographic_no);
            }

            // This is to ensure that the dates and user entry id are not being updated on EVERY post.
            if (optOut != consent.isOptout() || explicit != consent.isExplicit() || consent.getId() == null) {
                currentDate = new Date(System.currentTimeMillis());
                consent.setOptout(optOut);
                // A new decision replaces the way the old one was given.
                consent.setExplicit(explicit);
            }

            if (optOut && currentDate != null) {
                consent.setOptoutDate(currentDate);
            } else if (currentDate != null) {
                consent.setConsentDate(currentDate);
            }

            if (currentDate != null) {
                consent.setEditDate(currentDate);
                consent.setLastEnteredBy(loggedinInfo.getLoggedInProviderNo());
            }

            if (consent.getId() == null) {
                consentDao.persist(consent);
                addOrUpdateDbComplete = true;
            } else if (consent.getId() > 0) {
                consentDao.merge(consent);
                addOrUpdateDbComplete = true;
            }

            if (currentDate != null && addOrUpdateDbComplete) {
                auditChange(loggedinInfo, consent, earlierChoice, choice(consent));
            }
        }

        return addOrUpdateDbComplete;
    }

    private static String choice(Consent consent) {
        return consent.isOptout() ? "opt-out" : "opt-in";
    }

    /**
     * Files a changed choice under the patient. The consent row keeps only the latest choice, so this
     * entry is its history: a failure to write it is thrown and undoes the change.
     */
    private static void auditChange(LoggedInInfo loggedinInfo, Consent consent, String before, String after) {
        ConsentType type = consent.getConsentType();
        LogAction.addLogStrict(loggedinInfo, "PatientConsentManager.changeConsent", "consent",
                String.valueOf(consent.getId()), Objects.toString(consent.getDemographicNo(), null),
                "ConsentTypeId: " + consent.getConsentTypeId()
                        + " Consent: " + (type == null ? "" : Objects.toString(type.getName(), type.getType()))
                        + " Choice: " + before + "->" + after);
    }

    /**
     * Used for removing consent from a patient Consent that was previously consented.
     * Ignored if the patient has never consented.
     * The normal state for consent is FALSE
     */
    @Transactional
    public void optoutConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId) {

        // use this manager method in order to reduce repetitive use of the sec check.
        Consent consent = getConsentByDemographicAndConsentType(loggedinInfo, demographic_no, consentTypeId);

        if (consent != null) {

            optoutConsent(loggedinInfo, consent);

            LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.optoutConsent[demographic_no, consentID]", " Changing to Opt Out for Consent ConsentTypeId: "
                    + consentTypeId + " Demographic: " + demographic_no);
        }

    }

    /**
     * Used for removing consent from a patient that previously consented.
     */
    @Transactional
    public void optoutConsent(LoggedInInfo loggedinInfo, Consent consent) {

        if (consent == null) {
            return;
        }

        optoutConsent(loggedinInfo, consent.getId());

    }

    /**
     * Used for removing consent from a patient that previously consented. For a Consent object.
     */
    @Transactional
    public void optoutConsent(LoggedInInfo loggedinInfo, int consentId) {

        if (!securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.WRITE, null)) {
            throw new ConsentPermissionException();
        }

        LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.optoutConsent[consentID]", " ConsentId: " + consentId);

        Consent consent = consentDao.find(consentId);

        if (consent != null && (consent.getConsentType() == null || !consent.getConsentType().isRetiredProviderFilter())) {
            Date date = new Date(System.currentTimeMillis());
            String earlierChoice = choice(consent);
            consent.setOptout(Boolean.TRUE);
            consent.setOptoutDate(date);
            consent.setEditDate(date);
            consent.setLastEnteredBy(loggedinInfo.getLoggedInProviderNo());
            consentDao.merge(consent);
            auditChange(loggedinInfo, consent, earlierChoice, choice(consent));
        }

    }

    /**
     * Creates a consent type. Consent types are clinic configuration, so this requires write
     * privilege on {@code _admin}.
     */
    public ConsentType addConsentType(LoggedInInfo loggedinInfo, ConsentType consentType) {
        if (!securityInfoManager.hasPrivilege(loggedinInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        if (consentType.isRetiredProviderFilter()) {
            throw new IllegalArgumentException("Provider-specific consent filters are retired");
        }
        consentTypeDao.persist(consentType);
        LogAction.addLog(loggedinInfo.getLoggedInProviderNo(), "PatientConsentManager.addConsentType",
                consentType.getType(), "consentTypeId=" + consentType.getId());
        return consentType;
    }


    /**
     * Returns a list of all the patient consent types currently active.
     */
    public List<ConsentType> getConsentTypes() {

        List<ConsentType> consentTypeList = null;
        int count = consentTypeDao.getCountAll();
        if (count > 0) {
            consentTypeList = consentTypeDao.findAll(0, count);
        }

        return consentTypeList;
    }

    /**
     * @return the list of consent types that are currently marked as active
     */
    public List<ConsentType> getActiveConsentTypes() {
        return consentTypeDao.findAllActive().stream().filter(type -> !type.isRetiredProviderFilter()).toList();
    }

    /**
     * Returns a consent type by the consent type id.
     * This can be used to determine the consent program for a consent type id.
     */
    public ConsentType getConsentTypeByConsentTypeId(int consentTypeId) {
        return consentTypeDao.find(consentTypeId);
    }

    /**
     * Returns a ConsentType by the consent program type. Used to get the id of a ConsentType
     * by its program name.
     */
    public ConsentType getConsentType(String type) {
        return consentTypeDao.findConsentType(type);
    }

    /**
     * Returns a list of patient consents given by a specified patient for a specific ConsentType ID.
     */
    public Consent getConsentByDemographicAndConsentType(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId) {
        Consent consent = null;
        ConsentType consentType = getConsentTypeByConsentTypeId(consentTypeId);
        if (consentType != null && consentType.isActive()) {
            consent = getConsentByDemographicAndConsentType(loggedinInfo, demographic_no, consentType);
        }
        return consent;
    }

    /**
     * Read access to a patient's consents. A number of zero or below names no patient (the "no
     * patient" sentinel of eForm template previews and the new-patient intake form) and has no
     * consents, so it is checked against the general {@code _demographic} object, as it was before
     * {@link SecurityInfoManager} began refusing non-positive patient numbers. Writes stay
     * patient-scoped: there is no patient to record a consent for.
     */
    private boolean canReadConsents(LoggedInInfo loggedinInfo, int demographic_no) {
        return demographic_no <= 0
                ? securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.READ, null)
                : securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.READ, demographic_no);
    }

    /**
     * Returns a list of patient consents given by a specified patient for a specific ConsentType program.
     * Find the ConsentType object first with getConsentType( String type )
     */
    public Consent getConsentByDemographicAndConsentType(LoggedInInfo loggedinInfo, int demographic_no, ConsentType consentType) {
        if (!canReadConsents(loggedinInfo, demographic_no)) {
            throw new ConsentPermissionException();
        }

        if (consentType == null) {
            return null;
        }

        LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.getConsentByDemographicAndConsentType",
                " Demographic: " + demographic_no + " ConsentTypeId: " + consentType.getId());

        return consentDao.findByDemographicAndConsentTypeId(demographic_no, consentType.getId());
    }

    /**
     * Returns a list of all the consentTypes/programs this patient has consented.
     */
    public List<Consent> getAllConsentsByDemographic(LoggedInInfo loggedinInfo, int demographic_no) {

        if (!canReadConsents(loggedinInfo, demographic_no)) {
            throw new ConsentPermissionException();
        }

        List<Consent> consent = consentDao.findByDemographic(demographic_no);

        LogAction.addLogStrict(loggedinInfo, "PatientConsentManager.getAllConsentsByDemographic", null, null,
                Integer.toString(demographic_no), " Demographic: " + demographic_no);

        return consent;
    }

    /**
     * A boolean determination for if the patient has consented to the given ConsentType/program.
     * A consent is when the consent object exists AND if the patient has not Opted out.
     */
    public boolean hasPatientConsented(int demographic_no, ConsentType consentType) {

        Consent consent = null;
        boolean consented = Boolean.FALSE;

        if (consentType != null && consentType.isActive()) {
            consent = consentDao.findByDemographicAndConsentTypeId(demographic_no, consentType.getId());
        }

        if (consent != null) {
            consented = consent.getPatientConsented();
        }

        return consented;
    }

    /**
     * Get all consents by the type indicated that were edited after the date given.
     * @throws IllegalArgumentException when no consent type was supplied
     */
    public List<Consent> getConsentsByTypeAndEditDate(LoggedInInfo loggedinInfo, ConsentType consentType, Date editedAfter) {
        if (consentType == null) {
            throw new IllegalArgumentException("A consent type is required to query edited consents");
        }
        List<Consent> consentList = consentDao.findLastEditedByConsentTypeId(consentType.getId(), editedAfter);

        LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.getConsentsByTypeAndEditDate",
                " Demographic: " + consentType);

        return consentList;
    }

    /**
     * Update Consent status to "deleted".
     * Just in case someone clicks the "Clear" button in the demographic interface because they changed their mind or
     * entered the Opt-in or Opt-out consent by mistake.
     * It is assumed that a record of this should be kept. So this method will delete the consent and update the edit date.
     * A new entry will be inserted into the table should the user change their mind again.
     */
    @Transactional
    public void deleteConsent(LoggedInInfo loggedinInfo, int demographic_no, int consentTypeId) {
        if (!securityInfoManager.hasPrivilege(loggedinInfo, "_demographic", SecurityInfoManager.READ, demographic_no)) {
            throw new ConsentPermissionException();
        }

        LogAction.addLogSynchronous(loggedinInfo, "PatientConsentManager.deleteConsent()", " Demographic: " + demographic_no);

        Consent consent = getConsentByDemographicAndConsentType(loggedinInfo, demographic_no, consentTypeId);
        if (consent != null && (consent.getConsentType() == null || !consent.getConsentType().isRetiredProviderFilter())) {
            consent.setDeleted(Boolean.TRUE);
            consent.setEditDate(new Date(System.currentTimeMillis()));
            consent.setLastEnteredBy(loggedinInfo.getLoggedInProviderNo());
            consentDao.merge(consent);
            auditChange(loggedinInfo, consent, choice(consent), "cleared");
        }
    }

    public ConsentType getProviderSpecificConsent(LoggedInInfo loggedInInfo) {
        ConsentType conType = consentTypeDao.findConsentTypeForProvider(ConsentType.PROVIDER_CONSENT_FILTER, loggedInInfo.getLoggedInProviderNo());
        return conType;
    }

    public List<Integer> getAllDemographicsWithOptinConsentByType(LoggedInInfo loggedinInfo, ConsentType consentTypeId) {
        return consentDao.findAllDemoIdsConsentedToType(consentTypeId.getId());
    }
}
