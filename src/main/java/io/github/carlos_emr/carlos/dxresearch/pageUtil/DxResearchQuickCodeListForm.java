/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.form.Label;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * What the Ontario billing review sends for the diagnoses that are ticked in its quick code list.
 *
 * @param xml_research for each diagnosis its coding system, a comma and its code
 * @since 2026-12-31
 */
public record DxResearchQuickCodeListForm(String demographicNo,
        @Label("oscarResearch.oscarDxResearch.dxResearch.msgDiagnosis") @NotNull(message = "errors.required")
        List<String> xml_research) {

    public List<@Valid CodedDiagnosis> getDiagnoses() {
        return CodedDiagnosis.of(xml_research);
    }
}
