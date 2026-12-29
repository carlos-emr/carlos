/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.LockModeType;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import jakarta.persistence.Query;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormDocs;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.TimeOfDay;
import org.springframework.stereotype.Repository;

@Repository
public class EFormDataDaoImpl extends AbstractDaoImpl<EFormData> implements EFormDataDao {

    @Override
    // S2077: requireSort accepts five fixed order clauses; patient/group/status are bound and the optional predicate is literal.
    @SuppressWarnings("java:S2077")
    public List<EFormListingRow> findLegacyPatientFormsInGroup(Boolean current, int demographicNo, String group, String sort) {
        String order = EFormListingRow.requireSort(sort);
        Query query = entityManager.createNativeQuery("SELECT f.fdid, f.fid, f.form_name, f.subject, NULL,"
                + " CAST(f.form_date AS CHAR), CAST(f.form_time AS CHAR), f.roleType FROM eform_data f, eform_groups g"
                + " WHERE f.fid=g.fid AND f.patient_independent=0 AND f.demographic_no=?1 AND g.group_name=?2"
                + (current == null ? "" : " AND f.status=?3") + " ORDER BY " + order, Object[].class)
                .setParameter(1, demographicNo).setParameter(2, group);
        if (current != null) query.setParameter(3, current ? 1 : 0);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(EFormListingRow::from).toList();
    }
    
    private static final Logger logger = MiscUtils.getLogger();

    public EFormDataDaoImpl() {
        super(EFormData.class);
    }


    @Override
    public List<EFormData> findByDemographicId(Integer demographicId) {
        Query query = entityManager
                .createQuery("select x from " + modelClass.getSimpleName() + " x where x.demographicId=?1");
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return (results);
    }

    @Override
    public List<EFormData> findByDemographicIdSinceLastDate(Integer demographicId, Date lastDate) {
        Calendar cal1 = Calendar.getInstance();
        cal1.setTime(lastDate);

        Query query = entityManager.createQuery("select x from " + modelClass.getSimpleName()
                + " x where x.demographicId=?1 and x.formDate > ?2 or (x.formDate= ?3 and x.formTime >= ?4)");
        query.setParameter(1, demographicId);
        query.setParameter(2, lastDate);
        query.setParameter(3, lastDate);
        query.setParameter(4, TimeOfDay.of(lastDate));

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return (results);
    }

    // for integrator
    @Override
    public List<Integer> findDemographicIdSinceLastDate(Date lastDate) {
        Calendar cal1 = Calendar.getInstance();
        cal1.setTime(lastDate);

        Query query = entityManager.createQuery("select x.demographicId from " + modelClass.getSimpleName()
                + " x where x.formDate > ?1 or (x.formDate= ?2 and x.formTime >= ?3)");
        query.setParameter(1, lastDate);
        query.setParameter(2, lastDate);
        query.setParameter(3, TimeOfDay.of(lastDate));

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    @Override
    public EFormData findByFormDataId(Integer formDataId) {
        Query query = entityManager.createQuery("select x from " + modelClass.getSimpleName() + " x where x.id=?1");
        query.setParameter(1, formDataId);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current) {
        return findByDemographicIdCurrent(demographicId, current, 0, EFormDataDao.MAX_LIST_RETURN_SIZE);
    }

    /**
     * @param demographicId can not be null
     * @param current       can be null for both
     * @return list of EFormData
     */
    @Override
    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current, int startIndex,
                                                      int numToReturn) {
        return findByDemographicIdCurrent(demographicId, current, startIndex, numToReturn, null);
    }

    @Override
    public List<EFormData> findByDemographicIdCurrentAttachedToConsult(String consultationId) {
        String sql = "SELECT * FROM eform_data e JOIN consultdocs cd ON e.fdid = cd.document_no WHERE e.patient_independent = false AND cd.requestId = ?1 "
                + "AND cd.docType = 'E' AND cd.deleted IS NULL " +
                "ORDER BY e.form_date DESC, e.form_time DESC";
        Query query = entityManager.createNativeQuery(sql, modelClass);
        query.setParameter(1, consultationId);

        return query.getResultList();
    }

