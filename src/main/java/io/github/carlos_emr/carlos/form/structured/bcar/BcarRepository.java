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

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.FrmBCAR2020Record;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Coordinate;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Key;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarSnapshot.Stored;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** Joins the host transaction via the same Spring DAO proxies used by the original BC-AR writer. */
record BcarRepository(FormBCAR2020Dao versions, FormBCAR2020DataDao data,
                      FormBCAR2020TextDao text, SecurityInfoManager security) {
    BcarRepository() {
        this(SpringUtils.getBean(FormBCAR2020Dao.class), SpringUtils.getBean(FormBCAR2020DataDao.class),
                SpringUtils.getBean(FormBCAR2020TextDao.class), SpringUtils.getBean(SecurityInfoManager.class));
    }

    BcarSnapshot read(LoggedInInfo actor, BcarLayout layout, int patient, int source, boolean writing) {
        if (patient <= 0 || source < 0 || actor == null || !allowed(actor, patient, "r")
                || writing && !allowed(actor, patient, "w")) {
            throw new SecurityException("BC-AR access denied");
        }
        String created = "";
        String author = "";
        if (source != 0) {
            var header = versions.find(source);
            if (header == null || !Integer.valueOf(patient).equals(header.getDemographicNo())) {
                throw new SecurityException("Wrong BC-AR patient");
            }
            created = UtilDateUtilities.DateToString(header.getFormCreated(), "yyyy/MM/dd");
            author = header.getProviderNo();
        }
        Integer latest = versions.getLatestActiveFormIdByDemographic(patient);
        var chart = new FrmBCAR2020Record().getChartProperties(actor, patient);
        return BcarSnapshot.project(layout, patient, source, latest == null ? 0 : latest, created, author,
                source == 0 ? Map.of() : rows(source), chart);
    }

    private boolean allowed(LoggedInInfo actor, int patient, String right) {
        return security.hasPrivilege(actor, "_form", right, patient)
                && security.hasPrivilege(actor, "_demographic", right, patient);
    }

    Map<Key, Stored> rows(int source) {
        var values = new HashMap<Key, Stored>();
        for (var row : data.findFields(source)) {
            var key = new Key(new Coordinate(row.getPageNo(), row.getField()), false);
            values.put(key, Stored.imported(source, row.getProviderNo(), row.getFieldEdited(), row.getValue()));
        }
        for (var row : text.findFields(source)) {
            var key = new Key(new Coordinate(row.getPageNo(), row.getField()), true);
            values.put(key, Stored.imported(source, row.getProviderNo(), row.getFieldEdited(), row.getValue()));
        }
        return values;
    }

    /** Build detached copies. Child DAO batches flush and clear, so source objects must stay untouched. */
    int append(int patient, String provider, Map<Key, Stored> candidate) {
        if (provider == null || provider.isBlank() || provider.length() > 6) {
            throw new SecurityException("Invalid BC-AR author");
        }
        var header = new FormBCAR2020(patient, provider);
        versions.persist(header);
        Integer id = header.getId();
        if (id == null || id <= 0) {
            throw new IllegalStateException("BC-AR revision did not receive a valid identifier");
        }
        appendChildren(patient, id, candidate);
        verifyCopy(id, candidate);
        return id;
    }

    private void appendChildren(int patient, int id, Map<Key, Stored> candidate) {
        var ordinary = new ArrayList<FormBCAR2020Data>();
        var large = new ArrayList<FormBCAR2020Text>();
        candidate.forEach((key, value) -> {
            var at = key.at();
            if (value.undatedSource() != 0) {
                versions.copyUndatedField(patient, value.undatedSource(), id, at.page(), at.name(), key.longText());
            } else if (key.longText()) {
                var row = new FormBCAR2020Text(id, value.provider(), at.page(), at.name(), value.text());
                if (value.edited() != null) row.setFieldEdited(Date.from(value.edited()));
                large.add(row);
            } else {
                var row = new FormBCAR2020Data(id, value.provider(), at.page(), at.name(), value.text());
                if (value.edited() != null) row.setFieldEdited(Date.from(value.edited()));
                ordinary.add(row);
            }
        });
        data.batchPersistAtomically(ordinary, 50);
        text.batchPersistAtomically(large, 50);
    }

    private void verifyCopy(int id, Map<Key, Stored> candidate) {
        // Catch coercion and truncation even under a permissive SQL mode before the receipt commits.
        var stored = rows(id);
        if (!candidate.keySet().equals(stored.keySet())) throw new IllegalStateException("Missing BC-AR values");
        candidate.forEach((key, value) -> {
            var saved = stored.get(key);
            if (!value.text().equals(saved.text()) || !value.provider().equals(saved.provider())
                    || (value.undatedSource() != 0) != (saved.undatedSource() != 0)
                    || value.edited() != null && !value.edited().equals(saved.edited())) {
                throw new IllegalStateException("BC-AR copy verification failed");
            }
        });
    }
}
