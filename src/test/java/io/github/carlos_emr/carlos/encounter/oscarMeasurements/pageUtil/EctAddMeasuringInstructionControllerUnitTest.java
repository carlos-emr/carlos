/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Add Measuring Instruction stores a further instruction of a known measurement type and says so. The note once
 * ended in {@code {0}}, because the value for its placeholder was handed over as the text to show without one.
 *
 * @since 2026-12-29
 */
@Tag("unit")
class EctAddMeasuringInstructionControllerUnitTest extends CarlosUnitTestBase {
    private MeasurementTypeDao types;
    private MockHttpServletRequest request;
    private final PageMessages messages = PageRequests.messages();
    private EctAddMeasuringInstructionController action;
    private String typeDisplayName;
    private String measuringInstrc;
    private String validation;

    @BeforeEach
    void setUp() {
        types = mock(MeasurementTypeDao.class);
        registerMock(MeasurementTypeDao.class, types);
        registerMock(ValidationsDao.class, mock(ValidationsDao.class));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(user, "_admin.measurements", "w", null)).thenReturn(true);
        request = new MockHttpServletRequest("POST", "/encounter/oscarMeasurements/AddMeasuringInstruction");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        action = new EctAddMeasuringInstructionController(types);
        typeDisplayName = "Synthetic weight";
        measuringInstrc = "in kg";
        validation = "4";
    }

    @Test
    void shouldStoreTheInstructionAndSaySo_whenTheTypeIsKnown() throws Exception {
        MeasurementType known = new MeasurementType();
        known.setType("SYNWT");
        known.setTypeDescription("Synthetic description");
        when(types.findByTypeDisplayName("Synthetic weight")).thenReturn(List.of(known));
        doAnswer(saved -> {
            ReflectionTestUtils.setField(saved.<MeasurementType>getArgument(0), "id", 7);
            return null;
        }).when(types).persist(any());

        assertThat(action.execute(/*response:new MockHttpServletResponse()*/ request, typeDisplayName, measuringInstrc, validation, messages)).isEqualTo("success");

        ArgumentCaptor<MeasurementType> stored = ArgumentCaptor.forClass(MeasurementType.class);
        verify(types).persist(stored.capture());
        assertThat(stored.getValue()).extracting(MeasurementType::getType, MeasurementType::getMeasuringInstruction,
                MeasurementType::getValidation).containsExactly("SYNWT", "in kg", "4");
        assertThat(request.getAttribute("messages"))
                .isEqualTo(List.of("Measuring Instruction has been added successfully!"));
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldStoreNothing_whenNoTypeHasTheDisplayName() throws Exception {
        assertThat(action.execute(/*response:new MockHttpServletResponse()*/ request, typeDisplayName, measuringInstrc, validation, messages)).isEqualTo("failure");

        verify(types, never()).persist(any());
        assertThat(messages.errors()).singleElement().asString().contains("no matching measurement type found");
    }
}
