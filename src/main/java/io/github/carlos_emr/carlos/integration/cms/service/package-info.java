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
 * The Context Management Service client (CM01 to CM08). {@code ContextManagementService} sends
 * the events through the ONE Access Gateway under the one grant the caller's action is bound to,
 * repeats an event that receives no acknowledgement, and logs every attempt. The resolvers,
 * loaders, composer and parsers around it build and read the messages; the persisters and
 * loaders keep each grant's hub topic and the context log.
 *
 * <p>This package knows nothing about the line of business that asked for the context: the
 * caller passes the patient, the consent target and the clinical privilege the gateway checks.</p>
 *
 * @since 2026-12-08
 */
package io.github.carlos_emr.carlos.integration.cms.service;
