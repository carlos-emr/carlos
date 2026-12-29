/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Resolves the drug-drug interaction warning level that applies when one provider prescribes for
 * one patient.
 *
 * <p>The level is stored in three places: the clinic setting ({@code SystemPreferences}
 * {@code rx_interaction_warning_level} under Administration &gt; System Management &gt; Manage Clinic Info),
 * the provider's preferences ({@code property} row {@value #PROPERTY_NAME})
 * and the patient's demographic record ({@code demographic_ext} row {@value #PROPERTY_NAME}). The clinic value is the
 * default; a provider value above {@link #NOT_SPECIFIED} replaces it, and a patient value above
 * {@link #NOT_SPECIFIED} replaces both.</p>
 *
 * <p>Levels follow the option values of the three settings pages: {@link #LOW} shows every
 * interaction, {@link #MEDIUM} moderate and major, {@link #HIGH} major only, and {@link #NONE}
 * none. {@link #NOT_SPECIFIED} shows every interaction. A stored value that is not one of these
 * (hand-edited data, a value from another system) is treated as not specified rather than failing
 * the check: an unreadable preference must not turn interaction warnings off.</p>
 *
 * @since 2026-10-15
 */
@Service
public class RxInteractionWarningLevelResolver {

    /** The provider-property and demographic-extension name of the setting. */
    public static final String PROPERTY_NAME = "rxInteractionWarningLevel";

    /** No level chosen at this scope; the next scope down (or every interaction) applies. */
    public static final int NOT_SPECIFIED = 0;
    /** Show minor, moderate and major interactions. */
    public static final int LOW = 1;
    /** Show moderate and major interactions. */
    public static final int MEDIUM = 2;
    /** Show major interactions only. */
    public static final int HIGH = 3;
    /** Show no interaction warnings. */
    public static final int NONE = 4;

    private final UserPropertyDAO userPropertyDao;
    private final DemographicExtDao demographicExtDao;
    private final SystemPreferencesDao systemPreferencesDao;

    /**
     * @param userPropertyDao   reads the provider's {@value #PROPERTY_NAME} preference
     * @param demographicExtDao reads the patient's {@value #PROPERTY_NAME} setting
     */
    public RxInteractionWarningLevelResolver(UserPropertyDAO userPropertyDao, DemographicExtDao demographicExtDao) {
        this(userPropertyDao, demographicExtDao, null);
    }

    /**
     * @param userPropertyDao      reads the provider's {@value #PROPERTY_NAME} preference
     * @param demographicExtDao    reads the patient's {@value #PROPERTY_NAME} setting
     * @param systemPreferencesDao reads the clinic's {@code rx_interaction_warning_level} default
     */
    @Autowired
    public RxInteractionWarningLevelResolver(UserPropertyDAO userPropertyDao,
                                             DemographicExtDao demographicExtDao,
                                             SystemPreferencesDao systemPreferencesDao) {
        this.userPropertyDao = userPropertyDao;
        this.demographicExtDao = demographicExtDao;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * The level for this provider prescribing for this patient.
     *
     * @param loggedInInfo  the prescribing provider's session
     * @param demographicNo the patient
     * @return one of {@link #NOT_SPECIFIED}, {@link #LOW}, {@link #MEDIUM}, {@link #HIGH}, {@link #NONE}
     */
    public int resolve(LoggedInInfo loggedInInfo, int demographicNo) {
        return resolveWithSource(loggedInInfo, demographicNo).level();
    }

    /** The effective level and the setting that selected it, read together for the Rx page. */
    public record Setting(int level, String source) {
    }

    /**
     * Resolves the patient override first, then the prescriber preference, then the clinic default.
     * {@link #NOT_SPECIFIED} falls through to the next scope. The source is {@code patient},
     * {@code prescriber} or {@code clinic}, including clinic when no level is configured.
     *
     * @param loggedInInfo the prescribing user's session
     * @param demographicNo the patient whose override to read
     * @return the effective level and its source, or clinic with {@link #NOT_SPECIFIED} if none is set
     */
    public Setting resolveWithSource(LoggedInInfo loggedInInfo, int demographicNo) {
        int level = NOT_SPECIFIED;
        SystemPreferencesDao prefs = this.systemPreferencesDao;
        if (prefs == null) {
            try {
                prefs = SpringUtils.getBean(SystemPreferencesDao.class);
            } catch (RuntimeException ignored) {
                prefs = null;
            }
        }
        if (prefs != null) {
            int clinicLevel = prefs.getReadIntPreference(
                    SystemPreferences.CLINIC_SETTINGS_KEYS.rx_interaction_warning_level,
                    NOT_SPECIFIED, NOT_SPECIFIED, NONE);
            if (isLevel(clinicLevel)) {
                level = clinicLevel;
            }
        }

        UserProperty providerSetting = userPropertyDao.getProp(loggedInInfo.getLoggedInProviderNo(), PROPERTY_NAME);
        int providerLevel = parse(providerSetting == null ? null : providerSetting.getValue());
        DemographicExt patientSetting = demographicExtDao.getLatestDemographicExt(demographicNo, PROPERTY_NAME);
        int patientLevel = parse(patientSetting == null ? null : patientSetting.getValue());
        if (patientLevel > NOT_SPECIFIED) {
            return new Setting(patientLevel, "patient");
        }
        if (providerLevel > NOT_SPECIFIED) {
            return new Setting(providerLevel, "prescriber");
        }
        return new Setting(level, "clinic");
    }

    /**
     * Whether an interaction is shown at this level.
     *
     * <p>An interaction DrugRef could not grade ({@code significance} outside 1-3) is shown at every
     * level except {@link #NONE}: nothing says it falls below the provider's threshold, and hiding
     * a possibly major interaction is the worse error.</p>
     *
     * @param level        the resolved level
     * @param significance DrugRef's significance: 1 minor, 2 moderate, 3 major; anything else is ungraded
     * @return {@code true} when the interaction must be shown
     */
    public static boolean isShown(int level, int significance) {
        if (level == NONE) {
            return false;
        }
        if (significance < LOW || significance > HIGH) {
            return true;
        }
        return significance >= Math.max(level, LOW);
    }

    /**
     * Parses a stored level.
     *
     * @param raw the stored text, possibly {@code null} or padded
     * @return the level, or {@link #NOT_SPECIFIED} when the text is not one of the five levels
     */
    static int parse(String raw) {
        if (raw == null) {
            return NOT_SPECIFIED;
        }
        String value = raw.trim();
        if (value.length() != 1 || value.charAt(0) < '0' || value.charAt(0) > '4') {
            return NOT_SPECIFIED;
        }
        return value.charAt(0) - '0';
    }

    private static boolean isLevel(int value) {
        return value >= NOT_SPECIFIED && value <= NONE;
    }
}
