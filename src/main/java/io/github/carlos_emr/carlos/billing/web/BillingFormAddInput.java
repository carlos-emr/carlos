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
package io.github.carlos_emr.carlos.billing.web;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/** Shared Manage Billing Form add request for the generic and Ontario POST routes. */
public record BillingFormAddInput(String typeId, String type, String group1, String group2, String group3,
                                  String billType) {

    /** A service type id is stored in a short column and is shown in URLs: 1 to 3 letters or digits. */
    private static final Pattern TYPE_ID = Pattern.compile("[A-Za-z0-9]{1,3}");
    private static final Pattern CONTROL_CHARACTER = Pattern.compile("\\p{Cntrl}");
    private static final int MAX_TYPE_DESCRIPTION_LENGTH = 150;
    private static final int MAX_GROUP_DESCRIPTION_LENGTH = 30;
    /** The bill types the Manage Billing Form page offers ("no" means none). */
    private static final Set<String> ALLOWED_BILL_TYPES =
            Set.of("no", "ODP", "WCB", "NOT", "IFH", "PAT", "OCF", "ODS", "CPP", "STD");
    private static final String MSG_BAD_TYPE_ID = "Error: Service Type ID must be 1 to 3 letters or digits.";
    private static final String MSG_BAD_DESCRIPTION = "Error: Type Description must be at most 150 characters and "
            + "Group Descriptions at most 30, without line breaks or other control characters.";
    private static final String MSG_BAD_BILL_TYPE = "Error: Invalid bill type.";

    /** Read missing fields as empty so they follow the same rejection path as blank submissions. */
    public static BillingFormAddInput read(HttpServletRequest request) {
        return new BillingFormAddInput(
                Objects.toString(request.getParameter("typeid"), ""),
                Objects.toString(request.getParameter("type"), ""),
                Objects.toString(request.getParameter("group1"), ""),
                Objects.toString(request.getParameter("group2"), ""),
                Objects.toString(request.getParameter("group3"), ""),
                Objects.toString(request.getParameter("billtype"), ""));
    }

    /** @return the first error to show on the form, or null for a valid submission */
    public String validationError() {
        if (type.isBlank() || group1.isBlank() || group2.isBlank() || group3.isBlank()) {
            return "Error: Type Description, Groups Description must be entered.";
        }
        if (!TYPE_ID.matcher(typeId).matches()) {
            return MSG_BAD_TYPE_ID;
        }
        if (!fits(type, MAX_TYPE_DESCRIPTION_LENGTH) || !fits(group1, MAX_GROUP_DESCRIPTION_LENGTH)
                || !fits(group2, MAX_GROUP_DESCRIPTION_LENGTH) || !fits(group3, MAX_GROUP_DESCRIPTION_LENGTH)) {
            return MSG_BAD_DESCRIPTION;
        }
        if (!ALLOWED_BILL_TYPES.contains(billType)) {
            return MSG_BAD_BILL_TYPE;
        }
        return null;
    }

    private static boolean fits(String value, int maxLength) {
        return value.length() <= maxLength && !CONTROL_CHARACTER.matcher(value).find();
    }

    /** Preserve the original encoded form fields when returning a validation message. */
    public String errorRedirect(String contextPath, String message) {
        return contextPath + "/billing/CA/ON/ManageBillingform"
                + "?errorMessage=" + URLEncoder.encode(message, StandardCharsets.UTF_8)
                + "&type=" + URLEncoder.encode(type, StandardCharsets.UTF_8)
                + "&typeid=" + URLEncoder.encode(typeId, StandardCharsets.UTF_8)
                + "&group1=" + URLEncoder.encode(group1, StandardCharsets.UTF_8)
                + "&group2=" + URLEncoder.encode(group2, StandardCharsets.UTF_8)
                + "&group3=" + URLEncoder.encode(group3, StandardCharsets.UTF_8)
                + "&billingform=000";
    }
}
