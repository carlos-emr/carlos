/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.EformLink;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Choice;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferenceViewModel.Link;

/**
 * Collects what the Preferences page shows of the stored row of a provider. For a provider without a row these are the
 * values that a new row would have.
 *
 * @since 2026-12-31
 */
@Service
public class ProviderPreferenceViewModelAssembler {

    // An older row may have no value in these columns.
    private static final int FIRST_HOUR = 8;
    private static final int LAST_HOUR = 18;

    private final ProviderPreferenceDao preferences;
    private final EncounterFormDao encounterForms;
    private final EFormDao eForms;

    public ProviderPreferenceViewModelAssembler(ProviderPreferenceDao preferences, EncounterFormDao encounterForms,
            EFormDao eForms) {
        this.preferences = preferences;
        this.encounterForms = encounterForms;
        this.eForms = eForms;
    }

    ProviderPreferenceViewModel assemble(String providerNo, ScheduleShownForm shown) {
        ProviderPreference stored = ProviderPreference.orDefaults(preferences.find(providerNo), providerNo);
        return new ProviderPreferenceViewModel(
                shown.startHourOr(Objects.requireNonNullElse(stored.getStartHour(), FIRST_HOUR)),
                shown.endHourOr(Objects.requireNonNullElse(stored.getEndHour(), LAST_HOUR)),
                shown.everyMinOr(ProviderPreference.slotMinutes(stored)),
                shown.groupNoOr(Objects.toString(stored.getMyGroupNo(), "")),
                stored.getDefaultServiceType(),
                Objects.toString(stored.getDefaultDxCode(), ""),
                stored.isPrintQrCodeOnPrescriptions(),
                stored.getAppointmentScreenLinkNameDisplayLength(),
                encounterForms(stored), eForms(stored), quickLinks(stored));
    }

    /**
     * Builds the view model for the standalone default diagnostic code window. Reads only the signed-in provider's
     * stored preference so a request parameter cannot disclose another provider's default code.
     *
     * @param signedInProviderNo   String provider number of the signed-in user
     * @param ticklerWarningWindow String optional {@code new_tickler_warning_window} parameter value
     * @return ProviderDefaultDxCodeViewModel immutable model for {@code provider/providerDefaultDxCode.jsp}
     * @since 2026-12-31
     */
    ProviderDefaultDxCodeViewModel assembleDefaultDxCode(String signedInProviderNo, String ticklerWarningWindow) {
        ProviderPreference stored = signedInProviderNo == null ? null : preferences.find(signedInProviderNo);
        String defaultDxCode = stored == null ? "" : Objects.toString(stored.getDefaultDxCode(), "");
        if ("null".equalsIgnoreCase(defaultDxCode)) {
            defaultDxCode = "";
        }
        return new ProviderDefaultDxCodeViewModel(
                Objects.toString(signedInProviderNo, ""),
                Objects.toString(ticklerWarningWindow, ""),
                defaultDxCode,
                ProviderPreference.DEFAULT_DX_CODE_MAX_LENGTH);
    }

    private List<Choice> encounterForms(ProviderPreference stored) {
        Set<String> ticked = new HashSet<>(stored.getAppointmentScreenForms());
        return encounterForms.findAll().stream().sorted(EncounterForm.FORM_NAME_COMPARATOR)
                .map(form -> new Choice(form.getFormName(), form.getFormName(), ticked.contains(form.getFormName())))
                .toList();
    }

    private List<Choice> eForms(ProviderPreference stored) {
        Set<Integer> ticked = stored.getAppointmentScreenEForms().stream().map(EformLink::getAppointmentScreenEForm)
                .collect(Collectors.toSet());
        return eForms.findAll(true).stream().sorted(EForm.FORM_NAME_COMPARATOR)
                .map(form -> new Choice(String.valueOf(form.getId()), form.getFormName(), ticked.contains(form.getId())))
                .toList();
    }

    private static List<Link> quickLinks(ProviderPreference stored) {
        return stored.getAppointmentScreenQuickLinks().stream()
                .map(link -> new Link(Objects.toString(link.getName(), ""), Objects.toString(link.getUrl(), "")))
                .toList();
    }
}
