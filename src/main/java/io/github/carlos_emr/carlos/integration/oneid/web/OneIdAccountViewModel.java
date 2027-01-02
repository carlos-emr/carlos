/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;

/**
 * What the user's own ONE ID page shows.
 *
 * @param profileActive         ONE ID is in use at this clinic
 * @param linked                the CARLOS account is linked to a ONE ID
 * @param activeGrant           the connection of this session, or {@code null}
 * @param awaitingOrganization  a connection waits until the user has chosen an organisation
 * @param canConnect            the page offers Connect
 * @param canSwitchOrganization the page offers another organisation
 * @param requiresPin           linking asks for the PIN from where the user is
 * @param requiresMfa           linking asks for the authenticator code
 */
public record OneIdAccountViewModel(boolean profileActive, boolean linked, OneIdBrowserGrant activeGrant,
        boolean awaitingOrganization, boolean canConnect, boolean canSwitchOrganization, boolean requiresPin,
        boolean requiresMfa) {
}
