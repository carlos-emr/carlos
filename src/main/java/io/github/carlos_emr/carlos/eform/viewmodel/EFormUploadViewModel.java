/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecRole;

/**
 * Immutable page model for {@code eform/partials/upload.jsp}.
 *
 * @param roles List of administrator-defined security role names for the role restriction dropdown
 * @since 2027-01-01
 */
public record EFormUploadViewModel(List<String> roles) {

    public EFormUploadViewModel {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }

    /**
     * Loads role names from the given DAO, returning an empty list if none are available.
     *
     * @param secRoleDao SecRoleDao security role repository, or {@code null} in standalone controller tests
     * @return EFormUploadViewModel immutable upload partial model
     */
    public static EFormUploadViewModel from(SecRoleDao secRoleDao) {
        if (secRoleDao == null) {
            return new EFormUploadViewModel(List.of());
        }
        List<SecRole> found = secRoleDao.findAll();
        if (found == null || found.isEmpty()) {
            return new EFormUploadViewModel(List.of());
        }
        List<String> roleNames = new ArrayList<>(found.size());
        for (SecRole role : found) {
            if (role != null && role.getName() != null) {
                roleNames.add(role.getName());
            }
        }
        return new EFormUploadViewModel(roleNames);
    }
}
