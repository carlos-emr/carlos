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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/adminnewgroup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * View model for the administration new-group form ({@code admin/adminnewgroup.jsp}).
 *
 * @param providers List&lt;ProviderRow&gt; active providers visible to the acting administrator
 * @since 2026-12-31
 */
public record AdminNewGroupViewModel(List<ProviderRow> providers) {

    public AdminNewGroupViewModel {
        providers = List.copyOf(providers);
    }

    /**
     * One selectable provider row.
     *
     * @param providerNo String provider identifier
     * @param lastName   String provider last name
     * @param firstName  String provider first name
     */
    public record ProviderRow(String providerNo, String lastName, String firstName) {
    }
}
