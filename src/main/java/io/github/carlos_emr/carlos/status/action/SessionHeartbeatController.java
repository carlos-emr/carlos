/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.status.action;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;

/**
 * Tells the script of an open window whether its user is still signed in, as {@code {"valid": true}} or {@code false}.
 *
 * <p>{@code LoginFilter} knows the address, so that a window whose session has ended gets an answer and not the login page.
 * The question never starts a session, and no browser or proxy may keep the answer.
 *
 * @since 2026-04-14
 */
@Controller
public class SessionHeartbeatController {

    @GetMapping("/status/SessionHeartbeat")
    @PublicPage
    public void answer(HttpServletRequest request, HttpServletResponse response) throws IOException {
        HttpSession session = request.getSession(false);
        boolean valid = session != null && session.getAttribute("user") != null;
        SessionHeartbeat.write(response, "{\"valid\":" + valid + "}");
    }
}
