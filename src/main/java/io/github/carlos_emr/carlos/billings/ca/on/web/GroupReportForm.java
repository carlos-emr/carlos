/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from billingONMRI.jsp.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

import jakarta.validation.constraints.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.Errors;

/**
 * What the page of the claim files sends for the files of a group. Both texts become a part of a file name.
 *
 * @param monthCode the letter of the month
 * @param providers {@code all}, or the OHIP number of one provider
 * @since 2026-12-31
 */
public record GroupReportForm(@Pattern(regexp = "[A-Za-z0-9]{1,10}") String monthCode,
                              @Pattern(regexp = "all|[A-Za-z0-9]{6}") String providers) {

    public GroupReportForm {
        monthCode = Objects.toString(monthCode, "");
        providers = StringUtils.trimToEmpty(providers);
    }

    /** Preserve the reason returned to the claim file page, including a missing provider selection. */
    String refusal(Errors problems) {
        if (problems.hasFieldErrors("monthCode")) {
            return "Invalid monthCode parameter";
        }
        return providers.isEmpty() ? "Missing providers parameter" : "Invalid providers parameter";
    }
}
