/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.documentManager.actions;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;

/**
 * Administration &gt; Add New Queue: the queues into which incoming documents are sorted. The script of the page sends a new
 * one to {@code /documentManager/inboxManage}.
 *
 * @since 2026-04-13
 */
@Controller
public class DocumentQueueController {

    private final QueueDao queues;

    public DocumentQueueController(QueueDao queues) {
        this.queues = queues;
    }

    @GetMapping("/admin/ViewAddQueue")
    @RequiresPrivilege("_admin")
    public String show(Model model) {
        model.addAttribute("page", new DocumentQueuesViewModel(
                queues.getQueues().stream().map(queue -> (String) queue.get("queue")).toList()));
        return "admin/addQueue";
    }
}
