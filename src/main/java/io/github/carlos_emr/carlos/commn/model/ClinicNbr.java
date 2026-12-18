/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
 

package io.github.carlos_emr.carlos.commn.model;

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "clinic_nbr")
public class ClinicNbr extends AbstractModel<Integer> implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "nbr_id")
    private Integer id;

    @Column(name = "nbr_value")
    private String nbrValue;

    @Column(name = "nbr_string")
    private String nbrString;

    @Column(name = "nbr_status")
    private String nbrStatus = "A";

    public Integer getId() { return null; }

    public String getNbrValue() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setNbrValue(String nbrValue) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getNbrString() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setNbrString(String nbrString) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getNbrStatus() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setNbrStatus(String nbrStatus) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
