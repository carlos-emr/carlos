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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/info.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt;

import java.util.Date;
import java.util.List;
import java.util.Objects;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;

/**
 * Immutable view model for the MCEDT resource details page ({@code WEB-INF/jsp/mcedt/info.jsp}).
 *
 * @param items List&lt;DetailItem&gt; resource metadata entries returned by the Ministry
 * @since 2026-12-31
 */
public record McedtInfoViewModel(List<DetailItem> items) {

    public McedtInfoViewModel {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * Converts a Ministry {@link Detail} response into an immutable view model.
     *
     * @param detail Detail service response, or {@code null}
     * @return McedtInfoViewModel prepared immutable view model
     */
    public static McedtInfoViewModel of(Detail detail) {
        return new McedtInfoViewModel(itemsOf(detail));
    }

    /**
     * Converts a Ministry {@link Detail} response into an immutable list of display items.
     *
     * @param detail Detail service response, or {@code null}
     * @return List&lt;DetailItem&gt; immutable list of detail items
     */
    public static List<DetailItem> itemsOf(Detail detail) {
        if (detail == null || detail.getData() == null) {
            return List.of();
        }
        return detail.getData().stream()
                .filter(Objects::nonNull)
                .map(DetailItem::of)
                .toList();
    }

    /**
     * One resource detail record ready for display without JAXB calendar helpers in the JSP.
     *
     * @param resourceId    String decimal resource identifier
     * @param created       Date defensive copy of the creation timestamp, or {@code null}
     * @param description   String resource description
     * @param resourceType  String resource type code
     * @param modified      Date defensive copy of the modification timestamp, or {@code null}
     * @param resultCode    String Ministry result code
     * @param resultMessage String Ministry result message
     * @param status        String resource status name
     */
    public record DetailItem(
            String resourceId,
            Date created,
            String description,
            String resourceType,
            Date modified,
            String resultCode,
            String resultMessage,
            String status) {

        public DetailItem {
            created = created == null ? null : new Date(created.getTime());
            modified = modified == null ? null : new Date(modified.getTime());
        }

        @Override
        public Date created() {
            return created == null ? null : new Date(created.getTime());
        }

        @Override
        public Date modified() {
            return modified == null ? null : new Date(modified.getTime());
        }

        private static DetailItem of(DetailData data) {
            CommonResult result = data.getResult();
            return new DetailItem(
                    Objects.toString(data.getResourceID(), null),
                    Functions.toDate(data.getCreateTimestamp()),
                    data.getDescription(),
                    data.getResourceType(),
                    Functions.toDate(data.getModifyTimestamp()),
                    result == null ? null : result.getCode(),
                    result == null ? null : result.getMsg(),
                    Objects.toString(data.getStatus(), null));
        }
    }
}
