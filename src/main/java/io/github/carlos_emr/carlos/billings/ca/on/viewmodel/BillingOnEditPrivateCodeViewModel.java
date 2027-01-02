/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import java.util.List;
import java.util.Map;

/**
 * What the page of the private service codes ({@code billingONEditPrivateCode.jsp}) shows. Its codes stand without the
 * "_" that marks them in the table.
 *
 * @param message      plain text with optional {@code <br>} break markers, encoded by the JSP
 * @param searchedCode the code of the last search, which can be saved; null when a code has to be searched first
 * @param newCode      whether the search has found no such code, so that Save adds it
 * @param formFields   the values of the fields under the names of the fields
 * @since 2026-04-25
 */
public record BillingOnEditPrivateCodeViewModel(String alertLevel, String message, String searchedCode, boolean newCode,
                                                Map<String, String> formFields, List<PrivateCodeOption> options) {

    /** An entry of the list from which a code is chosen. */
    public record PrivateCodeOption(String code, String label) {
    }
}
