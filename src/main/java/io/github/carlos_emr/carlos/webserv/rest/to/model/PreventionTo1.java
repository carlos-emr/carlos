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
package io.github.carlos_emr.carlos.webserv.rest.to.model;

import java.util.Date;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;

public class PreventionTo1 {

    private Integer id;
    private Integer demographicId;

    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date creationDate = new Date();
    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date preventionDate;
    private PreventionDateDTO preventionDateInfo;

    private String providerNo;
    private String preventionType;

    private char deleted;
    private char refused;
    private char never;

    private Date nextDate;

    private String creatorProviderNo;

    @JsonFormat(shape = JsonFormat.Shape.NUMBER)
    private Date lastUpdateDate;

    public Integer getDemographicId() {
        return demographicId;
    }

    public void setDemographicId(Integer demographicId) {
        this.demographicId = demographicId;
    }

    public Date getPreventionDate() {
        return preventionDate;
    }

    public void setPreventionDate(Date preventionDate) {
        this.preventionDate = preventionDate;
    }

    public PreventionDateDTO getPreventionDateInfo() { return preventionDateInfo; }
    public void setPreventionDateInfo(PreventionDateDTO value) { preventionDateInfo = value; }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getPreventionType() {
        return preventionType;
    }

    public void setPreventionType(String preventionType) {
        this.preventionType = preventionType;
    }

    public boolean isDeleted() {
        return deleted == '1';
    }

    public void setDeleted(boolean deleted) {
        this.deleted = deleted ? '1' : '0';
    }

    /** Preserve the legacy JSON for known outcomes and distinguish unknowns from given doses. */
    @JsonInclude(JsonInclude.Include.NON_DEFAULT)
    public boolean isStatusUnknown() {
        return refused == '?';
    }

    public boolean isRefused() {
        return refused == '1';
    }

    public boolean isIneligible() {
        return refused == '2';
    }

    public void setRefused(boolean refused) {
        this.refused = refused ? '1' : '0';
    }

    public void setIneligible(boolean ineligible) {
        this.refused = ineligible ? '2' : '0';
    }

    public Date getNextDate() {
        return nextDate;
    }

    public void setNextDate(Date nextDate) {
        this.nextDate = nextDate;
    }

    public boolean isNever() {
        return never == '1';
    }

    public void setNever(boolean never) {
        this.never = never ? '1' : '0';
    }

    public String getCreatorProviderNo() {
        return creatorProviderNo;
    }

    public void setCreatorProviderNo(String creatorProviderNo) {
        this.creatorProviderNo = creatorProviderNo;
    }

    public Date getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Date lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getId() {
        return id;
    }

    public Date getCreationDate() {
        return creationDate;
    }

    /** Copies the single stored refusal discriminator without boolean setters overwriting it. */
    public void applyClinicalState(boolean deleted, int refusalStatus, boolean never,
            Date creationDate, Date lastUpdateDate) {
        setDeleted(deleted);
        refused = refusalStatus >= 0 && refusalStatus <= 3 ? (char) ('0' + refusalStatus) : '?';
        setNever(never);
        this.creationDate = creationDate;
        this.lastUpdateDate = lastUpdateDate;
    }

    protected void autoSetUpdateTime() {
        lastUpdateDate = new Date();
    }

    public String getDeletedRawValue() {
        return String.valueOf(deleted);
    }

}
