/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import java.util.Date;

/**
 * Provider inbox routing and sign-off state for a Hospital Report Manager (HRM)
 * document, mapped to table {@code HRMDocumentToProvider}.
 *
 * <p>Initializes {@link #signedOff} to {@code 0}, {@link #viewed} to {@code 0}, and
 * {@link #mrpDemographicNo} to {@code null}. Legacy table column {@code filed} is
 * intentionally unmapped.</p>
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "HRMDocumentToProvider")
public class HRMDocumentToProvider extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "providerNo", length = 20)
    private String providerNo;

    @Column(name = "hrmDocumentId")
    private Integer hrmDocumentId;

    @Column(name = "signedOff")
    private Integer signedOff = Integer.valueOf(0);

    @Temporal(TemporalType.TIMESTAMP)
    @Column(name = "signedOffTimestamp")
    private Date signedOffTimestamp;

    @Column(name = "viewed")
    private Integer viewed = Integer.valueOf(0);

    @Column(name = "mrpDemographicNo")
    private Integer mrpDemographicNo;

    /**
     * Default constructor initializing {@code signedOff = 0}, {@code viewed = 0}, and
     * {@code mrpDemographicNo = null}.
     */
    public HRMDocumentToProvider() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Integer getHrmDocumentId() {
        return hrmDocumentId;
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        this.hrmDocumentId = hrmDocumentId;
    }

    public Integer getSignedOff() {
        return signedOff;
    }

    /**
     * Sets the sign-off flag, coercing {@code null} to {@code 0} so unsigned routing rows
     * never violate strict {@code signedOff = 0} inbox queries.
     *
     * @param signedOff Integer {@code 0} (unsigned) or {@code 1} (signed off)
     */
    public void setSignedOff(Integer signedOff) {
        this.signedOff = signedOff == null ? Integer.valueOf(0) : signedOff;
    }

    public Date getSignedOffTimestamp() {
        return signedOffTimestamp;
    }

    public void setSignedOffTimestamp(Date signedOffTimestamp) {
        this.signedOffTimestamp = signedOffTimestamp;
    }

    public Integer getViewed() {
        return viewed;
    }

    public void setViewed(Integer viewed) {
        this.viewed = viewed;
    }

    public Integer getMrpDemographicNo() {
        return mrpDemographicNo;
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        this.mrpDemographicNo = mrpDemographicNo;
    }
}
