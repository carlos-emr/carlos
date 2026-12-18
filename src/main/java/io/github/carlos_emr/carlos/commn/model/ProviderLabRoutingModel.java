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

import java.io.Serializable;
import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;

import org.apache.commons.lang3.StringUtils;

/**
 * Provider-to-lab/document inbox routing entity mapped to {@code providerLabRouting}.
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "providerLabRouting")
public class ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "comment")
    private String comment = "";

    @Column(name = "lab_no", nullable = false)
    private Integer labNo;

    @Column(name = "lab_type", length = 3)
    private String labType;

    @Column(name = "mrpDemographicNo")
    private Integer mrpDemographicNo;

    @Column(name = "provider_no", length = 6, nullable = false)
    private String providerNo = "";

    @Column(name = "status", length = 1)
    private String status;

    @Column(name = "timestamp")
    @Temporal(TemporalType.TIMESTAMP)
    private Date timestamp;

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
        setLabNo(labNo);
        setStatus(status);
        setComment(comment);
        setTimestamp(timestamp);
        setLabType(labType);
    }

    public String getComment() {
        return comment == null ? "" : comment;
    }

    @Override
    public Integer getId() {
        return id;
    }

    public Integer getLabNo() {
        return labNo;
    }

    public String getLabType() {
        return labType;
    }

    public Integer getMrpDemographicNo() {
        return mrpDemographicNo;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getStatus() {
        return status;
    }

    public Date getTimestamp() {
        return timestamp;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public void setLabNo(Integer labNo) {
        this.labNo = labNo;
    }

    public void setLabType(String labType) {
        this.labType = StringUtils.trimToNull(labType);
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        this.mrpDemographicNo = mrpDemographicNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = StringUtils.trimToEmpty(providerNo);
    }

    public void setStatus(String status) {
        this.status = StringUtils.trimToNull(status);
    }

    public void setTimestamp(Date timestamp) {
        this.timestamp = timestamp;
    }
}