    @Override
    public List<EFormData> findByDemographicIdCurrentAttachedToEForm(String fdid) {
        if (StringUtils.isEmpty(fdid)) {
            return new ArrayList<EFormData>();
        }

        String sql = "SELECT * FROM eform_data e where e.patient_independent = false " +
                "AND e.fdid IN (SELECT cd.document_no FROM EFormDocs cd WHERE cd.fdid = ?1 " +
                "AND cd.docType = 'E' AND cd.deleted IS NULL) " +
                "ORDER BY e.form_date DESC, e.form_time DESC";
        Query query = entityManager.createNativeQuery(sql, modelClass);
        query.setParameter(1, fdid);

        return query.getResultList();
    }

    @Override
    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current, int startIndex,
                                                      int numToReturn, String sortBy) {
        StringBuilder sb = new StringBuilder();
        sb.append("select x from ");
        sb.append(modelClass.getSimpleName());
        sb.append(" x where x.demographicId=?1 and x.patientIndependent=false");

        if (current != null) {
            sb.append(" and x.current=?2");
        }

        sb.append(" order by ");

        if (sortBy != null) {
            if (SORT_NAME.equals(sortBy))
                sb.append(" x.formName");
            else if (SORT_SUBJECT.equals(sortBy))
                sb.append(" x.subject");
            else
                sb.append(" x.formDate DESC, x.formTime DESC");
        }

        if (sortBy == null) {
            sb.append(" x.formDate DESC, x.formTime DESC");
        }

        String sqlCommand = sb.toString();

        logger.debug("SqlCommand=" + sqlCommand);
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);
        query.setFirstResult(startIndex);
        query.setMaxResults(numToReturn);

        if (current != null) {
            query.setParameter(2, current);
        }

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return (results);
    }

    /**
     * @param demographicId can not be null
     * @param current       can be null for both
     * @return list of maps
     */
    @Override
    public List<Map<String, Object>> findByDemographicIdCurrentNoData(Integer demographicId, Boolean current) {
        StringBuilder sb = new StringBuilder();
        sb.append(
                "select new map(x.id as id, x.formId as formId, x.formName as formName, x.subject as subject, x.demographicId as demographicId, x.current as current, x.formDate as formDate, x.formTime as formTime, x.providerNo as providerNo, x.patientIndependent as patientIndependent, x.roleType as roleType) from ");
        sb.append(modelClass.getSimpleName());
        sb.append(" x where x.demographicId=?1");
        sb.append(" and x.patientIndependent=false");

        if (current != null) {
            sb.append(" and x.current=?2");
        }

        String sqlCommand = sb.toString();
        logger.debug("SqlCommand=" + sqlCommand);

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        if (current != null) {
            query.setParameter(2, current);
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> results = query.getResultList();

        return (results);
    }

    @Override
    public List<EFormData> findPatientIndependent(Boolean current) {
        StringBuilder sb = new StringBuilder();
        sb.append("select x from ");
        sb.append(modelClass.getSimpleName());
        sb.append(" x where x.patientIndependent=true");

        if (current != null) {
            sb.append(" and x.current=?1");
        }

        String sqlCommand = sb.toString();
        logger.debug("SqlCommand=" + sqlCommand);

        Query query = entityManager.createQuery(sqlCommand);

        if (current != null) {
            query.setParameter(1, current);
        }

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return results;
    }

    @Override
    public List<EFormData> findByFormId(Integer formId) {

        Query query = entityManager.createQuery(
                "select x from " + modelClass.getSimpleName() + " x where x.formId = ?1 and x.current = true");
        query.setParameter(1, formId);

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return results;
    }

    @Override
    public List<Integer> findDemographicNosByFormId(Integer formId) {

        Query query = entityManager.createQuery("select x.demographicId from " + modelClass.getSimpleName()
                + " x where x.formId = ?1 and x.current = true");
        query.setParameter(1, formId);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return results;
    }

    @Override
    public List<Integer> findAllFdidByFormId(Integer formId) {

        Query query = entityManager
                .createQuery("select distinct x.id from " + modelClass.getSimpleName() + " x where x.formId = ?1");
        query.setParameter(1, formId);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return results;
    }

    // for EFormReportTool: only current instances; one deleted from the chart (status 0) is left out.
    @Override
    public List<Object[]> findMetaFieldsByFormId(Integer formId) {

        Query query = entityManager
                .createQuery("select distinct x.id, x.demographicId,x.formDate, x.formTime, x.providerNo  from "
                        + modelClass.getSimpleName() + " x where x.formId = ?1 and x.current = true");
        query.setParameter(1, formId);

        @SuppressWarnings("unchecked")
        List<Object[]> results = query.getResultList();

        return results;
    }

    @Override
    public List<Integer> findAllCurrentFdidByFormId(Integer formId) {

        Query query = entityManager.createQuery(
                "select distinct x.id from " + modelClass.getSimpleName() + " x where x.formId = ?1 and x.current = true");
        query.setParameter(1, formId);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return results;
    }

    @Override
    public List<EFormData> findByFormIdProviderNo(List<String> providerNo, Integer formId) {

        Query query = entityManager.createQuery("select x from " + modelClass.getSimpleName()
                + " x where x.formId = ?1 and x.providerNo in (?2) and x.current = true");
        // query.setParameter(1,fid);
        query.setParameter(1, formId);
        query.setParameter(2, providerNo);

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return results;
    }

    /**
     * Retrieves active form data for a specified demographic record and form name.
     *
     * @param demographicNo Demographic number to find the form data for
     * @param formName      Form name to find the data for
     * @return List of matching form data ordered by creation date and time
     */
    public List<EFormData> findByDemographicIdAndFormName(Integer demographicNo, String formName) {
        String queryString = "FROM EFormData e WHERE e.demographicId = ?1 AND e.formName LIKE ?2 and e.current = true ORDER BY e.formDate, e.formTime DESC";
        Query query = entityManager.createQuery(queryString);
        query.setParameter(1, demographicNo);
        query.setParameter(2, formName);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    @Override
    /**
     * Retrieves a list of EFormData by demographic ID and form ID.
     */
    /**
     * Retrieves a list of EFormData based on the specified demographic ID and form ID.
     */
    public List<EFormData> findByDemographicIdAndFormId(Integer demographicNo, Integer fid) {
        String queryString = "FROM EFormData e WHERE e.demographicId = ?1 AND e.formId = ?2 and e.current = true ORDER BY e.formDate DESC, e.formTime DESC";
        Query query = entityManager.createQuery(queryString);
        query.setParameter(1, demographicNo);
        query.setParameter(2, fid);
        return query.getResultList();
    }

    @Override
    public List<EFormData> findByFidsAndDates(TreeSet<Integer> fids, Date dateStart, Date dateEnd) {
        if (fids == null || fids.isEmpty())
            return null;

        Query query = entityManager.createQuery("select x from " + modelClass.getSimpleName()
                + " x where x.current=true and x.formId in (?1) and x.formDate>=?2 and x.formDate<?3");
        query.setParameter(1, fids);
        query.setParameter(2, dateStart);
        query.setParameter(3, dateEnd);

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return (results);
    }

    /** {@inheritDoc} */
    @Override
    public List<Integer> findFieldNoteIdsForResident(TreeSet<Integer> fids, Date dateStart, Date dateEnd, String residentId) {
        if (fids == null || fids.isEmpty() || residentId == null || residentId.isBlank()) {
            return java.util.Collections.emptyList();
        }
        // Keep the database predicates to limit candidate rows, then enforce the
        // original String.equals semantics independently of the database collation
        // (which may ignore case, accents or trailing spaces). Only scalar resident
        // fields are fetched here; another resident's note contents are never loaded.
        return entityManager.createQuery("select x.id, v.varName, v.varValue from EFormData x "
                        + "join EFormValue v on v.formDataId=x.id "
                        + "where x.current=true and x.formId in :fids and x.formDate>=:start and x.formDate<:end "
                        + "and v.varName='residentId' and v.varValue=:resident", Object[].class)
                .setParameter("fids", fids)
                .setParameter("start", dateStart)
                .setParameter("end", dateEnd)
                .setParameter("resident", residentId)
                .getResultList().stream()
                .filter(row -> "residentId".equals(row[1]) && residentId.equals(row[2]))
                .map(row -> (Integer) row[0])
                .distinct()
                .toList();
    }

    @Override
    public List<EFormData> findByFdids(List<Integer> ids) {
        if (ids.size() == 0)
            return new ArrayList<EFormData>();

        Query query = entityManager
                .createQuery("select x from " + modelClass.getSimpleName() + " x where x.id in (?1)");
        query.setParameter(1, ids);

        @SuppressWarnings("unchecked")
        List<EFormData> results = query.getResultList();

        return results;
    }

    @Override
    public boolean isLatestShowLatestFormOnlyPatientForm(Integer fdid) {
        EFormData candidate = find(fdid);
        if (candidate == null || !candidate.isCurrent() || !candidate.isShowLatestFormOnly()) {
            return false;
        }
        return getFormsSameFidSamePatient(fdid).stream()
                .noneMatch(other -> CHART_ORDER.compare(other, candidate) > 0);
    }

    @Override
    public java.util.Set<Integer> findLatestShowLatestFormOnlyIds(Integer demographicId) {
        if (demographicId == null) {
            return java.util.Collections.emptySet();
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createQuery(
                        "select e.id, e.formId, e.formDate, e.formTime, e.showLatestFormOnly"
                                + " from EFormData e where e.demographicId = :demoId and e.patientIndependent = false"
                                + " and e.current = true")
                .setParameter("demoId", demographicId)
                .getResultList();
        java.util.Map<Integer, EFormData> latestByFormId = new java.util.HashMap<>();
        for (Object[] row : rows) {
            Integer id = (Integer) row[0];
            Integer formId = (Integer) row[1];
            Date formDate = (Date) row[2];
            Date formTime = (Date) row[3];
            boolean showLatestOnly = Boolean.TRUE.equals(row[4]);
            EFormData stub = new EFormData();
            stub.setId(id);
            stub.setFormId(formId);
            stub.setFormDate(formDate);
            stub.setFormTime(formTime);
            stub.setShowLatestFormOnly(showLatestOnly);
            EFormData currentLatest = latestByFormId.get(formId);
            if (currentLatest == null || CHART_ORDER.compare(stub, currentLatest) > 0) {
                latestByFormId.put(formId, stub);
            }
        }
        java.util.Set<Integer> winningIds = new java.util.HashSet<>(latestByFormId.size() * 2);
        for (EFormData winner : latestByFormId.values()) {
            if (winner.isShowLatestFormOnly()) {
                winningIds.add(winner.getId());
            }
        }
        return winningIds;
    }

    @Override
    public List<EFormData> getFormsSameFidSamePatient(Integer fdid) {
        EFormData eformData = this.find(fdid);
        if (eformData == null)
            return new ArrayList<EFormData>(); // empty list

        List<EFormData> efmDataList = this.findByDemographicIdCurrent(eformData.getDemographicId(), true);

        for (int i = 0; i < efmDataList.size(); i++) {
            if (!eformData.getFormId().equals(efmDataList.get(i).getFormId())) {
                efmDataList.remove(i);
                i--;
            }
        }
        return efmDataList;
    }

    // for integrator
    @Override
    public List<Integer> findemographicIdSinceLastDate(Date lastDate) {
        Calendar cal1 = Calendar.getInstance();
        cal1.setTime(lastDate);

        Query query = entityManager.createQuery("select x.demographicId from " + modelClass.getSimpleName()
                + " x where x.formDate > ?1 or (x.formDate= ?2 and x.formTime >= ?3)");
        query.setParameter(1, lastDate);
        query.setParameter(2, lastDate);
        query.setParameter(3, TimeOfDay.of(lastDate));

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();

        return (results);
    }

    @Override
    public List<EFormData> findInGroups(Boolean status, int demographicNo, String groupName, String sortBy, int offset,
                                        int numToReturn, List<String> eformPerms) {
        StringBuilder sb = new StringBuilder(
                "SELECT e FROM EFormData e, EFormGroup g WHERE e.demographicId = ?1 AND e.patientIndependent = false AND e.formId = g.formId AND g.groupName = ?2");

        if (status != null) {
            sb.append(" AND e.current = ?3");
        }
        
        // get list of _eform.???? permissions the caller has
        if (eformPerms != null && eformPerms.size() > 0) {
            sb.append(" AND (e.roleType in (?4) OR e.roleType IS NULL OR e.roleType = '' OR e.roleType = 'null')");
        }

        sb.append(" ORDER BY ");

        if (sortBy != null) {
            if (SORT_NAME.equals(sortBy))
                sb.append(" e.formName");
            else if (SORT_SUBJECT.equals(sortBy))
                sb.append(" e.subject");
            else
                sb.append(" e.formDate DESC, e.formTime DESC");
        } else {
            sb.append(" e.formDate DESC, e.formTime DESC");
        }

        Query query = entityManager.createQuery(sb.toString());
        query.setParameter(1, demographicNo);
        query.setParameter(2, groupName);
        if (status != null) {
            query.setParameter(3, status);
        }
        if (eformPerms != null && eformPerms.size() > 0) {
            query.setParameter(4, eformPerms);
        }
        query.setFirstResult(offset);
        this.setLimit(query, numToReturn);

        return query.getResultList();
    }

    @Override
    public Integer getLatestFdid(Integer fid, Integer demographicNo) {
        Query query = entityManager.createQuery("select max(x.id) from " + modelClass.getSimpleName()
                + " x where x.current=true and x.formId = ?1 and x.demographicId = ?2");
        query.setParameter(1, fid);
        query.setParameter(2, demographicNo);

        List<Integer> results = query.getResultList();
        if (results.size() == 1) {
            if (results.get(0) != null) {
                return (results.get(0).intValue());
            }
            return null;
        } else if (results.size() == 0)
            return (null);

        return null;
    }

    /**
     * Returns demographic numbers for completions of the given eform that are missing
     * the specified variable name in their eform_values rows.
     *
     * @param fid     the eform id
     * @param varName the eform variable name to check for
     * @return list of demographic numbers whose completions of {@code fid} are missing
     *         a value for {@code varName}
     */
    @Override
    public List<Integer> getDemographicNosMissingVarName(int fid, String varName) {

        Query query = entityManager.createNativeQuery(
                "select distinct d.demographic_no from eform e,eform_data d,eform_values v where e.fid = ?1 and e.fid = d.fid and d.fdid = v.fdid and d.fdid not in (select distinct d.fdid from eform e,eform_data d,eform_values v where e.fid = d.fid and d.fdid = v.fdid and e.fid=?2 and v.var_name=?3)");
        query.setParameter(1, fid);
        query.setParameter(2, fid);
        query.setParameter(3, varName);

        List<Integer> results = query.getResultList();

        return results;
    }

    @Override
    public List<String> getProvidersForEforms(Collection<Integer> fdidList) {

        Query query = entityManager.createQuery(
                "select distinct x.providerNo from " + modelClass.getSimpleName() + " x where x.id in (?1)");
        query.setParameter(1, fdidList);
        
        List<String> results = query.getResultList();

        return results;
    }

    @Override
    public Date getLatestFormDateAndTimeForEforms(Collection<Integer> fdidList) {

        Query query = entityManager.createQuery("select distinct x.formDate,x.formTime from "
                + modelClass.getSimpleName() + " x where x.id in (?1) order by x.formDate DESC, x.formTime DESC");
        query.setParameter(1, fdidList);

        List<Object[]> results = query.getResultList();

        if (!results.isEmpty()) {
            Date date = (Date) results.get(0)[0];
            Date time = (Date) results.get(0)[1];

            Calendar cal = Calendar.getInstance();
            cal.setTime(time);
            int timeComponentInMillis = ((cal.get(Calendar.HOUR_OF_DAY) * 60 * 60) + (cal.get(Calendar.MINUTE) * 60)
                    + cal.get(Calendar.SECOND)) * 1000;

            // date.setTime(date.getTime()+timeComponentInMillis);

            // cal.setTime(date);
            // cal.add(Calendar.MILLISECOND, timeComponentInMillis);

            Date d = new Date(date.getTime() + timeComponentInMillis);
            return d;
        }
        return null;
    }

    @Override
    public List<Integer> findFdidsForDemographic(Integer demographicNo, Collection<Integer> fdids) {
        if (demographicNo == null || fdids == null || fdids.isEmpty()) {
            return Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "select distinct x.id from EFormData x where x.demographicId = :demographicNo and x.id in (:fdids)");
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("fdids", fdids);

        @SuppressWarnings("unchecked")
        List<Integer> owned = query.getResultList();
        return owned;
    }

    @Override
    public void lockPatientForSave(int demographicNo) {
        entityManager.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no = ?1 FOR UPDATE",
                Integer.class).setParameter(1, demographicNo).getResultList();
    }

    @Override
    public void lockPatientForRevision(int fdid) {
        entityManager.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no = "
                + "(SELECT demographic_no FROM eform_data WHERE fdid = ?1) FOR UPDATE", Integer.class)
                .setParameter(1, fdid).getResultList();
    }

    @Override
    public Integer latestCurrentIdForUpdate(int demographicNo, int fid) {
        // A locking read also sees the preceding browser commit under MariaDB REPEATABLE READ.
        return (Integer) entityManager.createNativeQuery("SELECT fdid FROM eform_data WHERE demographic_no = ?1 "
                + "AND fid = ?2 AND status = 1 ORDER BY form_date DESC, form_time DESC, fdid DESC LIMIT 1 FOR UPDATE",
                Integer.class).setParameter(1, demographicNo).setParameter(2, fid).getSingleResultOrNull();
    }

    @Override
    public EFormData lockForAttachmentSync(Integer id) {
        EFormData row = entityManager.find(EFormData.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (row != null) {
            // An attachment preflight can already have this id in the persistence context.
            // Upgrading its lock alone would leave the old status and owner cached.
            entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE);
        }
        return row;
    }

    @Override
    public boolean retireCurrent(int fdid) {
        // A browser can post from a list rendered before PUT committed. Never merge
        // that stale instance over the successor recorded by the revision.
        return entityManager.createQuery("update EFormData x set x.current = false "
                        + "where x.id = :fdid and x.current = true and x.replacedByFdid is null")
                .setParameter("fdid", fdid).executeUpdate() == 1;
    }

    @Override
    public boolean restoreDeleted(int fdid) {
        // Match PUT's lock order. It deliberately leaves attachments on retired owners alone.
        lockPatientForRevision(fdid);
        EFormData form = lockForAttachmentSync(fdid);
        if (form == null || form.getReplacedByFdid() != null) return false;
        if (form.isCurrent()) return true;

        List<EFormDocs> links = entityManager.createQuery("select x from EFormDocs x where x.fdid = :owner "
                        + "and x.docType = :type and x.deleted is null order by x.id", EFormDocs.class)
                .setParameter("owner", fdid).setParameter("type", EFormDocs.DOCTYPE_EFORM)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        Map<EFormDocs, Integer> replacements = new LinkedHashMap<>();
        for (EFormDocs link : links) {
            Integer target = resolveAttachment(form, link.getDocumentNo());
            if (target == null) return false;
            replacements.put(link, target);
        }
        // Never move a subset of links when another chain could not be resolved.
        replacements.forEach(EFormDocs::setDocumentNo);
        form.setCurrent(true);
        return true;
    }

    private Integer resolveAttachment(EFormData owner, int targetId) {
        var visited = new HashSet<Integer>();
        visited.add(owner.getId());
        while (visited.add(targetId)) {
            EFormData target = lockForAttachmentSync(targetId);
            if (target == null || owner.getDemographicId() == null
                    || !owner.getDemographicId().equals(target.getDemographicId())) return null;
            Integer next = target.getReplacedByFdid();
            // A simple deletion is reversible independently of the owner. Preserve that
            // link, but never reconnect a retired predecessor in place of a revision.
            if (next == null) return targetId;
            targetId = next;
        }
        return null;
    }

}
