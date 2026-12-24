/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.cms.support;

/**
 * The CMS transactions and event names CARLOS sends, and the context keys each event carries,
 * as the CMS consumer implementation guide spells them.
 *
 * @since 2026-12-08
 */
public final class CmsEvents {

    /** Creates the topic a user's context is kept under; sent once per ONE ID grant. */
    public static final String CREATE_HUB_TOPIC = "createHubTopic";

    /** Opens the user's context: organisation, practitioner, location and language. */
    public static final String USER_LOGIN = "OH.userLogin";

    /** Changes the language the viewlets use. */
    public static final String LANGUAGE_CHANGE = "OH.languageChange";

    /** Puts a patient in context. */
    public static final String PATIENT_OPEN = "Patient-open";

    /** Takes the patient out of context. */
    public static final String PATIENT_CLOSE = "Patient-close";

    /** Names the line of business a consent viewlet is for. */
    public static final String CONSENT_TARGET_CHANGE = "OH.consentTargetChange";

    /** Context key of the Organization resource. */
    public static final String KEY_ORGANIZATION = "organization";

    /** Context key of the Practitioner resource. */
    public static final String KEY_PRACTITIONER = "practitioner";

    /** Context key of the Location resource. */
    public static final String KEY_LOCATION = "location";

    /** Context key of the Parameters resource. */
    public static final String KEY_PARAMETERS = "parameters";

    /** Context key of the Patient resource. */
    public static final String KEY_PATIENT = "patient";

    /** Name of the language parameter. */
    public static final String PARAMETER_APP_LANGUAGE = "appLanguage";

    /** Name of the consent target parameter. */
    public static final String PARAMETER_CONSENT_TARGET = "consentTarget";

    private CmsEvents() {
    }
}
