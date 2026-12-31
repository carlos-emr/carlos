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

import java.util.List;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;

import org.apache.commons.lang3.StringUtils;

/** The fields for a new form of service codes. A field that is not sent counts as an empty one. */
public record NewServiceCodeForm(
        // The id is stored in a short column and is shown in addresses.
        @Pattern(regexp = "[A-Za-z0-9]{1,3}", message = "billing.manageBillingform_add.msgInvalidId") String typeid,
        String type, String group1, String group2, String group3,
        @Pattern(regexp = "no|ODP|WCB|NOT|IFH|PAT|OCF|ODS|CPP|STD",
                message = "billing.manageBillingform_add.msgInvalidBillType") String billtype) {

    private static final int MAX_TYPE_DESCRIPTION_LENGTH = 150;
    private static final int MAX_GROUP_DESCRIPTION_LENGTH = 30;

    public NewServiceCodeForm {
        typeid = StringUtils.defaultString(typeid);
        type = StringUtils.defaultString(type);
        group1 = StringUtils.defaultString(group1);
        group2 = StringUtils.defaultString(group2);
        group3 = StringUtils.defaultString(group3);
        billtype = StringUtils.defaultString(billtype);
    }

    @AssertTrue(message = "billing.manageBillingform_add.msgNoDescription")
    public boolean isDescribed() {
        return !type.isBlank() && groups().stream().noneMatch(String::isBlank);
    }

    @AssertTrue(message = "billing.manageBillingform_add.msgInvalidDescription")
    public boolean isStorable() {
        return fits(type, MAX_TYPE_DESCRIPTION_LENGTH)
                && groups().stream().allMatch(group -> fits(group, MAX_GROUP_DESCRIPTION_LENGTH));
    }

    public List<String> groups() {
        return List.of(group1, group2, group3);
    }

    private static boolean fits(String value, int maxLength) {
        return value.length() <= maxLength && value.matches("\\P{Cntrl}*");
    }
}
