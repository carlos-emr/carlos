/**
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
package io.github.carlos_emr.carlos.prevention;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.common.collect.Lists;
import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.provider.dto.ProviderSummaryDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * The patient lookup and prevention lists behind the prevention page's per-type loops, read
 * once for the request. The page's name/age header and decision-support input still make their
 * own lookups.
 *
 * <p>The page goes through every prevention type, and each type used to look the patient up
 * again, with its privilege checks, for the date of birth, age and sex. With the vaccine
 * catalogue loaded there are a few hundred types. This looks the patient up once, through
 * {@link DemographicManager}, which makes the same {@code _demographic} read checks, and keeps
 * each type's prevention list for the rest of the request.
 *
 * <p>Create one per request and drop it with the request: it holds one user's view of one
 * patient. It is not thread-safe.
 *
 * @since 2026-10-05
 */
public final class PreventionPageData {

    private final Integer demographicId;
    private final Demographic demographic;
    private final Date dateOfBirth;
    private final Map<String, ArrayList<Map<String, Object>>> preventionDataByType = new HashMap<>();
    private PreventionSourceUnavailableException unavailable;
    private History history;

    /**
     * Looks the patient up for the logged-in user.
     *
     * @param loggedInInfo the logged-in user
     * @param demographicNo the patient's demographic number
     * @throws NumberFormatException if {@code demographicNo} is not a number, or the patient's
     *         stored birth date is not numeric
     * @throws RuntimeException if the user lacks {@code _demographic} read, in general or for
     *         this patient, as {@link DemographicManager#getDemographic(LoggedInInfo, String)}
     *         throws it
     */
    public PreventionPageData(LoggedInInfo loggedInInfo, String demographicNo) {
        this(loggedInInfo, demographicNo, SpringUtils.getBean(DemographicManager.class));
    }

    PreventionPageData(LoggedInInfo loggedInInfo, String demographicNo, DemographicManager demographicManager) {
        this.demographicId = Integer.valueOf(demographicNo);
        // Stands in for the per-type lookups: display's, which made these same checks (general and
        // for this patient), and getPreventionData's, which made the patient check alone.
        this.demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        Calendar birthDay = demographic == null ? null : demographic.getBirthDay();
        this.dateOfBirth = birthDay == null ? null : birthDay.getTime();
    }

    /**
     * @return the patient, or {@code null} if no patient has this number
     */
    public Demographic getDemographic() {
        return demographic;
    }

    /**
     * @return the patient's date of birth, or {@code null} if it is not known
     */
    public Date getDateOfBirth() {
        return dateOfBirth == null ? null : new Date(dateOfBirth.getTime());
    }

    /** Raw records and related data for the already checked chart. No lookups inside the page loops. */
    private static final class History {
        private final List<Prevention> records;
        private final Map<String, List<Prevention>> byType = new HashMap<>();
        private final Map<Integer, String> formats;
        private final Map<String, ProviderSummaryDTO> providers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        private final Map<Integer, Map<String, String>> extensions = new HashMap<>();

        History(Integer demographicId) {
            records = SpringUtils.getBean(PreventionDao.class).findNotDeletedByDemographicId(demographicId);
            formats = PreventionData.formatsOf(records);
            var numbers = records.stream().map(Prevention::getProviderNo)
                    .filter(no -> no != null && !no.isEmpty() && !"-1".equals(no)).distinct().toList();
            // As in the original MariaDB lookup, the stored number may differ in case or trailing spaces.
            for (var batch : Lists.partition(numbers, 1000)) {
                SpringUtils.getBean(ProviderDao.class).getProviderSummariesByIds(batch)
                        .forEach((id, provider) -> providers.put(StringUtils.stripEnd(id, " "), provider));
            }

            // The merged DAO appends one chart at a time. A single stored name kept those chart
            // blocks, each in date order. Aliases were combined and sorted across all charts.
            Map<Integer, Integer> charts = new HashMap<>();
            for (Prevention record : records) {
                charts.putIfAbsent(record.getDemographicId(), charts.size());
                String type = PreventionTypeAliases.current(record.getPreventionType());
                byType.computeIfAbsent(type, _ -> new ArrayList<>()).add(record);
            }
            Comparator<Prevention> byChart = Comparator.comparingInt(row -> charts.get(row.getDemographicId()));
            byType.forEach((type, rows) -> rows.sort(PreventionTypeAliases.storedNames(type).size() > 1
                    ? PreventionData.OLDEST_FIRST : byChart.thenComparing(PreventionData.OLDEST_FIRST)));
        }

