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

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;

/**
 * Projection entity mapped by native HL7 lab-matching queries.
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "hl7TextMessageInfo")
public class Hl7TextMessageInfo extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    public String message;
    public int lab_no_A;
    public int lab_no_B;
    public String labDate_A;
    public String labDate_B;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public int getLab_no_A() {
        return lab_no_A;
    }

    public void setLab_no_A(int lab_no_A) {
        this.lab_no_A = lab_no_A;
    }

    public int getLab_no_B() {
        return lab_no_B;
    }

    public void setLab_no_B(int lab_no_B) {
        this.lab_no_B = lab_no_B;
    }

    public String getLabDate_A() {
        return labDate_A;
    }

    public void setLabDate_A(String labDate_A) {
        this.labDate_A = labDate_A;
    }

    public String getLabDate_B() {
        return labDate_B;
    }

    public void setLabDate_B(String labDate_B) {
        this.labDate_B = labDate_B;
    }
}
