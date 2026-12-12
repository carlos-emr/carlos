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
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * A stored ChartSpace layout (#4349, table {@code chartspace_layout}): the clinic default, or one
 * provider's own layout. {@link #getLayoutJson()} is only ever read through
 * {@code ChartSpaceLayoutValidator}, never trusted as written. It holds box ids and display
 * settings, never patient data.
 *
 * <p>Written only by {@code ChartSpaceStoredLayoutDao}, which upserts on the owner key
 * ({@code scope}, {@code provider_no}); the clinic row has an empty {@code provider_no}.</p>
 *
 * @since 2026-12-03
 */
// Entity identity is the generated key; the layout and audit fields are mutable.
@SuppressWarnings("java:S2160")
@Entity
@Table(name = "chartspace_layout")
public class ChartSpaceStoredLayout extends AbstractModel<Integer> {

    /** {@link #getScope()} of the clinic default. */
    public static final String SCOPE_CLINIC = "clinic";
    /** {@link #getScope()} of a provider's own layout. */
    public static final String SCOPE_PROVIDER = "provider";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "scope", nullable = false, length = 10)
    private String scope;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo = "";

    @Column(name = "layout_json", nullable = false, columnDefinition = "TEXT")
    private String layoutJson;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private LocalDateTime lastUpdateDate;

    public ChartSpaceStoredLayout() {
    }

    @Override
    public Integer getId() {
        return id;
    }

    /** @return {@link #SCOPE_CLINIC} or {@link #SCOPE_PROVIDER} */
    public String getScope() {
        return scope;
    }

    /** @return the provider who owns the layout, or an empty string for the clinic default */
    public String getProviderNo() {
        return providerNo;
    }

    /** @return the layout document as stored, unvalidated */
    public String getLayoutJson() {
        return layoutJson;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public LocalDateTime getLastUpdateDate() {
        return lastUpdateDate;
    }

    @Override
    public String toString() {
        return "ChartSpaceStoredLayout{id=" + id + ", scope=" + scope + "}";
    }
}
