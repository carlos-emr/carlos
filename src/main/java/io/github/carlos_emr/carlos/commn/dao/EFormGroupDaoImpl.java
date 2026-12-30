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

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import org.springframework.stereotype.Repository;

@Repository
public class EFormGroupDaoImpl extends AbstractDaoImpl<EFormGroup> implements EFormGroupDao {

    public EFormGroupDaoImpl() {
        super(EFormGroup.class);
    }

    @Override
    // S2077: both table names and predicate variants are fixed literals; the optional patient value is bound.
    @SuppressWarnings("java:S2077")
    public List<GroupCount> findActiveGroupCounts(Integer demographicNo) {
        String table = demographicNo == null ? "eform" : "eform_data";
        // A zero ID keeps an empty group visible. Older groups can have several such markers.
        String sql = "SELECT g.group_name, count(nullif(g.fid, 0)) FROM eform_groups g LEFT JOIN " + table
                + " f ON f.fid=g.fid WHERE (f.status=1"
                + (demographicNo == null ? "" : " AND f.demographic_no=?1")
                + ") OR g.fid=0 GROUP BY g.group_name";
        Query query = entityManager.createNativeQuery(sql, Object[].class);
        if (demographicNo != null) query.setParameter(1, demographicNo);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(row -> new GroupCount((String) row[0], ((Number) row[1]).longValue())).toList();
    }

    @Override
    public boolean containsActiveForm(String name, Integer formId) {
        return !entityManager.createQuery("SELECT g.id FROM EFormGroup g, EForm f WHERE g.formId=f.id"
                        + " AND f.current=true AND g.formId=:id AND g.groupName=:name")
                .setParameter("id", formId).setParameter("name", name).setMaxResults(1).getResultList().isEmpty();
    }

    /** A group marker has no matching EForm. Use the same name comparison as the database listing. */
    private boolean hasGroupMarker(String name) {
        return !entityManager.createQuery("SELECT g.id FROM EFormGroup g WHERE g.formId=0 AND g.groupName=:name",
                        Integer.class)
                .setParameter("name", name).setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    public void addActiveFormIfMissing(String name, Integer formId) {
        boolean present = Integer.valueOf(0).equals(formId) ? hasGroupMarker(name) : containsActiveForm(name, formId);
        if (present) return;
        EFormGroup group = new EFormGroup();
        group.setFormId(formId);
        group.setGroupName(name);
        persist(group);
    }

    /**
     * Deletes groups with the specified name and, optionally, form ID.
     *
     * @param groupName Name of the group to delete
     * @param formId    ID of the form for the group to be deleted. In case this
     *                  value is set to null, only the group name is used for
     *                  deletion selection
     * @return Returns the number of the deleted groups
     */
    @Override
    public int deleteByNameAndFormId(String groupName, Integer formId) {
        StringBuilder buf = new StringBuilder(
                "DELETE FROM " + modelClass.getSimpleName() + " g WHERE g.groupName = ?1");
        if (formId != null)
            buf.append(" AND g.formId = ?2");

        Query query = entityManager.createQuery(buf.toString());
        query.setParameter(1, groupName);
        if (formId != null)
            query.setParameter(2, formId);

        return query.executeUpdate();
    }

    @Override
    public int deleteByName(String groupName) {
        return deleteByNameAndFormId(groupName, null);
    }

    @Override
    public List<EFormGroup> getByGroupName(String groupName) {
        String sql = "select eg from EFormGroup eg where eg.groupName=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, groupName);

        @SuppressWarnings("unchecked")
        List<EFormGroup> results = query.getResultList();

        return results;
    }

    @Override
    public List<String> getGroupNames() {
        String sql = "select distinct eg.groupName from EFormGroup eg";
        Query query = entityManager.createQuery(sql);

        @SuppressWarnings("unchecked")
        List<String> results = query.getResultList();

        return results;
    }

}
