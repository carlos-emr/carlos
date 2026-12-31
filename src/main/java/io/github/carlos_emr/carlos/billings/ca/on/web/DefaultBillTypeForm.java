/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from manageBillingform_billtype.jsp.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Objects;

import jakarta.validation.constraints.NotEmpty;

/**
 * The type of bill with which a billing form starts.
 *
 * @param servicetype  the id of the form
 * @param billtype     the new type, {@code no} for none
 * @param billtype_old the type that the page showed
 * @since 2026-12-31
 */
public record DefaultBillTypeForm(@NotEmpty String servicetype, String billtype, String billtype_old) {

    public DefaultBillTypeForm {
        billtype = Objects.toString(billtype, "");
        billtype_old = Objects.toString(billtype_old, "");
    }
}
