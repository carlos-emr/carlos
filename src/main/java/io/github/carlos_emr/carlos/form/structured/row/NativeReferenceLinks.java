/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Site-configured clinical references. Neither package content nor a patient record supplies a URL. */
final class NativeReferenceLinks {
    private NativeReferenceLinks() {}

    private record Section(String property, String directory, List<String> topics) {}
    private static final Map<NativeRowForm, Section> SECTIONS = Map.of(
            NativeRowForm.BC_INR, new Section("native_forms_inr_guidance", "", List.of("overanticoag")),
            NativeRowForm.PALLIATIVE_CARE, new Section("resource", "PalliativeCare",
                    List.of("pain", "gi", "gu", "skin", "psych", "resp", "other")));

    static void verify(NativeRowForm form, JsonNode geometry) throws IOException {
        var section = SECTIONS.get(form);
        var topics = geometry.findValues("reference").stream().map(JsonNode::textValue).toList();
        if (section == null ? !topics.isEmpty() : !section.topics().equals(topics)) {
            throw new IOException("Missing or unapproved clinical reference");
        }
    }

    static Opening attach(NativeRowForm form, Opening opening) {
        var section = SECTIONS.get(form);
        if (section == null) return opening;
        // Unlike the original JSP, never fall back to a hard-coded HTTP site.
        var settings = SpringUtils.getBean(PropertyDao.class).findByName(section.property());
        var base = settings.size() == 1 ? settings.getFirst().getValue() : null;
        var context = new HashMap<>(opening.context());
        context.put("referenceLinks", resolve(form, base));
        return new Opening(opening.created(), opening.studyId(), opening.fingerprint(), opening.values(),
                opening.extensionKeys(), context, opening.issues(), opening.readOnly());
    }

    /** An absent or invalid site setting leaves each caption available to explain the missing reference. */
    static Map<String, String> resolve(NativeRowForm form, String value) {
        var section = SECTIONS.get(form);
        if (section == null || value == null || value.isBlank()) return Map.of();
        try {
            var uri = new URI(value.strip());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getPort() > 65535
                    || uri.getPort() == 0 || !uri.getRawPath().matches("[a-zA-Z0-9/._~-]*")
                    || !uri.equals(uri.normalize())) return Map.of();
            String base = uri.toASCIIString();
            if (section.directory().isEmpty()) return Map.of(section.topics().getFirst(), base);
            String path = base + (base.endsWith("/") ? "" : "/") + section.directory() + "/";
            var result = new HashMap<String, String>();
            for (String topic : section.topics()) result.put(topic, path + topic);
            return Map.copyOf(result);
        } catch (URISyntaxException invalid) {
            return Map.of();
        }
    }
}
