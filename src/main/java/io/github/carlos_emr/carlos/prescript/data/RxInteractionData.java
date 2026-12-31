/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prescript.data;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.Vector;
import java.util.concurrent.ConcurrentHashMap;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.carlos_emr.carlos.utility.DbConnectionFilter;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Share only successful DrugRef lookups for the same set of ATC codes. */
public class RxInteractionData {
    private static final RxInteractionData INSTANCE = new RxInteractionData();
    private final Cache<List<String>, RxDrugData.Interaction[]> cache = Caffeine.newBuilder()
            .maximumSize(512).expireAfterWrite(Duration.ofMinutes(15)).build();
    private final Set<List<String>> pending = ConcurrentHashMap.newKeySet();

    public static RxInteractionData getInstance() {
        return INSTANCE;
    }

    RxInteractionData() {
    }

    private static List<String> key(Vector<String> codes) {
        return new Vector<>(codes).stream().filter(code -> code != null && !code.isBlank())
                .map(String::trim).distinct().sorted().toList();
    }

    public void preloadInteraction(Vector<String> codes) {
        List<String> key = key(codes);
        if (key.size() < 2 || cache.getIfPresent(key) != null || !pending.add(key)) return;
        if (!RxPreloads.submit(() -> {
            try {
                cache.get(key, RxInteractionData::lookup);
            } finally {
                pending.remove(key);
                DbConnectionFilter.releaseAllThreadDbResources();
            }
        })) {
            pending.remove(key);
        }
    }

    private static RxDrugData.Interaction[] lookup(List<String> codes) {
        try {
            return new RxDrugData().getInteractions(new Vector<>(codes));
        } catch (Exception failure) {
            MiscUtils.getLogger().warn("Drug interaction lookup unavailable ({})", failure.getClass().getSimpleName());
            return null;
        }
    }

    public RxDrugData.Interaction[] getInteractions(Vector<String> codes) {
        // Caffeine performs one atomic load per key. Null signals an incomplete check and is not cached.
        return Optional.ofNullable(cache.get(key(codes), RxInteractionData::lookup))
                .map(results -> Arrays.stream(results).map(RxDrugData.Interaction::copy)
                        .toArray(RxDrugData.Interaction[]::new))
                .orElse(null);
    }
}
