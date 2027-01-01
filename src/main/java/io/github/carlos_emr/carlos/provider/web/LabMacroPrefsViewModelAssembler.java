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
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/setLabMacroPrefs.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.provider.web.LabMacroPrefsViewModel.MacroRow;
import io.github.carlos_emr.carlos.provider.web.LabMacroPrefsViewModel.ProviderOption;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link LabMacroPrefsViewModel} from the provider's stored macro JSON and active provider list.
 *
 * @since 2026-12-31
 */
@Service
public class LabMacroPrefsViewModelAssembler {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ProviderDao providerDao;
    private final UserPropertyDAO userPropertyDao;

    /**
     * Creates a new assembler.
     *
     * @param providerDao     ProviderDao used to load active providers for tickler assignment
     * @param userPropertyDao UserPropertyDAO used to load stored lab macro JSON
     */
    public LabMacroPrefsViewModelAssembler(ProviderDao providerDao, UserPropertyDAO userPropertyDao) {
        this.providerDao = providerDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Builds the view model for the Lab Macro Preferences page.
     *
     * @param providerNo        String the signed-in provider number
     * @param status            String save status ({@code "success"}, {@code "error"}, {@code "tooLong"}), or {@code null}
     * @param submittedJson     String rejected JSON submitted by the user, or {@code null}
     * @param labMacroLength    Integer character length when {@code status} is {@code "tooLong"}, or {@code null}
     * @param labMacroMaxLength Integer max allowed character length when {@code status} is {@code "tooLong"}, or {@code null}
     * @return LabMacroPrefsViewModel immutable page model for {@code provider/setLabMacroPrefs.jsp}
     */
    public LabMacroPrefsViewModel assemble(
            String providerNo,
            String status,
            String submittedJson,
            Integer labMacroLength,
            Integer labMacroMaxLength) {
        List<ProviderOption> providers = loadProviders();
        UserProperty property = userPropertyDao.getProp(providerNo, UserProperty.LAB_MACRO_JSON);
        String storedJson = (property != null && property.getValue() != null) ? property.getValue() : "";

        // Show submitted macros in the form rows only when they were merely too long; invalid JSON goes to the raw editor.
        String formJson = submittedJson == null ? storedJson : ("tooLong".equals(status) ? submittedJson : "");
        boolean rawEditorOpen = submittedJson != null && formJson.isEmpty();
        boolean parseError = false;
        List<MacroRow> macroRows = new ArrayList<>();

        if (!formJson.isEmpty()) {
            try {
                JsonNode root = MAPPER.readTree(formJson);
                if (root != null && root.isArray()) {
                    for (JsonNode macro : root) {
                        macroRows.add(toMacroRow(macro));
                    }
                } else {
                    rawEditorOpen = true;
                }
            } catch (IOException e) {
                rawEditorOpen = true;
                parseError = true;
                MiscUtils.getLogger().error("Invalid JSON for lab macros", e);
            }
        }

        String rawJsonValue = submittedJson != null ? submittedJson : storedJson;
        return new LabMacroPrefsViewModel(
                status,
                labMacroLength,
                labMacroMaxLength,
                parseError,
                rawEditorOpen,
                rawJsonValue,
                macroRows,
                providers);
    }

    private List<ProviderOption> loadProviders() {
        List<Provider> activeProviders = providerDao.getActiveProviders();
        if (activeProviders == null || activeProviders.isEmpty()) {
            return List.of();
        }
        return activeProviders.stream()
                .map(p -> new ProviderOption(
                        Objects.toString(p.getProviderNo(), ""),
                        Objects.toString(p.getFullName(), "")))
                .toList();
    }

    private static MacroRow toMacroRow(JsonNode macro) {
        String name = macro.path("name").asText("");
        String comment = "";
        String ticklerTo = "";
        String message = "";
        String quantity = "0";
        String timeUnits = "1";

        JsonNode acknowledge = macro.path("acknowledge");
        if (!acknowledge.isMissingNode()) {
            comment = acknowledge.path("comment").asText("");
        }

        JsonNode tickler = macro.path("tickler");
        if (!tickler.isMissingNode()) {
            ticklerTo = tickler.path("taskAssignedTo").asText("");
            message = tickler.path("message").asText("");
            if (tickler.has("quantity") && tickler.has("timeUnits")) {
                quantity = tickler.path("quantity").asText("");
                timeUnits = tickler.path("timeUnits").asText("");
            }
        }

        return new MacroRow(name, comment, message, ticklerTo, quantity, timeUnits);
    }
}
