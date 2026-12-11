/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestExtDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class ConsultationEditSnapshotLoaderUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"chart", "consultation", "module"})
    void refusesBeforeLoadingClinicalFieldsOrPanelsWhenReadAccessIsMissing(String denied) {
        var requests = mock(ConsultationRequestDao.class);
        var extras = mock(ConsultationRequestExtDao.class);
        var attachments = mock(ConsultDocsDao.class);
        var security = mock(SecurityInfoManager.class);
        var panels = mock(ConsultationManager.class);
        var unavailable = mock(UnavailableHrmAttachmentService.class);
        var user = mock(LoggedInInfo.class);
        var stored = new ConsultationRequest();
        stored.setDemographicId(42);
        when(requests.find(7)).thenReturn(stored);
        when(security.hasPrivilege(user, "_con", "r", "42")).thenReturn(!"consultation".equals(denied));
        when(security.isAllowedAccessToPatientRecord(user, 42)).thenReturn(!"chart".equals(denied));
        when(security.hasPrivilege(user, "_con", "r", (String) null)).thenReturn(!"module".equals(denied));

        var loader = new ConsultationEditSnapshotLoader(requests, extras, attachments, security, panels, unavailable);
        assertThatThrownBy(() -> loader.load(user, "7", "99", null, null)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(extras, attachments, panels, unavailable);
    }

    @Test
    void ordersOnlyStoredHl7VersionsWithoutMatchingCollidingSourcesOrLookingUpUnavailableLabs() {
        var first = new LabResultData(LabResultData.HL7TEXT);
        first.setSegmentID("10");
        var second = new LabResultData(LabResultData.HL7TEXT);
        second.setSegmentID("20");
        var cml = new LabResultData(LabResultData.CML);
        cml.setSegmentID("10");
        var unavailable = new LabResultData(LabResultData.HL7TEXT);
        unavailable.setSegmentID("40");
        unavailable.setAttachmentUnavailable(true);
        try (var versions = mockStatic(Hl7textResultsData.class)) {
            versions.when(() -> Hl7textResultsData.getMatchingLabs("20")).thenReturn("10,20");
            var sorted = ConsultationEditSnapshotLoader.sortLabVersions(new ArrayList<>(List.of(cml, unavailable, first, second)));
            assertThat(sorted).containsExactlyInAnyOrder(first, second, cml, unavailable).containsSubsequence(second, first);
            assertThat(first.getDescription()).isEqualTo("v1");
            assertThat(cml.getDescription()).isNotEqualTo("v1");
            versions.verify(() -> Hl7textResultsData.getMatchingLabs("20"));
            versions.verifyNoMoreInteractions();
        }
    }
}
