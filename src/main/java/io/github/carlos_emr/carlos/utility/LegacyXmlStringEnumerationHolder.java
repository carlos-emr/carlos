/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import org.apache.xmlbeans.SchemaType;
import org.apache.xmlbeans.StringEnumAbstractBase;
import org.apache.xmlbeans.impl.values.JavaStringEnumerationHolderEx;

/**
 * Preserves the enum accessor aliases declared by the existing generated bindings.
 * XMLBeans 5 exposes the same operations as getEnumValue/setEnumValue.
 */
public class LegacyXmlStringEnumerationHolder extends JavaStringEnumerationHolderEx {
    private static final long serialVersionUID = 1L;

    /** Uses the original generated schema and complex-type flag unchanged. */
    protected LegacyXmlStringEnumerationHolder(SchemaType schemaType, boolean complex) {
        super(schemaType, complex);
    }

    /** Returns the enum value through the current XMLBeans accessor. */
    public final StringEnumAbstractBase enumValue() {
        return getEnumValue();
    }

    /** Sets the enum value through the current XMLBeans setter and validation. */
    public final void set(StringEnumAbstractBase value) {
        setEnumValue(value);
    }
}
