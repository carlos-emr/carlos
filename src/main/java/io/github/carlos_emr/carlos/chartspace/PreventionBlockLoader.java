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
package io.github.carlos_emr.carlos.chartspace;

import com.google.common.base.Ascii;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPrevention2Action;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Preventions block (#4349).
 *
 * <p>Lists what the legacy eChart's Preventions box lists ({@link EctDisplayPrevention2Action}):
 * every prevention in the clinic's prevention list that applies to the patient, with the state the
 * legacy box shows as a symbol and colour, due ones first. It reads through the same classes (the
 * prevention list, the patient's records and the decision support rules) and applies the legacy
 * box's date rule from {@link EctDisplayPrevention2Action#hasUncertainTiming}: an imported record
 * whose date is not exact gives its row no date and no status, only "timing needs review".</p>
 *
 * <p>Two deliberate differences from what the legacy page shows. The legacy box's page
 * ({@code LeftNavBarDisplay.jsp}) shows only six rows until it is expanded, and it regroups rows by
 * date (undated, then the last three months, then older), which moves a dated due prevention below
 * the undated ones. ChartSpace shows every row and keeps due preventions first, as the legacy
 * action orders them, so nothing due sits behind a click.</p>
 *
 * <p>When a prevention read fails, the block answers {@link BlockStatus#ERROR} rather than the rows
 * that happened to be read, as the legacy box does. Nothing is logged except that failure, through
 * {@link PreventionData#logUnreadable}.</p>
 *
 * @since 2026-11-30
 */
@Service
public class PreventionBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "preventions";

    /** The legacy order of the rows that are not due: undated first, then newest first. */
    private static final Comparator<Dated> UNDATED_THEN_NEWEST =
            Comparator.comparing(Dated::date, Comparator.nullsFirst(Comparator.<Date>reverseOrder()));

    private final SecurityInfoManager securityInfoManager;
    private final PreventionReads reads;

    @Autowired
    public PreventionBlockLoader(SecurityInfoManager securityInfoManager, DemographicManager demographicManager,
                                 PreventionDS decisionSupport, PreventionManager preventionManager) {
        this(securityInfoManager, new LegacyPreventionReads(demographicManager, decisionSupport, preventionManager));
    }

    /** Test seam: {@code reads} replaces the prevention reads. */
    PreventionBlockLoader(SecurityInfoManager securityInfoManager, PreventionReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    /** Joins the rows of a retired prevention code to those of the code that replaced it. */
    static Map<String, List<Map<String, Object>>> byCurrentCode(Map<String, List<Map<String, Object>>> byStoredType) {
        Map<String, List<Map<String, Object>>> byCurrent = new java.util.HashMap<>();
        byStoredType.forEach((type, rows) ->
                byCurrent.computeIfAbsent(PreventionTypeAliases.current(type), key -> new ArrayList<>()).addAll(rows));
        return byCurrent;
    }

    @Override
    public PreventionBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_prevention", "r", String.valueOf(demographicNo))) {
            return new PreventionBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        try {
            Prevention prevention = reads.patientPrevention(info, demographicNo);
            reads.applyDecisionSupport(prevention);
            @SuppressWarnings("unchecked")
            Map<String, ?> warnings = prevention.getWarningMsgs();
            // Read once for this load (the legacy box reads the patient again for every prevention type).
            Demographic patient = reads.patient(info, demographicNo);
            // The patient's records of every type in one read, not one read per configured type
            // (about 77): each of those looked the patient up again and ran its own query.
            // Keyed by each type's current code, so a type also lists the rows stored under the codes
            // it retired, as the legacy box's per-type read does (PreventionTypeAliases, #6987).
            Map<String, List<Map<String, Object>>> recordsByType = byCurrentCode(reads.recordsByType(info, demographicNo));
            // The clinic's hidden prevention types, read once, not once per type.
            java.util.function.Predicate<String> hidden = reads.hiddenTypes();

            List<PreventionBlockDto.Item> due = new ArrayList<>();
            List<Dated> others = new ArrayList<>();
            for (Map<String, String> configured : reads.configuredPreventions()) {
                String name = configured.get("name");
                List<Map<String, Object>> records = recordsByType.getOrDefault(PreventionTypeAliases.current(name), List.of());
                if (!reads.applies(configured, patient, records.size(), hidden)) {
                    continue;
                }
                boolean timingReview = EctDisplayPrevention2Action.hasUncertainTiming(records);
                PreventionBlockDto.State state;
                Date date = null;
                if (timingReview) {
                    state = PreventionBlockDto.State.TIMING_REVIEW;
                } else if (records.isEmpty()) {
                    state = PreventionBlockDto.State.NOT_DOCUMENTED;
                } else {
                    Map<String, Object> newest = EctDisplayPrevention2Action.newestPrevention(records);
                    date = EctDisplayPrevention2Action.preventionDate(newest);
                    state = recordState(newest, reads.recordExtras((String) newest.get("id")));
                }
                if (!timingReview && Boolean.parseBoolean(configured.get("catalogueUncertain"))) {
                    state = PreventionBlockDto.State.CATALOGUE_REVIEW;
                } else if (!timingReview && warnings != null && warnings.containsKey(name)) {
                    state = PreventionBlockDto.State.DUE;
                }
                PreventionBlockDto.Item item = new PreventionBlockDto.Item(name, configured.get("desc"), state,
                        date == null ? "" : new SimpleDateFormat("yyyy-MM-dd").format(date));
                if (state == PreventionBlockDto.State.DUE || state == PreventionBlockDto.State.TIMING_REVIEW
                        || state == PreventionBlockDto.State.CATALOGUE_REVIEW) {
                    due.add(item);
                } else {
                    others.add(new Dated(item, date));
                }
            }
            others.sort(UNDATED_THEN_NEWEST);
            List<PreventionBlockDto.Item> items = new ArrayList<>(due);
            others.forEach(dated -> items.add(dated.item()));
            return items.isEmpty()
                    ? new PreventionBlockDto(BlockStatus.EMPTY, List.of())
                    : new PreventionBlockDto(BlockStatus.OK, items);
        } catch (PreventionSourceUnavailableException unavailable) {
            // Never a partial list that looks whole.
            reads.logUnreadable(demographicNo);
            return new PreventionBlockDto(BlockStatus.ERROR, List.of());
        } catch (SecurityException denied) {
            return new PreventionBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
    }

    /** The legacy box's state of a prevention whose newest record has an exact date. */
    static PreventionBlockDto.State recordState(Map<String, Object> newest, Map<String, String> extras) {
        Object refused = newest.get("refused");
        if ("1".equals(refused)) {
            return PreventionBlockDto.State.DECLINED;
        }
        if ("2".equals(refused)) {
            return PreventionBlockDto.State.INELIGIBLE;
        }
        if ("".equals(refused)) {
            return PreventionBlockDto.State.NOT_DOCUMENTED;
        }
        String result = extras == null ? null : extras.get("result");
        if (result != null && Ascii.equalsIgnoreCase("pending", result)) {
            return PreventionBlockDto.State.PENDING;
        }
        return PreventionBlockDto.State.UP_TO_DATE;
    }

    private record Dated(PreventionBlockDto.Item item, Date date) {
    }

    /** The reads the block makes, so a unit test can supply them. */
    interface PreventionReads {

        Prevention patientPrevention(LoggedInInfo info, int demographicNo);

        /** Adds the decision support warnings to {@code prevention}; a rule failure is a read failure. */
        void applyDecisionSupport(Prevention prevention);

        List<Map<String, String>> configuredPreventions();

        /**
         * The patient's prevention records, grouped by their exact type name (the legacy per-type
         * read compares names case-sensitively too). Within a type the order is not relied on: the
         * block picks the newest record by date, then id, and its other checks look at every record.
         */
        Map<String, List<Map<String, Object>>> recordsByType(LoggedInInfo info, int demographicNo);

        /** The patient the display rules are checked against; looked up through the privilege-checking manager. */
        Demographic patient(LoggedInInfo info, int demographicNo);

        /**
         * The clinic's hidden prevention types (Administration: hide prevention items), as
         * {@code PreventionManager.hideItem} reads them, for one load.
         */
        java.util.function.Predicate<String> hiddenTypes();

        boolean applies(Map<String, String> configured, Demographic patient, int recordCount,
                        java.util.function.Predicate<String> hidden);

        Map<String, String> recordExtras(String recordId);

        /** Records that the patient's prevention history could not be read, as the legacy box does. */
        void logUnreadable(int demographicNo);
    }

    /**
     * The names in the hidden-prevention setting, split as {@code PreventionManagerImpl.hideItem}
     * splits it ({@code "\\s*,\\s*"}): at each comma, dropping the whitespace on either side of
     * it. Done by hand because that pattern backtracks over runs of whitespace (SonarCloud S8786).
     * No prevention type is named "", so empty entries are left out.
     *
     * @param stored the setting's value, or null when the clinic has not set it
     * @return the hidden names; empty for null
     */
    static java.util.Set<String> hiddenPreventionNames(String stored) {
        java.util.Set<String> names = new java.util.HashSet<>();
        if (stored == null) {
            return names;
        }
        // A one-character separator: String.split takes it literally, without a pattern.
        String[] parts = stored.split(",", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int start = 0;
            int end = part.length();
            if (i > 0) {
                while (start < end && isPatternSpace(part.charAt(start))) {
                    start++;
                }
            }
            if (i < parts.length - 1) {
                while (end > start && isPatternSpace(part.charAt(end - 1))) {
                    end--;
                }
            }
            if (end > start) {
                names.add(part.substring(start, end));
            }
        }
        return names;
    }

    /** {@code \s} in a Java pattern: space, tab, newline, vertical tab, form feed, carriage return. */
    private static boolean isPatternSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    /**
     * The legacy box's reads. Stateless: the loader is a shared bean, so nothing about one patient
     * may be kept here between calls.
     */
    static final class LegacyPreventionReads implements PreventionReads {

        private final DemographicManager demographicManager;
        private final PreventionDS decisionSupport;
        private final PreventionManager preventionManager;

        LegacyPreventionReads(DemographicManager demographicManager, PreventionDS decisionSupport,
                              PreventionManager preventionManager) {
            this.demographicManager = demographicManager;
            this.decisionSupport = decisionSupport;
            this.preventionManager = preventionManager;
        }

        @Override
        public Demographic patient(LoggedInInfo info, int demographicNo) {
            return demographicManager.getDemographic(info, demographicNo);
        }

        @Override
        public Prevention patientPrevention(LoggedInInfo info, int demographicNo) {
            return PreventionData.getPrevention(info, demographicNo);
        }

        @Override
        public void applyDecisionSupport(Prevention prevention) {
            try {
                decisionSupport.getMessages(prevention);
            } catch (Exception ruleFailure) {
                throw new PreventionSourceUnavailableException(ruleFailure);
            }
        }

        @Override
        public List<Map<String, String>> configuredPreventions() {
            return new ArrayList<>(PreventionDisplayConfig.getInstance().getPreventions());
        }

        @Override
        public Map<String, List<Map<String, Object>>> recordsByType(LoggedInInfo info, int demographicNo) {
            Map<String, List<Map<String, Object>>> byType = new java.util.HashMap<>();
            // Every type at once (null), through the same privilege-checked read the per-type call uses.
            for (Map<String, Object> record : PreventionData.getPreventionData(info, null, demographicNo)) {
                Object type = record.get("type");
                if (type instanceof String name) {
                    byType.computeIfAbsent(name, key -> new ArrayList<>()).add(record);
                }
            }
            return byType;
        }

        @Override
        public java.util.function.Predicate<String> hiddenTypes() {
            // The setting hideItem reads, split as hideItem splits it: read once for the load
            // instead of once for each of the ~77 types.
            java.util.Set<String> names = hiddenPreventionNames(preventionManager.getCustomPreventionItems());
            return names::contains;
        }

        @Override
        public boolean applies(Map<String, String> configured, Demographic patient, int recordCount,
                               java.util.function.Predicate<String> hidden) {
            // The same display rule as the legacy box, for the patient already read for this load.
            return PreventionDisplayConfig.getInstance().display(configured, patient, recordCount, hidden);
        }

        @Override
        public Map<String, String> recordExtras(String recordId) {
            return PreventionData.getPreventionKeyValues(recordId);
        }

        @Override
        public void logUnreadable(int demographicNo) {
            PreventionData.logUnreadable("ChartSpace prevention block", demographicNo);
        }
    }
}
