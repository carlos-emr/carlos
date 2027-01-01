/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/index.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;

/**
 * Immutable view model for the MCEDT resource list page ({@code WEB-INF/jsp/mcedt/index.jsp}).
 *
 * @param selectedResourceType String the selected resource type filter, or {@code null} for all
 * @param selectedStatus       String the selected status filter name, or {@code null} for all
 * @param selectedPageNo       int the selected page number (1-based)
 * @param resourceTypes        List&lt;TypeOption&gt; available resource type filter options
 * @param statuses             List&lt;String&gt; available resource status filter names
 * @param pages                int total number of result pages
 * @param files                List&lt;ResourceRow&gt; resource rows on the current page
 * @since 2026-12-31
 */
public record McedtIndexViewModel(
        String selectedResourceType,
        String selectedStatus,
        int selectedPageNo,
        List<TypeOption> resourceTypes,
        List<String> statuses,
        int pages,
        List<ResourceRow> files) {

    public McedtIndexViewModel {
        resourceTypes = resourceTypes == null ? List.of() : List.copyOf(resourceTypes);
        statuses = statuses == null ? List.of() : List.copyOf(statuses);
        files = files == null ? List.of() : List.copyOf(files);
    }

    /**
     * Builds the view model from the session resource page, type list, statuses, and active filter.
     *
     * @param detail   ResourcePage the current page of Ministry resources, or {@code null}
     * @param typeList TypeListResult available Ministry resource types, or {@code null}
     * @param statuses ResourceStatus[] all resource status enum values, or {@code null}
     * @param filter   ResourceFilterForm active filter parameters, or {@code null}
     * @return McedtIndexViewModel prepared immutable view model
     */
    public static McedtIndexViewModel of(
            ResourcePage detail,
            TypeListResult typeList,
            ResourceStatus[] statuses,
            ResourceFilterForm filter) {
        String selectedType = filter == null ? null : filter.resourceType();
        String selectedStatus = filter == null || filter.status() == null ? null : filter.status().name();
        int selectedPageNo = filter == null || filter.pageNo() == null ? 1 : filter.pageNo();
        List<TypeOption> types = typeList == null || typeList.getData() == null
                ? List.of()
                : typeList.getData().stream()
                        .filter(Objects::nonNull)
                        .map(TypeOption::of)
                        .toList();
        List<String> statusNames = statuses == null
                ? List.of()
                : Arrays.stream(statuses).filter(Objects::nonNull).map(ResourceStatus::name).toList();
        int pageCount = detail == null || detail.pages() == null ? 0 : detail.pages().intValue();
        List<ResourceRow> rows = detail == null || detail.files() == null
                ? List.of()
                : detail.files().stream()
                        .filter(Objects::nonNull)
                        .map(ResourceRow::of)
                        .toList();
        return new McedtIndexViewModel(selectedType, selectedStatus, selectedPageNo, types, statusNames, pageCount, rows);
    }

    /**
     * One resource type filter choice.
     *
     * @param resourceType  String code identifying the resource type
     * @param access        String access level description
     * @param descriptionEn String English display description
     */
    public record TypeOption(String resourceType, String access, String descriptionEn) {

        /**
         * Converts a Ministry {@link TypeListData} entry to an immutable option.
         *
         * @param data TypeListData the service type entry
         * @return TypeOption immutable option record
         */
        public static TypeOption of(TypeListData data) {
            return new TypeOption(
                    data.getResourceType(),
                    Objects.toString(data.getAccess(), ""),
                    data.getDescriptionEn());
        }
    }

    /**
     * One displayed row in the MCEDT resource table.
     *
     * @param resourceId    String decimal resource identifier
     * @param created       Date defensive copy of the creation timestamp, or {@code null}
     * @param resourceType  String resource type code
     * @param resultCode    String Ministry result code
     * @param resultMessage String Ministry result message
     * @param status        String resource status name
     * @param description   String resource description
     */
    public record ResourceRow(
            String resourceId,
            Date created,
            String resourceType,
            String resultCode,
            String resultMessage,
            String status,
            String description) {

        public ResourceRow {
            created = created == null ? null : new Date(created.getTime());
        }

        @Override
        public Date created() {
            return created == null ? null : new Date(created.getTime());
        }

        private static ResourceRow of(ResourcePage.Resource resource) {
            return new ResourceRow(
                    Objects.toString(resource.resourceID(), null),
                    resource.created(),
                    resource.resourceType(),
                    resource.resultCode(),
                    resource.resultMessage(),
                    Objects.toString(resource.status(), null),
                    resource.description());
        }
    }
}
