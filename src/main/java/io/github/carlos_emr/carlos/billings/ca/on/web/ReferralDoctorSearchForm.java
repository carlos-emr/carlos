/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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

import org.springframework.web.bind.annotation.BindParam;

/**
 * What the window of the referral doctors is opened with. The first six are places in the calling page, written as
 * {@code document.forms[0].elements['name'].value}, that get the number, name, address, phone and fax of the chosen doctor.
 *
 * @param keyword    what to look for; all doctors without it
 * @param searchMode {@code search_name}, which also stands for a missing one, {@code specialty} or {@code referral_no}
 */
public record ReferralDoctorSearchForm(String param, String param2, String toname, String toaddress1, String tophone,
                                       String tofax, String keyword, @BindParam("search_mode") String searchMode) {
}
