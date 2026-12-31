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
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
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
package io.github.carlos_emr.carlos.provider.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference.EformLink;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferencePersister;
import io.github.carlos_emr.carlos.phone.PhoneFormResult;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.prescript.util.RxInteractionWarningLevelResolver;
import io.github.carlos_emr.carlos.provider.web.ProviderPreferencesForm;

/**
 * Stores what a provider has entered on the Preferences page: the row of the provider in {@code ProviderPreference} and the
 * settings that are pairs of a name and a value. All of it is stored, or nothing.
 *
 * <p>The row of the provider is locked first, so that two saves in the same moment do not both add what is not stored yet.
 * Each statement reads what is committed by then, which {@link ChartSpaceLayoutService#saveProviderChoice} needs for its
 * own locks.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ProviderPreferenceService {

    private static final int LONGEST_PERIOD = 120;

    private final ProviderPreferenceDao preferences;
    private final UserPropertyDAO properties;
    private final PhoneOriginalDao phoneOriginals;
    private final ProviderDao providers;
    private final EFormDao eForms;
    private final EchartDisplayPreferencePersister chartSettings;
    private final ChartSpaceLayoutService chartLayouts;

    public ProviderPreferenceService(ProviderPreferenceDao preferences, UserPropertyDAO properties,
            PhoneOriginalDao phoneOriginals, ProviderDao providers, EFormDao eForms,
            EchartDisplayPreferencePersister chartSettings, ChartSpaceLayoutService chartLayouts) {
        this.preferences = preferences;
        this.properties = properties;
        this.phoneOriginals = phoneOriginals;
        this.providers = providers;
        this.eForms = eForms;
        this.chartSettings = chartSettings;
        this.chartLayouts = chartLayouts;
    }

    /**
     * What has become of a form.
     *
     * @param stored      the preferences as they are stored, {@code null} if a phone number was refused and nothing is stored
     * @param phones      the numbers of the form, checked
     * @param phoneLabels the text key of each number of the form
     */
    public record Outcome(ProviderPreference stored, PhoneFormResult phones, Map<String, String> phoneLabels) {
    }

    /** Whether the provider whose ticklers are asked about exists, or nobody is named. */
    public boolean knowsTicklerProvider(ProviderPreferencesForm form) {
        return form.warnsForProvider() == null || providers.providerExists(form.warnsForProvider());
    }

    /**
     * @param form  a form that keeps its rules
     * @param chart the settings of the chart that were sent, by their names
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Outcome save(String providerNo, ProviderPreferencesForm form, Map<String, String> chart) {
        properties.lockProviderPreferences(providerNo);
        ProviderPhoneProperties phones = new ProviderPhoneProperties(properties, phoneOriginals, providerNo);
        if (form.whole()) {
            form.phones().forEach(phones::add);
        }
        PhoneFormResult checked = phones.check();
        if (checked.refused()) {
            return new Outcome(null, checked, phones.labels());
        }
        ProviderPreference stored = change(providerNo, preference -> apply(form, preference));
        if (form.whole()) {
            phones.save(checked);
            form.settings().forEach((name, value) -> properties.saveProp(providerNo, name, value));
            chartSettings.persist(providerNo, chart::get);
            if (form.changesChartLayout()) {
                chartLayouts.saveProviderChoice(providerNo, form.chartLayout());
            }
        }
        if (form.warnsForProvider() != null) {
            properties.saveProp(providerNo, UserProperty.PROVIDER_FOR_TICKLER_WARNING, form.warnsForProvider());
        }
        return new Outcome(stored, checked, phones.labels());
    }

    /** @param level from 0, which shows all interactions, to 4, which shows none */
    @Transactional
    public void saveInteractionWarningLevel(String providerNo, String level) {
        properties.lockProviderPreferences(providerNo);
        properties.saveProp(providerNo, RxInteractionWarningLevelResolver.PROPERTY_NAME, level);
    }

    /**
     * Stores the default diagnostic code from the window that has only this setting. An empty value leaves what is stored.
     *
     * @param ticklerWindow whether the window for new ticklers opens, {@code enabled} or {@code disabled}
     * @throws IllegalArgumentException if the code does not fit into its column
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void saveDefaultDxCode(String providerNo, String dxCode, String ticklerWindow) {
        String code = StringUtils.trimToNull(dxCode);
        if (!ProviderPreference.defaultDxCodeFits(code)) {
            throw new IllegalArgumentException("Default diagnostic code too long");
        }
        properties.lockProviderPreferences(providerNo);
        change(providerNo, preference -> {
            setIfGiven(dxCode, preference::setDefaultDxCode);
            setIfGiven(ticklerWindow, preference::setNewTicklerWarningWindow);
        });
    }

    /** @return a copy of the stored row, for the session copy that the schedule and the appointment pages read */
    private ProviderPreference change(String providerNo, Consumer<ProviderPreference> change) {
        ProviderPreference preference = preferences.findForUpdate(providerNo);
        if (preference == null) {
            preference = ProviderPreference.orDefaults(null, providerNo);
            change.accept(preference);
            preferences.persist(preference);
        } else {
            change.accept(preference);
            preferences.merge(preference);
        }
        return ProviderPreference.copyOf(preference);
    }

    private void apply(ProviderPreferencesForm form, ProviderPreference preference) {
        if (form.hasHours()) {
            preference.setStartHour(ProviderPreferencesForm.number(form.startHour()));
            preference.setEndHour(ProviderPreferencesForm.number(form.endHour()));
        }
        Integer period = ProviderPreferencesForm.number(form.everyMin());
        if (period != null) {
            preference.setEveryMin(Math.clamp(period, 1, LONGEST_PERIOD));
        }
        Integer linkNameLength = ProviderPreferencesForm.number(form.linkNameLength());
        if (linkNameLength != null) {
            preference.setAppointmentScreenLinkNameDisplayLength(linkNameLength);
        }
        setIfGiven(form.billingForm(), preference::setDefaultServiceType);
        setIfGiven(form.colourTemplate(), preference::setColourTemplate);
        setIfGiven(form.dxCode(), preference::setDefaultDxCode);
        setIfGiven(form.groupNo(), preference::setMyGroupNo);
        if (form.whole()) {
            applyWholePage(form, preference);
        }
    }

    /** Only the whole page shows what is stored. A field that was emptied there, and a box without a tick, are meant so. */
    private void applyWholePage(ProviderPreferencesForm form, ProviderPreference preference) {
        // The schedule shows its default view only for a group that is null, not for an empty one.
        if (isEmptied(form.dxCode())) {
            preference.setDefaultDxCode(null);
        }
        if (isEmptied(form.groupNo())) {
            preference.setMyGroupNo(null);
        }
        preference.setPrintQrCodeOnPrescriptions(form.prescriptionQrCodes() != null);
        preference.getAppointmentScreenForms().clear();
        preference.getAppointmentScreenForms().addAll(orNone(form.encounterForms()));
        preference.getAppointmentScreenEForms().clear();
        // An eForm that was removed since the page was drawn is left out.
        orNone(form.eForms()).stream().filter(Objects::nonNull).map(eForms::find).filter(Objects::nonNull)
                .map(ProviderPreferenceService::link).forEach(preference.getAppointmentScreenEForms()::add);
    }

    private static EformLink link(EForm eForm) {
        return new EformLink(eForm.getId(), eForm.getFormName());
    }

    private static <T> List<T> orNone(List<T> sent) {
        return sent == null ? List.of() : sent;
    }

    private static boolean isEmptied(String sent) {
        return sent != null && sent.isBlank();
    }

    private static void setIfGiven(String sent, Consumer<String> setting) {
        String value = StringUtils.trimToNull(sent);
        if (value != null) {
            setting.accept(value);
        }
    }
}
