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

/** Read-only traversal shared by the Master Record and the legacy merge API. */
@Service
public class DemographicMergeResolver {
    private final DemographicMergedDao dao;

    public DemographicMergeResolver(DemographicMergedDao dao) {
        this.dao = dao;
    }

    /** A cycle has no head. Never promote one of its members to an editable chart. */
    public Integer findHead(Integer demographicNo) {
        Set<Integer> visited = new HashSet<>();
        Integer current = demographicNo;
        while (visited.add(current)) {
            Integer next = null;
            for (io.github.carlos_emr.carlos.commn.model.DemographicMerged dm : dao.findCurrentByDemographicNo(current)) {
                next = dm.getMergedTo();
            }
            if (next == null) {
                return current;
            }
            current = next;
        }
        MiscUtils.getLogger().warn("Merge cycle detected in demographic_merged");
        return null;
    }

    /** Source charts in the original breadth-first order, excluding the head. */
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
