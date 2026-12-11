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

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ChartSpaceStoredLayoutDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.ChartSpaceStoredLayout;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Which ChartSpace layout a provider sees, and saving a customised one (#4349).
 *
 * <p>Resolution, first match wins:</p>
 * <ol>
 *   <li>the provider's own customised layout ({@code chartspace_layout}, scope {@code provider});</li>
 *   <li>the provider's preset choice: the {@code property} table under {@value #PROVIDER_PROPERTY}
 *       (Preferences &gt; eChart), where a blank means "use the clinic default";</li>
 *   <li>the clinic's customised default ({@code chartspace_layout}, scope {@code clinic});</li>
 *   <li>the clinic's preset choice: {@code SystemPreferences.chartspace_default_layout}
 *       (Administration &gt; eChart display settings);</li>
 *   <li>{@link ChartSpacePreset#DEFAULT}.</li>
 * </ol>
 * <p>Every stored value goes through {@link ChartSpaceLayoutValidator} on the way in and out; one
 * that is not valid is ignored, never trusted, and the next level applies. Choosing a different
 * preset in Preferences replaces the provider's customised layout, since the choice would
 * otherwise have no effect; the clinic's preset choice does the same for the clinic default
 * ({@code EchartClinicSettingsPersister}).</p>
 *
 * @since 2026-11-30
 */
@Service
public class ChartSpaceLayoutService {

    private static final Logger logger = MiscUtils.getLogger();

    /** The provider's own preset choice; also the Preferences page field name. */
    public static final String PROVIDER_PROPERTY = "chartspace_layout";

    /** Where a resolved layout came from. */
    public enum Source {
        /** The provider's own: customised on the page, or a preset chosen in Preferences &gt; eChart. */
        PROVIDER,
        /** The clinic default from Administration, or customised on the page by an administrator. */
        CLINIC,
        /** Nothing valid was chosen: {@link ChartSpacePreset#DEFAULT}. */
        BUILT_IN
    }

    /**
     * The layout a provider sees and where it came from.
     *
     * @param layout     the valid layout
     * @param source     whose it is
     * @param customised {@code true} when it was customised on the page rather than a preset as built
     */
    public record Resolved(ChartSpaceLayout layout, Source source, boolean customised) {

        /** @return the preset the layout started from, for its name */
        public ChartSpacePreset preset() {
            return ChartSpacePreset.fromId(layout.preset()).orElse(ChartSpacePreset.DEFAULT);
        }
    }

    /**
     * The clinic's preset choice as stored.
     *
     * @param preset        the clinic's preset, or {@link ChartSpacePreset#DEFAULT} when none is valid
     * @param chosen        whether a valid preset is stored
     * @param storedInvalid whether a value is stored that is not a known preset id
     */
    public record ClinicDefault(ChartSpacePreset preset, boolean chosen, boolean storedInvalid) {
    }

    private final UserPropertyDAO userPropertyDao;
    private final SystemPreferencesDao systemPreferencesDao;
    private final ChartSpaceStoredLayoutDao storedLayouts;
    private final ChartSpaceLayoutValidator validator;

    @Autowired
    public ChartSpaceLayoutService(UserPropertyDAO userPropertyDao, SystemPreferencesDao systemPreferencesDao,
                                   ChartSpaceStoredLayoutDao storedLayouts, ChartSpaceLayoutValidator validator) {
        this.userPropertyDao = userPropertyDao;
        this.systemPreferencesDao = systemPreferencesDao;
        this.storedLayouts = storedLayouts;
        this.validator = validator;
    }

    /** @return the clinic's preset choice and whether one is validly stored */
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
     * @return the provider's own valid preset choice, or empty when they use the clinic default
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
     * @return the layout they see, as described on the class
     */
    public Resolved resolve(String providerNo) {
        boolean provider = providerNo != null && !providerNo.isBlank();
        if (provider) {
            Optional<ChartSpaceLayout> own = read(storedLayouts.findProvider(providerNo));
            if (own.isPresent()) {
                return new Resolved(own.get(), Source.PROVIDER, true);
            }
            Optional<ChartSpacePreset> choice = providerChoice(providerNo);
            if (choice.isPresent()) {
                return new Resolved(validator.normalise(choice.get().layout()), Source.PROVIDER, false);
            }
        }
        Optional<ChartSpaceLayout> clinic = read(storedLayouts.findClinic());
        if (clinic.isPresent()) {
            return new Resolved(clinic.get(), Source.CLINIC, true);
        }
        ClinicDefault clinicPreset = clinicDefault();
        return clinicPreset.chosen()
                ? new Resolved(validator.normalise(clinicPreset.preset().layout()), Source.CLINIC, false)
                : new Resolved(validator.normalise(ChartSpacePreset.DEFAULT.layout()), Source.BUILT_IN, false);
    }

    /**
     * Stores a provider's preset choice from the Preferences page. A choice different from the
     * stored one also removes the provider's customised layout, so the new choice takes effect.
     *
     * @param providerNo the provider saving their own preferences
     * @param submitted  a preset id, or blank for "use the clinic default"; {@code null} (the field
     *                   was not sent) changes nothing
     * @return {@code true} when something was stored; {@code false} for {@code null} or an unknown
     *         id, which is ignored rather than stored
     */
    @Transactional
    public boolean saveProviderChoice(String providerNo, String submitted) {
        if (submitted == null || providerNo == null || providerNo.isBlank()) {
            return false;
        }
        String value;
        if (submitted.isBlank()) {
            value = "";
        } else {
            Optional<ChartSpacePreset> preset = ChartSpacePreset.fromId(submitted);
            if (preset.isEmpty()) {
                return false;
            }
            value = preset.get().id();
        }
        UserProperty previous = userPropertyDao.getProp(providerNo, PROVIDER_PROPERTY);
        String previousValue = previous == null || previous.getValue() == null ? "" : previous.getValue().trim();
        userPropertyDao.saveProp(providerNo, PROVIDER_PROPERTY, value);
        if (!previousValue.equals(value)) {
            storedLayouts.deleteProvider(providerNo);
        }
        return true;
    }

    /**
     * Switches a provider to a preset from the page's layout editor: stores the choice, as the
     * Preferences page does, and always removes their customised layout, so they see the preset as
     * built even when it was already their choice.
     *
     * @param providerNo the provider, who is also the one choosing
     * @param preset     the preset to switch to
     */
    @Transactional
    public void applyProviderPreset(String providerNo, ChartSpacePreset preset) {
        Objects.requireNonNull(providerNo, "A provider is required");
        Objects.requireNonNull(preset, "A preset is required");
        userPropertyDao.saveProp(providerNo, PROVIDER_PROPERTY, preset.id());
        storedLayouts.deleteProvider(providerNo);
    }

    /**
     * Saves a provider's customised layout.
     *
     * @param providerNo the provider, who is also the one saving
     * @param json       the submitted layout document
     * @return what was stored, or empty when the document was refused (nothing is stored)
     */
    @Transactional
    public Optional<ChartSpaceLayout> saveProviderLayout(String providerNo, String json) {
        Objects.requireNonNull(providerNo, "A provider is required");
        Optional<ChartSpaceLayout> layout = storable(validator.parseSubmitted(json));
        layout.ifPresent(valid -> storedLayouts.saveProvider(providerNo, ChartSpaceLayoutValidator.toJson(valid)));
        return layout;
    }

    /**
     * Checks a layout as {@link #saveProviderLayout} would, without storing it: the template editor
     * opened from a chart changes that chart's layout for as long as it is open, until the provider
     * saves.
     *
     * @param json the submitted layout document
     * @return the layout a save would store, or empty when it would be refused
     */
    public Optional<ChartSpaceLayout> checkLayout(String json) {
        return storable(validator.parseSubmitted(json));
    }

    /**
     * The version of a stored layout, for saves that must not overwrite a newer one: the time it
     * was last saved (to the microsecond), or empty when none is stored. A page keeps the version it
     * showed and sends it with its save; a different one means another window saved since.
     *
     * @param clinic     the clinic's layout, else the provider's own
     * @param providerNo the provider, for their own layout
     * @return the version, or {@code ""}
     */
    public String version(boolean clinic, String providerNo) {
        ChartSpaceStoredLayout stored = clinic ? storedLayouts.findClinic()
                : providerNo == null || providerNo.isBlank() ? null : storedLayouts.findProvider(providerNo);
        return stored == null || stored.getLastUpdateDate() == null ? "" : stored.getLastUpdateDate().toString();
    }

    /**
     * A layout only if it can be read back: the checked layout can be longer than the submitted
     * text (boxes the layout leaves out are added to "More boxes", default titles and the default
     * header filled in), and {@link ChartSpaceLayoutValidator#parse} refuses a stored document over
     * {@link ChartSpaceLayoutValidator#MAX_JSON_LENGTH}. Storing one would succeed and then be
     * ignored on every read, silently falling back to the clinic's layout, so it is refused instead.
     */
    static Optional<ChartSpaceLayout> storable(Optional<ChartSpaceLayout> layout) {
        return layout.filter(valid ->
                ChartSpaceLayoutValidator.toJson(valid).length() <= ChartSpaceLayoutValidator.MAX_JSON_LENGTH);
    }

    /**
     * A checked layout as a chart may show it before it is saved. The chart loads a widget's rows by
     * the widget's id from the saved layout ({@link ChartSpaceWidgetResolver}), and the editor gives
     * a new widget the lowest free id, so a widget taken out and another added would share an id:
     * the chart would show the saved widget's values (Latest BP) under the new one's title (Latest
     * A1C). Each widget whose id the saved layout gives to a different widget (another type or other
     * settings) is moved to an id neither layout uses, in the regions and box settings too.
     *
     * @param checked the layout a check answers
     * @param saved   the provider's layout as the chart resolves it
     * @return {@code checked}, or a copy with those widgets' ids changed
     */
    static ChartSpaceLayout separateWidgetIds(ChartSpaceLayout checked, ChartSpaceLayout saved) {
        Set<String> taken = new HashSet<>(saved.widgets().keySet());
        taken.addAll(checked.widgets().keySet());
        Map<String, String> renamed = new HashMap<>();
        Map<String, ChartSpaceWidget> widgets = new LinkedHashMap<>();
        int next = 1;
        for (Map.Entry<String, ChartSpaceWidget> entry : checked.widgets().entrySet()) {
            String id = entry.getKey();
            ChartSpaceWidget widget = entry.getValue();
            ChartSpaceWidget other = saved.widgets().get(id);
            if (other != null && !(other.type().equals(widget.type()) && other.settings().equals(widget.settings()))) {
                while (taken.contains("w" + next)) {
                    next++;
                }
                String fresh = "w" + next;
                taken.add(fresh);
                renamed.put(id, fresh);
                id = fresh;
            }
            widgets.put(id, widget);
        }
        if (renamed.isEmpty()) {
            return checked;
        }
        Map<String, ChartSpaceBoxSettings> boxes = new LinkedHashMap<>();
        checked.boxes().forEach((id, box) -> boxes.put(renamed.getOrDefault(id, id), box));
        return new ChartSpaceLayout(checked.version(), checked.preset(), renamedIds(checked.top(), renamed),
                renamedIds(checked.left(), renamed), renamedIds(checked.right(), renamed), boxes, widgets,
                checked.sizes(), checked.header());
    }

    private static List<String> renamedIds(List<String> ids, Map<String, String> renamed) {
        return ids.stream().map(id -> renamed.getOrDefault(id, id)).toList();
    }

    /**
     * A preset as {@link #applyProviderPreset} would show it, without storing the choice.
     *
     * @param preset the preset
     * @return its layout, checked
     */
    public ChartSpaceLayout presetLayout(ChartSpacePreset preset) {
        return validator.normalise(Objects.requireNonNull(preset, "A preset is required").layout());
    }

    /**
     * Saves the clinic's customised default.
     *
     * @param json      the submitted layout document
     * @param updatedBy the administrator saving it
     * @return what was stored, or empty when the document was refused (nothing is stored)
     */
    @Transactional
    public Optional<ChartSpaceLayout> saveClinicLayout(String json, String updatedBy) {
        Objects.requireNonNull(updatedBy, "An administrator is required");
        Optional<ChartSpaceLayout> layout = storable(validator.parseSubmitted(json));
        layout.ifPresent(valid -> storedLayouts.saveClinic(ChartSpaceLayoutValidator.toJson(valid), updatedBy));
        return layout;
    }

    /**
     * Removes a provider's customised layout; they see their preset choice or the clinic default again.
     *
     * @param providerNo the provider
     */
    @Transactional
    public void resetProviderLayout(String providerNo) {
        storedLayouts.deleteProvider(providerNo);
    }

    /** Removes the clinic's customised default; the clinic's preset choice applies again. */
    @Transactional
    public void resetClinicLayout() {
        storedLayouts.deleteClinic();
    }

    private Optional<ChartSpaceLayout> read(ChartSpaceStoredLayout stored) {
        if (stored == null) {
            return Optional.empty();
        }
        Optional<ChartSpaceLayout> layout = validator.parse(stored.getLayoutJson());
        if (layout.isEmpty()) {
            // No identifiers: the scope says which level was skipped.
            logger.warn("Ignoring a stored ChartSpace layout that is not valid (scope {})", stored.getScope());
        }
        return layout;
    }
}
