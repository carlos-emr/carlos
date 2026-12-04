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
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The patient records that are one person because of a current merge: a record, the head it is merged into, and every
 * record merged into that head, at any depth and either way. Ben (4 Dec 2026): when records merge, either record's AI
 * summary opt-out applies to the merged record, so the opt-out is read, set and cleared over this group.
 *
 * <p>Read at the time of each check, not copied at merge time: a merge made before or after an opt-out, and an unmerge,
 * need no hook in the merge code and no schema change. Only current merges count ({@code deleted=0}). A corrupt chain
 * that loops is still a finite group: each record is visited once.
 *
 * @since 2026-12-04
 */
@Component
public class MergedRecordGroupResolver {
    private final DemographicMergedDao merged;

    @Autowired
    public MergedRecordGroupResolver(DemographicMergedDao merged) {
        this.merged = Objects.requireNonNull(merged);
    }

    /**
     * @return the record and every record joined to it by a current merge, in ascending order (callers lock their
     *         opt-out rows in this order); never empty
     */
    public SortedSet<Integer> group(int demographicNo) {
        SortedSet<Integer> group = new TreeSet<>();
        Deque<Integer> next = new ArrayDeque<>();
        next.push(demographicNo);
        while (!next.isEmpty()) {
            int record = next.pop();
            if (!group.add(record)) continue;
            for (var merge : merged.findCurrentByDemographicNo(record)) next.push(merge.getMergedTo());
            for (var merge : merged.findCurrentByMergedTo(record)) next.push(merge.getDemographicNo());
        }
        return group;
    }
}
