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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.web.PreventionManagerViewModel.PreventionRow;

/**
 * Builds the {@link PreventionManagerViewModel} from the clinic's prevention notification settings.
 */
@Service
public class PreventionManagerViewModelAssembler {

    private static final String ALL_OFF = "master";
    private static final String CONFIRM_DISABLE_ALL =
            "Are you sure you want to disable this option?\n\n"
                    + "This will disable all prevention notifications from displaying on the appointment screen.";

    private final PreventionManager preventions;

    /**
     * Creates the assembler with the prevention manager.
     *
     * @param preventions PreventionManager source of configured and disabled prevention items
     */
    public PreventionManagerViewModelAssembler(PreventionManager preventions) {
        this.preventions = preventions;
    }

    /**
     * Assembles the notification settings view model.
     *
     * @return PreventionManagerViewModel ready for rendering
     */
    public PreventionManagerViewModel assemble() {
        List<String> disabled = preventions.getDisabledPreventions();
        boolean masterDisabled = disabled.contains(ALL_OFF);
        String revision = PreventionManager.selectionRevision(disabled);
        List<HashMap<String, String>> configured = preventions.getPreventionTypeDescList();
        List<PreventionRow> rows = new ArrayList<>();
        if (configured != null) {
            for (int index = 0; index < configured.size(); index++) {
                HashMap<String, String> entry = configured.get(index);
                String name = entry.get("name");
                rows.add(new PreventionRow(index, name, entry.get("desc"),
                        masterDisabled || disabled.contains(name)));
            }
        }
        return new PreventionManagerViewModel(revision, masterDisabled, rows, CONFIRM_DISABLE_ALL);
    }
}
