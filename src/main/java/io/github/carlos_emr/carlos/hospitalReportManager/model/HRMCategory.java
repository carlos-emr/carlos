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

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Clinic-defined category used to classify Hospital Report Manager (HRM) documents,
 * optionally scoped to a subclass mnemonic and sending facility identifier.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "HRMCategory")
public class HRMCategory extends AbstractModel<Integer> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "categoryName", length = 255, nullable = false)
    private String categoryName;

    @Column(name = "subClassNameMnemonic", length = 255)
    private String subClassNameMnemonic;

    @Column(name = "sendingFacilityId", length = 50)
    private String sendingFacilityId;

    /**
     * Default JPA constructor.
     */
    public HRMCategory() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    /**
     * Sets the surrogate primary key.
     *
     * @param id Integer primary key value
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * Returns the display name of this HRM category.
     *
     * @return String category display name
     */
    public String getCategoryName() {
        return categoryName;
    }

    /**
     * Sets the display name of this HRM category.
     *
     * @param categoryName String category display name
     */
    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    /**
     * Returns the optional subclass mnemonic associated with this category.
     *
     * @return String subclass mnemonic or {@code null}
     */
    public String getSubClassNameMnemonic() {
        return subClassNameMnemonic;
    }

    /**
     * Sets the optional subclass mnemonic associated with this category.
     *
     * @param subClassNameMnemonic String subclass mnemonic
     */
    public void setSubClassNameMnemonic(String subClassNameMnemonic) {
        this.subClassNameMnemonic = subClassNameMnemonic;
    }

    /**
     * Returns the optional sending facility identifier associated with this category.
     *
     * @return String sending facility identifier or {@code null}
     */
    public String getSendingFacilityId() {
        return sendingFacilityId;
    }

    /**
     * Sets the optional sending facility identifier associated with this category.
     *
     * @param sendingFacilityId String sending facility identifier
     */
    public void setSendingFacilityId(String sendingFacilityId) {
        this.sendingFacilityId = sendingFacilityId;
    }
}
