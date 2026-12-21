/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;

/**
 * Minimal Tier B ABI stub for {@code OtnEconsultConverter} awaiting Track 2 Batch 11b.
 *
 * @since 2026-12-21
 */
public class OtnEconsultConverter extends AbstractConverter<Document, OtnEconsult> {
    @Override
    public Document getAsDomainObject(LoggedInInfo loggedInInfo, OtnEconsult transfer) throws ConversionException {
        throw new UnsupportedOperationException("Clean-Room v2 Track 2 pending batch-11b implementation");
    }

    @Override
    public OtnEconsult getAsTransferObject(LoggedInInfo loggedInInfo, Document domain) throws ConversionException {
        throw new UnsupportedOperationException("Clean-Room v2 Track 2 pending batch-11b implementation");
    }
}
