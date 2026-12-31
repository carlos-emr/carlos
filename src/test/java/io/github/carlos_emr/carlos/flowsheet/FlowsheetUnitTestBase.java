/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import java.util.List;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LegacyXmlBeans;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Flowsheet 7 of a clinic, and a user who may see and change it. */
abstract class FlowsheetUnitTestBase extends CarlosUnitTestBase {

    /** No XML, XML that breaks off, and the XML of something else. */
    static final List<String> UNREADABLE = List.of("", "<flowsheet>",
            "<list xmlns=\"flowsheets.oscarehr.org\"><item measurement_type=\"WT\"/></list>");

    final FlowSheetUserCreatedDao flowsheets = mock(FlowSheetUserCreatedDao.class);
    final FlowsheetDefinitionService definitions = new FlowsheetDefinitionService(flowsheets);
    final FlowSheetUserCreated flowsheet = new FlowSheetUserCreated();
    private PageServletFixture pages;

    <T> void open(Class<T> type, Supplier<T> controller) {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.flowsheet"), anyString(), isNull())).thenReturn(true);
        when(flowsheets.find(7)).thenReturn(flowsheet);
        when(flowsheets.findForUpdate(7)).thenReturn(flowsheet);
        pages = PageServletFixture.with(rights, type, controller);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    /** @param items the XML of the items */
    void define(String items) {
        define(items, "");
    }

    void define(String items, String measurements) {
        flowsheet.setXmlContent("<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"FAKE\">"
                + "<header display_name=\"General\">" + items + "</header>" + measurements + "</flowsheet>");
    }

    /** A flowsheet with the prevention PSA and the measurement PSA, which has a description. */
    void definePsaTwice(boolean measurementFirst, String rules) {
        String measurement = "<item measurement_type=\"PSA\" display_name=\"FAKE result\">" + rules + "</item>";
        String prevention = "<item prevention_type=\"PSA\" display_name=\"FAKE screening\">" + rules + "</item>";
        define(measurementFirst ? measurement + prevention : prevention + measurement,
                "<measurement type=\"PSA\" measuringInstrc=\"in ug/L\"/>");
    }

    /** The definition that was stored last. */
    Flowsheet stored() throws Exception {
        verify(flowsheets).merge(flowsheet);
        return LegacyXmlBeans.parse(FlowsheetDocument.class, FlowsheetDocument.type, flowsheet.getXmlContent())
                .getFlowsheet();
    }

    void verifyNothingStored() {
        verify(flowsheets, never()).merge(any());
    }

    /** @param parameters names and values in turn */
    MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, "/admin/" + address);
        for (int position = 0; position < parameters.length; position += 2) {
            request.addParameter(parameters[position], parameters[position + 1]);
        }
        return pages.send(request);
    }

    JsonNode read(String address, String... parameters) throws Exception {
        MockHttpServletResponse response = send("GET", address, parameters);
        assertThat(response.getStatus()).isEqualTo(200);
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    void change(String address, String... parameters) throws Exception {
        assertThat(send("POST", address, parameters).getStatus()).isEqualTo(200);
    }
}
