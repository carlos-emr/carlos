/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 */


package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The editor of a style.
 *
 * @param selectedStyle the id of the style that is changed or deleted, {@value #NEW} for a new one
 * @param styleText     the declarations, for example {@code color:red;}
 */
public record BillingCodeStyleForm(String selectedStyle,
        @NotBlank(message = "admin.manageCodeStyles.invalidName")
        @Size(max = 255, message = "admin.manageCodeStyles.invalidName") String styleName, String styleText) {

    static final String NEW = "-1";
    static final BillingCodeStyleForm EMPTY = new BillingCodeStyleForm(NEW, "", "");

    public BillingCodeStyleForm {
        selectedStyle = Objects.toString(selectedStyle, NEW);
        styleName = Objects.toString(styleName, "");
        styleText = Objects.toString(styleText, "");
    }

    @AssertTrue(message = "admin.manageCodeStyles.invalidDeclarations")
    public boolean isSupported() {
        return BillingCodeStyleValidator.isSupported(styleText);
    }

    boolean isNew() {
        return NEW.equals(selectedStyle);
    }

    /** @return {@code null} if the choice is no id */
    Integer styleId() {
        return selectedStyle.matches("\\d{1,9}") ? Integer.valueOf(selectedStyle) : null;
    }
}
