/**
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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;

@Service
public class MeasurementManagerImpl implements MeasurementManager {
    @Autowired
    private MeasurementDao measurementDao;

    @Autowired
    private MeasurementsDeletedDao measurementsDeletedDao;

    @Autowired
    private MeasurementsExtDao measurementsExtDao;

    @Autowired
    private MeasurementMapDao measurementMapDao;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private PatientConsentManager patientConsentManager;

    @Override
    @org.springframework.transaction.annotation.Transactional(
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<Measurement> getCreatedAfterDateForSync(LoggedInInfo caller, Date after, int limit,
            java.util.function.Function<List<Measurement>, List<Measurement>> visible) {
        List<Measurement> results = AppointmentUpdatePages.soapFeed(after, false, limit,
                (position, batch) -> measurementDao.findByCreateDateAndId(new Date(position.millis()), position.id(), batch),
                visible, Measurement::getCreateDate, Measurement::getId);
        LogAction.addLogSynchronous(caller, "MeasurementManager.getCreatedAfterDate",
                "updatedAfterThisDateExclusive=" + after);
        return results;
    }

    @Override
    public List<Measurement> getCreatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive,
                                                 int itemsToReturn) {
        List<Measurement> results = measurementDao.findByCreateDate(updatedAfterThisDateExclusive, itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getCreatedAfterDate",
                "updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive);

        return (results);
    }

    @Override
    public Measurement getMeasurement(LoggedInInfo loggedInInfo, Integer id) {
        Measurement result = measurementDao.find(id);

        // --- log action ---
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurement", "id=" + id);
        }

        return (result);
    }

    @Override
    public List<Measurement> getMeasurementByType(LoggedInInfo loggedInInfo, Integer id, List<String> types) {
        List<Measurement> results = measurementDao.findByType(id, types);
        if (results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByType", "id=" + id);
        }
        return results;
    }

    @Override
    public List<Measurement> getMeasurementByDemographicIdAfter(LoggedInInfo loggedInInfo, Integer demographicId,
                                                                Date updateAfter) {
        List<Measurement> results = new ArrayList<Measurement>();
        ConsentType consentType = patientConsentManager.getProviderSpecificConsent(loggedInInfo);
        if (patientConsentManager.hasPatientConsented(demographicId, consentType)) {
            results = measurementDao.findByDemographicLastUpdateAfterDate(demographicId, updateAfter);
            if (results.size() > 0) {
                LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByDemographicIdAfter",
                        "demographicId=" + demographicId + " updateAfter=" + updateAfter);
            }
        }
        return results;
    }

    @Override
    public List<Measurement> getLatestMeasurementsByDemographicIdObservedAfter(LoggedInInfo loggedInInfo, Integer demographicId, Date observedDate) {
        //If the consent type does not exist in the table assume this consent type is not being managed by the clinic, otherwise ensure patient has consented
        boolean hasConsent = patientConsentManager.hasProviderSpecificConsent(loggedInInfo) || patientConsentManager.getConsentType(ConsentType.PROVIDER_CONSENT_FILTER) == null;
        if (!hasConsent) {
            return Collections.emptyList();
        }

        List<Measurement> results = measurementDao.findLatestByDemographicObservedAfterDate(demographicId, observedDate);
        if (results.size() > 0) {
            LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementByDemographicIdAfter", "demographicId=" + demographicId + " updateAfter=" + observedDate);
        }
        return results;
    }

    @Override
    public List<MeasurementMap> getMeasurementMaps() {
        // should be safe to get all as they're a defined set of loinic codes or human
        // entered entries
        List<MeasurementMap> results = measurementMapDao.getAllMaps();

        // not logging the read, this is not medicalData

        return (results);
    }

    @Override
    @Transactional
    public Measurement addMeasurement(LoggedInInfo loggedInInfo, Measurement measurement) {
        measurementDao.persist(measurement);
        // Filed under the patient, so the write appears in that patient's access audit. The
        // release/2026.08 overload takes the patient as text; a null id leaves the column empty.
        LogAction.addLogStrict(loggedInInfo, "MeasurementManager.addMeasurement", "measurement",
                String.valueOf(measurement.getId()), Objects.toString(measurement.getDemographicId(), null),
                "id=" + measurement.getId());
        return (measurement);
    }

    @Override
    @Transactional
    public Measurement addMeasurementUnlessStored(LoggedInInfo loggedInInfo, Measurement measurement) {
        // The patient row is the lock: two identical requests serialize here, and the second finds the
        // first one's reading below instead of inserting its own. No unique key is needed, so readings
        // the encounter form or an import stored twice in the past are left as they are.
        if (demographicDao.findForUpdate(measurement.getDemographicId()) == null) {
            throw new IllegalArgumentException("The measurement's patient does not exist");
        }
        MeasurementDaoImpl.SearchCriteria criteria = new MeasurementDaoImpl.SearchCriteria();
        criteria.setDemographicNo(measurement.getDemographicId());
        criteria.setType(measurement.getType());
        criteria.setDataField(measurement.getDataField());
        criteria.setMeasuringInstrc(measurement.getMeasuringInstruction());
        criteria.setComments(measurement.getComments());
        criteria.setDateObserved(measurement.getDateObserved());
        ReadingText submitted = new ReadingText(measurement);
        List<Measurement> stored = measurementDao.find(criteria);
        if (stored != null) {
            for (Measurement existing : stored) {
                if (submitted.equals(new ReadingText(existing))) {
                    LogAction.addLogStrict(loggedInInfo, LogConst.READ, "measurement", String.valueOf(existing.getId()),
                            String.valueOf(measurement.getDemographicId()), null);
                    return existing;
                }
            }
        }
        // A correction locks the same patient and moves the original out of the active table.
        // Prefer an active match, but never recreate an archived reading on a delayed retry.
        for (MeasurementsDeleted archived : measurementDao.findArchivedForRetry(measurement)) {
            if (submitted.equals(new ReadingText(archived))) {
                throw new ArchivedReadingConflict();
            }
        }
        return addMeasurement(loggedInInfo, measurement);
    }

    @Override
    @Transactional
    public Measurement correctMeasurement(LoggedInInfo caller, int patient, int id,
                                           UnaryOperator<Measurement> prepare) {
        if (demographicDao.findForUpdate(patient) == null) return null;
        Measurement original = measurementDao.findForCorrection(patient, id);
        if (measurementDao.isArchived(patient, id)) throw new CorrectionConflict();
        if (original == null) return null;
        // The native archive has no place for lab provenance or other extension fields.
        if (!measurementsExtDao.getMeasurementsExtByMeasurementId(id).isEmpty()) throw new CorrectionConflict();
        MeasurementsDeleted archive = new MeasurementsDeleted(original);
        Measurement replacement = prepare.apply(original);
        if (replacement.getId() != null || !Objects.equals(archive.getType(), replacement.getType())
                || !Objects.equals(patient, replacement.getDemographicId())
                || !Objects.equals(caller.getLoggedInProviderNo(), replacement.getProviderNo())) {
            throw new IllegalArgumentException("Invalid measurement replacement");
        }
        replacement.setAppointmentNo(original.getAppointmentNo());
        measurementsDeletedDao.persist(archive);
        measurementDao.remove(original);
        // A correction has its own identity, even when the same value occurs in another reading.
        measurementDao.persist(replacement);
        LogAction.addLogStrict(caller, "MeasurementManager.correctMeasurement", "measurement",
                String.valueOf(replacement.getId()), String.valueOf(patient),
                "originalId=" + id + ", replacementId=" + replacement.getId());
        return replacement;
    }

    /**
     * Exact comparison on the reading's text columns so case-insensitive or pad-space database
     * collations (such as MariaDB {@code utf8mb4_general_ci}) do not treat readings differing
     * only in case or trailing whitespace as retries of one another.
     */
    private record ReadingText(String provider, String type, String data, String instruction, String comments) {
        ReadingText(Measurement row) {
            this(row.getProviderNo(), row.getType(), row.getDataField(), row.getMeasuringInstruction(), row.getComments());
        }

        ReadingText(MeasurementsDeleted row) {
            this(row.getProviderNo(), row.getType(), row.getDataField(), row.getMeasuringInstruction(), row.getComments());
        }
    }

    /**
     * ProgramId is not available in oscar right now but the method signature is
     * correct for when it is available.
     */
    @Override
    public List<Measurement> getMeasurementsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo,
                                                                             Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive,
                                                                             int itemsToReturn) {
        List<Measurement> results = measurementDao.findByProviderDemographicLastUpdateDate(providerNo, demographicId,
                updatedAfterThisDateExclusive.getTime(), itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "MeasurementManager.getMeasurementsByProgramProviderDemographicDate",
                "programId=" + programId + ", providerNo=" + providerNo + ", demographicId=" + demographicId
                        + ", updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive.getTime());

        return (results);
    }

    @Override
    public String getDShtml(String groupName) {

        String groupId = null;
        String propKey = null;

        groupId = findGroupId(groupName);
        propKey = "mgroup.ds.html." + groupId;

        String dsHTML = null;

        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property p = propertyDao.checkByName(propKey);

        if (p != null) {
            dsHTML = p.getValue();
            return MeasurementFlowSheet.getDSHTMLStream(dsHTML);
        }

        return "";
    }

    @Override
    public boolean isProperty(String prop) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property props = propertyDao.checkByName(prop);
        if (props != null) {
            return true;
        }
        return false;
    }

    @Override
    public String findGroupId(String groupName) {
        String id = null;
        MeasurementGroupStyleDao measurementGroupStyleDao = (MeasurementGroupStyleDao) SpringUtils
                .getBean(MeasurementGroupStyleDao.class);
        List<MeasurementGroupStyle> results = measurementGroupStyleDao.findByGroupName(groupName);

        if (results.size() > 0) {
            for (MeasurementGroupStyle result : results) {
                id = result.getId().toString();
            }
        }

        return id;
    }

    @Override
    public void addMeasurementGroupDS(String groupName, String dsHTML) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        String id = findGroupId(groupName);
        boolean propertyExists = isProperty("mgroup.ds.html." + id);
        if (propertyExists) {
            Property p = propertyDao.checkByName("mgroup.ds.html." + id);
            p.setValue(dsHTML);
            propertyDao.merge(p);
        } else {
            Property x = new Property();
            x.setName("mgroup.ds.html." + id);
            x.setValue(dsHTML);
            propertyDao.persist(x);
        }
    }

    @Override
    public void removeMeasurementGroupDS(String propKey) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        // Every row of the key goes: property.name is not unique, and two overlapping first saves of a group's
        // decision support can leave two rows. Removing only the row checkByName reads left the other behind, so
        // the group still showed decision support after Remove (#6738). A remove that overlaps another finds
        // nothing left to delete.
        propertyDao.removeByName(propKey);
    }

}
