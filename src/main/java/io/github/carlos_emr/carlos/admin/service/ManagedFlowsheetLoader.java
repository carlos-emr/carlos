/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;

/** Reads the flowsheets that an administrator can switch on and off. */
@Service
public class ManagedFlowsheetLoader {

    /**
     * The Health Tracker is empty on purpose: each provider fills it for a patient on the page of the tracker itself, and
     * the property {@code health_tracker} says whether it is shown.
     */
    private static final String HEALTH_TRACKER = "tracker";

    /**
     * @param custom     whether the clinic made it, and not CARLOS
     * @param clinicWide whether the editor for the whole clinic can open it; one that was made for a patient or a provider
     *                   it cannot open
     */
    public record ManagedFlowsheet(String name, String displayName, boolean universal, String diagnosisTriggers,
            String programTriggers, boolean custom, boolean enabled, boolean clinicWide) {
    }

    public List<ManagedFlowsheet> load() {
        MeasurementTemplateFlowSheetConfig config = MeasurementTemplateFlowSheetConfig.getInstance();
        List<ManagedFlowsheet> found = new ArrayList<>();
        for (String name : config.getFlowsheetDisplayNames().keySet()) {
            add(found, config, config.getFlowSheet(name), true);
        }
        for (MeasurementFlowSheet scoped : config.getAllScopedFlowsheets()) {
            add(found, config, scoped, false);
        }
        return found;
    }

    private static void add(List<ManagedFlowsheet> found, MeasurementTemplateFlowSheetConfig config,
            MeasurementFlowSheet sheet, boolean clinicWide) {
        if (HEALTH_TRACKER.equals(sheet.getName())) {
            return;
        }
        Flowsheet setting = config.getFlowsheetSettings().get(sheet.getName());
        boolean custom = !clinicWide || sheet.isUploadedDefinition() || setting != null && !setting.isExternal();
        found.add(new ManagedFlowsheet(sheet.getName(), sheet.getDisplayName(), sheet.isUniversal(),
                sheet.getDxTriggersString(), sheet.getProgramTriggersString(), custom,
                setting == null || setting.isEnabled(), clinicWide));
    }
}
