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

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The "Photos" widget (#4349): a bar with a camera button, which takes a photo with the webcam, and
 * a "+" button, which uploads one; each is filed in the chart as a "photo" document
 * ({@code ChartSpacePhoto2Action}) and then shows in the Documents box. The page draws the bar
 * itself (chartspace-photo.js), so nothing is loaded here. No settings; at most one per layout.
 *
 * @since 2026-12-07
 */
@Component
public class PhotoWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "photos";

    @Override
    public String typeId() {
        return TYPE_ID;
    }

    /** No settings: whatever was submitted is replaced by none. */
    @Override
    public Optional<Map<String, Object>> cleanSettings(JsonNode settings) {
        return Optional.of(Map.of());
    }

    @Override
    public String defaultTitle(Map<String, Object> settings) {
        return "Photos";
    }

    @Override
    public boolean onePerLayout() {
        return true;
    }

    @Override
    public RowBlockDto load(ChartSpaceBlockContext context, Map<String, Object> settings) {
        return new RowBlockDto(BlockStatus.EMPTY, List.of());
    }
}
