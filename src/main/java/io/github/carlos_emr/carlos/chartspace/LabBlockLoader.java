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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayLabAction22Action;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Data logic of the ChartSpace Labs block (#4349).
 *
 * <p>Lists what the legacy eChart's Lab Result box lists ({@link EctDisplayLabAction22Action}): the
 * latest visible version of each of the patient's labs, in that box's order, with the abnormal
 * flag, whether the signed-in provider has opened it, and the legacy viewer for its lab type.</p>
 *
 * <p>Reads go through {@link CommonLabResultData}, as the legacy box's do; nothing is logged here.</p>
 *
 * @since 2026-11-30
 */
@Service
public class LabBlockLoader implements ChartSpaceBlockLoader {

    /** The block's id in the layout, the page and {@code encounter/chartspace/block?id=}. */
    public static final String BLOCK_ID = "labs";

    private final SecurityInfoManager securityInfoManager;
    private final LabReads reads;

    @Autowired
    public LabBlockLoader(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao) {
        this(securityInfoManager, new LegacyLabReads(oscarLogDao));
    }

    /** Test seam: {@code reads} replaces the lab reads. */
    LabBlockLoader(SecurityInfoManager securityInfoManager, LabReads reads) {
        this.securityInfoManager = securityInfoManager;
        this.reads = reads;
    }

    @Override
    public String blockId() {
        return BLOCK_ID;
    }

    @Override
    public RowBlockDto load(LoggedInInfo info, int demographicNo) {
        if (!securityInfoManager.hasPrivilege(info, "_lab", "r", String.valueOf(demographicNo))) {
            return new RowBlockDto(BlockStatus.NO_ACCESS, List.of());
        }
        // The legacy box's order: the latest visible versions, in LabResultData's own order.
        List<LabResultData> labs = new ArrayList<>(reads.latestLabs(info, demographicNo));
        Collections.sort(labs);
        String providerNo = info.getLoggedInProviderNo();
        // Which labs this provider has read, in one query rather than one per lab.
        java.util.Set<String> read = reads.readSegments(providerNo,
                labs.stream().map(LabResultData::getSegmentID).toList());
        List<RowBlockDto.Row> rows = new ArrayList<>();
        for (LabResultData lab : labs) {
            Date date = reads.serviceDate(info, lab);
            List<RowFlag> flags = new ArrayList<>();
            if (lab.isAbnormal()) {
                flags.add(RowFlag.ABNORMAL);
            }
            if (!read.contains(lab.getSegmentID())) {
                flags.add(RowFlag.UNREAD);
            }
            rows.add(new RowBlockDto.Row(displayName(lab), "",
                    date == null ? "" : new SimpleDateFormat("yyyy-MM-dd").format(date), "",
                    viewerPath(lab, demographicNo, providerNo), flags, List.of(
                            new RowBlockDto.Detail("discipline", lab.getDiscipline()),
                            new RowBlockDto.Detail("orderedBy", lab.getRequestingClient()))));
        }
        return RowBlockDto.of(rows);
    }

    static String displayName(LabResultData lab) {
        String label = lab.getLabel();
        return label == null || label.isEmpty() ? lab.getDiscipline() : label;
    }

    /** The legacy box's viewer for the lab's type. */
    static String viewerPath(LabResultData lab, int demographicNo, String providerNo) {
        String common = "demographicId=" + demographicNo + "&providerNo=" + enc(providerNo)
                + "&segmentID=" + enc(lab.getSegmentID()) + "&multiID=" + enc(lab.multiLabId);
        if (lab.isMDS()) {
            return "/oscarMDS/ViewSegmentDisplay?" + common + "&status=" + enc(lab.getReportStatus());
        }
        if (lab.isCML()) {
            return "/lab/CA/ON/ViewCMLDisplay?" + common;
        }
        if (lab.isHL7TEXT()) {
            return "/lab/CA/ALL/ViewLabDisplay?" + common;
        }
        return "/lab/CA/BC/ViewLabDisplay?" + common;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    /** The reads the block makes, so a unit test can supply them. */
    interface LabReads {

        List<LabResultData> latestLabs(LoggedInInfo info, int demographicNo);

        /** The lab's service date, else its stored date; {@code null} when neither is known. */
        Date serviceDate(LoggedInInfo info, LabResultData lab);

        /** The lab segment ids, of those given, the provider has opened (an audit "read" entry). */
        java.util.Set<String> readSegments(String providerNo, java.util.Collection<String> segmentIds);
    }

    /**
     * The legacy box's reads. The loader is a shared bean: nothing about one provider's view is kept
     * here, only each HL7 lab version's service date (see {@link #serviceDates}).
     */
    static final class LegacyLabReads implements LabReads {

        /** How long a parsed service date is kept, and how many. */
        static final java.time.Duration DATE_KEEP = java.time.Duration.ofHours(1);
        static final int DATE_ENTRIES = 20_000;

        private final OscarLogDao oscarLogDao;
        /**
         * Service dates of HL7 lab versions, by segment id. Finding one means parsing the stored
         * message (several ms each, so most of this box's time for a patient with many labs). A
         * stored version does not change: a corrected result arrives as a new version with its own
         * segment id. Only dates found are kept, so a failed read is tried again next time. Kept in
         * this server's memory only, never sent anywhere but the page that shows the lab.
         */
        private final com.github.benmanes.caffeine.cache.Cache<String, Long> serviceDates =
                com.github.benmanes.caffeine.cache.Caffeine.newBuilder().expireAfterWrite(DATE_KEEP)
                        .maximumSize(DATE_ENTRIES).build();

        LegacyLabReads(OscarLogDao oscarLogDao) {
            this.oscarLogDao = oscarLogDao;
        }

        @Override
        public List<LabResultData> latestLabs(LoggedInInfo info, int demographicNo) {
            List<LabResultData> all = new CommonLabResultData().populateLabResultsData(info, "",
                    String.valueOf(demographicNo), "", "", "", "U");
            return CommonLabResultData.latestVisibleVersions(all);
        }

        @Override
        public Date serviceDate(LoggedInInfo info, LabResultData lab) {
            if (!LabResultData.HL7TEXT.equals(lab.labType) || lab.getSegmentID() == null) {
                return lab.getDateObj();
            }
            // Load once per version. A missing service date leaves no cache entry, so it can be retried.
            Long millis = serviceDates.get(lab.getSegmentID(), id -> {
                Date parsed = new EctDisplayLabAction22Action.ServiceDateLoader(lab).determineResultDate(info);
                return parsed == null ? null : parsed.getTime();
            });
            // Cache.get can return null when the mapping has no value. Fall back only for this read.
            return Optional.ofNullable(millis).map(Date::new).orElseGet(lab::getDateObj);
        }

        @Override
        public java.util.Set<String> readSegments(String providerNo, java.util.Collection<String> segmentIds) {
            return oscarLogDao.findReadContentIds(providerNo, "lab", segmentIds);
        }
    }
}
