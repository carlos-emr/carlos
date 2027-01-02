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
 * The fields come from gstControl.jsp.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.validation.constraints.Pattern;

import org.apache.commons.lang3.StringUtils;

/**
 * The GST rate in percent. 5.5, -1, 101 and 1e2 are refused as they are typed, never saved as another number.
 *
 * @since 2026-12-31
 */
public record GstRateForm(
        @Pattern(regexp = "0?\\d{1,2}|100", message = "admin.gstControl.msgNoPercent") String gstPercent) {

    public GstRateForm {
        gstPercent = StringUtils.trimToEmpty(gstPercent);
    }
}
