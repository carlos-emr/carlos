/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderArchive;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ProviderAddARecordControllerUnitTest extends ProviderRecordPhoneFormTestSupport {
    @Override PageSupport action() { return newController(ProviderAddARecordController.class); }
    @Override boolean creating() { return true; }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        request.setParameter("phone", "");
        request.setParameter("xml_p_fax", "");
        assertThat(submit()).isEqualTo(PageSupport.SUCCESS);
        var saved = ArgumentCaptor.forClass(Provider.class);
        verify(providers).saveProvider(saved.capture());
        assertThat(saved.getValue().getPhone()).isNull();
        assertThat(saved.getValue().getComments()).isNull();
        verifyNoInteractions(originals, history);
    }
}
