/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.demographic.data;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Read-only traversal shared by the Master Record and the legacy merge API.
 *
 * @since 2026-12-12
 */
@Service
public class DemographicMergeResolver {
    private final DemographicMergedDao dao;

    /**
     * Creates a merge graph reader.
     *
     * @param dao DemographicMergedDao supplying active merge links
     */
    public DemographicMergeResolver(DemographicMergedDao dao) {
        this.dao = dao;
    }

    /**
     * Finds a unique, positive primary chart for display. A corrupt chain must not
     * grant edit access based on whichever row the database happens to return last.
     *
     * @param demographicNo int authorized patient's demographic number
     * @return Integer primary number or null for a cyclic, invalid or ambiguous chain
     */
    public Integer findHead(int demographicNo) {
        return resolveHead(demographicNo, true);
    }

    // Preserve the original last-row behaviour for callers of DemographicMerged.
    Integer legacyHead(Integer demographicNo) {
        return resolveHead(demographicNo, false);
    }

    private Integer resolveHead(Integer demographicNo, boolean requireUnique) {
        Set<Integer> visited = new HashSet<>();
        Integer current = demographicNo;
        while (visited.add(current)) {
            Integer next = null;
            for (io.github.carlos_emr.carlos.commn.model.DemographicMerged dm : dao.findCurrentByDemographicNo(current)) {
                int parent = dm.getMergedTo();
                if (requireUnique && (parent <= 0 || (next != null && next != parent))) {
                    MiscUtils.getLogger().warn("Invalid or conflicting active chart merge links");
                    return null;
                }
                next = parent;
            }
            if (next == null) {
                return current;
            }
            current = next;
        }
        MiscUtils.getLogger().warn("Merge cycle detected in demographic_merged");
        return null;
    }

    /**
     * Lists the source charts in the original breadth-first order.
     *
     * @param head int primary demographic number
     * @return ArrayList of distinct source numbers as strings, excluding the head
     */
    public ArrayList<String> getTail(int head) {
        var records = new ArrayList<String>();
        var remaining = new ArrayDeque<Integer>();
        Set<Integer> seen = new HashSet<>();
        seen.add(head);
        remaining.add(head);
        while (!remaining.isEmpty()) {
            for (var link : dao.findCurrentByMergedTo(remaining.remove())) {
                int child = link.getDemographicNo();
                if (seen.add(child)) {
                    records.add(Integer.toString(child));
                    remaining.add(child);
                }
            }
        }
        return records;
    }
}
