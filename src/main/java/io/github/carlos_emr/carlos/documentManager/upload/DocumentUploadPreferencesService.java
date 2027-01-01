/**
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/** Where the document uploader sent the files of a provider the last time. The page opens with the same choice. */
@Service
public class DocumentUploadPreferencesService {
    private static final Set<String> DESTINATIONS = Set.of(UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS);
    private static final String FIRST_FOLDER = "Mail";
    private static final Set<String> INCOMING_FOLDERS = Set.of("Fax", FIRST_FOLDER, "File", "Refile");

    private final UserPropertyDAO properties;

    public DocumentUploadPreferencesService(UserPropertyDAO properties) {
        this.properties = properties;
    }

    public static boolean isDestination(String value) {
        return value != null && DESTINATIONS.contains(value);
    }

    /** Only these folders of a queue take uploads. */
    public static boolean isIncomingFolder(String value) {
        return value != null && INCOMING_FOLDERS.contains(value);
    }

    public String destinationOf(String providerNo) {
        String chosen = chosen(providerNo, UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        return isDestination(chosen) ? chosen : UserProperty.PENDINGDOCS;
    }

    public String incomingFolderOf(String providerNo) {
        String chosen = chosen(providerNo, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
        return isIncomingFolder(chosen) ? chosen : FIRST_FOLDER;
    }

    private String chosen(String providerNo, String name) {
        UserProperty property = properties.getProp(providerNo, name);
        return property == null ? null : property.getValue();
    }

    @Transactional
    public void chooseDestination(String providerNo, String destination) {
        if (!isDestination(destination)) {
            throw new IllegalArgumentException("Unknown destination of uploads");
        }
        store(providerNo, UserProperty.UPLOAD_DOCUMENT_DESTINATION, destination);
    }

    @Transactional
    public void chooseIncomingFolder(String providerNo, String folder) {
        if (!isIncomingFolder(folder)) {
            throw new IllegalArgumentException("Unknown folder of incoming documents");
        }
        store(providerNo, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER, folder);
    }

    /** Two windows can choose at the same time. The lock lets the second one find the entry of the first without trusting cached reads. */
    private void store(String providerNo, String name, String value) {
        if (!properties.lockProviderPreferences(providerNo)) {
            throw new SecurityException("Unknown owner of a preference");
        }
        UserProperty existing = properties.getPropUncached(providerNo, name);
        if (existing == null) {
            UserProperty created = new UserProperty();
            created.setProviderNo(providerNo);
            created.setName(name);
            created.setValue(value);
            properties.saveProp(created);
        } else if (!value.equals(existing.getValue())) {
            existing.setValue(value);
            properties.saveProp(existing);
        }
    }
}
