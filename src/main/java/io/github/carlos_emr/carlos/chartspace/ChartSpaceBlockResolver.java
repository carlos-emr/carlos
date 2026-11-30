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
package io.github.carlos_emr.carlos.chartspace;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Finds the {@link ChartSpaceBlockLoader} for a block id.
 *
 * <p>Spring hands this every loader bean, so a new block is found without being listed here. The
 * ids are checked once, at startup: a malformed or duplicate id stops the application from starting
 * rather than making one block quietly unreachable.</p>
 *
 * @since 2026-11-30
 */
@Service
public class ChartSpaceBlockResolver {

    /** Block ids are lower camel case ASCII, so they are safe as a parameter, a JSON key and a CSS hook. */
    static final Pattern BLOCK_ID = Pattern.compile("[a-z][A-Za-z0-9]{0,39}");

    private final Map<String, ChartSpaceBlockLoader> loaders;

    @Autowired
    public ChartSpaceBlockResolver(List<ChartSpaceBlockLoader> loaders) {
        Map<String, ChartSpaceBlockLoader> byId = new LinkedHashMap<>();
        for (ChartSpaceBlockLoader loader : loaders) {
            String id = loader.blockId();
            if (id == null || !BLOCK_ID.matcher(id).matches()) {
                throw new IllegalStateException("Invalid ChartSpace block id from " + loader.getClass().getName());
            }
            if (byId.putIfAbsent(id, loader) != null) {
                throw new IllegalStateException("Duplicate ChartSpace block id: " + id);
            }
        }
        this.loaders = Collections.unmodifiableMap(byId);
    }

    /**
     * @param blockId the requested id, as sent; may be {@code null}
     * @return the block's loader, or empty for an unknown or missing id
     */
    public Optional<ChartSpaceBlockLoader> find(String blockId) {
        return blockId == null ? Optional.empty() : Optional.ofNullable(loaders.get(blockId));
    }

    /** @return every registered block id */
    public Set<String> blockIds() {
        return loaders.keySet();
    }
}
