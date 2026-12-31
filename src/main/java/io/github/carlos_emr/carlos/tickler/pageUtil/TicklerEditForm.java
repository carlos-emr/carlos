/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Tickler;

/**
 * The window to edit a tickler. Its attachments are read by
 * {@link io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters}.
 *
 * @param ticklerVersion the version of the tickler that the window showed, see
 *                       {@link io.github.carlos_emr.carlos.tickler.service.TicklerEditVersion}
 * @param parentAjaxId   the panel of the chart that opened the window
 */
public record TicklerEditForm(Integer ticklerNo, String ticklerVersion, Tickler.STATUS status, Tickler.PRIORITY priority,
                              String assignedToProviders, String xml_appointment_date, String newMessage,
                              String parentAjaxId) {
}
