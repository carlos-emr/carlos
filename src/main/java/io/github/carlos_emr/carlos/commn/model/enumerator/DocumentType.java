/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.commn.model.enumerator;

public enum DocumentType {
    EFORM("E", "eForm"),
    DOC("D", "doc"),
    LAB("L", "lab"),
    FORM("F", "form"),
    HRM("H", "hrm");

    private final String name;
    private final String type;

    DocumentType(String type, String name) {
        this.type = type;
        this.name = name;
    }

    public String getType() {
        return this.type;
    }

    public String getName() {
        return this.name;
    }

    /**
     * Resolves a type from its single-letter storage code ({@code D}, {@code L}, {@code E},
     * {@code F}, {@code H}), as persisted in the {@code consultdocs}, {@code EFormDocs} and
     * {@code ticklerdocs} tables.
     *
     * @param type String the storage code
     * @return DocumentType the matching type, or {@code null} when the code is unknown
     */
    public static DocumentType fromType(String type) {
        for (DocumentType documentType : values()) {
            if (documentType.type.equals(type)) {
                return documentType;
            }
        }
        return null;
    }
}