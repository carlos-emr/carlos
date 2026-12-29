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

import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The ChartSpace Disease Registry box (#4349): the patient's active registry entries, as the legacy
 * box lists them ({@code EctDisplayDxController}): status "A" only, newest update first. A row is the
 * description with its last update date; the tooltip adds the start date, which may be partial
 * (a year, or a year and month). Rows have no link, as on the legacy box. Requires
 * {@code _dxresearch} read.
 *
 * @since 2026-12-03
 */
@Service
public class DiseaseRegistryBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "diseaseRegistry";

    /** A stored date or timestamp starts with yyyy-MM-dd; a partial start date is yyyy or yyyy-MM. */
    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}.*");
    private static final Pattern PARTIAL = Pattern.compile("\\d{4}(-\\d{2})?");

    private final SecurityInfoManager securityInfoManager;
    private final RegistryReads reads;

    @Autowired
    public DiseaseRegistryBlockLoader(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, demographicNo -> {
            dxResearchBeanHandler handler = new dxResearchBeanHandler(demographicNo);
            // A read that failed part way holds only some entries; the box says it could not load.
            return handler.isLoaded() ? handler.getDxResearchBeanVector().stream()
                    .map(bean -> new Entry(bean.getDescription(), bean.getStart_date(), bean.getEnd_date(), bean.getStatus()))
                    .toList() : null;
        });
    }

    /** Test seam: {@code reads} replaces the registry read. */
    DiseaseRegistryBlockLoader(SecurityInfoManager securityInfoManager, RegistryReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_dxresearch", "r", null)) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<Entry> entries = reads.entries(String.valueOf(demographicNo));
        if (entries == null) {
            return new RowBlockDto(BlockStatus.ERROR, List.of());
        }
        List<Entry> active = new ArrayList<>();
        for (Entry entry : entries) {
            if ("A".equals(entry.status())) {
                active.add(entry);
            }
        }
        // Newest update first, entries without a date first (the legacy box's order).
        active.sort(Comparator.comparing((Entry entry) -> day(entry.updated()),
                Comparator.nullsFirst(Comparator.<String>reverseOrder())));
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (Entry entry : active) {
            String description = entry.description() == null ? "" : entry.description();
            String updated = day(entry.updated());
            String started = startDate(entry.started());
            rows.add(new RowBlockDto.Row(description, "", updated == null ? "" : updated,
                    started.isEmpty() ? description : description + " " + started, "", List.of()));
        }
        return RowBlockDto.of(rows);
    }

    /** @return the yyyy-MM-dd of a stored date or timestamp, or {@code null} */
    static String day(String stored) {
        return stored != null && DAY.matcher(stored).matches() ? stored.substring(0, 10) : null;
    }

    /** @return a full or partial start date as stored, or "" for anything else */
    static String startDate(String stored) {
        if (stored == null) {
            return "";
        }
        String day = day(stored);
        return day != null ? day : PARTIAL.matcher(stored).matches() ? stored : "";
    }

    /**
     * One registry entry as the legacy bean holds it (its "end date" is the update date).
     *
     * @param description the condition
     * @param started     the start date as stored, possibly partial
     * @param updated     the update date or timestamp as stored
     * @param status      A (active), C (complete) or D (deleted)
     */
    record Entry(String description, String started, String updated, String status) {
    }

    /** The registry read, so a unit test can supply it without the legacy bean. */
    interface RegistryReads {
        /** @return the patient's registry entries, or {@code null} when the read failed */
        List<Entry> entries(String demographicNo);
    }
}
