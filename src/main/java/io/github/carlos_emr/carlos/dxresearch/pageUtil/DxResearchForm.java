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
import java.util.stream.Stream;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.app.mvc.form.Label;

/**
 * What the registry page sends to add diagnoses.
 *
 * @param forward the code clicked in the quick list
 * @param xml_research checked diagnoses, each with its own coding system
 */
public record DxResearchForm(
        @Label("billing.patient") @NotNull(message = "errors.required") @Min(value = 1, message = "errors.invalid")
        Integer demographicNo,
        @Label("SelectReason.table.provider") @Pattern(regexp = "\\d*", message = "errors.invalid") String providerNo,
        String selectedCodingSystem,
        String xml_research1,
        String xml_research2,
        String xml_research3,
        String xml_research4,
        String xml_research5,
        String forward,
        List<String> xml_research) {

    /** The checked rows, which do not count when a code was clicked. */
    public List<@Valid CodedDiagnosis> getChecked() {
        return xml_research == null || isClicked() ? List.of() : CodedDiagnosis.of(xml_research);
    }

    /** A click takes precedence over checked rows, and checked rows take precedence over typed codes. */
    List<CodedDiagnosis> diagnoses() {
        if (isClicked()) {
            return List.of(new CodedDiagnosis(selectedCodingSystem, forward));
        }
        if (xml_research != null) {
            return getChecked();
        }
        return Stream.of(xml_research1, xml_research2, xml_research3, xml_research4, xml_research5)
                .filter(StringUtils::isNotEmpty)
                .map(code -> new CodedDiagnosis(selectedCodingSystem, code))
                .toList();
    }

    private boolean isClicked() {
        return StringUtils.isNotEmpty(forward);
    }
}
