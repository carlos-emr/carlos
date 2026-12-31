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
 * The fields come from addEditServiceCode.jsp.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

/**
 * The fields of the service code page.
 *
 * @param searchedCode      the code of the last search. A save is refused when the user has typed another code since
 * @param billingservice_no the entry that is changed, null for a code that has none yet
 * @param servicecode_style the number of the style, a comma and its CSS text; "-1,None" for no style
 * @since 2026-12-29
 */
public record ServiceCodeForm(String searchedCode, String service_code, Integer billingservice_no, String description,
                              String value, String percentage, String billingservice_date, String termination_date,
                              boolean sliFlag, String servicecode_style, String min, String max) {

    public ServiceCodeForm {
        service_code = Objects.toString(service_code, "");
    }
}
