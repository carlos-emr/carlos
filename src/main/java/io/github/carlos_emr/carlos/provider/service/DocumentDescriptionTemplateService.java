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
package io.github.carlos_emr.carlos.provider.service;

import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDescriptionTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.DocumentDescriptionTemplate;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * The texts that can be inserted as the description of a document, and which list of them a provider uses.
 *
 * <p>An entry belongs to a provider or, with the owner {@code null}, to the clinic. It keeps its owner for good.</p>
 *
 * @since 2026-12-31
 */
@Service
public class DocumentDescriptionTemplateService {

    private final DocumentDescriptionTemplateDao templates;
    private final UserPropertyDAO preferences;
    private final CtlDocTypeDao types;

    public DocumentDescriptionTemplateService(DocumentDescriptionTemplateDao templates, UserPropertyDAO preferences,
            CtlDocTypeDao types) {
        this.templates = templates;
        this.preferences = preferences;
        this.types = types;
    }

    /** The types of documents of a patient, with those that are no longer offered for new documents. */
    public List<String> documentTypes() {
        return types.findByStatusAndModule(List.of("A", "H", "I"), "demographic").stream().map(CtlDocType::getDocType).toList();
    }

    public List<DocumentDescriptionTemplate> list(String docType, String owner) {
        return templates.findByDocTypeAndProviderNo(docType, owner);
    }

    /** @return the entry, or {@code null} if there is none */
    public DocumentDescriptionTemplate find(Integer id) {
        return templates.find(id);
    }

    @Transactional
    public void add(String owner, String docType, String shortcut, String description) {
        DocumentDescriptionTemplate template = new DocumentDescriptionTemplate();
        template.setProviderNo(owner);
        template.setDocType(docType);
        template.setDescriptionShortcut(shortcut);
        template.setDescription(description);
        templates.persist(template);
    }

    /** @return false if there is no such entry any more */
    @Transactional
    public boolean update(Integer id, String docType, String shortcut, String description) {
        DocumentDescriptionTemplate template = templates.find(id);
        if (template == null) {
            return false;
        }
        template.setDocType(docType);
        template.setDescriptionShortcut(shortcut);
        template.setDescription(description);
        template.setLastUpdated(new Date());
        templates.merge(template);
        return true;
    }

    /** @return false if there is no such entry any more */
    @Transactional
    public boolean delete(Integer id) {
        return templates.remove(id);
    }

    /** Whether the provider uses their own list. Without a choice it is the one of the clinic. */
    public boolean usesOwnList(String providerNo) {
        UserProperty choice = preferences.getProp(providerNo, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE);
        return choice != null && UserProperty.USER.equals(choice.getValue());
    }

    @Transactional
    public void chooseList(String providerNo, String list) {
        preferences.saveProp(providerNo, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE, list);
    }
}
