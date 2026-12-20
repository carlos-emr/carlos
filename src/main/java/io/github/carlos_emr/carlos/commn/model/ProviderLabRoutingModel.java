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

/**
 * JPA entity representing a provider inbox routing row in {@code providerLabRouting}.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "providerLabRouting")
public class ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "comment", columnDefinition = "TEXT")
    private String comment = "";

    @Column(name = "lab_no", nullable = false)
    private Integer labNo = 0;

    @Column(name = "lab_type", length = 3)
    private String labType = "MDS";

    @Column(name = "mrpDemographicNo")
    private Integer mrpDemographicNo;

    @Column(name = "provider_no", length = 6, nullable = false)
    private String providerNo = "";

    @Column(name = "status", length = 1)
    private String status;

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "timestamp")
    private Date timestamp;

    /**
     * Default JPA constructor initializing an empty routing record.
     */
    public ProviderLabRoutingModel() {
    }

    /**
     * Constructs a routing record applying the exact same field normalization rules as the setters.
     *
     * @param providerNo String provider number (trimmed, null coalesced to {@code ""})
     * @param labNo Integer lab or document identifier
     * @param status String routing status code (trimmed, blank coalesced to {@code null})
     * @param comment String literal acknowledgement comment (null coalesced to {@code ""})
     * @param timestamp Date routing/acknowledgement timestamp
     * @param labType String routing lab type code (trimmed, blank coalesced to {@code null})
     */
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

    /**
     * Returns the clinical acknowledgement comment, coalescing {@code null} to {@code ""} while
     * preserving literal whitespace.
     *
     * @return String non-null comment text
     */
    public String getComment() {
        return comment == null ? "" : comment;
    }

    /**
     * Returns the routing primary key identifier ({@code id}).
     *
     * @return Integer primary key, or {@code null} before persistence
     */
    @Override
    public Integer getId() {
        return id;
    }

    /**
     * Returns the routed lab or document identifier ({@code lab_no}).
     *
     * @return Integer lab or document identifier
     */
    public Integer getLabNo() {
        return labNo;
    }

    /**
     * Returns the routing type code ({@code lab_type}, e.g. {@code "HL7"}, {@code "DOC"}, {@code "MDS"}).
     *
     * @return String lab type code, or {@code null}
     */
    public String getLabType() {
        return labType;
    }

    /**
     * Returns the demographic number when this routing row was created solely by automatic MRP linking.
     *
     * @return Integer MRP demographic number, or {@code null} for independent assignments
     */
    public Integer getMrpDemographicNo() {
        return mrpDemographicNo;
    }

    /**
     * Returns the routed provider number ({@code provider_no}).
     *
     * @return String non-null trimmed provider number
     */
    public String getProviderNo() {
        return providerNo == null ? "" : providerNo;
    }

    /**
     * Returns the routing status flag ({@code status}, e.g. {@code "N"}, {@code "A"}, {@code "F"}).
     *
     * @return String status code, or {@code null}
     */
    public String getStatus() {
        return status;
    }

    /**
     * Returns the routing or acknowledgement timestamp ({@code timestamp}).
     *
     * @return Date timestamp, or {@code null}
     */
    public Date getTimestamp() {
        return timestamp;
    }

    /**
     * Stores literal acknowledgement comment text without trimming or case folding.
     *
     * @param comment String comment text (null coalesced to {@code ""})
     */
    public void setComment(String comment) {
        this.comment = comment == null ? "" : comment;
    }

    /**
     * Sets the routed lab or document identifier ({@code lab_no}).
     *
     * @param labNo Integer lab or document identifier
     */
    public void setLabNo(Integer labNo) {
        this.labNo = labNo;
    }

    /**
     * Sets the routing type code, trimming whitespace and coalescing blank values to {@code null}.
     *
     * @param labType String lab type code
     */
    public void setLabType(String labType) {
        this.labType = trimToNull(labType);
    }

    /**
     * Sets the automatic MRP provenance demographic number.
     *
     * @param mrpDemographicNo Integer demographic number, or {@code null}
     */
    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        this.mrpDemographicNo = mrpDemographicNo;
    }

    /**
     * Sets the provider number, trimming whitespace and coalescing {@code null} to {@code ""}.
     *
     * @param providerNo String provider number
     */
    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo == null ? "" : providerNo.trim();
    }

    /**
     * Sets the routing status flag, trimming whitespace and coalescing blank values to {@code null}.
     *
     * @param status String routing status code
     */
    public void setStatus(String status) {
        this.status = trimToNull(status);
    }

    /**
     * Sets the routing or acknowledgement timestamp.
     *
     * @param timestamp Date timestamp
     */
    public void setTimestamp(Date timestamp) {
        this.timestamp = timestamp;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
