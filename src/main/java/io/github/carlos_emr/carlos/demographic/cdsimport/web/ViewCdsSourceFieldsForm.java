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
package io.github.carlos_emr.carlos.demographic.cdsimport.web;

/**
 * The fields of a request to {@link ViewCdsSourceFieldsController}.
 *
 * @param demographicNo Integer the patient, 0 (nobody) when the request names none
 * @param category String the category of the record, as the import names it
 * @param after String where the page of values starts, empty for the first one
 * @param reviewAfter String where the page of reviews starts, empty for the first one
 * @since 2026-12-29
 */
public record ViewCdsSourceFieldsForm(Integer demographicNo, String category, String after, String reviewAfter) {

    public ViewCdsSourceFieldsForm {
        demographicNo = demographicNo == null ? 0 : demographicNo;
        after = after == null ? "" : after;
        reviewAfter = reviewAfter == null ? "" : reviewAfter;
    }
}