        private String providerName(String number) {
            // ProviderData.getProviderName concatenates the raw fields, including their whitespace.
            var provider = providers.get(StringUtils.stripEnd(number, " "));
            return provider == null ? "" : provider.getFirstName() + " " + provider.getLastName();
        }

        ArrayList<Map<String, Object>> list(String type, Date dob) {
            List<Prevention> selected = type == null ? records
                    : byType.getOrDefault(PreventionTypeAliases.current(type), List.of());
            // A date precision refusal leaves other types readable. Publish IDs only after this list succeeds.
            var rows = PreventionData.displayRows(selected, dob, formats, this::providerName);
            for (Prevention record : selected) {
                // The DAO fetch-joins these. Preserve the CDS name fallback used by the edit form.
                extensions.computeIfAbsent(record.getId(), _ -> PreventionData.extensionValues(record.getPreventionExts()));
            }
            return rows;
        }
    }

    /**
     * Read extensions already loaded by {@link #getPreventionData(String)}.
     *
     * @param id String prevention record ID
     * @return {@code Map<String, String>} of extension values, empty before history is
     *         loaded or when the ID is missing or has not been listed
     * @throws PreventionSourceUnavailableException if the history previously failed to load
     * @throws NumberFormatException if history is loaded and a nonempty ID is not an integer
     * @since 2026-12-29
     */
    public Map<String, String> getPreventionKeyValues(String id) {
        if (unavailable != null) throw unavailable;
        if (history == null || id == null || id.isEmpty()) return Map.of();
        return history.extensions.getOrDefault(Integer.valueOf(id), Map.of());
    }

    /**
     * Select only listed records for submission status badges.
     *
     * @return {@code List<Integer>} of distinct prevention IDs, empty before any are listed
     * @throws PreventionSourceUnavailableException if the history previously failed to load
     * @since 2026-12-29
     */
    public List<Integer> getListedPreventionIds() {
        if (unavailable != null) throw unavailable;
        return history == null ? List.of() : List.copyOf(history.extensions.keySet());
    }

    /**
     * Returns the patient's preventions of one type, as
     * {@link PreventionData#getPreventionData(LoggedInInfo, String, Integer)} lists them. The
     * first call loads the history and date metadata together. Later calls reuse the history,
     * returning the same list for each type.
     *
     * <p>The list and its row maps are shared, not copied: every loop in the request that reads
     * this type gets the same objects, so a change made by one would show up in the others.
     * Callers must only read them. Some callers of the public
     * {@code PreventionData.getPreventionData} do change the list they get (for example with
     * {@code addAll}); code like that must copy this list first.
     *
     * <p>A failed read is remembered for the rest of the request: once one type could not be
     * read, every later call throws the same exception, for every type, including types read
     * successfully before. A page therefore cannot show the types it managed to read as if they
     * were the patient's whole history. Pages that write their output as they go should call
     * {@link #canReadAll(Iterable)} before writing any prevention content.
     *
     * @param preventionType the prevention type's name
     * @return the preventions of that type, never {@code null}
     * @throws PreventionSourceUnavailableException if this read, or an earlier read made through
     *         this object, failed; the caller must show that preventions could not be read
     */
    public ArrayList<Map<String, Object>> getPreventionData(String preventionType) {
        if (unavailable != null) {
            throw unavailable;
        }
        try {
            if (history == null) {
                history = new History(demographicId);
            }
            return preventionDataByType.computeIfAbsent(preventionType, type -> history.list(type, dateOfBirth));
        } catch (PreventionDatePrecisionException unsafeDate) {
            throw unsafeDate;
        } catch (Exception failure) {
            unavailable = PreventionData.sourceUnavailable(failure);
            throw unavailable;
        }
    }

    /**
     * Reads the given types now, keeping each list for the rest of the request, and says whether
     * all of them could be read. A page calls this before it writes any prevention content, so
     * that a read failing halfway down the page cannot leave the earlier types on screen looking
     * like the complete history. It costs nothing extra for types the page reads anyway.
     *
     * <p>When this returns {@code false} the failure has been logged where the read failed, and
     * {@link #getPreventionData(String)} throws for every type from then on.
     *
     * @param preventionTypes the prevention type names the page is about to show; {@code null}
     *        names are skipped
     * @return {@code true} if every type was read; {@code false} if any read failed, in which
     *         case the page must show that preventions could not be read and none of the rows
     */
    public boolean canReadAll(Iterable<String> preventionTypes) {
        try {
            for (String preventionType : preventionTypes) {
                if (preventionType != null) {
                    getPreventionData(preventionType);
                }
            }
            return true;
        } catch (PreventionSourceUnavailableException _) {
            return false;
        }
    }
}
