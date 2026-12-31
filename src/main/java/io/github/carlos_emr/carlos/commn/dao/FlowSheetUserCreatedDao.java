/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;

public interface FlowSheetUserCreatedDao extends AbstractDao<FlowSheetUserCreated> {

    List<FlowSheetUserCreated> findActiveNoTemplate();

    List<FlowSheetUserCreated> getAllUserCreatedFlowSheets();

    List<FlowSheetUserCreated> findActiveByScope(String scope);

    FlowSheetUserCreated findByPatientScope(String template, Integer demographicNo);

    FlowSheetUserCreated findByProviderScope(String template, String providerNo);

    FlowSheetUserCreated findByClinicScope(String template);

    FlowSheetUserCreated findByPatientScopeName(String name, Integer demographicNo);

    FlowSheetUserCreated findByProviderScopeName(String name, String providerNo);

    FlowSheetUserCreated findByClinicScopeName(String name);

    /** Reads a flowsheet and keeps its row locked until the transaction of the caller ends. */
    FlowSheetUserCreated findForUpdate(int id);
}
