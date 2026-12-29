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

/**
 * What the registry page sends to add diagnoses.
 *
 * @param forward the code that was clicked in the quick list; empty when codes were typed
 */
public record DxResearchForm(String demographicNo, String providerNo, String selectedCodingSystem, String xml_research1,
        String xml_research2, String xml_research3, String xml_research4, String xml_research5, String forward,
        String quickList) {

    /** The code that was clicked, or else those that were typed. */
    List<String> codes() {
        List<String> codes = forward.isEmpty()
                ? List.of(xml_research1, xml_research2, xml_research3, xml_research4, xml_research5) : List.of(forward);
        return codes.stream().filter(code -> !code.isEmpty()).toList();
    }
}
