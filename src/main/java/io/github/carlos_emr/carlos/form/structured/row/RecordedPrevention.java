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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao.Stored;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO.Precision;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.providers.data.ProviderData;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A prevention of the chart with the status that is really stored. {@code PreventionData} calls one with an empty status given, and
 * reads none of the chart when one has no status at all (#7475). A native form must do neither.
 *
 * @param date how much of the stored date is known
 */
public record RecordedPrevention(Stored stored, PreventionDateDTO date) {
    private static final Set<String> KNOWN = Set.of("0", "1", "2", "3");

    /** Those that are not deleted, in the order in which they were recorded. The caller has checked that the user may read them. */
    public static List<RecordedPrevention> ofPatient(int patient, Predicate<Stored> wanted) {
        var dates = SpringUtils.getBean(PartialDateDao.class);
        return SpringUtils.getBean(StoredPreventionDao.class).ofPatient(patient).stream().filter(wanted)
                .map(one -> new RecordedPrevention(one, known(one.date(),
                        dates.getFormat(PartialDate.PREVENTION, one.id(), PartialDate.PREVENTION_PREVENTIONDATE)))).toList();
    }

    private static PreventionDateDTO known(Date stored, String format) {
        try {
            return PreventionDateDTO.from(stored, format);
        } catch (PreventionDatePrecisionException _) {
            // One date that nobody can read does not take the other entries away.
            return PreventionDateDTO.from(null, null);
        }
    }

    /** {@code 0} given, {@code 1} refused, {@code 2} ineligible, {@code 3} given elsewhere, or empty when nobody knows. */
    public String status() {
        return KNOWN.contains(Objects.toString(stored.refused(), "")) ? stored.refused() : "";
    }

    /** The recorded day, or null when an import did not have all of it. */
    public Date day() {
        boolean imported = stored.extensions().containsKey("cdsDatePrecision");
        return date.isExact() || !imported && date.getPrecision() != Precision.UNKNOWN ? stored.date() : null;
    }

    public String dateText() {
        return date.isExact() ? UtilDateUtilities.DateToString(stored.date(), "yyyy-MM-dd HH:mm")
                : Objects.requireNonNullElse(date.getOriginalValue(), "Unknown");
    }

    public String provider() {
        return Objects.toString("-1".equals(stored.provider()) ? stored.extensions().get("providerName")
                : ProviderData.getProviderName(stored.provider()), "");
    }

    @Override
    public String toString() {
        return "RecordedPrevention[redacted]";
    }
}
