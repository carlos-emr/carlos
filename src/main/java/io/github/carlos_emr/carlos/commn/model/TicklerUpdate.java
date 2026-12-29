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

import io.github.carlos_emr.carlos.commn.model.converter.TicklerStatusConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import org.hibernate.annotations.NotFound;
import org.hibernate.annotations.NotFoundAction;

@Entity
@org.hibernate.annotations.DynamicUpdate // Keep legacy fallback values out of unrelated writes.
@Table(name = "tickler_update")
public class TicklerUpdate extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "tickler_no")
    private Integer ticklerNo;

    @Column(name = "status", length = 1)
    private String recordedStatus;

    @Column(name = "status", length = 1, insertable = false, updatable = false)
    @Convert(converter = TicklerStatusConverter.class)
    private Tickler.STATUS status;

    @Column(length = 6)
    private String assignedTo;

    @Temporal(TemporalType.TIMESTAMP)
    private Date serviceDate;

    @Column(length = 6)
    private String priority;

    @Column(name = "provider_no", length = 6)
    private String providerNo;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "update_date")
    private Date updateDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "provider_no", referencedColumnName = "provider_no", insertable = false, updatable = false)
    @NotFound(action = NotFoundAction.IGNORE)
    private Provider provider;

    public TicklerUpdate() {
        updateDate = new Date();
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getTicklerNo() {
        return ticklerNo;
    }

    public void setTicklerNo(Integer ticklerNo) {
        this.ticklerNo = ticklerNo;
    }

    public Tickler.STATUS getStatus() {
        return status;
    }

    public void setStatus(Tickler.STATUS status) {
        this.status = status;
        this.recordedStatus = new TicklerStatusConverter().convertToDatabaseColumn(status);
    }

    /**
     * Copies only the original status and priority, preserving their stored tokens.
     * The caller supplies all other history fields, including the tickler ID and provider.
     *
     * @param source Tickler non-null tickler before the edit
     */
    public void copyOriginalState(Tickler source) {
        status = source.getStatus();
        recordedStatus = source.statusForArchive();
        priority = source.priorityForArchive();
    }

    public String getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(String assignedTo) {
        this.assignedTo = assignedTo;
    }

    public Date getServiceDate() {
        return serviceDate;
    }

    public void setServiceDate(Date serviceDate) {
        this.serviceDate = serviceDate;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Date getUpdateDate() {
        return updateDate;
    }

    public void setUpdateDate(Date updateDate) {
        this.updateDate = updateDate;
    }

    public Provider getProvider() {
        return provider;
    }

    public void setProvider(Provider provider) {
        this.provider = provider;
    }


    public void setStatusAsChar(char s) {
        if (s == 'A' || s == 'a')
            setStatus(Tickler.STATUS.A);
        else if (s == 'C' || s == 'c')
            setStatus(Tickler.STATUS.C);
        else if (s == 'D' || s == 'd')
            setStatus(Tickler.STATUS.D);
        else
            throw new IllegalArgumentException("Invalid status");
    }

}
