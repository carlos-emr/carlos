/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/decision/annualreview/checklistedit.jsp
 * and riskedit.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

/**
 * Prepared display values for {@code checklistedit.jsp} and {@code riskedit.jsp}.
 *
 * @param xml         XML document text to place inside the textarea
 * @param revision    SHA-256 revision token submitted back on save
 * @param error       alert message explaining a read failure or refused save, or {@code null}
 * @param unavailable whether reading failed so the textarea and submit controls must stay hidden
 * @since 2027-01-01
 */
public record AnnualReviewEditorViewModel(
        String xml,
        String revision,
        String error,
        boolean unavailable) {
}
