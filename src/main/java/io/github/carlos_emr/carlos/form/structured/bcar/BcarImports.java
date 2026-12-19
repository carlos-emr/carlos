/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Existing attachment import actions. Only the authorized attachments screen receives encounter notes. */
final class BcarImports {
    private BcarImports() {}

    static Opening include(LoggedInInfo actor, int patient, Opening opening, BcarWorkflow workflow) {
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        if (!security.hasPrivilege(actor, "_eChart", "r", patient)) {
            // The attachments themselves remain available without chart imports.
            var context = new HashMap<>(opening.context());
            context.put("importsUnavailable", true);
            return new Opening(opening.created(), opening.studyId(), opening.fingerprint(), opening.values(),
                    opening.extensionKeys(), context, opening.issues(), opening.readOnly());
        }
        String provider = actor.getLoggedInProviderNo();
        var preference = SpringUtils.getBean(UserPropertyDAO.class)
                .getProp(provider, UserProperty.CONSULTATION_REQ_PASTE_FMT);
        boolean single = preference == null || preference.getValue() == null
                || "single".equalsIgnoreCase(preference.getValue());
        var manager = SpringUtils.getBean(CaseManagementManager.class);
        var imports = new HashMap<String, List<Map<String, String>>>();
        for (var entry : workflow.imports().entrySet()) {
            var actions = new ArrayList<Map<String, String>>();
            for (var button : entry.getValue()) {
                if (!button.code().isEmpty()) {
                    String note = manager.listNotes(button.code(), provider, Integer.toString(patient));
                    actions.add(Map.of("label", button.label(), "note", single ? StringUtils.lineBreaks(note) : note));
                } else {
                    actions.add(Map.of("label", button.label(), "method", button.method()));
                }
            }
            imports.put(entry.getKey(), List.copyOf(actions));
        }
        var context = new HashMap<>(opening.context());
        context.put("demographicNo", patient);
        context.put("importUrl", "/oscarConsultationRequest/consultationClinicalData");
        context.put("imports", Map.copyOf(imports));
        return new Opening(opening.created(), opening.studyId(), opening.fingerprint(), opening.values(),
                opening.extensionKeys(), context, opening.issues(), opening.readOnly());
    }
}
