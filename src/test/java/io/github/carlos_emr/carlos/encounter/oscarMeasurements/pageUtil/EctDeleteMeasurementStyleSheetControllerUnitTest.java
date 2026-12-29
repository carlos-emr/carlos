/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class EctDeleteMeasurementStyleSheetControllerUnitTest extends CarlosUnitTestBase {
    private MeasurementGroupStyleDao styles;
    private MeasurementCSSLocationDao locations;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private MockHttpServletRequest request;
    private MockedStatic<LoggedInInfo> loggedIn;
    private EctDeleteMeasurementStyleSheetController action;
    private String[] deleteCheckbox;
    private final PageMessages messages = PageRequests.messages();
    private MeasurementGroupStyle row;

    @BeforeEach
    void setUp() {
        styles = mock(MeasurementGroupStyleDao.class);
        locations = mock(MeasurementCSSLocationDao.class);
        security = mock(SecurityInfoManager.class);
        login = mock(LoggedInInfo.class);
        registerMock(MeasurementGroupStyleDao.class, styles);
        registerMock(MeasurementCSSLocationDao.class, locations);
        registerMock(SecurityInfoManager.class, security);
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        loggedIn = mockStatic(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
        row = new MeasurementGroupStyle();
        row.setId(91);
        row.setCssId(27);
        when(styles.findByCssId(27)).thenReturn(List.of(row));
        action = newController(EctDeleteMeasurementStyleSheetController.class);
        deleteCheckbox = new String[]{"27"};
    }

    @AfterEach
    void tearDown() {
        loggedIn.close();
    }

    @Test
    void shouldDenyTheRequestBeforeReadingRows_whenNeitherAdminPrivilegeIsGranted() {
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(styles, locations);
    }

    @Test
    void shouldAllowTheMeasurementAdministrator_whenGeneralAdminWriteIsNotGranted() throws Exception {
        when(security.hasPrivilege(login, "_admin.measurements", "w", null)).thenReturn(true);
        assertThat(action.execute(/*request:request*//*response:new MockHttpServletResponse()*/ deleteCheckbox, messages)).isEqualTo("success");
        verify(styles).remove(Integer.valueOf(91));
        verify(styles, never()).remove(row);
        verify(locations, never()).remove(any(Integer.class));
    }

    @Test
    void shouldRefuseDeletionAndNameTheFile_whenTheStylesheetStillExists() throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        MeasurementCSSLocation location = new MeasurementCSSLocation();
        location.setLocation("<script>owned</script>");
        // The action passes ConversionUtils' Integer result to find(Object),
        // which is distinct from the DAO's primitive find(int) overload.
        when(locations.find(Integer.valueOf(27))).thenReturn(location);
        assertThat(action.execute(/*request:request*//*response:new MockHttpServletResponse()*/ deleteCheckbox, messages)).isEqualTo("error");
        // The page encodes the message, so the name goes into it as it is.
        assertThat(messages.errors()).containsExactly("The style sheet <script>owned</script>"
                + " cannot be deleted since some groups are using it");
        verify(styles, never()).remove(any(Integer.class));
        verify(styles, never()).remove(row);
        verify(locations, never()).remove(any(Integer.class));
    }

    @Test
    void shouldPropagateTheDatabaseFailure_whenDeletionCannotComplete() {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        when(styles.remove(Integer.valueOf(91))).thenThrow(new IllegalStateException("Owned test failure"));
        assertThatThrownBy(() -> action.execute(/*request:request*//*response:new MockHttpServletResponse()*/ deleteCheckbox, messages)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Owned test failure");
    }

    @Test
    void shouldRemoveTheStyleSheet_whenNoGroupMapsIt() throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        MeasurementCSSLocation location = new MeasurementCSSLocation();
        location.setId(27);
        location.setLocation("unused.css");
        when(locations.find(Integer.valueOf(27))).thenReturn(location);
        when(styles.findByCssId(27)).thenReturn(List.of());
        assertThat(action.execute(/*request:request*//*response:new MockHttpServletResponse()*/ deleteCheckbox, messages)).isEqualTo("success");
        verify(locations).remove(Integer.valueOf(27));
        verify(styles, never()).remove(any(Integer.class));
    }

    @Test
    void shouldDeleteNothing_whenAnyOfSeveralSelectedStyleSheetsIsInUse() throws Exception {
        when(security.hasPrivilege(login, "_admin", "w", null)).thenReturn(true);
        MeasurementCSSLocation unused = new MeasurementCSSLocation();
        unused.setId(26);
        unused.setLocation("unused.css");
        MeasurementCSSLocation inUse = new MeasurementCSSLocation();
        inUse.setId(27);
        inUse.setLocation("used.css");
        when(locations.find(Integer.valueOf(26))).thenReturn(unused);
        when(locations.find(Integer.valueOf(27))).thenReturn(inUse);
        when(styles.findByCssId(26)).thenReturn(List.of());
        deleteCheckbox = new String[]{"26", "27"};
        assertThat(action.execute(/*request:request*//*response:new MockHttpServletResponse()*/ deleteCheckbox, messages)).isEqualTo("error");
        verify(locations, never()).remove(any(Integer.class));
    }
}
