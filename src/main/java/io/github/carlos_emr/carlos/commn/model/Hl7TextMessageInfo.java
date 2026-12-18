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

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "hl7TextMessageInfo")
public class Hl7TextMessageInfo extends AbstractModel<Integer> implements Serializable {

    public String message;

    public int lab_no_A;
    public int lab_no_B;
    public String labDate_A;
    public String labDate_B;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public void setId(Integer id) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public Integer getId() { return null; }

    public String getMessage() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setMessage(String message) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public int getLab_no_A() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setLab_no_A(int lab_no_A) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public int getLab_no_B() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setLab_no_B(int lab_no_B) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getLabDate_A() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setLabDate_A(String labDate_A) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getLabDate_B() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setLabDate_B(String labDate_B) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
