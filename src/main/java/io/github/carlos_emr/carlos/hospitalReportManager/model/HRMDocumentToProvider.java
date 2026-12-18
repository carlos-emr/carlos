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
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

/**
 * Provider inbox routing record for an HRM document ({@code HRMDocumentToProvider}).
 *
 * @since 2026-12-18
 */
@Entity
public class HRMDocumentToProvider extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private String providerNo;
    private Integer hrmDocumentId;
    private Integer signedOff = 0;
    private Date signedOffTimestamp;
    private Integer viewed = 0;
    private Integer mrpDemographicNo;

    public HRMDocumentToProvider() {
    }

    @Override
    public Integer getId() {
        return id;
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

    public void setSignedOff(Integer signedOff) {
        this.signedOff = signedOff;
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
