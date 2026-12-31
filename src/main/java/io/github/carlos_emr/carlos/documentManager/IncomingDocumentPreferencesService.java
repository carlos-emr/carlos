/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/** Which queue of incoming documents a provider opens first, and how its page shows and files a document. */
@Service
public class IncomingDocumentPreferencesService {

    /** What a provider has chosen, or the usual value of what was never chosen. */
    public record Preferences(String queue, String viewAs, String entryMode) {
    }

    private static final String FIRST_QUEUE = "1";
    private static final String AS_PDF = "Pdf";
    private static final Set<String> VIEWS = Set.of(AS_PDF, "Image");
    private static final String NORMAL_ENTRY = "Normal";
    private static final Set<String> ENTRY_MODES = Set.of(NORMAL_ENTRY, "Fast");

    private final UserPropertyDAO properties;

    public IncomingDocumentPreferencesService(UserPropertyDAO properties) {
        this.properties = properties;
    }

    public static boolean isView(String value) {
        return value != null && VIEWS.contains(value);
    }

    public static boolean isEntryMode(String value) {
        return value != null && ENTRY_MODES.contains(value);
    }

    public Preferences of(String providerNo) {
        String queue = valueOf(properties.findIncomingDocumentQueue(providerNo));
        String viewAs = valueOf(properties.getProp(providerNo, UserProperty.VIEW_DOCUMENT_AS));
        String entryMode = valueOf(properties.getProp(providerNo, UserProperty.INCOMING_DOCUMENT_ENTRY_MODE));
        return new Preferences(queue == null ? FIRST_QUEUE : queue.trim(),
                isView(viewAs) ? viewAs : AS_PDF, isEntryMode(entryMode) ? entryMode : NORMAL_ENTRY);
    }

    private static String valueOf(UserProperty property) {
        return property == null ? null : property.getValue();
    }

    /** The DAO begins a transaction of its own with the lock. The caller has checked that the provider may use the queue. */
    @Transactional
    public void chooseQueue(String providerNo, String queue) {
        properties.selectIncomingDocumentQueue(providerNo, queue);
    }

    @Transactional
    public void chooseView(String providerNo, String viewAs) {
        if (!isView(viewAs)) {
            throw new IllegalArgumentException("Unknown view of incoming documents");
        }
        store(providerNo, UserProperty.VIEW_DOCUMENT_AS, viewAs);
    }

    @Transactional
    public void chooseEntryMode(String providerNo, String entryMode) {
        if (!isEntryMode(entryMode)) {
            throw new IllegalArgumentException("Unknown entry mode of incoming documents");
        }
        store(providerNo, UserProperty.INCOMING_DOCUMENT_ENTRY_MODE, entryMode);
    }

    /** Two windows can choose at the same time. The lock lets the second one find the entry of the first. */
    private void store(String providerNo, String name, String value) {
        if (!properties.lockProviderPreferences(providerNo)) {
            throw new SecurityException("Unknown owner of a preference");
        }
        properties.saveProp(providerNo, name, value);
    }
}
