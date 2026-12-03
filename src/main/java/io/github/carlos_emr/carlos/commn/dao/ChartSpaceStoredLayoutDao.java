/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

    /** @return {@code true} when a clinic default was removed */
    boolean deleteClinic();

    /**
     * @param providerNo the provider
     * @return {@code true} when their own layout was removed
     */
    boolean deleteProvider(String providerNo);
}
