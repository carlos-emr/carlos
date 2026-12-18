/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.io.Serializable;
import java.util.Date;

import org.apache.commons.lang3.StringUtils;

/**
 * Provider inbox routing record for laboratory reports and documents ({@code providerLabRouting}).
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "providerLabRouting")
public class ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "provider_no")
    private String providerNo;

    @Column(name = "lab_no")
    private Integer labNo;

    @Column(name = "status")
    private String status;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment;

    @Column(name = "timestamp")
    @Temporal(TemporalType.TIMESTAMP)
    private Date timestamp;

    @Column(name = "lab_type")
    private String labType;

    private Integer mrpDemographicNo;

    public ProviderLabRoutingModel() {
    }

    public ProviderLabRoutingModel(
            String providerNo,
            Integer labNo,
            String status,
            String comment,
            Date timestamp,
            String labType) {
        setProviderNo(providerNo);
        this.labNo = labNo;
        setStatus(status);
        setComment(comment);
        this.timestamp = timestamp;
        setLabType(labType);
    }

    public ProviderLabRoutingModel(ProviderLabRoutingModel other) {
        if (other != null) {
            this.id = other.id;
            this.mrpDemographicNo = other.mrpDemographicNo;
            this.providerNo = other.providerNo;
            this.labNo = other.labNo;
            this.status = other.status;
            this.comment = other.comment;
            this.timestamp = other.timestamp;
            this.labType = other.labType;
        }
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = StringUtils.trimToEmpty(providerNo);
    }

    public Integer getLabNo() {
        return labNo;
    }

    public void setLabNo(Integer labNo) {
        this.labNo = labNo;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = StringUtils.trimToNull(status);
    }

    public String getComment() {
        return comment == null ? "" : comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Date getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Date timestamp) {
        this.timestamp = timestamp;
    }

    public String getLabType() {
        return labType;
    }

    public void setLabType(String labType) {
        this.labType = StringUtils.trimToNull(labType);
    }

    public Integer getMrpDemographicNo() {
        return mrpDemographicNo;
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        this.mrpDemographicNo = mrpDemographicNo;
    }
}
