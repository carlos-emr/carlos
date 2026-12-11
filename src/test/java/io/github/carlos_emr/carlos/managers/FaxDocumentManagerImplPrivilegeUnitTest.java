/**
 * Copyright (c) 2026 CARLOS EMR Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.form.util.FormTransportContainer;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the {@code _fax} privilege checks of {@link FaxDocumentManagerImpl}.
 *
 * <p>Building the PDF of an eForm or a form for a fax needs the {@code _fax} read privilege, and
 * building a cover page needs the write privilege. Every test starts from a user who holds
 * nothing and grants only what the case needs, so a dropped check, or one that asks for the wrong
 * access level, fails a test. A refusal must happen before any document is rendered.</p>
 *
 * @since 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FaxDocumentManagerImpl _fax privileges")
@Tag("unit")
@Tag("fast")
@Tag("manager")
@Tag("security")
class FaxDocumentManagerImplPrivilegeUnitTest extends CarlosUnitTestBase {

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private EformDataManager eformDataManager;
    @Mock
    private LoggedInInfo loggedInInfo;

    private FaxDocumentManagerImpl manager;

    @BeforeEach
    void setUp() {
        // ConvertToEdoc resolves NioFileManager in a static initializer; register the mock first so a
        // refusal that wrongly reached the conversion would fail the test instead of the class load.
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        manager = new FaxDocumentManagerImpl();
        injectDependency(manager, "securityInfoManager", securityInfoManager);
        injectDependency(manager, "eformDataManager", eformDataManager);
        // A mock answers false to every hasPrivilege call, so nothing is allowed until a test grants it.
    }

    private void grant(String level) {
        lenient().when(securityInfoManager.hasPrivilege(loggedInInfo, "_fax", level, (String) null)).thenReturn(true);
    }

    @Nested
    @DisplayName("rendering a document for a fax")
    class Rendering {

        @Test
        @DisplayName("should refuse the eForm PDF when nothing is allowed")
        void shouldRefuseTheEformPdf_whenNothingIsAllowed() {
            assertThatThrownBy(() -> manager.getEformFaxDocument(loggedInInfo, 77))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");

            verifyNoInteractions(eformDataManager);
        }

        @Test
        @DisplayName("should refuse the eForm PDF when the user can only write")
        void shouldRefuseTheEformPdf_whenTheUserCanOnlyWrite() {
            grant("w");

            assertThatThrownBy(() -> manager.getEformFaxDocument(loggedInInfo, 77))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");

            verifyNoInteractions(eformDataManager);
        }

        @Test
        @DisplayName("should return the eForm PDF path when the _fax read is allowed")
        void shouldReturnTheEformPdf_whenTheReadIsAllowed() throws Exception {
            grant("r");
            Path expected = Path.of("fake-eform-fax.pdf");
            when(eformDataManager.createEformPDF(loggedInInfo, 77)).thenReturn(expected);

            assertThat(manager.getEformFaxDocument(loggedInInfo, 77)).isEqualTo(expected);
        }

        @Test
        @DisplayName("should refuse the form PDF when nothing is allowed")
        void shouldRefuseTheFormPdf_whenNothingIsAllowed() {
            FormTransportContainer container = mock(FormTransportContainer.class);

            assertThatThrownBy(() -> manager.getFormFaxDocument(loggedInInfo, container))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");

            // The refusal comes before anything is read from the form, so its name is never asked for.
            verifyNoInteractions(container);
        }

        @Test
        @DisplayName("should refuse the form PDF when the user can only write")
        void shouldRefuseTheFormPdf_whenTheUserCanOnlyWrite() {
            grant("w");
            FormTransportContainer container = mock(FormTransportContainer.class);

            assertThatThrownBy(() -> manager.getFormFaxDocument(loggedInInfo, container))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");

            verifyNoInteractions(container);
        }
    }

    @Nested
    @DisplayName("building a cover page")
    class CoverPages {

        @Test
        @DisplayName("should refuse a cover page of one note when nothing is allowed")
        void shouldRefuseTheNoteCoverPage_whenNothingIsAllowed() {
            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
        }

        @Test
        @DisplayName("should refuse a cover page of one note when the user can only read")
        void shouldRefuseTheNoteCoverPage_whenTheUserCanOnlyRead() {
            grant("r");

            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note"))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_fax", "w", null);
        }

        @Test
        @DisplayName("should refuse a cover page with a page count when nothing is allowed")
        void shouldRefuseThePageCountCoverPage_whenNothingIsAllowed() {
            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note", 3))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
        }

        @Test
        @DisplayName("should refuse a cover page with a page count when the user can only read")
        void shouldRefuseThePageCountCoverPage_whenTheUserCanOnlyRead() {
            grant("r");

            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note", 3))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_fax", "w", null);
        }

        @Test
        @DisplayName("should refuse a cover page with a recipient when nothing is allowed")
        void shouldRefuseTheRecipientCoverPage_whenNothingIsAllowed() {
            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note", null, null, 3))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
        }

        @Test
        @DisplayName("should refuse a cover page with a recipient when the user can only read")
        void shouldRefuseTheRecipientCoverPage_whenTheUserCanOnlyRead() {
            grant("r");

            assertThatThrownBy(() -> manager.createCoverPage(loggedInInfo, "fake note", null, null, 3))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessageContaining("_fax");
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_fax", "w", null);
        }
    }
}
