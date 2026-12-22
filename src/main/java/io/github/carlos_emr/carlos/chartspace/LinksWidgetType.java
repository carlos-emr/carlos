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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The "Links" widget (#4349): eForms the provider uses often, one click each to start a new one for
 * the patient ({@code eform/efmformadd_data}). The same for every patient: it lists the chosen forms,
 * not the patient's data. Settings: {@code {"eforms": [<form id>, ...]}}, at most {@link #MAX_FORMS},
 * each kept only while it is an active eForm of the clinic. A form restricted to a role
 * ({@code _eform.<role type>}) is listed only for users whose live active roles may read it, as the
 * eForms box filters them ({@link ChartSpaceRoleChecks#canSeeEFormRole}). Requires {@code _eform} read for the patient; the eForm page checks the rest itself.
 *
 * @since 2026-12-03
 */
@Component
public class LinksWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "links";

    /** Most eForms one widget may list. */
    static final int MAX_FORMS = 40;

    /** The most eForm lookups one settings check makes. */
    static final int MAX_LOOKUPS = MAX_FORMS * 2;

    private final SecurityInfoManager securityInfoManager;
    private final EFormDao eForms;
    private final OscarAppointmentDao appointments;
    private final ChartSpaceRoleChecks roles;

    @Autowired
    public LinksWidgetType(SecurityInfoManager securityInfoManager, EFormDao eForms, OscarAppointmentDao appointments) {
        this(securityInfoManager, eForms, appointments, ChartSpaceRoleChecks.legacy(securityInfoManager));
    }

    /** Test seam: {@code roles} replaces the legacy role checks. */
    LinksWidgetType(SecurityInfoManager securityInfoManager, EFormDao eForms, OscarAppointmentDao appointments,
                    ChartSpaceRoleChecks roles) {
        this.appointments = appointments;
        this.securityInfoManager = securityInfoManager;
        this.eForms = eForms;
        this.roles = roles;
    }

    @Override
    public String typeId() {
        return TYPE_ID;
    }

    @Override
    public Optional<Map<String, Object>> cleanSettings(JsonNode settings) {
        JsonNode ids = settings == null ? null : settings.get("eforms");
        if (ids == null || !ids.isArray()) {
            return Optional.empty();
        }
        Set<Integer> kept = new LinkedHashSet<>();
        Set<Integer> seen = new HashSet<>();
        // Each form id still to keep is one eForm lookup, and settings are cleaned on every layout
        // read: repeats and malformed ids are skipped before any lookup, and the lookups stop at
        // MAX_LOOKUPS however many deleted or unknown forms were saved.
        int lookups = 0;
        for (JsonNode id : ids) {
            if (kept.size() >= MAX_FORMS || lookups >= MAX_LOOKUPS) {
                break;
            }
            if (!id.isInt() || id.intValue() <= 0 || !seen.add(id.intValue())) {
                continue;
            }
            lookups++;
            if (active(id.intValue()) != null) {
                kept.add(id.intValue());
            }
        }
        return kept.isEmpty() ? Optional.empty() : Optional.of(Map.of("eforms", List.copyOf(kept)));
    }

    @Override
    public String defaultTitle(Map<String, Object> settings) {
        return "Links";
    }

    /** The patient's records it shows are the eForms box's: that box's legacy gate applies too. */
    @Override
    public Optional<String> recordBlockId() {
        return Optional.of(EFormBlockLoader.BLOCK_ID);
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context, Map<String, Object> settings) {
        int patient = context.demographicNo();
        if (!securityInfoManager.hasPrivilege(context.loggedInInfo(), "_eform", "r", String.valueOf(patient))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        String visit = "";
        if (context.appointmentNo() != null && context.appointmentNo() > 0) {
            var appointment = appointments.find(context.appointmentNo().intValue());
            if (appointment != null && appointment.getDemographicNo() == patient && !"D".equals(appointment.getStatus())) {
                visit = "&appointment=" + context.appointmentNo();
            }
        }
        List<RowBlockDto.Row> rows = new ArrayList<>();
        Object ids = settings.get("eforms");
        if (ids instanceof List<?> list) {
            for (Object id : list) {
                EForm form = id instanceof Integer formId ? active(formId) : null;
                if (form == null || !allowed(form, context.loggedInInfo())) {
                    continue;
                }
                String name = form.getFormName() == null ? "" : form.getFormName();
                rows.add(new RowBlockDto.Row(name, "", "", form.getSubject() == null ? name : form.getSubject(),
                        "/eform/efmformadd_data?fid=" + form.getId() + "&demographic_no=" + patient + visit, List.of()));
            }
        }
        return RowBlockDto.of(rows);
    }

    /** @return the clinic's active eForms, for "Add a widget" */
    public List<EForm> activeForms() {
        return eForms.findByStatus(true);
    }

    private EForm active(int id) {
        EForm form = eForms.findById(id);
        return form != null && form.isCurrent() ? form : null;
    }

    private boolean allowed(EForm form, LoggedInInfo login) {
        String roleType = form.getRoleType();
        return roleType == null || roleType.isBlank() || roles.canSeeEFormRole(login, roleType);
    }
}
