/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.commn.dao.forms;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Tuple;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Properties;
import org.springframework.stereotype.Repository;

/** The original guides use different graph keys and day formats. Both require the exact visit on this chart. */
@Repository
public class RourkeGrowthDao {
    @PersistenceContext
    private EntityManager em;

    public Properties original(int patient, int id) {
        return graph("""
                SELECT c_pName, c_birthDate, c_birthWeight, c_headCirc, c_length,
                       p1_date1w, p1_date2w, p1_date1m, p1_date2m, p2_date4m, p2_date6m, p2_date9m, p2_date12m, p3_date18m, p3_date2y,
                       p1_hc1w, p1_hc2w, p1_hc1m, p1_hc2m, p2_hc4m, p2_hc6m, p2_hc9m, p2_hc12m, p3_hc18m,
                       p1_wt1w, p1_wt2w, p1_wt1m, p1_wt2m, p2_wt4m, p2_wt6m, p2_wt9m, p2_wt12m, p3_wt18m, p3_wt2y,
                       p1_ht1w, p1_ht2w, p1_ht1m, p1_ht2m, p2_ht4m, p2_ht6m, p2_ht9m, p2_ht12m, p3_ht18m, p3_ht2y
                FROM formRourke WHERE demographic_no = ? AND ID = ?
                """, patient, id, false);
    }

    public Properties fourGuide(int patient, int id) {
        return graph("""
                SELECT c_pName, c_birthDate, c_birthWeight, c_headCirc, c_length,
                       p1_date1w, p1_date2w, p1_date1m, p2_date2m, p2_date4m, p2_date6m, p3_date9m, p3_date12m, p3_date15m, p4_date18m, p4_date24m,
                       p1_hc1w, p1_hc2w, p1_hc1m, p2_hc2m, p2_hc4m, p2_hc6m, p3_hc9m, p3_hc12m, p3_hc15m, p4_hc18m, p4_hc24m,
                       p1_wt1w, p1_wt2w, p1_wt1m, p2_wt2m, p2_wt4m, p2_wt6m, p3_wt9m, p3_wt12m, p3_wt15m, p4_wt18m, p4_wt24m,
                       p1_ht1w, p1_ht2w, p1_ht1m, p2_ht2m, p2_ht4m, p2_ht6m, p3_ht9m, p3_ht12m, p3_ht15m, p4_ht18m, p4_ht24m, ROUND(TIMESTAMPDIFF(DAY, c_birthDate, CURRENT_DATE) / 7.0) AS c_Age
                FROM formRourke2006 WHERE demographic_no = ? AND ID = ?
                """, patient, id, true);
    }

    private Properties graph(String sql, int patient, int id, boolean fourGuide) {
        Tuple row;
        try {
            row = (Tuple) em.createNativeQuery(sql, Tuple.class).setParameter(1, patient).setParameter(2, id).getSingleResultOrNull();
        } catch (PersistenceException failure) {
            // Database messages can quote clinical values.
            throw new IllegalStateException("Growth chart data unavailable");
        }
        if (row == null) throw new IllegalStateException("Growth chart record unavailable");
        var format = DateTimeFormatter.ofPattern(fourGuide ? "dd/MM/yyyy" : "yyyy/MM/dd", Locale.ROOT);
        var properties = new Properties();
        for (var column : row.getElements()) {
            String name = column.getAlias();
            Object raw = row.get(name);
            String value = switch (raw) {
                case LocalDate date -> format.format(date);
                case java.sql.Date date -> format.format(date.toLocalDate());
                case null -> "";
                default -> raw.toString().trim();
            };
            int separator = name.indexOf('_');
            if (separator < 1 || separator == name.length() - 1) throw new IllegalStateException("Invalid growth chart column");
            properties.setProperty(fourGuide ? name : name.substring(separator + 1), value);
        }
        return properties;
    }
}
