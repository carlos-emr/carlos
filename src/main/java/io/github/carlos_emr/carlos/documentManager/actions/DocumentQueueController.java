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

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.documentManager.DocumentQueueService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Administration &gt; Add New Queue: the queues into which incoming documents are sorted.
 *
 * @since 2026-04-13
 */
@Controller
public class DocumentQueueController {
    private static final Logger logger = MiscUtils.getLogger();

    private final QueueDao queues;
    private final DocumentQueueService queueService;

    public DocumentQueueController(QueueDao queues, DocumentQueueService queueService) {
        this.queues = queues;
        this.queueService = queueService;
    }

    @GetMapping("/admin/ViewAddQueue")
    @RequiresPrivilege("_admin")
    public String show(Model model) {
        model.addAttribute("page", new DocumentQueuesViewModel(
                queues.getQueues().stream().map(queue -> (String) queue.get("queue")).toList()));
        return "admin/addQueue";
    }

    /** Creates a document queue and its {@code _queue.<id>} security object in one transaction. */
    @PostMapping("/documentManager/InboxManageAddQueue")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void addQueue(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getParameter("method") != null) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, Map.of("addNewQueue", false));
            return;
        }
        String[] rawNames = request.getParameterValues("newQueueName");
        String queueName = rawNames != null && rawNames.length == 1 && rawNames[0] != null ? rawNames[0].trim() : "";
        if (queueName.isEmpty()) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, Map.of("addNewQueue", false));
            return;
        }
        boolean success = false;
        try {
            queueService.addQueue(queueName);
            success = true;
        } catch (RuntimeException failure) {
            logger.error("Could not create document queue: {}", LogSafe.exceptionTrace(failure));
        }
        JsonResponseWriter.write(response, HttpServletResponse.SC_OK, Map.of("addNewQueue", success));
    }
}
