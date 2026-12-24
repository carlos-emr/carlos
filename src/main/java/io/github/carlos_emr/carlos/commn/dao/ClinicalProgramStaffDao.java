/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * DAO interface for {@link ClinicalProgramStaff}.
 *
 * @since 2026-12-13
 */
public interface ClinicalProgramStaffDao extends AbstractDao<ClinicalProgramStaff> {

    List<ClinicalProgramStaff> findByProgramId(Integer programId);

    List<ClinicalProgramStaff> findActiveByProgramId(Integer programId);

    List<ClinicalProgramStaff> findActiveByProgramIds(Collection<Integer> programIds);

    List<ClinicalProgramStaff> findByProgramIds(Collection<Integer> programIds);

    Set<Integer> findActiveProgramIdsByProviderNo(String providerNo);

    ClinicalProgramStaff findByProgramAndProvider(Integer programId, String providerNo);

    boolean isActiveStaff(Integer programId, String providerNo);
}
