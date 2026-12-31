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
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

/** The fields for a new form of service codes. A field that is not sent counts as an empty one. */
public record NewServiceCodeForm(String typeid, String type, String group1, String group2, String group3, String billtype) {

    /** The id is stored in a short column and is shown in addresses. */
    private static final Pattern TYPE_ID = Pattern.compile("[A-Za-z0-9]{1,3}");
    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cntrl}");
    private static final int MAX_TYPE_DESCRIPTION_LENGTH = 150;
    private static final int MAX_GROUP_DESCRIPTION_LENGTH = 30;
    /** "no" means none. */
    private static final Set<String> BILL_TYPES =
            Set.of("no", "ODP", "WCB", "NOT", "IFH", "PAT", "OCF", "ODS", "CPP", "STD");

    public NewServiceCodeForm {
        typeid = StringUtils.defaultString(typeid);
        type = StringUtils.defaultString(type);
        group1 = StringUtils.defaultString(group1);
        group2 = StringUtils.defaultString(group2);
        group3 = StringUtils.defaultString(group3);
        billtype = StringUtils.defaultString(billtype);
    }

    /** @return the first thing that is wrong, or {@code null} */
    public String problem() {
        if (type.isBlank() || group1.isBlank() || group2.isBlank() || group3.isBlank()) {
            return "Error: Type Description, Groups Description must be entered.";
        }
        if (!TYPE_ID.matcher(typeid).matches()) {
            return "Error: Service Type ID must be 1 to 3 letters or digits.";
        }
        if (!fits(type, MAX_TYPE_DESCRIPTION_LENGTH) || !groups().stream().allMatch(group -> fits(group, MAX_GROUP_DESCRIPTION_LENGTH))) {
            return "Error: Type Description must be at most 150 characters and "
                    + "Group Descriptions at most 30, without line breaks or other control characters.";
        }
        return BILL_TYPES.contains(billtype) ? null : "Error: Invalid bill type.";
    }

    public List<String> groups() {
        return List.of(group1, group2, group3);
    }

    private static boolean fits(String value, int maxLength) {
        return value.length() <= maxLength && !CONTROL_CHARACTER.matcher(value).find();
    }
}
