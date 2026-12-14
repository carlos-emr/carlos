/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.TicklerCommentDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.log.LogAction;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("security")
class TicklerCommentAuthorUnitTest {
    @Test
    void shouldUseAuthenticatedAuthor_andOmitProseFromAudit() {
        var service = new TicklerManagerImpl();
        var comments = mock(TicklerCommentDao.class);
        var ticklers = mock(TicklerDao.class);
        var security = mock(SecurityInfoManager.class);
        ReflectionTestUtils.setField(service, "ticklerCommentDao", comments);
        ReflectionTestUtils.setField(service, "ticklerDao", ticklers);
        ReflectionTestUtils.setField(service, "securityInfoManager", security);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(actor, "_tickler", "u", (String) null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_tickler", "u", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 101)).thenReturn(true);
        var tickler = new Tickler();
        tickler.setDemographicNo(101);
        when(ticklers.find(Integer.valueOf(41))).thenReturn(tickler);
        try (var audit = mockStatic(LogAction.class)) {
            service.addComment(actor, 41, "other", "Synthetic comment");
            var comment = ArgumentCaptor.forClass(TicklerComment.class);
            verify(comments).persist(comment.capture());
            assertThat(comment.getValue().getProviderNo()).isEqualTo("999998");
            assertThat(comment.getValue().getMessage()).isEqualTo("Synthetic comment");
            audit.verify(() -> LogAction.addLogSynchronous(actor, "TicklerManager.addComment", "ticklerId=41,id=null"));
        }
    }
}
