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
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Objects;

/**
 * JPA implementation of {@link ChartSpaceStoredLayoutDao}.
 *
 * @since 2026-12-03
 */
@Repository
public class ChartSpaceStoredLayoutDaoImpl extends AbstractDaoImpl<ChartSpaceStoredLayout> implements ChartSpaceStoredLayoutDao {

    /** The longest provider number the table holds ({@code provider.provider_no}). */
    private static final int MAX_PROVIDER_NO = 6;

    public ChartSpaceStoredLayoutDaoImpl() {
        super(ChartSpaceStoredLayout.class);
    }

    @Override
    public ChartSpaceStoredLayout findClinic() {
        return find(ChartSpaceStoredLayout.SCOPE_CLINIC, "");
    }

    @Override
    public ChartSpaceStoredLayout findProvider(String providerNo) {
        return find(ChartSpaceStoredLayout.SCOPE_PROVIDER, validProvider(providerNo));
    }

    @Override
    public void saveClinic(String layoutJson, String updatedBy) {
        upsert(ChartSpaceStoredLayout.SCOPE_CLINIC, "", layoutJson, validProvider(updatedBy));
    }

    @Override
    public void saveProvider(String providerNo, String layoutJson) {
        String owner = validProvider(providerNo);
        upsert(ChartSpaceStoredLayout.SCOPE_PROVIDER, owner, layoutJson, owner);
    }

    @Override
    public String lockClinic() {
        return lock(ChartSpaceStoredLayout.SCOPE_CLINIC, "");
    }

    @Override
    public String lockProvider(String providerNo) {
        String owner = validProvider(providerNo);
        // The provider row is the mutex for everything that decides this provider's layout (their
        // layout row and their preset choice in the property table), including when no layout row
        // exists yet to lock. Same pattern as ProviderRoleUpdateService.
        entityManager.createNativeQuery("SELECT provider_no FROM provider WHERE provider_no = ?1 FOR UPDATE")
                .setParameter(1, owner)
                .getResultList();
        return lock(ChartSpaceStoredLayout.SCOPE_PROVIDER, owner);
    }

    @Override
    public void createClinic(String layoutJson, String updatedBy) {
        insert(ChartSpaceStoredLayout.SCOPE_CLINIC, "", layoutJson, validProvider(updatedBy));
    }

    @Override
    public void createProvider(String providerNo, String layoutJson) {
        String owner = validProvider(providerNo);
        insert(ChartSpaceStoredLayout.SCOPE_PROVIDER, owner, layoutJson, owner);
    }

    @Override
    public boolean deleteClinic() {
        return delete(ChartSpaceStoredLayout.SCOPE_CLINIC, "");
    }

    @Override
    public boolean deleteProvider(String providerNo) {
        return delete(ChartSpaceStoredLayout.SCOPE_PROVIDER, validProvider(providerNo));
    }

    private ChartSpaceStoredLayout find(String scope, String providerNo) {
        List<ChartSpaceStoredLayout> rows = entityManager.createQuery(
                        "SELECT l FROM ChartSpaceStoredLayout l WHERE l.scope = :scope AND l.providerNo = :providerNo",
                        ChartSpaceStoredLayout.class)
                .setParameter("scope", scope)
                .setParameter("providerNo", providerNo)
                .getResultList();
        // The unique owner key allows at most one row.
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String lock(String scope, String providerNo) {
        List<ChartSpaceStoredLayout> rows = entityManager.createQuery(
                        "SELECT l FROM ChartSpaceStoredLayout l WHERE l.scope = :scope AND l.providerNo = :providerNo",
                        ChartSpaceStoredLayout.class)
                .setParameter("scope", scope)
                .setParameter("providerNo", providerNo)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        ChartSpaceStoredLayout row = rows.get(0);
        // The writes below are native statements, which never update a managed copy: keep none, so a
        // read later in the same transaction sees what was written, not this copy.
        entityManager.detach(row);
        return row.getLayoutJson();
    }

    private void insert(String scope, String providerNo, String layoutJson, String updatedBy) {
        Objects.requireNonNull(layoutJson, "A layout is required");
        entityManager.createNativeQuery("INSERT INTO chartspace_layout "
                        + "(scope, provider_no, layout_json, lastUpdateUser, lastUpdateDate) "
                        + "VALUES (?1, ?2, ?3, ?4, CURRENT_TIMESTAMP)")
                .setParameter(1, scope)
                .setParameter(2, providerNo)
                .setParameter(3, layoutJson)
                .setParameter(4, updatedBy)
                .executeUpdate();
    }

    private void upsert(String scope, String providerNo, String layoutJson, String updatedBy) {
        Objects.requireNonNull(layoutJson, "A layout is required");
        // The unique owner key turns two concurrent first saves into one row: no read-then-insert race.
        entityManager.createNativeQuery("INSERT INTO chartspace_layout "
                        + "(scope, provider_no, layout_json, lastUpdateUser, lastUpdateDate) "
                        + "VALUES (?1, ?2, ?3, ?4, CURRENT_TIMESTAMP) "
                        + "ON DUPLICATE KEY UPDATE layout_json=VALUES(layout_json), "
                        + "lastUpdateUser=VALUES(lastUpdateUser), lastUpdateDate=VALUES(lastUpdateDate)")
                .setParameter(1, scope)
                .setParameter(2, providerNo)
                .setParameter(3, layoutJson)
                .setParameter(4, updatedBy)
                .executeUpdate();
    }

    private boolean delete(String scope, String providerNo) {
        return entityManager.createQuery(
                        "DELETE FROM ChartSpaceStoredLayout l WHERE l.scope = :scope AND l.providerNo = :providerNo")
                .setParameter("scope", scope)
                .setParameter("providerNo", providerNo)
                .executeUpdate() > 0;
    }

    private static String validProvider(String providerNo) {
        Objects.requireNonNull(providerNo, "A provider is required");
        if (providerNo.isBlank() || providerNo.length() > MAX_PROVIDER_NO) {
            throw new IllegalArgumentException("Invalid provider");
        }
        return providerNo;
    }
}
