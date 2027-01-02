/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/mcedt/mailbox/index.jsp,
 * upload.jsp, sent.jsp, and download.jsp.
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.io.File;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.integration.mcedt.Functions;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;

/**
 * Immutable view model for the MCEDT mailbox shell and its Upload, Sent, and Download tabs.
 *
 * @param tab              String active tab key ({@code first}, {@code upload}, {@code sent}, or {@code download})
 * @param serviceIds       List&lt;String&gt; configured billing numbers
 * @param defaultServiceId String first configured billing number, or empty string if none is configured
 * @param uploadFiles      List&lt;UploadFileRow&gt; outbox files displayed on the Upload tab
 * @param sent             SentSection data for the Sent tab, or {@code null} when another tab is active
 * @param download         DownloadSection data for the Download tab, or {@code null} when another tab is active
 * @since 2026-12-31
 */
public record MailboxViewModel(
        String tab,
        List<String> serviceIds,
        String defaultServiceId,
        List<UploadFileRow> uploadFiles,
        SentSection sent,
        DownloadSection download) {

    public MailboxViewModel {
        tab = tab == null || tab.isBlank() ? "first" : tab;
        serviceIds = serviceIds == null ? List.of() : List.copyOf(serviceIds);
        defaultServiceId = defaultServiceId == null ? "" : defaultServiceId;
        uploadFiles = uploadFiles == null ? List.of() : List.copyOf(uploadFiles);
    }

    /**
     * Builds the view model for the Menu tab.
     *
     * @return MailboxViewModel Menu tab model
     */
    public static MailboxViewModel menu() {
        return menu(ActionUtils.getServiceIds());
    }

    /**
     * Builds the view model for the Menu tab with the supplied billing numbers.
     *
     * @param serviceIds List&lt;String&gt; configured billing numbers
     * @return MailboxViewModel Menu tab model
     */
    public static MailboxViewModel menu(List<String> serviceIds) {
        List<String> ids = copyIds(serviceIds);
        return new MailboxViewModel("first", ids, firstId(ids), List.of(), null, null);
    }

    /**
     * Builds the view model for the Upload tab.
     *
     * @param files List&lt;File&gt; files currently in the outbox
     * @return MailboxViewModel Upload tab model
     */
    public static MailboxViewModel upload(List<File> files) {
        return upload(ActionUtils.getServiceIds(), files);
    }

    /**
     * Builds the view model for the Upload tab with the supplied billing numbers and outbox files.
     *
     * @param serviceIds List&lt;String&gt; configured billing numbers
     * @param files      List&lt;File&gt; files currently in the outbox
     * @return MailboxViewModel Upload tab model
     */
    public static MailboxViewModel upload(List<String> serviceIds, List<File> files) {
        List<String> ids = copyIds(serviceIds);
        List<UploadFileRow> rows = files == null
                ? List.of()
                : files.stream().filter(Objects::nonNull).map(UploadFileRow::of).toList();
        return new MailboxViewModel("upload", ids, firstId(ids), rows, null, null);
    }

    /**
     * Builds the view model for the Sent tab.
     *
     * @param sentPage MailboxPage current page of sent files
     * @param typeList TypeListResult available Ministry resource types, or {@code null}
     * @param detail   Detail selected file details for the overlay dialog, or {@code null}
     * @return MailboxViewModel Sent tab model
     */
    public static MailboxViewModel sent(MailboxPage sentPage, TypeListResult typeList, Detail detail) {
        return sent(ActionUtils.getServiceIds(), sentPage, typeList, ResourceStatus.values(), detail);
    }

    /**
     * Builds the view model for the Sent tab with explicit billing numbers and statuses.
     *
     * @param serviceIds List&lt;String&gt; configured billing numbers
     * @param sentPage   MailboxPage current page of sent files
     * @param typeList   TypeListResult available Ministry resource types, or {@code null}
     * @param statuses   ResourceStatus[] available status filter values, or {@code null}
     * @param detail     Detail selected file details for the overlay dialog, or {@code null}
     * @return MailboxViewModel Sent tab model
     */
    public static MailboxViewModel sent(
            List<String> serviceIds,
            MailboxPage sentPage,
            TypeListResult typeList,
            ResourceStatus[] statuses,
            Detail detail) {
        List<String> ids = copyIds(serviceIds);
        ResourceFilterForm filter = sentPage == null ? new ResourceFilterForm(null, null, null, null) : sentPage.filter();
        String selectedStatus = filter.status() == null ? null : filter.status().name();
        int pages = sentPage == null || sentPage.pages() == null ? 0 : sentPage.pages().intValue();
        List<TypeOption> types = typeList == null || typeList.getData() == null
                ? List.of()
                : typeList.getData().stream().filter(Objects::nonNull).map(TypeOption::of).toList();
        List<String> statusNames = statuses == null
                ? List.of()
                : Arrays.stream(statuses).filter(Objects::nonNull).map(ResourceStatus::name).toList();
        List<MailboxFile> files = sentPage == null || sentPage.files() == null ? List.of() : sentPage.files();
        List<DetailItem> details = DetailItem.itemsOf(detail);
        SentSection section = new SentSection(filter, selectedStatus, pages, types, statusNames, files, details);
        return new MailboxViewModel("sent", ids, firstId(ids), List.of(), section, null);
    }

    /**
     * Builds the view model for the Download tab.
     *
     * @param downloadPage MailboxPage current page of downloadable files
     * @return MailboxViewModel Download tab model
     */
    public static MailboxViewModel download(MailboxPage downloadPage) {
        return download(ActionUtils.getServiceIds(), downloadPage);
    }

    /**
     * Builds the view model for the Download tab with explicit billing numbers.
     *
     * @param serviceIds   List&lt;String&gt; configured billing numbers
     * @param downloadPage MailboxPage current page of downloadable files
     * @return MailboxViewModel Download tab model
     */
    public static MailboxViewModel download(List<String> serviceIds, MailboxPage downloadPage) {
        List<String> ids = copyIds(serviceIds);
        ResourceFilterForm filter = downloadPage == null
                ? new ResourceFilterForm(null, null, null, null)
                : downloadPage.filter();
        int pages = downloadPage == null || downloadPage.pages() == null ? 0 : downloadPage.pages().intValue();
        List<MailboxFile> files = downloadPage == null || downloadPage.files() == null
                ? List.of()
                : downloadPage.files();
        return new MailboxViewModel("download", ids, firstId(ids), List.of(), null,
                new DownloadSection(filter, pages, files));
    }

    private static List<String> copyIds(List<String> serviceIds) {
        return serviceIds == null ? List.of() : List.copyOf(serviceIds);
    }

    private static String firstId(List<String> serviceIds) {
        return serviceIds.isEmpty() ? "" : serviceIds.getFirst();
    }

    /**
     * One outbox file row on the Upload tab.
     *
     * @param name        String filename inside the outbox directory
     * @param defaultType String preselected upload resource type ({@code OB} or {@code CL})
     * @param created     String formatted modification timestamp matching {@link Date#toString()}
     */
    public record UploadFileRow(String name, String defaultType, String created) {

        private static UploadFileRow of(File file) {
            String name = file.getName();
            String defaultType = name.startsWith("OBEC") ? "OB" : "CL";
            return new UploadFileRow(name, defaultType, new Date(file.lastModified()).toString());
        }
    }

    /**
     * Data rendered by the Sent tab fragment.
     *
     * @param filter         ResourceFilterForm active filter parameters
     * @param selectedStatus String active status filter name, or {@code null}
     * @param pages          int total number of result pages
     * @param resourceTypes  List&lt;TypeOption&gt; available resource type options
     * @param statuses       List&lt;String&gt; available status names
     * @param files          List&lt;MailboxFile&gt; sent files on the current page
     * @param details        List&lt;DetailItem&gt; selected file metadata for the overlay dialog
     */
    public record SentSection(
            ResourceFilterForm filter,
            String selectedStatus,
            int pages,
            List<TypeOption> resourceTypes,
            List<String> statuses,
            List<MailboxFile> files,
            List<DetailItem> details) {

        public SentSection {
            resourceTypes = resourceTypes == null ? List.of() : List.copyOf(resourceTypes);
            statuses = statuses == null ? List.of() : List.copyOf(statuses);
            files = files == null ? List.of() : List.copyOf(files);
            details = details == null ? List.of() : List.copyOf(details);
        }
    }

    /**
     * Data rendered by the Download tab fragment.
     *
     * @param filter ResourceFilterForm active filter parameters
     * @param pages  int total number of result pages
     * @param files  List&lt;MailboxFile&gt; downloadable files on the current page
     */
    public record DownloadSection(
            ResourceFilterForm filter,
            int pages,
            List<MailboxFile> files) {

        public DownloadSection {
            files = files == null ? List.of() : List.copyOf(files);
        }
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
