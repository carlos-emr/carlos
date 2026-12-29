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
/**
 * DHDR loaders, persisters, resolvers, composers, parsers and services (plan section 4.4).
 *
 * <p>Loaders read in short read-only transactions and persisters write in transactions of their
 * own. The services that call the ONE Access Gateway are not transactional, so no database
 * connection or row lock is held across a gateway call. {@code DhdrGatewayService} is the only
 * class here that touches a gateway type.</p>
 *
 * @since 2026-12-08
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;
