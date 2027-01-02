/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.smart.service;

import jakarta.servlet.ServletContext;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.context.ServletContextAware;

/**
 * Registers a lazy {@link SmartGrantRevocationCollaborator} supplier on the
 * {@link ServletContext} so {@link SmartSessionBinding} can revoke session grants
 * on logout or timeout without static bean caches or eager bean initialization.
 *
 * @since 2027-01-02
 */
@Component
final class SmartSessionRevocationRegistrar implements ServletContextAware {

    private final ObjectProvider<SmartGrantRevocationCollaborator> revoker;

    /**
     * Creates the registrar with a lazy provider for the revocation collaborator.
     *
     * @param revoker ObjectProvider resolving {@link SmartGrantRevocationCollaborator} only when needed
     */
    SmartSessionRevocationRegistrar(ObjectProvider<SmartGrantRevocationCollaborator> revoker) {
        this.revoker = Objects.requireNonNull(revoker, "revoker");
    }

    @Override
    public void setServletContext(ServletContext servletContext) {
        if (servletContext != null) {
            SmartSessionBinding.registerRevoker(servletContext, revoker::getIfAvailable);
        }
    }
}
