/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import java.util.Objects;
import java.util.Optional;

import org.apache.commons.codec.digest.DigestUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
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
     * The layout a provider sees, where it came from, and the versions of the stored layouts it was
     * resolved from. The versions are computed from the very values the layout was resolved from
     * (one read of each), so a page is never given an older layout paired with a newer version,
     * which would let its next save pass the stale-save check and overwrite the newer layout.
     *
     * @param layout      the valid layout
     * @param source      whose it is
     * @param customised  {@code true} when it was customised on the page rather than a preset as built
     * @param unavailable a stored layout or some of its widgets could not be used
     * @param versions    the versions of the provider's and the clinic's stored layouts it was read from
     */
    public record Resolved(ChartSpaceLayout layout, Source source, boolean customised, boolean unavailable,
                           Versions versions) {

        public Resolved(ChartSpaceLayout layout, Source source, boolean customised) {
            this(layout, source, customised, false);
        }

        public Resolved(ChartSpaceLayout layout, Source source, boolean customised, boolean unavailable) {
            this(layout, source, customised, unavailable, Versions.NONE);
        }

        /** @return the preset the layout started from, for its name */
        public ChartSpacePreset preset() {
            return ChartSpacePreset.fromId(layout.preset()).orElse(ChartSpacePreset.DEFAULT);
        }

        /** @return whether the layout is the clinic's (or the built-in one), not the provider's own */
        public boolean inherited() {
            return source != Source.PROVIDER;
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

    /**
     * The versions of the stored layouts a page shows, which its saves send back ({@code basedOn}) so
     * a save never silently replaces a layout another window saved since (#4349).
     *
     * <p>A version is a digest of the stored text and preset choice, not their save time, which the
     * table keeps only to the second: two saves in one second would otherwise share a version. Equal
     * layouts share one, which is right, since replacing one with the other loses nothing. Nothing
     * stored is {@code ""}.</p>
     *
     * @param provider the provider's own layout and preset choice
     * @param clinic   the clinic's layout and preset choice
     */
    public record Versions(String provider, String clinic) {
        /** Nothing stored for either. */
        public static final Versions NONE = new Versions("", "");
    }

    /** What a guarded write did. */
    public enum WriteStatus {
        /** Stored (or removed) as asked. */
        STORED,
        /** Not stored: the page's version is not the stored one (or it sent none). */
        CONFLICT,
        /** Not stored: the submitted document was refused. */
        REFUSED
    }

    /**
     * The outcome of a guarded write and, read in the same transaction after it, what the provider
     * now sees with its versions.
     *
     * @param status what the write did
     * @param now    the provider's layout after it, with the versions it was read from
     */
    public record Written(WriteStatus status, Resolved now) {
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
     * @return the layout they see, as described on the class, with the versions it was resolved from
     */
    @Transactional(readOnly = true)
    public Resolved resolve(String providerNo) {
        boolean hasProvider = providerNo != null && !providerNo.isBlank();
        ChartSpaceStoredLayout own = hasProvider ? storedLayouts.findProvider(providerNo) : null;
        ChartSpaceStoredLayout clinic = storedLayouts.findClinic();
        return resolve(new Stored(hasProvider, json(own), hasProvider ? providerChoice(providerNo) : Optional.empty(),
                json(clinic), clinicDefault()));
    }

    /**
     * Everything that decides a provider's layout, each read once: the layout and the versions are
     * both computed from these values.
     */
    private record Stored(boolean hasProvider, String providerJson, Optional<ChartSpacePreset> providerChoice,
                          String clinicJson, ClinicDefault clinicDefault) {

        Versions versions() {
            String provider = hasProvider ? version(providerJson, providerChoice.map(ChartSpacePreset::id).orElse("")) : "";
            return new Versions(provider,
                    version(clinicJson, clinicDefault.chosen() ? clinicDefault.preset().id() : ""));
        }
    }

    private Resolved resolve(Stored stored) {
        Versions versions = stored.versions();
        boolean unavailable = false;
        if (stored.hasProvider()) {
            var own = read(stored.providerJson(), ChartSpaceStoredLayout.SCOPE_PROVIDER);
            unavailable = own.unavailable();
            if (own.layout().isPresent()) {
                return new Resolved(own.layout().get(), Source.PROVIDER, true, unavailable, versions);
            }
            if (stored.providerChoice().isPresent()) {
                return new Resolved(validator.normalise(stored.providerChoice().get().layout()), Source.PROVIDER, false,
                        unavailable, versions);
            }
        }
        var clinic = read(stored.clinicJson(), ChartSpaceStoredLayout.SCOPE_CLINIC);
        unavailable |= clinic.unavailable();
        if (clinic.layout().isPresent()) {
            return new Resolved(clinic.layout().get(), Source.CLINIC, true, unavailable, versions);
        }
        ClinicDefault clinicPreset = stored.clinicDefault();
        Source source = clinicPreset.chosen() ? Source.CLINIC : Source.BUILT_IN;
        return new Resolved(validator.normalise(clinicPreset.preset().layout()), source, false, unavailable, versions);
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
    // READ_COMMITTED avoids InnoDB gap locks on missed SELECT ... FOR UPDATE lookups against
    // uq_chartspace_layout_owner, which otherwise deadlock (MySQL 1213) concurrent first saves.
    @Transactional(isolation = Isolation.READ_COMMITTED)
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
        // Serialised with the layout editor's guarded writes, which version this choice too.
        storedLayouts.lockProvider(providerNo);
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
     * built even when it was already their choice. Guarded as {@link #saveProviderLayout}.
     *
     * @param providerNo the provider, who is also the one choosing
     * @param preset     the preset to switch to
     * @param basedOn    the provider version the page showed
     * @return the outcome and what the provider now sees
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Written applyProviderPreset(String providerNo, ChartSpacePreset preset, String basedOn) {
        Objects.requireNonNull(providerNo, "A provider is required");
        Objects.requireNonNull(preset, "A preset is required");
        Stored before = lockedProvider(providerNo);
        if (!Objects.equals(basedOn, before.versions().provider())) {
            return new Written(WriteStatus.CONFLICT, resolve(before));
        }
        userPropertyDao.saveProp(providerNo, PROVIDER_PROPERTY, preset.id());
        storedLayouts.deleteProvider(providerNo);
        return new Written(WriteStatus.STORED, resolve(providerNo));
    }

    /**
     * Saves a provider's customised layout, unless another window has changed what the page showed
     * since (#4349). The check and the write are one step: everything deciding the provider's layout
     * is locked ({@link ChartSpaceStoredLayoutDao#lockProvider}) before the versions are compared, so
     * two saves based on the same version cannot both pass; a first layout is created with a plain
     * insert, which the unique owner key refuses for the second of two concurrent first saves.
     *
     * <p>The page's basis is the provider's version and, while the layout it showed was the clinic's
     * (they have no layout or preset of their own), the clinic's version too: a provider editing the
     * inherited clinic layout must not store a copy of a clinic layout an administrator has replaced
     * since. A missing version ({@code null}, an older page) is a conflict.</p>
     *
     * @param providerNo    the provider, who is also the one saving
     * @param json          the submitted layout document
     * @param basedOn       the provider version the page showed
     * @param clinicBasedOn the clinic version the page showed
     * @return the outcome and what the provider now sees
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Written saveProviderLayout(String providerNo, String json, String basedOn, String clinicBasedOn) {
        Objects.requireNonNull(providerNo, "A provider is required");
        Stored before = lockedProvider(providerNo);
        Versions current = before.versions();
        boolean inherited = resolve(before).inherited();
        if (!Objects.equals(basedOn, current.provider()) || (inherited && !Objects.equals(clinicBasedOn, current.clinic()))) {
            return new Written(WriteStatus.CONFLICT, resolve(before));
        }
        Optional<ChartSpaceLayout> layout = validator.parseSubmitted(json)
                .filter(valid -> !read(before.providerJson(), ChartSpaceStoredLayout.SCOPE_PROVIDER).unavailable());
        if (layout.isEmpty()) {
            return new Written(WriteStatus.REFUSED, resolve(before));
        }
        String stored = ChartSpaceLayoutValidator.toJson(layout.get());
        if (before.providerJson() == null) {
            storedLayouts.createProvider(providerNo, stored);
        } else {
            storedLayouts.saveProvider(providerNo, stored);
        }
        return new Written(WriteStatus.STORED, resolve(providerNo));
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
        return validator.parseSubmitted(json);
    }

    private static String version(String layoutJson, String presetId) {
        if (layoutJson == null && presetId.isEmpty()) {
            return "";
        }
        // The first 128 bits of a SHA-256 digest: ample to tell two stored layouts apart.
        return DigestUtils.sha256Hex(presetId + "\n" + (layoutJson == null ? "" : layoutJson)).substring(0, 32);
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
     * Saves the clinic's customised default, guarded as {@link #saveProviderLayout}: the clinic's
     * layout row is locked before its version is compared, and a first one is created with a plain
     * insert.
     *
     * @param json      the submitted layout document
     * @param updatedBy the administrator saving it, who is also whose layout is answered
     * @param basedOn   the clinic version the page showed
     * @return the outcome and what the administrator now sees
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Written saveClinicLayout(String json, String updatedBy, String basedOn) {
        Objects.requireNonNull(updatedBy, "An administrator is required");
        String locked = storedLayouts.lockClinic();
        String current = version(locked, clinicPresetId());
        if (!Objects.equals(basedOn, current)) {
            return new Written(WriteStatus.CONFLICT, resolve(updatedBy));
        }
        Optional<ChartSpaceLayout> layout = validator.parseSubmitted(json)
                .filter(valid -> !read(locked, ChartSpaceStoredLayout.SCOPE_CLINIC).unavailable());
        if (layout.isEmpty()) {
            return new Written(WriteStatus.REFUSED, resolve(updatedBy));
        }
        String stored = ChartSpaceLayoutValidator.toJson(layout.get());
        if (locked == null) {
            storedLayouts.createClinic(stored, updatedBy);
        } else {
            storedLayouts.saveClinic(stored, updatedBy);
        }
        return new Written(WriteStatus.STORED, resolve(updatedBy));
    }

    /**
     * Removes a provider's customised layout; they see their preset choice or the clinic default
     * again. Guarded as {@link #saveProviderLayout} on the provider's version.
     *
     * @param providerNo the provider
     * @param basedOn    the provider version the page showed
     * @return the outcome and what the provider now sees
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Written resetProviderLayout(String providerNo, String basedOn) {
        Objects.requireNonNull(providerNo, "A provider is required");
        Stored before = lockedProvider(providerNo);
        if (!Objects.equals(basedOn, before.versions().provider())) {
            return new Written(WriteStatus.CONFLICT, resolve(before));
        }
        storedLayouts.deleteProvider(providerNo);
        return new Written(WriteStatus.STORED, resolve(providerNo));
    }

    /**
     * Removes the clinic's customised default; the clinic's preset choice applies again. Guarded as
     * {@link #saveClinicLayout} on the clinic's version.
     *
     * @param viewer  the administrator, whose layout is answered
     * @param basedOn the clinic version the page showed
     * @return the outcome and what the administrator now sees
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Written resetClinicLayout(String viewer, String basedOn) {
        String locked = storedLayouts.lockClinic();
        if (!Objects.equals(basedOn, version(locked, clinicPresetId()))) {
            return new Written(WriteStatus.CONFLICT, resolve(viewer));
        }
        storedLayouts.deleteClinic();
        return new Written(WriteStatus.STORED, resolve(viewer));
    }

    /**
     * Locks what decides the provider's layout, then reads it: the read after the lock sees the
     * latest committed values, and no other guarded write for this provider can change them until
     * this transaction ends.
     */
    private Stored lockedProvider(String providerNo) {
        String own = storedLayouts.lockProvider(providerNo);
        ChartSpaceStoredLayout clinic = storedLayouts.findClinic();
        return new Stored(true, own, providerChoice(providerNo), json(clinic), clinicDefault());
    }

    private String clinicPresetId() {
        ClinicDefault preset = clinicDefault();
        return preset.chosen() ? preset.preset().id() : "";
    }

    private static String json(ChartSpaceStoredLayout stored) {
        return stored == null ? null : stored.getLayoutJson();
    }

    // An ordinary edit cannot replace a layout we cannot fully understand. Explicit resets
    // and preset selection remain separate, intentional ways to replace a saved layout.
    private ChartSpaceLayoutValidator.Inspection read(String json, String scope) {
        if (json == null) {
            return new ChartSpaceLayoutValidator.Inspection(Optional.empty(), false);
        }
        var inspected = validator.inspect(json);
        if (inspected.layout().isEmpty()) {
            logger.warn("Ignoring a stored ChartSpace layout that is not valid (scope {})", scope);
        }
        return inspected;
    }
}
