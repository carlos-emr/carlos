/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest.conversion.summary;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The guidelines that warn about a FAKE patient, as the REST service lists them. */
@Tag("unit")
class DecisionSupportSummaryUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldLinkToTheGuideline_withAnAddressAndNothingElse() throws Exception {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        DSConsequence warning = new DSConsequence();
        warning.setConsequenceType(DSConsequence.ConsequenceType.warning);
        DSGuideline guideline = mock(DSGuideline.class);
        when(guideline.getId()).thenReturn(5);
        when(guideline.getTitle()).thenReturn("FAKE guideline");
        when(guideline.evaluate(any(), any())).thenReturn(List.of(warning));
        DSService guidelines = mock(DSService.class);
        when(guidelines.getDsGuidelinesByProvider("999998")).thenReturn(List.of(guideline));
        DecisionSupportSummary summary = new DecisionSupportSummary();
        ReflectionTestUtils.setField(summary, "dsService", guidelines);

        assertThat(summary.getSummary(user, 101, "decisionsupport").getSummaryItem()).singleElement()
                .satisfies(item -> assertThat(item.getAction()).isEqualTo(
                        "../encounter/decisionSupport/guidelineAction?method=detail&guidelineId=5&provider_no=999998&demographic_no=101"));
    }
}
