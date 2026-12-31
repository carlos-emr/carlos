/**
 * Copyright (c) 2026 CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link RBTGroupManager}.
 *
 * <p>Pins #5639: a Report by Template group name is persisted exactly as typed (trimmed), never
 * run through {@code Encode.forJava}, which turned {@code O'Brien} into {@code O\'Brien}.</p>
 *
 * @since 2026-11-05
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RBT Group Manager Unit Tests")
@Tag("unit")
@Tag("fast")
@Tag("manager")
class RBTGroupManagerUnitTest extends CarlosUnitTestBase {

    @Mock
    private RBTGroupDao mockRbtGroupDao;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private RBTGroupManager manager;

    @BeforeEach
    void setUp() {
        manager = new RBTGroupManager(mockRbtGroupDao, mockSecurityInfoManager);
    }

    /** Grants the {@code _admin} write privilege that each change requires. */
    private void allowAdminWrite() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", SecurityInfoManager.WRITE, null))
                .thenReturn(true);
    }

    /** Captures the single group the manager persisted, failing if it persisted none or several. */
    private RBTGroup persistedGroup() {
        ArgumentCaptor<RBTGroup> captor = ArgumentCaptor.forClass(RBTGroup.class);
        verify(mockRbtGroupDao).persist(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("should persist special characters byte for byte")
    void shouldPersistNameAsTyped_withSpecialCharacters() {
        allowAdminWrite();
        String typed = "O'Brien-Smith Zoë 山田太郎 &amp; a\\b \"q\" <b>";

        manager.createGroup(mockLoggedInInfo, typed);

        assertThat(persistedGroup().getGroupName()).isEqualTo(typed);
    }

    @Test
    @DisplayName("should trim surrounding whitespace only")
    void shouldTrimName_beforePersisting() {
        allowAdminWrite();

        when(mockRbtGroupDao.findByGroupNameForUpdate("Diabetes  Clinic")).thenReturn(List.of(new RBTGroup()));

        manager.addTemplatesToGroup(mockLoggedInInfo, "  Diabetes  Clinic \t", List.of(7));

        RBTGroup saved = persistedGroup();
        assertThat(saved.getGroupName()).isEqualTo("Diabetes  Clinic");
        assertThat(saved.getTemplateId()).isEqualTo(7);
    }

    @Test
    @DisplayName("should accept a name of exactly the column length")
    void shouldPersistName_atMaximumLength() {
        allowAdminWrite();
        String max = "é".repeat(RBTGroupManager.MAX_GROUP_NAME_LENGTH);

        manager.createGroup(mockLoggedInInfo, max);

        assertThat(persistedGroup().getGroupName()).isEqualTo(max);
    }

    @Test
    @DisplayName("should count the column length in code points, not UTF-16 units")
    void shouldPersistName_atMaximumCodePointsOfSupplementaryCharacters() {
        allowAdminWrite();
        String emoji = "\uD83D\uDE00".repeat(RBTGroupManager.MAX_GROUP_NAME_LENGTH);

        manager.createGroup(mockLoggedInInfo, emoji);

        assertThat(persistedGroup().getGroupName()).isEqualTo(emoji);
    }

    @Test
    @DisplayName("should refuse a supplementary-character name over the column length")
    void shouldThrowIllegalArgument_whenCodePointsExceedColumn() {
        allowAdminWrite();
        String emoji = "\uD83D\uDE00".repeat(RBTGroupManager.MAX_GROUP_NAME_LENGTH + 1);

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, emoji))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should refuse a name longer than the column")
    void shouldThrowIllegalArgument_whenNameTooLong() {
        allowAdminWrite();
        String tooLong = "a".repeat(RBTGroupManager.MAX_GROUP_NAME_LENGTH + 1);

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, tooLong))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should refuse a null or blank name")
    void shouldThrowIllegalArgument_whenNameNullOrBlank() {
        allowAdminWrite();

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, " \t "))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should strip Unicode spaces the browser also strips")
    void shouldStripUnicodeSpaces_beforePersisting() {
        allowAdminWrite();

        manager.createGroup(mockLoggedInInfo, "\u00A0\u3000Diabetes\u00A0");

        assertThat(persistedGroup().getGroupName()).isEqualTo("Diabetes");
    }

    @Test
    @DisplayName("should strip a very long whitespace run in linear time")
    void shouldStripLongWhitespaceRun_inLinearTime() {
        allowAdminWrite();
        String padding = " ".repeat(300_000);

        assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> manager.createGroup(mockLoggedInInfo, padding + "Diabetes" + padding + "\uFEFF"));

        assertThat(persistedGroup().getGroupName()).isEqualTo("Diabetes");
    }

    @Test
    @DisplayName("should refuse a name that is only Unicode spaces")
    void shouldThrowIllegalArgument_whenNameOnlyUnicodeSpaces() {
        allowAdminWrite();

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, "\u00A0\u3000"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should refuse control characters that do not survive the HTML round trip")
    void shouldThrowIllegalArgument_whenNameHasControlCharacters() {
        allowAdminWrite();

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, "Diab\netes"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, "Diab\u0000etes"))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should refuse to create a group the database cannot tell apart from an existing one")
    void shouldThrowIllegalArgument_whenGroupAlreadyExists() {
        allowAdminWrite();
        when(mockRbtGroupDao.getByGroupName("Zoe")).thenReturn(List.of(new RBTGroup()));

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, " Zoe "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already exists");
        verify(mockRbtGroupDao, never()).persist(any(RBTGroup.class));
    }

    @Test
    @DisplayName("should not run the duplicate check when adding a template to an existing group")
    void shouldSkipDuplicateCheck_whenAddingTemplate() {
        allowAdminWrite();

        when(mockRbtGroupDao.findByGroupNameForUpdate("Diabetes")).thenReturn(List.of(new RBTGroup()));

        manager.addTemplatesToGroup(mockLoggedInInfo, "Diabetes", List.of(12));

        verify(mockRbtGroupDao, never()).getByGroupName(any());
        assertThat(persistedGroup().getTemplateId()).isEqualTo(12);
    }

    @Test
    @DisplayName("should not touch the DAO without admin write privilege")
    void shouldThrowSecurityRuntimeException_whenPrivilegeMissing() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", SecurityInfoManager.WRITE, null))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, "x"))
                .isInstanceOf(RuntimeException.class);
        verifyNoInteractions(mockRbtGroupDao);
    }

    @Test
    void shouldRefuseGroupReads_beforeLookingUpNamesOrTemplates() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", SecurityInfoManager.READ, null))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.getTemplateGroups(mockLoggedInInfo))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> manager.getGroup(mockLoggedInInfo, "Clinic"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(mockRbtGroupDao);
    }

    @Test
    void shouldReadGroups_withAdminReadAccess() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", SecurityInfoManager.READ, null))
                .thenReturn(true);
        RBTGroup member = new RBTGroup();
        when(mockRbtGroupDao.getGroupNames()).thenReturn(List.of("Clinic"));
        when(mockRbtGroupDao.getByGroupName("Clinic")).thenReturn(List.of(member));

        assertThat(manager.getTemplateGroups(mockLoggedInInfo)).containsExactly("Clinic");
        assertThat(manager.getGroup(mockLoggedInInfo, "Clinic")).containsExactly(member);
    }

    @Test
    void shouldRefuseGroupWrites_beforeCreatingOrChangingGroups() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_admin", SecurityInfoManager.WRITE, null))
                .thenReturn(false);

        assertThatThrownBy(() -> manager.createGroup(mockLoggedInInfo, "Clinic"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> manager.addTemplatesToGroup(mockLoggedInInfo, "Clinic", List.of(1)))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> manager.remTemplateFromGroup(mockLoggedInInfo, "Clinic", 1))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> manager.delTemplateGroup(mockLoggedInInfo, "Clinic"))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(mockRbtGroupDao);
    }

    @Test
    void shouldRemoveMembershipAndGroup_withAdminWriteAccess() {
        allowAdminWrite();

        manager.remTemplateFromGroup(mockLoggedInInfo, "Clinic", 1);
        manager.delTemplateGroup(mockLoggedInInfo, "Clinic");

        verify(mockRbtGroupDao).deleteByNameAndTemplateId("Clinic", 1);
        verify(mockRbtGroupDao).deleteByName("Clinic");
    }

    @Test
    void shouldAddNothing_whenOneOfTheNumbersIsNotPositive() {
        allowAdminWrite();

        for (List<Integer> numbers : List.of(List.of(11, 0), List.of(11, -1), java.util.Arrays.asList(11, null))) {
            assertThatThrownBy(() -> manager.addTemplatesToGroup(mockLoggedInInfo, "Clinic", numbers))
                    .isInstanceOf(RBTGroupManager.GroupValidationException.class)
                    .hasMessage("Report by Template template IDs must be positive");
        }
        verifyNoInteractions(mockRbtGroupDao);
    }
}
