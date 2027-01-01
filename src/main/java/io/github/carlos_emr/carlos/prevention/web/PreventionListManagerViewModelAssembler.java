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
import java.util.Locale;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.prevention.web.PreventionListManagerViewModel.PreventionItem;
import io.github.carlos_emr.carlos.prevention.web.PreventionListManagerViewModel.Settings;
import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Builds the {@link PreventionListManagerViewModel} from the clinic's prevention configuration.
 */
@Service
public class PreventionListManagerViewModelAssembler {

    private final PreventionManager preventions;

    /**
     * Creates the assembler with the prevention manager.
     *
     * @param preventions PreventionManager source of configured and hidden prevention items
     */
    public PreventionListManagerViewModelAssembler(PreventionManager preventions) {
        this.preventions = preventions;
    }

    /**
     * Assembles the view model for the given locale.
     *
     * @param locale Locale resolved for the current request
     * @return PreventionListManagerViewModel ready for rendering
     */
    public PreventionListManagerViewModel assemble(Locale locale) {
        List<HashMap<String, String>> configured = preventions.getPreventionTypeDescList();
        List<PreventionItem> items = new ArrayList<>();
        if (configured != null) {
            for (HashMap<String, String> entry : configured) {
                String name = entry.get("name");
                String id = name == null ? "" : name.replaceAll("\\s+", "").replace("[", "").replace("]", "");
                items.add(new PreventionItem(id, name, entry.get("desc")));
            }
        }
        String hidden = preventions.getCustomPreventionItems();
        Settings settings = new Settings(
                LocaleUtils.getMessage(locale, "oscarprevention.preventionlistmanager.available"),
                LocaleUtils.getMessage(locale, "oscarprevention.preventionlistmanager.removed"),
                "Hide the following prevention(s):",
                "Make all preventions available.");
        return new PreventionListManagerViewModel(items, hidden == null ? "" : hidden, settings);
    }
}
