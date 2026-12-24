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
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Facility-scoped or wildcard classification rule mapping incoming Hospital Report Manager
 * (HRM) class/subclass tuples to an {@link HRMCategory}, mapped to SQL table {@code HRMSubClass}.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "HRMSubClass")
public class HrmFacilitySubClassRule extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "className", length = 255)
    private String className;

    @Column(name = "subClassName", length = 255)
    private String subClassName;

    @Column(name = "subClassMnemonic", length = 255)
    private String subClassMnemonic;

    @Column(name = "subClassDescription", length = 255)
    private String subClassDescription;

    @Column(name = "sendingFacilityId", length = 50, nullable = false)
    private String sendingFacilityId;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmCategoryId")
    private HRMCategory hrmCategory;

    /**
     * Default JPA constructor.
     */
    public HrmFacilitySubClassRule() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public String getSubClassName() {
        return subClassName;
    }

    public void setSubClassName(String subClassName) {
        this.subClassName = subClassName;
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

    public String getSendingFacilityId() {
        return sendingFacilityId;
    }

    public void setSendingFacilityId(String sendingFacilityId) {
        this.sendingFacilityId = sendingFacilityId;
    }

    public HRMCategory getHrmCategory() {
        return hrmCategory;
    }

    public void setHrmCategory(HRMCategory hrmCategory) {
        this.hrmCategory = hrmCategory;
    }
}
