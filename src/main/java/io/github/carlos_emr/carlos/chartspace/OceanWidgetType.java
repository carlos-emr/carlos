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
 * The Ocean widget (#4349): a box that hosts Ocean's toolbar, as the legacy eChart hosts it under
 * its notes. The toolbar comes from the clinic's Ocean host and is drawn by the page itself
 * ({@code js/custom/ocean/cme.js}, then Ocean's own script); the server sends no rows for it, so
 * {@link #load} answers EMPTY if it is ever asked. Whether the toolbar loads follows the legacy
 * switches exactly: the {@code cme_js=ocean} property, the clinic's Show Ocean setting and the
 * provider's Display OCEAN UI preference ({@code ViewChartSpace2Action}). No settings; at most one
 * per layout, since the toolbar takes the page's single {@code #ocean_placeholder}.
 *
 * <p><b>On hold:</b> {@link #AVAILABLE} is {@code false} until the Ocean widget is confirmed for
 * ChartSpace. The code stays; no layout may hold the widget and the page does not offer it. Setting
 * it to {@code true} brings it back (and re-enables the Ocean tests in ViewChartSpace2ActionUnitTest).</p>
 *
 * @since 2026-12-03
 */
@Component
public class OceanWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "ocean";

    /** Whether layouts may hold an Ocean widget; on hold pending confirmation (#4349). */
    public static final boolean AVAILABLE = false;

    @Override
    public boolean available() {
        return AVAILABLE;
    }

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
        return "Ocean";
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
