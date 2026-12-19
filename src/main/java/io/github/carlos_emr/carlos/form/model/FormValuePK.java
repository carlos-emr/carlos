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
package io.github.carlos_emr.carlos.form.model;

import java.io.Serializable;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * JPA embeddable composite primary key for {@link FormBooleanValue} rows in the
 * {@code form_boolean_value} table.
 *
 * @since 2026-12-19
 */
@Embeddable
public class FormValuePK implements Serializable {

    private static final long serialVersionUID = 1L;

    @Column(name = "form_name")
    private String formName;

    @Column(name = "form_id")
    private Integer formId;

    @Column(name = "field_name")
    private String fieldName;

    /**
     * Default no-argument constructor required by JPA.
     */
    public FormValuePK() {
    }

    /**
     * Constructs a composite key identifying a single boolean form field value.
     *
     * @param formName backing clinical form table name
     * @param formId clinical form record identifier
     * @param fieldName boolean field name
     */
    public FormValuePK(String formName, Integer formId, String fieldName) {
        this.formName = formName;
        this.formId = formId;
        this.fieldName = fieldName;
    }

    /**
     * Returns the form table name.
     *
     * @return form name
     */
    public String getFormName() {
        return formName;
    }

    /**
     * Sets the form table name.
     *
     * @param formName form name
     */
    public void setFormName(String formName) {
        this.formName = formName;
    }

    /**
     * Returns the form record identifier.
     *
     * @return form record ID
     */
    public Integer getFormId() {
        return formId;
    }

    /**
     * Sets the form record identifier.
     *
     * @param formId form record ID
     */
    public void setFormId(Integer formId) {
        this.formId = formId;
    }

    /**
     * Returns the boolean field name.
     *
     * @return field name
     */
    public String getFieldName() {
        return fieldName;
    }

    /**
     * Sets the boolean field name.
     *
     * @param fieldName field name
     */
    public void setFieldName(String fieldName) {
        this.fieldName = fieldName;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof FormValuePK other)) {
            return false;
        }
        return Objects.equals(formName, other.formName)
                && Objects.equals(formId, other.formId)
                && Objects.equals(fieldName, other.fieldName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(formName, formId, fieldName);
    }
}
