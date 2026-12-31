/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * {@code form/nativeAsset}: an image or PDF of an approved release. The request names a manifest digest and a path that
 * are looked up in the compiled plan; neither ever becomes a file name. The bytes are compared with the approved digest
 * each time, so a file that was changed on disk is not served.
 */
@Controller
public class NativeFormAssetController {
    private final FormAudit audit;
    private final FormCatalog catalog;
    private final SecurityInfoManager security;

    public NativeFormAssetController(FormAudit audit, FormCatalog catalog, SecurityInfoManager security) {
        this.audit = audit;
        this.catalog = catalog;
        this.security = security;
    }

    @GetMapping("/form/nativeAsset")
    @RequiresSignIn("checks the right of the form that the file belongs to; a refusal is answered with JSON")
    public void nativeAsset(HttpServletRequest request, HttpServletResponse response) throws IOException {
        NativeFormResponse.send(request, response, audit, this::asset);
    }

    private void asset(NativeFormResponse.Call call) throws FormRefusal, RequestRefused, IOException {
        HttpServletRequest request = call.request();
        HttpServletResponse response = call.response();
        String manifest = request.getParameter("manifest");
        Optional<FormPlan> release = manifest == null ? Optional.empty() : catalog.release(manifest);
        String right = release.map(FormPlan::right).orElse(Registration.FORM);
        if (!security.hasPrivilege(call.user(), right, SecurityInfoManager.READ, null)) throw new SecurityException("missing required sec object (" + right + ")");
        String path = request.getParameter("path");
        if (manifest == null || path == null || !manifest.matches("[0-9a-f]{64}")) throw new RequestRefused("The address is not valid.");
        FormPlan.Asset asset = release.map(plan -> plan.assets().get(path))
                .orElseThrow(() -> new FormRefusal(FormRefusal.Code.NOT_FOUND, "This picture or document is not part of an approved form."));
        String tag = '"' + asset.sha256() + '"';
        if (tag.equals(request.getHeader("If-None-Match"))) {
            immutable(response, tag);
            response.setStatus(HttpServletResponse.SC_NOT_MODIFIED);
            return;
        }
        byte[] content = asset.readVerified();
        immutable(response, tag);
        response.setContentType(asset.contentType());
        response.setContentLength(content.length);
        // A picture can be a document with script in it. The PDF viewer of the browser does not work in a sandbox.
        response.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                asset.contentType().equals("application/pdf") ? "script-src 'none'" : "sandbox; default-src 'none'; style-src 'unsafe-inline'");
        response.getOutputStream().write(content);
    }

    /** The release digest is part of the address, so the content behind one address never changes. */
    private static void immutable(HttpServletResponse response, String tag) {
        response.setHeader("Cache-Control", "private, max-age=31536000, immutable");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("ETag", tag);
    }
}
