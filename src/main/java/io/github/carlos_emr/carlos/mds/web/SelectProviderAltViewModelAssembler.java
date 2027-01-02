/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.service.ForwardingRulesService.ProviderOption;

/**
 * Loads doctors and residents for {@code oscarMDS/SelectProviderAltView.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class SelectProviderAltViewModelAssembler {

    private final ProviderDao providers;

    /**
     * Creates the assembler.
     *
     * @param providers ProviderDao lookup for active doctors and residents
     */
    public SelectProviderAltViewModelAssembler(ProviderDao providers) {
        this.providers = providers;
    }

    /**
     * Assembles the selectable providers for the alternate forward picker.
     *
     * @param docId String lab document identifier from the request
     * @param selectedProviderNo String optional provider number to preselect
     * @return SelectProviderAltViewModel immutable page model
     */
    public SelectProviderAltViewModel assemble(String docId, String selectedProviderNo) {
        List<Provider> candidates = new ArrayList<>();
        List<Provider> doctors = providers.getProvidersByType(ProviderDao.PR_TYPE_DOCTOR);
        if (doctors != null) {
            candidates.addAll(doctors);
        }
        List<Provider> residents = providers.getProvidersByType(ProviderDao.PR_TYPE_RESIDENT);
        if (residents != null) {
            candidates.addAll(residents);
        }
        candidates.sort(Comparator.comparing(Provider::getFormattedName));
        List<ProviderOption> options = candidates.stream()
                .map(p -> new ProviderOption(p.getProviderNo(), p.getFirstName(), p.getLastName()))
                .toList();
        return new SelectProviderAltViewModel(docId, selectedProviderNo, options);
    }
}
