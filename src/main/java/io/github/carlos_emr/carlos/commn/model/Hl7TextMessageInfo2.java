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
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;

/**
 * Encapsulated native-query projection entity returned by
 * {@code Hl7TextInfoDao.getMatchingLabsByAccessionNo(String)}.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "hl7TextMessageInfo2")
public class Hl7TextMessageInfo2 extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer id;

    @Column(name = "labDate_A")
    private String labDate_A;

    @Column(name = "lab_no_A")
    private int lab_no_A;

    @Column(name = "message")
    private String message;

    /**
     * Constructs an empty projection instance for JPA hydration.
     */
    public Hl7TextMessageInfo2() {
    }

    /**
     * Returns the projected row identifier.
     *
     * @return Integer row identifier, or {@code null}
     */
    @Override
    public Integer getId() {
        return id;
    }

    /**
     * Sets the projected row identifier.
     *
     * @param id Integer row identifier
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * Returns the matched lab observation date string.
     *
     * @return String observation date
     */
    public String getLabDate_A() {
        return labDate_A;
    }

    /**
     * Sets the matched lab observation date string.
     *
     * @param labDate String observation date
     */
    public void setLabDate_A(String labDate) {
        this.labDate_A = labDate;
    }

    /**
     * Returns the matched lab number.
     *
     * @return int matched lab number
     */
    public int getLab_no_A() {
        return lab_no_A;
    }

    /**
     * Sets the matched lab number.
     *
     * @param labNo int matched lab number
     */
    public void setLab_no_A(int labNo) {
        this.lab_no_A = labNo;
    }

    /**
     * Returns the Base64-encoded HL7 message payload.
     *
     * @return String Base64 message payload
     */
    public String getMessage() {
        return message;
    }

    /**
     * Sets the Base64-encoded HL7 message payload.
     *
     * @param message String Base64 message payload
     */
    public void setMessage(String message) {
        this.message = message;
    }
}
