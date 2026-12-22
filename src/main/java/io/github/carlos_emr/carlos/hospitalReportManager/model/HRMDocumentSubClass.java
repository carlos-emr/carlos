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
 * Accompanying clinical subclass metadata attached to a Hospital Report Manager (HRM)
 * document, mapped to table {@code HRMDocumentSubClass}.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "HRMDocumentSubClass")
public class HRMDocumentSubClass extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "hrmDocumentId")
    private Integer hrmDocumentId;

    @Column(name = "subClass", length = 50)
    private String subClass;

    @Column(name = "subClassMnemonic", length = 50)
    private String subClassMnemonic;

    @Column(name = "subClassDescription", length = 255)
    private String subClassDescription;

    @Temporal(TemporalType.DATE)
    @Column(name = "subClassDateTime")
    private Date subClassDateTime;

    @Column(name = "isActive", nullable = false)
    private Boolean isActive = Boolean.FALSE;

    @Column(name = "sendingFacilityId", length = 50)
    private String sendingFacilityId;

    /**
     * Default JPA constructor.
     */
    public HRMDocumentSubClass() {
        // Required by JPA
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getHrmDocumentId() {
        return hrmDocumentId;
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        this.hrmDocumentId = hrmDocumentId;
    }

    public String getSubClass() {
        return subClass;
    }

    public void setSubClass(String subClass) {
        this.subClass = subClass;
    }

    public String getSubClassMnemonic() {
        return subClassMnemonic;
    }

    public void setSubClassMnemonic(String subClassMnemonic) {
        this.subClassMnemonic = subClassMnemonic;
    }

    public String getSubClassDescription() {
        return subClassDescription;
    }

    public void setSubClassDescription(String subClassDescription) {
        this.subClassDescription = subClassDescription;
    }

    public Date getSubClassDateTime() {
        return subClassDateTime;
    }

    public void setSubClassDateTime(Date subClassDateTime) {
        this.subClassDateTime = subClassDateTime;
    }

    public boolean isActive() {
        return Boolean.TRUE.equals(isActive);
    }

    public void setActive(boolean active) {
        this.isActive = active;
    }

    public String getSendingFacilityId() {
        return sendingFacilityId;
    }

    public void setSendingFacilityId(String sendingFacilityId) {
        this.sendingFacilityId = sendingFacilityId;
    }
}
