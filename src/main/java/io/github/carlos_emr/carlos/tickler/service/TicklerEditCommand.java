/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.service;

import java.util.Date;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;

/**
 * What a user wants a tickler to be.
 *
 * @param ticklerNo           the tickler
 * @param assignedTo          the number of the provider who has to do it
 * @param comment             a comment to add; empty or {@code null} for none
 * @param version             the version of the tickler that the form showed, see {@link TicklerEditVersion}; empty or
 *                            {@code null} if the form does not say
 * @param attachments         the attachments it has to have; {@code null} leaves them as they are
 * @param renderedAttachments the attachments that the form showed; {@code null} if the form does not say
 */
public record TicklerEditCommand(Integer ticklerNo, Tickler.STATUS status, Tickler.PRIORITY priority, String assignedTo,
                                 Date serviceDate, String comment, String version,
                                 Map<DocumentType, Set<String>> attachments,
                                 Map<DocumentType, Set<String>> renderedAttachments) {
}
