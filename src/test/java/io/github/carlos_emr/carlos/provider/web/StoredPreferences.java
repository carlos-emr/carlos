/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The settings of provider 999998, in memory behind the DAO that the pages use. Those of others are never there. */
final class StoredPreferences {
    static final String PROVIDER = "999998";

    /** The settings by name. */
    final Map<String, String> values = Collections.synchronizedMap(new HashMap<>());
    final UserPropertyDAO dao = mock(UserPropertyDAO.class);

    StoredPreferences() {
        when(dao.getProp(eq(PROVIDER), anyString())).thenAnswer(call -> row(call.getArgument(1)));
        when(dao.getAllProperties(anyString(), eq(List.of(PROVIDER)))).thenAnswer(call -> {
            UserProperty row = row(call.getArgument(0));
            return row == null ? List.of() : List.of(row);
        });
        when(dao.getProviderPropertiesAsMap(PROVIDER)).thenAnswer(_ -> new HashMap<>(values));
        when(dao.getProviderPropertiesByNames(eq(PROVIDER), anyCollection())).thenAnswer(call -> {
            Map<String, String> chosen = new HashMap<>(values);
            chosen.keySet().retainAll(call.<Collection<String>>getArgument(1));
            return chosen;
        });
        when(dao.lockProviderPreferences(PROVIDER)).thenReturn(true);
        doAnswer(call -> values.put(call.getArgument(1), call.getArgument(2)))
                .when(dao).saveProp(eq(PROVIDER), anyString(), nullable(String.class));
        doAnswer(call -> {
            UserProperty row = call.getArgument(0);
            return row.getProviderNo().equals(PROVIDER) ? values.put(row.getName(), row.getValue()) : null;
        }).when(dao).saveProp(any(UserProperty.class));
        doAnswer(call -> {
            values.putAll(call.getArgument(1));
            return null;
        }).when(dao).saveProperties(eq(PROVIDER), anyMap());
        doAnswer(call -> values.remove(call.<UserProperty>getArgument(0).getName()))
                .when(dao).delete(any(UserProperty.class));
        doAnswer(call -> call.getArgument(1) == null ? values.remove(UserProperty.TICKLER_TASK_ASSIGNEE)
                : values.put(UserProperty.TICKLER_TASK_ASSIGNEE, call.getArgument(1)))
                .when(dao).replaceTicklerTaskAssignee(eq(PROVIDER), nullable(String.class));
    }

    private UserProperty row(String name) {
        if (!values.containsKey(name)) {
            return null;
        }
        UserProperty row = new UserProperty();
        row.setProviderNo(PROVIDER);
        row.setName(name);
        row.setValue(values.get(name));
        return row;
    }
}
