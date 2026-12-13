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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;

import java.util.Collection;
import java.util.List;

/**
 * DAO interface for {@link ClinicalProgram}.
 *
 * @since 2026-12-13
 */
public interface ClinicalProgramDao extends AbstractDao<ClinicalProgram> {

    List<ClinicalProgram> findAllOrdered();

    List<ClinicalProgram> findActive();

    List<ClinicalProgram> findBySiteIds(Collection<Integer> siteIds);

    List<ClinicalProgram> findActiveBySiteIds(Collection<Integer> siteIds);

    List<ClinicalProgram> findByIds(Collection<Integer> ids);

    /**
     * Loads a clinical program with a row-level {@code PESSIMISTIC_WRITE} lock so concurrent
     * capacity checks and enrollments for the same program are serialized at the database level.
     *
     * @param id Integer clinical program ID
     * @return ClinicalProgram locked entity, or {@code null} if not found
     */
    ClinicalProgram findForUpdate(Integer id);
}
