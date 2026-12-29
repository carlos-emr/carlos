/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The right a user needs for an address: a security object and a level, as the administrator grants them.
 *
 * <pre>
 * &#64;PostMapping("/admin/ManageClinicUpdate")
 * &#64;RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
 * </pre>
 *
 * <p>Spring Security checks it before the handler, its arguments and its form object, so the handler
 * does not ask again. Written on a class it counts for every handler of the class that has no
 * declaration of its own.</p>
 *
 * <p>A right can also be granted or taken away for a single patient. Where the patient decides, the
 * address declares {@link RequiresSignIn} and the handler asks {@link SecurityInfoManager} with the
 * patient's number: a declaration without the patient would turn away a user who has the right for
 * this patient only.</p>
 *
 * @since 2026-12-29
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("@carlosMethodSecurity.hasPrivilege(principal, '{value}', '{level}')")
public @interface RequiresPrivilege {

    /** The security object, for example {@code _admin}. Of several objects any one is enough. */
    String[] value();

    /** What the user wants to do with it; a higher level includes the lower ones. */
    String level() default SecurityInfoManager.READ;
}
