/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayLabAction22Action.ServiceDateLoader;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link LabBlockLoader}: the legacy Lab Result box's rows, order, flags and viewers.
 * The base class supplies the {@code OscarLogDao} that {@link LabResultData}'s constructor looks up.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("LabBlockLoader")
class LabBlockLoaderUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private LoggedInInfo info;
    private final List<LabResultData> latest = new ArrayList<>();
    private final Set<String> read = new HashSet<>();
    private int listReads;
    private LabBlockLoader loader;
    private int readChecks;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(any(), eq("_lab"), eq("r"), eq("2"))).thenReturn(true);
        loader = new LabBlockLoader(security, new LabBlockLoader.LabReads() {
            @Override
            public List<LabResultData> latestLabs(LoggedInInfo who, int demographicNo) {
                listReads++;
                return latest;
            }

            @Override
            public Date serviceDate(LoggedInInfo who, LabResultData lab) {
                return lab.getDateObj();
            }

            @Override
            public java.util.Set<String> readSegments(String providerNo, java.util.Collection<String> segmentIds) {
                assertThat(providerNo).isEqualTo("999998");
                readChecks++;
                return segmentIds.stream().filter(read::contains).collect(java.util.stream.Collectors.toSet());
            }
        });
    }

    private static LabResultData hl7(String segmentId, String label, String discipline, String dateTime) {
        LabResultData lab = new LabResultData(LabResultData.HL7TEXT);
        lab.setSegmentID(segmentId);
        lab.label = label;
        lab.discipline = discipline;
        lab.dateTime = dateTime;
        lab.multiLabId = segmentId;
        return lab;
    }

    @Test
    @DisplayName("should cache only parsed service dates by HL7 version and retry a failed parse")
    void shouldCacheParsedDatesOnly_byHl7Version() {
        var reads = new LabBlockLoader.LegacyLabReads(null);
        var lab = hl7("5", "", "CHEM", "2020-03-04 10:00:00");
        var corrected = hl7("6", "", "CHEM", "2020-03-05 10:00:00");
        try (var parsers = org.mockito.Mockito.mockConstruction(ServiceDateLoader.class, (parser, context) ->
                when(parser.determineResultDate(info)).thenReturn(context.getCount() == 1 ? null : new Date(context.getCount())))) {
            assertThat(reads.serviceDate(info, lab)).isEqualTo(lab.getDateObj());
            reads.serviceDate(info, lab).setTime(99);
            assertThat(reads.serviceDate(info, lab)).isEqualTo(new Date(2));
            assertThat(reads.serviceDate(info, corrected)).isEqualTo(new Date(3));
            lab.setSegmentID(null);
            assertThat(reads.serviceDate(info, lab)).isEqualTo(lab.getDateObj());
            lab.labType = LabResultData.Spire;
            assertThat(reads.serviceDate(info, lab)).isEqualTo(lab.getDateObj());
            assertThat(parsers.constructed()).hasSize(3);
        }
    }

    @Test
    @DisplayName("should answer NO_ACCESS without listing labs when _lab read is missing")
    void shouldReturnNoAccess_whenLabReadMissing() {
        when(security.hasPrivilege(any(), eq("_lab"), eq("r"), eq("2"))).thenReturn(false);

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        assertThat(listReads).isZero();
    }

    @Test
    @DisplayName("should list newest first, name each by label else discipline, and flag unread and abnormal")
    void shouldListNewestFirst_withFlags() {
        LabResultData old = hl7("5", "", "CHEM", "2020-03-04 10:00:00");
        LabResultData recent = hl7("9", "FAKE CBC", "HEM", "2025-06-01 08:30:00");
        recent.abn = true;
        latest.addAll(List.of(old, recent));
        read.add("5");

        RowBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.OK);
        assertThat(dto.items()).extracting(RowBlockDto.Row::title).containsExactly("FAKE CBC", "CHEM");
        assertThat(dto.items().get(0).date()).isEqualTo("2025-06-01");
        assertThat(dto.items().get(0).flags()).containsExactly(RowFlag.ABNORMAL, RowFlag.UNREAD);
        assertThat(dto.items().get(1).flags()).isEmpty();
        assertThat(dto.items().get(0).details()).as("the discipline shows on hover; blank facts are left out")
                .containsExactly(new RowBlockDto.Detail("discipline", "HEM"));
        assertThat(readChecks).as("one read check for every lab").isEqualTo(1);
    }

    @Test
    @DisplayName("should open an HL7 lab in the HL7 viewer with every parameter encoded")
    void shouldBuildLegacyViewerPath_forHl7() {
        assertThat(LabBlockLoader.viewerPath(hl7("7&x", "", "", null), 2, "999998"))
                .isEqualTo("/lab/CA/ALL/ViewLabDisplay?demographicId=2&providerNo=999998&segmentID=7%26x&multiID=7%26x");
    }

    @Test
    @DisplayName("should leave the date blank when the HL7 message and the stored lab both lack a date")
    void shouldLeaveDateBlank_whenBothDatesAreUnknown() {
        var lab = hl7("11", "FAKE CBC", "HEM", null);
        latest.add(lab);
        var reads = new LabBlockLoader.LegacyLabReads(null);
        try (var parsers = org.mockito.Mockito.mockConstruction(ServiceDateLoader.class)) {
            assertThat(reads.serviceDate(info, lab)).isNull();
            assertThat(reads.serviceDate(info, lab)).isNull();
            assertThat(parsers.constructed()).hasSize(2);
        }
        assertThat(loader.load(info, 2).items().getFirst().date()).isEmpty();
    }

    @Test
    @DisplayName("should keep the legacy viewers for lab types without HL7 service dates")
    void shouldKeepLegacyViewer_forNonHl7Labs() {
        var lab = new LabResultData(LabResultData.CML);
        lab.setSegmentID("11");
        assertThat(LabBlockLoader.viewerPath(lab, 2, "999998")).startsWith("/lab/CA/ON/ViewCMLDisplay?");
        lab.labType = LabResultData.MDS;
        assertThat(LabBlockLoader.viewerPath(lab, 2, "999998")).startsWith("/oscarMDS/ViewSegmentDisplay?");
        lab.labType = LabResultData.EXCELLERIS;
        assertThat(LabBlockLoader.viewerPath(lab, 2, "999998")).startsWith("/lab/CA/BC/ViewLabDisplay?");
    }

    @Test
    @DisplayName("should answer EMPTY when the patient has no labs")
    void shouldReturnEmpty_whenNoLabs() {
        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
    }
}
