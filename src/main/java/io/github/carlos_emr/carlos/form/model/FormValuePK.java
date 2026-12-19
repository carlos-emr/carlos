/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.form.model;

import jakarta.persistence.Embeddable;
import java.io.Serializable;

@Embeddable
public class FormValuePK implements Serializable {
    private String fieldName;
    private Integer formId;
    private String formName;

    public FormValuePK() {
    }

    public FormValuePK(String formName, Integer formId, String fieldName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public boolean equals(Object o) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getFieldName() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int hashCode() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setFormId(Integer formId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setFormName(String formName) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
