/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ChartSpaceStoredLayout;

/**
 * Stored ChartSpace layouts (#4349): the clinic default and each provider's own. The DAO stores
 * and returns the layout document as text; callers validate it ({@code ChartSpaceLayoutValidator})
 * before saving and after reading.
 *
 * @since 2026-12-03
 */
public interface ChartSpaceStoredLayoutDao extends AbstractDao<ChartSpaceStoredLayout> {

    /** @return the clinic default, or {@code null} when the clinic has not customised one */
    ChartSpaceStoredLayout findClinic();

    /**
     * @param providerNo the provider
     * @return their own layout, or {@code null} when they have none
     */
    ChartSpaceStoredLayout findProvider(String providerNo);

    /**
     * Creates or replaces the clinic default.
     *
     * @param layoutJson a validated layout document
     * @param updatedBy  the administrator saving it
     */
    void saveClinic(String layoutJson, String updatedBy);

    /**
     * Creates or replaces a provider's own layout; the provider is also the one saving it.
     *
     * @param providerNo the provider
     * @param layoutJson a validated layout document
     */
    void saveProvider(String providerNo, String layoutJson);

    /**
     * Locks the clinic default's row ({@code SELECT ... FOR UPDATE}) until the transaction ends and
     * returns its document as stored now. When there is no row nothing is locked: a save then
     * {@linkplain #createClinic creates} it, which the unique owner key refuses if another transaction
     * created one first. Must run inside a transaction.
     *
     * @return the stored document, or {@code null} when the clinic has not customised one
     */
    String lockClinic();

    /**
     * Locks everything that decides a provider's own layout until the transaction ends: first their
     * {@code provider} row (always there for a signed-in provider, so two writes of a provider who
     * has no stored layout yet are serialised too), then their layout row. Must run inside a
     * transaction.
     *
     * @param providerNo the provider
     * @return their stored document, or {@code null} when they have none
     */
    String lockProvider(String providerNo);

    /**
     * Creates the clinic default where none is stored: a plain insert, never an upsert, so a
     * concurrent first save fails on the unique owner key instead of being overwritten.
     *
     * @param layoutJson a validated layout document
     * @param updatedBy  the administrator saving it
     */
    void createClinic(String layoutJson, String updatedBy);

    /**
     * Creates a provider's own layout where none is stored, as {@link #createClinic}.
     *
     * @param providerNo the provider
     * @param layoutJson a validated layout document
     */
    void createProvider(String providerNo, String layoutJson);

    /** @return {@code true} when a clinic default was removed */
    boolean deleteClinic();

    /**
     * @param providerNo the provider
     * @return {@code true} when their own layout was removed
     */
    boolean deleteProvider(String providerNo);
}
