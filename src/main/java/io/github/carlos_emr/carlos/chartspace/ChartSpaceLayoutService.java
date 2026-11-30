/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * Which ChartSpace layout a provider sees (#4349): their own choice, else the clinic default, else
 * {@link ChartSpacePreset#DEFAULT}.
 *
 * <p>The provider's choice is stored per provider in the {@code property} table under
 * {@value #PROVIDER_PROPERTY} (Preferences &gt; eChart); a blank value means "use the clinic
 * default". The clinic default is stored in {@code SystemPreferences} under
 * {@code chartspace_default_layout} (Administration &gt; eChart display settings). Both hold a
 * {@link ChartSpacePreset} id. A stored value that is not a known id is ignored, never trusted, and
 * the next level applies.</p>
 *
 * @since 2026-11-30
 */
@Service
public class ChartSpaceLayoutService {

    /** The provider's own layout choice; also the Preferences page field name. */
    public static final String PROVIDER_PROPERTY = "chartspace_layout";

    /** Where a resolved layout came from. */
    public enum Source {
        /** The provider chose it in Preferences &gt; eChart. */
        PROVIDER,
        /** The clinic default from Administration. */
        CLINIC,
        /** Nothing valid was chosen: {@link ChartSpacePreset#DEFAULT}. */
        BUILT_IN
    }

    /**
     * The layout a provider sees and where it came from.
     *
     * @param preset the layout preset
     * @param source who chose it
     */
    public record Resolved(ChartSpacePreset preset, Source source) {
    }

    /**
     * The clinic default as stored.
     *
     * @param preset        the clinic default, or {@link ChartSpacePreset#DEFAULT} when none is valid
     * @param chosen        whether a valid clinic default is stored
     * @param storedInvalid whether a value is stored that is not a known preset id
     */
    public record ClinicDefault(ChartSpacePreset preset, boolean chosen, boolean storedInvalid) {
    }

    private final UserPropertyDAO userPropertyDao;
    private final SystemPreferencesDao systemPreferencesDao;

    @Autowired
    public ChartSpaceLayoutService(UserPropertyDAO userPropertyDao, SystemPreferencesDao systemPreferencesDao) {
        this.userPropertyDao = userPropertyDao;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /** @return the clinic default and whether one is validly stored */
    public ClinicDefault clinicDefault() {
        SystemPreferences stored = systemPreferencesDao.findPreferenceByName(
                SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout);
        String value = stored == null ? null : stored.getValue();
        Optional<ChartSpacePreset> preset = ChartSpacePreset.fromId(value);
        boolean invalid = preset.isEmpty() && value != null && !value.isBlank();
        return new ClinicDefault(preset.orElse(ChartSpacePreset.DEFAULT), preset.isPresent(), invalid);
    }

    /**
     * @param providerNo the provider
     * @return the provider's own valid choice, or empty when they use the clinic default
     */
    public Optional<ChartSpacePreset> providerChoice(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return Optional.empty();
        }
        UserProperty stored = userPropertyDao.getProp(providerNo, PROVIDER_PROPERTY);
        return ChartSpacePreset.fromId(stored == null ? null : stored.getValue());
    }

    /**
     * @param providerNo the signed-in provider
     * @return the layout they see: their choice, else the clinic default, else the built-in default
     */
    public Resolved resolve(String providerNo) {
        Optional<ChartSpacePreset> own = providerChoice(providerNo);
        if (own.isPresent()) {
            return new Resolved(own.get(), Source.PROVIDER);
        }
        ClinicDefault clinic = clinicDefault();
        return clinic.chosen() ? new Resolved(clinic.preset(), Source.CLINIC)
                : new Resolved(ChartSpacePreset.DEFAULT, Source.BUILT_IN);
    }

    /**
     * Stores a provider's choice from the Preferences page.
     *
     * @param providerNo the provider saving their own preferences
     * @param submitted  a preset id, or blank for "use the clinic default"; {@code null} (the field
     *                   was not sent) changes nothing
     * @return {@code true} when something was stored; {@code false} for {@code null} or an unknown
     *         id, which is ignored rather than stored
     */
    public boolean saveProviderChoice(String providerNo, String submitted) {
        if (submitted == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        if (submitted.isBlank()) {
            userPropertyDao.saveProp(providerNo, PROVIDER_PROPERTY, "");
            return true;
        }
        Optional<ChartSpacePreset> preset = ChartSpacePreset.fromId(submitted);
        if (preset.isEmpty()) {
            return false;
        }
        userPropertyDao.saveProp(providerNo, PROVIDER_PROPERTY, preset.get().id());
        return true;
    }
}
