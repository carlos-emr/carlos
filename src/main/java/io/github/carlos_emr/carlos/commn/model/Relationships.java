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


package io.github.carlos_emr.carlos.commn.model;

import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.converter.LegacyCharZeroOneBooleanConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "relationships")
public class Relationships extends AbstractModel<Integer> {
    /** Stored marker for a relationship created without a reciprocal row. */
    public static final String UNPAIRED_TOKEN = "unpaired";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "facility_id")
    private Integer facilityId;

    @Column(name = "demographic_no")
    private int demographicNo;

    @Column(name = "relation_demographic_no")
    private int relationDemographicNo;

    private String relation;

    @Column(name = "creation_date")
    @Temporal(TemporalType.TIMESTAMP)
    private Date creationDate;

    @Column(name = "sub_decision_maker")
    private String subDecisionMaker;

    @Column(name = "emergency_contact")
    private String emergencyContact;

    private String notes;

    @Column(name = "deleted", length = 1)
    @Convert(converter = LegacyCharZeroOneBooleanConverter.class)
    private Boolean deleted = Boolean.FALSE;

    private String creator;

    @Column(name = "reciprocal_pair_id", length = 36)
    private String reciprocalToken;

    /** Returns the pairing token, or null when the writer did not record the relationship's origin. */
    public String getReciprocalToken() {
        return reciprocalToken;
    }

    public void setReciprocalToken(String reciprocalToken) {
        this.reciprocalToken = reciprocalToken;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getFacilityId() {
        return facilityId;
    }

    public void setFacilityId(Integer facilityId) {
        this.facilityId = facilityId;
    }

    public int getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(int demographicNo) {
        this.demographicNo = demographicNo;
    }

    public int getRelationDemographicNo() {
        return relationDemographicNo;
    }

    public void setRelationDemographicNo(int relationDemographicNo) {
        this.relationDemographicNo = relationDemographicNo;
    }

    public String getRelation() {
        return relation;
    }

    public void setRelation(String relation) {
        this.relation = relation;
    }

    public Date getCreationDate() {
        return creationDate;
    }

    public void setCreationDate(Date creationDate) {
        this.creationDate = creationDate;
    }

    public String getSubDecisionMaker() {
        return subDecisionMaker;
    }

    public void setSubDecisionMaker(String subDecisionMaker) {
        this.subDecisionMaker = subDecisionMaker;
    }

    public String getEmergencyContact() {
        return emergencyContact;
    }

    public void setEmergencyContact(String emergencyContact) {
        this.emergencyContact = emergencyContact;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public boolean getDeleted() {
        return Boolean.TRUE.equals(deleted);
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted;
    }

    public String getCreator() {
        return creator;
    }

    public void setCreator(String creator) {
        this.creator = creator;
    }


}
