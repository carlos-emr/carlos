/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from billingDigNewSearch.jsp, billingCodeNewSearch.jsp and billingReferCodeSearch.jsp.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.Objects;

/**
 * What a page says when it opens a list of codes beside a bill. What it does not send is empty.
 *
 * @param name        the text in its first field for such codes
 * @param name1       the text in its second field
 * @param name2       the text in its third field
 * @param formName    the form to fill, unless it is that of a new bill
 * @param formElement the field to fill, unless all fields for such codes are meant
 * @since 2026-12-29
 */
public record BillingCodeSearchForm(String name, String name1, String name2, String formName, String formElement) {

    public BillingCodeSearchForm {
        name = Objects.toString(name, "");
        name1 = Objects.toString(name1, "");
        name2 = Objects.toString(name2, "");
        formName = Objects.toString(formName, "");
        formElement = Objects.toString(formElement, "");
    }
}
