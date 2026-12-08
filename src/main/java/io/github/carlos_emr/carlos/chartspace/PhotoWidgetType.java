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
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.EDocUtil.EDocSort;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayDocs2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * The "Photos" widget (#4349): the patient's photos, shown in the box, under a bar with a camera
 * button, which takes a photo with the webcam, and a "+" button, which uploads one. Each new photo
 * is filed in the chart as a "photo" document ({@code ChartSpacePhoto2Action}), so it also shows in
 * the Documents box and the document manager; the widget then shows it first.
 *
 * <p>The photos are the patient's active documents of the "photo" type stored as a JPEG, PNG or
 * WebP image, newest first, at most {@link #MAX_PHOTOS}. The page draws each from the legacy
 * document display ({@code documentManager/ManageDocument?method=display}), which checks the
 * provider's access to the document's patient and audits every view, as opening it from Documents
 * does. Seeing them needs {@code _edoc r} for the patient; the bar's buttons need {@code _edoc w},
 * which the page is told separately. No settings; at most one per layout.</p>
 *
 * @since 2026-12-07
 */
@Component
public class PhotoWidgetType implements ChartSpaceWidgetType {

    /** The stored type id. */
    public static final String TYPE_ID = "photos";
    /** The most photos the box shows; older ones stay in Documents. */
    static final int MAX_PHOTOS = 12;
    /** What the widget shows: what the photo endpoint stores. */
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final SecurityInfoManager securityInfoManager;
    private final BiFunction<LoggedInInfo, Integer, List<EDoc>> activeDocuments;

    @Autowired
    public PhotoWidgetType(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, (info, demographicNo) -> EDocUtil.listDocs(info, "demographic",
                String.valueOf(demographicNo), null, EDocUtil.PRIVATE, EDocSort.OBSERVATIONDATE, "active"));
    }

    /** Test seam: replaces the document list. */
    PhotoWidgetType(SecurityInfoManager securityInfoManager, BiFunction<LoggedInInfo, Integer, List<EDoc>> activeDocuments) {
        this.securityInfoManager = securityInfoManager;
        this.activeDocuments = activeDocuments;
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
        return "Photos";
    }

    @Override
    public boolean onePerLayout() {
        return true;
    }

    /**
     * The patient's photos, newest filed first: each row's title is the document's description,
     * its date the document's date, and its path the document display that draws the image.
     */
    @Override
    public RowBlockDto load(ChartSpaceBlockContext context, Map<String, Object> settings) {
        LoggedInInfo info = context.loggedInInfo();
        int demographicNo = context.demographicNo();
        if (!securityInfoManager.hasPrivilege(info, "_edoc", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        List<EDoc> photos = new ArrayList<>();
        for (EDoc document : activeDocuments.apply(info, demographicNo)) {
            String type = document.getContentType();
            if (ChartSpacePhotoPersister.DOCTYPE.equals(document.getType()) && type != null
                    && IMAGE_TYPES.contains(type.toLowerCase(Locale.ROOT))) {
                photos.add(document);
            }
        }
        // Document numbers grow as documents are filed, so the highest is the newest photo, even
        // between photos taken on the same day.
        photos.sort(Comparator.comparingLong(PhotoWidgetType::number).reversed());
        String providerNo = info.getLoggedInProviderNo();
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (EDoc photo : photos.subList(0, Math.min(MAX_PHOTOS, photos.size()))) {
            rows.add(new RowBlockDto.Row(photo.getDescription(), "",
                    RowBlockDto.isoDay(EctDisplayDocs2Action.observationDate(photo.getObservationDate())), "",
                    DocumentBlockLoader.viewerPath(photo, providerNo), List.of()));
        }
        return RowBlockDto.of(rows);
    }

    private static long number(EDoc document) {
        try {
            return Long.parseLong(document.getDocId());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
