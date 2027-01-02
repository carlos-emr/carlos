/**
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable view model for the measurement customization menu page.
 *
 * @param groupLinks popup links for adding and editing measurement groups
 * @param typeLinks popup links for viewing and adding measurement types
 * @param viewMappingLink popup link for viewing LOINC mappings
 * @param mappingLinks popup links for adding, removing, and remapping LOINC mappings
 * @param instructionLinks popup links for adding measuring instructions
 * @param styleSheetLinks popup links for viewing and adding measurement style sheets
 * @since 2027-01-01
 */
public record CarlosMeasurementCustomizationViewModel(
        List<PopupLink> groupLinks,
        List<PopupLink> typeLinks,
        PopupLink viewMappingLink,
        List<PopupLink> mappingLinks,
        List<PopupLink> instructionLinks,
        List<PopupLink> styleSheetLinks) {

    public CarlosMeasurementCustomizationViewModel {
        groupLinks = List.copyOf(groupLinks);
        typeLinks = List.copyOf(typeLinks);
        mappingLinks = List.copyOf(mappingLinks);
        instructionLinks = List.copyOf(instructionLinks);
        styleSheetLinks = List.copyOf(styleSheetLinks);
    }

    /**
     * One popup link on the customization menu.
     *
     * @param href application-root-relative path resolved against the page base href
     * @param labelKey resource bundle key, or {@code null} when {@code label} is fixed text
     * @param label fixed link text, or {@code null} when {@code labelKey} is used
     * @param height popup window height in pixels
     * @param width popup window width in pixels
     */
    public record PopupLink(String href, String labelKey, String label, int height, int width) {
    }
}
