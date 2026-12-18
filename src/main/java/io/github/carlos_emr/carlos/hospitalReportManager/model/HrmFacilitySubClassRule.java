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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

/**
 * Clean-room JPA entity mapped to existing SQL table {@code HRMSubClass}, defining
 * facility-scoped or wildcard subclass-to-category classification rules.
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "HRMSubClass")
public class HrmFacilitySubClassRule extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "className", length = 255)
    private String className;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "hrmCategoryId")
    private HRMCategory hrmCategory;

    @Column(name = "sendingFacilityId", nullable = false, length = 50)
    private String sendingFacilityId = "*";

    @Column(name = "subClassDescription", length = 255)
    private String subClassDescription;

    @Column(name = "subClassMnemonic", length = 255)
    private String subClassMnemonic;

    @Column(name = "subClassName", length = 255)
    private String subClassName;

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

    public HRMCategory getHrmCategory() {
        return hrmCategory;
    }

    public void setHrmCategory(HRMCategory hrmCategory) {
        this.hrmCategory = hrmCategory;
    }

    public String getSendingFacilityId() {
        return sendingFacilityId;
    }

    public void setSendingFacilityId(String sendingFacilityId) {
        this.sendingFacilityId = sendingFacilityId;
    }

    public String getSubClassDescription() {
        return subClassDescription;
    }

    public void setSubClassDescription(String subClassDescription) {
        this.subClassDescription = subClassDescription;
    }

    public String getSubClassMnemonic() {
        return subClassMnemonic;
    }

    public void setSubClassMnemonic(String subClassMnemonic) {
        this.subClassMnemonic = subClassMnemonic;
    }

    public String getSubClassName() {
        return subClassName;
    }

    public void setSubClassName(String subClassName) {
        this.subClassName = subClassName;
    }
}
