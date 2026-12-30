/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prevention.tld;

import java.io.StringWriter;
import java.util.ArrayList;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.jsp.JspWriter;
import jakarta.servlet.jsp.PageContext;
import jakarta.servlet.jsp.tagext.TagSupport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PreventionTag} attribute encoding and state isolation.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("PreventionTag attribute encoding")
class PreventionTagUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mocks;
    private MockedStatic<PreventionData> preventionDataStatic;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;
    @Mock
    private PreventionDS preventionDS;
    @Mock
    private PageContext pageContext;
    @Mock
    private HttpSession session;
    @Mock
    private LoggedInInfo loggedInInfo;
    private StringWriter output;
    private JspWriter jspWriter;

    @BeforeEach
    void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(PreventionDS.class, preventionDS);
        registerMock(PreventionDao.class, mock(PreventionDao.class));
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
        output = new StringWriter();
        jspWriter = mock(JspWriter.class);
        doAnswer(inv -> {
            output.write((String) inv.getArgument(0));
            return null;
        }).when(jspWriter).print(anyString());
        when(pageContext.getSession()).thenReturn(session);
        when(pageContext.getOut()).thenReturn(jspWriter);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(session)).thenReturn(loggedInInfo);
        preventionDataStatic = mockStatic(PreventionData.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (preventionDataStatic != null) preventionDataStatic.close();
        if (loggedInInfoStatic != null) loggedInInfoStatic.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldDisplayAnAlert_whenRuleEvaluationFails() throws Exception {
        Prevention prevention = mock(Prevention.class);
        preventionDataStatic.when(() -> PreventionData.getPrevention(any(), anyInt())).thenReturn(prevention);
        when(preventionDS.getMessages(prevention)).thenThrow(new Exception("rule failure"));
        PreventionTag tag = new PreventionTag();
        tag.setPageContext(pageContext);
        tag.setDemographicNo("42");
        assertThat(tag.doStartTag()).isEqualTo(TagSupport.EVAL_BODY_INCLUDE);
        assertThat(output.toString()).contains("role=\"alert\"", "Prevention warnings are unavailable");
    }

    @Test
    void shouldEncodeTitleAttribute_whenWarningContainsAttributeBreakout() throws Exception {
        Prevention prevention = mock(Prevention.class);
        ArrayList<String> warnings = new ArrayList<>();
        warnings.add("Flu due\" onmouseover=\"alert(1)\" <img src=x>");
        when(prevention.getWarnings()).thenReturn(warnings);
        preventionDataStatic.when(() -> PreventionData.getPrevention(any(), anyInt())).thenReturn(prevention);

        PreventionTag tag = new PreventionTag();
        tag.setPageContext(pageContext);
        tag.setDemographicNo("42");

        assertThat(tag.doStartTag()).isEqualTo(TagSupport.EVAL_BODY_INCLUDE);
        String rendered = output.toString();
        assertThat(rendered).startsWith("<span style=\"color:red;\" title=\"");
        assertThat(rendered).doesNotContain("onmouseover=\"alert(1)\"");
        assertThat(rendered).contains("&#34;");
        assertThat(rendered).contains("&lt;img");
    }

    @Test
    void shouldResetWarningCount_whenTagReusedAcrossInvocations() throws Exception {
        Prevention withWarning = mock(Prevention.class);
        ArrayList<String> warnings = new ArrayList<>();
        warnings.add("Warning 1");
        when(withWarning.getWarnings()).thenReturn(warnings);

        Prevention clean = mock(Prevention.class);
        when(clean.getWarnings()).thenReturn(new ArrayList<>());

        PreventionTag tag = new PreventionTag();
        tag.setPageContext(pageContext);
        tag.setDemographicNo("42");

        preventionDataStatic.when(() -> PreventionData.getPrevention(any(), anyInt())).thenReturn(withWarning);
        tag.doStartTag();
        assertThat(output.toString()).contains("color:red;");

        output.getBuffer().setLength(0);
        preventionDataStatic.when(() -> PreventionData.getPrevention(any(), anyInt())).thenReturn(clean);
        tag.doStartTag();
        assertThat(output.toString()).isEqualTo("<span>  ");
    }

    @Test
    void shouldRenderPlainSpan_whenPreventionIsNull() throws Exception {
        preventionDataStatic.when(() -> PreventionData.getPrevention(any(), anyInt())).thenReturn(null);

        PreventionTag tag = new PreventionTag();
        tag.setPageContext(pageContext);
        tag.setDemographicNo("42");

        assertThat(tag.doStartTag()).isEqualTo(TagSupport.EVAL_BODY_INCLUDE);
        assertThat(output.toString()).isEqualTo("<span>  ");
    }
}
