/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.InstanceAccessDeniedException;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class PatientEFormControllerUnitTest extends CarlosUnitTestBase {

    private static final String REMOVE = "/eform/removeEForm";
    private static final String RESTORE = "/eform/unRemoveEForm";
    /** What the lists send with the number of the form. */
    private static final String[] LIST = {"fdid", "19", "demographic_no", "42", "group_view", "Intake & Forms",
        "parentAjaxId", "eforms", "appointment", "8", "orderby", "date"};

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EFormInstanceService storedForms = mock(EFormInstanceService.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, PatientEFormController.class, () -> new PatientEFormController(storedForms));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String callpage, String... values) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        if (callpage != null) {
            request.addParameter("callpage", callpage);
        }
        for (int i = 0; i < values.length; i += 2) {
            request.addParameter(values[i], values[i + 1]);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
        "/eform/removeEForm, -, /eform/efmpatientformlist?demographic_no=42&group_view=Intake+%26+Forms&parentAjaxId=eforms&appointment=8&orderby=date",
        "/eform/removeEForm, single, /eform/efmpatientformlistsingle?demographic_no=42&fdid=19&parentAjaxId=eforms&appointment=8&orderby=date",
        "/eform/removeEForm, independent, /eform/efmmanageindependent?orderby=date",
        "/eform/unRemoveEForm, -, /eform/efmpatientformlistdeleted?demographic_no=42&parentAjaxId=eforms&appointment=8&orderby=date",
        "/eform/unRemoveEForm, independent, /eform/efmmanageindependentdeleted?orderby=date"})
    void shouldGoBackToTheList_withWhatItHad(String address, String callpage, String target) throws Exception {
        assertThat(send("POST", address, callpage, LIST).getRedirectedUrl()).isEqualTo("/carlos" + target);
        if (REMOVE.equals(address)) {
            verify(storedForms).delete(any(), eq(19));
        } else {
            verify(storedForms).restore(any(), eq(19));
        }
        verifyNoMoreInteractions(storedForms);
    }

    @Test
    void shouldLeaveOutWhatIsMissing_andEncodeTheRest() throws Exception {
        assertThat(send("POST", REMOVE, null, "fdid", "19", "orderby", "").getRedirectedUrl())
                .isEqualTo("/carlos/eform/efmpatientformlist");
        assertThat(send("POST", RESTORE, null, "fdid", "19", "parentAjaxId", "${1+1}&x=/evil?y#z").getRedirectedUrl())
                .isEqualTo("/carlos/eform/efmpatientformlistdeleted?parentAjaxId=%24%7B1%2B1%7D%26x%3D%2Fevil%3Fy%23z");
    }

    @ParameterizedTest
    @ValueSource(strings = {REMOVE, RESTORE})
    void shouldAnswerPostOnly_withTheRight(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, address, null, LIST);
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(false);
        assertThat(send("POST", address, null, LIST).getStatus()).isEqualTo(403);
        verifyNoInteractions(storedForms);
    }

    @ParameterizedTest
    @ValueSource(strings = {REMOVE, RESTORE})
    void shouldAnswer400_withoutAReadableNumber(String address) throws Exception {
        assertThat(send("POST", address, null).getStatus()).isEqualTo(400);
        for (String fdid : List.of("", "0", "-3", "4x")) {
            assertThat(send("POST", address, null, "fdid", fdid).getStatus()).as(fdid).isEqualTo(400);
        }
        verifyNoInteractions(storedForms);
    }

    @ParameterizedTest
    @ValueSource(strings = {REMOVE, RESTORE})
    void shouldAnswer409_whenTheFormIsNoLongerInThatList(String address) throws Exception {
        EFormInstanceException retired = new EFormInstanceException(EFormInstanceException.Reason.RETIRED);
        doThrow(retired).when(storedForms).delete(any(), anyInt());
        doThrow(retired).when(storedForms).restore(any(), anyInt());
        MockHttpServletResponse response = send("POST", address, null, LIST);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {REMOVE, RESTORE})
    void shouldAnswer403_whenTheServiceRefusesTheForm(String address) throws Exception {
        InstanceAccessDeniedException refused = new InstanceAccessDeniedException("FAKE refusal");
        doThrow(refused).when(storedForms).delete(any(), anyInt());
        doThrow(refused).when(storedForms).restore(any(), anyInt());
        assertThat(send("POST", address, null, LIST).getStatus()).isEqualTo(403);
    }
}
