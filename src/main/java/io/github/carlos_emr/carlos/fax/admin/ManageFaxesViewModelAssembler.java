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
 *
 * Split off from manageFaxes.jsp.
 */
package io.github.carlos_emr.carlos.fax.admin;

import java.util.Objects;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.ProviderData;

/**
 * Collects the lists of the search on the page "Manage Faxes".
 *
 * @since 2026-12-31
 */
@Service
public class ManageFaxesViewModelAssembler {

    private final ProviderDataDao providers;
    private final FaxConfigDao accounts;

    public ManageFaxesViewModelAssembler(ProviderDataDao providers, FaxConfigDao accounts) {
        this.providers = providers;
        this.accounts = accounts;
    }

    public ManageFaxesViewModel assemble() {
        return new ManageFaxesViewModel(
                providers.findAll(false).stream().sorted(ProviderData.LastNameComparator)
                        .map(one -> new ManageFaxesViewModel.Provider(one.getId(),
                                one.getLastName() + ", " + one.getFirstName())).toList(),
                accounts.findAll(null, null).stream().map(FaxConfig::getFaxUser).filter(Objects::nonNull).toList(),
                Stream.of(FaxJob.STATUS.values()).map(Enum::name).toList());
    }
}
