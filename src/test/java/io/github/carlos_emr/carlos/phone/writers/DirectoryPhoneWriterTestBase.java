/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumnForm;
import io.github.carlos_emr.carlos.phone.PhoneFormFailures;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Exercises the normal POST dispatch and observes the row passed to each writer's persistence dependency. */
abstract class DirectoryPhoneWriterTestBase {
    protected final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/");
    protected final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Map<Class<?>, Object> beans = new LinkedHashMap<>();
    private MockedStatic<SpringUtils> spring;
    private MockedStatic<LoggedInInfo> sessions;
    private final Consumer<Object> writes = mock(Consumer.class);
    private Object saved;

    @BeforeEach
    void authorizeForm() {
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(i -> bean(i.getArgument(0, Class.class)));
        sessions = mockStatic(LoggedInInfo.class);
        var actor = mock(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(actor);
        when(bean(SecurityInfoManager.class).hasPrivilege(eq(actor), anyString(), eq("w"), (String) isNull())).thenReturn(true);
    }

    @AfterEach
    void releaseFormContext() {
        sessions.close();
        spring.close();
    }

    protected <T> T bean(Class<T> type) {
        return type.cast(beans.computeIfAbsent(type, key -> mock(key)));
    }

    protected Object written(org.mockito.invocation.InvocationOnMock call) {
        saved = call.getArgument(0);
        writes.accept(saved);
        return null;
    }

    /** The answer to a writer that leaves a refused number to {@link PhoneFormFailures}. */
    protected String answer(PhoneColumnForm.Refused refused) {
        assertThat(new PhoneFormFailures().refusedNumber(refused, response)).isEqualTo("common/phoneFormError");
        return "phoneError";
    }

    protected abstract String post(String shown, String typed) throws Exception;
    protected abstract String number(Object row);
    protected abstract String input();

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String typed, String expected) throws Exception {
        post(null, typed);
        assertThat(saved).isNotNull();
        assertThat(number(saved)).isEqualTo(expected);
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() throws Exception {
        assertThat(post(null, "604-555-0100 (mom)")).isEqualTo("phoneError");
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains(input(), "phone.error.note");
        assertThat(request.getParameter(input())).isEqualTo("604-555-0100 (mom)");
        verifyNoInteractions(writes, bean(PhoneOriginalDao.class));
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        post("legacy", "legacy");
        assertThat(number(saved)).isEqualTo("legacy");
        verifyNoInteractions(bean(PhoneOriginalDao.class));
    }

    @Test
    void shouldKeepDatabaseNull_whenAnEmptyBoxIsPosted() throws Exception {
        post(null, "");
        assertThat(number(saved)).isNull();
        verifyNoInteractions(bean(PhoneOriginalDao.class));
    }
}
