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
 * Modifications by CARLOS Contributors, 2026: rewritten from EditServiceCodeAssoc2Action.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.billings.ca.bc.data.ServiceCodeAssociation;

/**
 * The editor for the diagnoses of a service code. The code searches fill the fields by the names that they have on the
 * bill form.
 *
 * @param mode {@code edit} when the diagnoses that the code has are to be replaced
 */
public record DiagnosesForm(String mode, String xml_other1, String xml_diagnostic_detail1, String xml_diagnostic_detail2,
                            String xml_diagnostic_detail3) {

    static final String EDIT = "edit";

    boolean replaces() {
        return EDIT.equals(mode);
    }

    ServiceCodeAssociation association() {
        List<String> dxCodes = Stream.of(xml_diagnostic_detail1, xml_diagnostic_detail2, xml_diagnostic_detail3)
                .map(StringUtils::trimToEmpty).filter(code -> !code.isEmpty()).toList();
        return new ServiceCodeAssociation(xml_other1, dxCodes);
    }
}
