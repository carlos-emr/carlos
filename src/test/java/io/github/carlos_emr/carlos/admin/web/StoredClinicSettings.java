/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.OceanSettingDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.mockito.ArgumentMatchers;

/** The settings of the clinic, in memory behind the DAOs that its settings pages use. */
final class StoredClinicSettings {
    /** The settings by name, whichever table holds them. */
    final Map<String, String> values = Collections.synchronizedMap(new HashMap<>());
    final SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
    final OceanSettingDao ocean = mock(OceanSettingDao.class);
    final PropertyDao properties = mock(PropertyDao.class);
    final UserPropertyDAO userProperties = mock(UserPropertyDAO.class);

    StoredClinicSettings() {
        when(preferences.findPreferenceByName(any())).thenAnswer(call -> {
            String name = call.<Enum<?>>getArgument(0).name();
            return values.containsKey(name) ? new SystemPreferences(name, values.get(name)) : null;
        });
        when(preferences.findByKeysAsMap(any())).thenAnswer(call -> {
            Map<String, Boolean> stored = new HashMap<>();
            for (Object key : call.<Class<?>>getArgument(0).getEnumConstants()) {
                if (values.containsKey(key.toString())) {
                    stored.put(key.toString(), Boolean.valueOf(values.get(key.toString())));
                }
            }
            return stored;
        });
        doAnswer(call -> values.put(call.<Enum<?>>getArgument(0).name(), call.getArgument(1)))
                .when(preferences).upsertPreference(any(), nullable(String.class));
        doAnswer(call -> {
            call.<Map<Enum<?>, String>>getArgument(0).forEach((key, value) -> values.put(key.name(), value));
            return null;
        }).when(preferences).upsertPreferences(ArgumentMatchers.<SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS, String>anyMap());
        doAnswer(call -> values.put("echart_show_ocean", call.getArgument(0).toString()))
                .when(ocean).saveDisplayPreference(anyBoolean(), anyString());
        when(properties.findGlobalByName(any(Property.PROPERTY_KEY.class))).thenAnswer(call -> {
            String name = call.<Enum<?>>getArgument(0).name();
            if (!values.containsKey(name)) {
                return List.of();
            }
            Property row = new Property(name);
            row.setValue(values.get(name));
            return List.of(row);
        });
        doAnswer(call -> store(call.getArgument(0))).when(properties).persist(any());
        doAnswer(call -> store(call.getArgument(0))).when(properties).merge(any());
        when(userProperties.getProp(anyString())).thenAnswer(call -> {
            String name = call.getArgument(0);
            if (!values.containsKey(name)) {
                return null;
            }
            UserProperty row = new UserProperty();
            row.setName(name);
            row.setValue(values.get(name));
            return row;
        });
        doAnswer(call -> values.put(call.getArgument(0), call.getArgument(1)))
                .when(userProperties).saveProp(anyString(), anyString());
        doAnswer(call -> values.remove(call.<UserProperty>getArgument(0).getName()))
                .when(userProperties).delete(any(UserProperty.class));
    }

    private String store(Property row) {
        return values.put(row.getName(), row.getValue());
    }
}
