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
 * One DAO per DHDR entity. A DAO touches its own entity only and never calls another DAO;
 * anything that spans entities belongs in a loader, persister or service.
 *
 * <p>Every paged query orders by a timestamp and then the identifier, so pages never overlap or
 * skip on an unchanged table.</p>
 *
 * @since 2026-12-08
 */
package io.github.carlos_emr.carlos.integration.dhdr.dao;
