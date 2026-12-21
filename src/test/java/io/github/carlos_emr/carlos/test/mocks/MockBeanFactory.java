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
package io.github.carlos_emr.carlos.test.mocks;

import org.mockito.Mockito;
import org.springframework.beans.factory.FactoryBean;

/**
 * Spring FactoryBean that creates Mockito mocks for any interface or class.
 * Used in test XML context to create mock beans without constructor issues.
 *
 * @param <T> the type of mock to create
 */
public class MockBeanFactory<T> implements FactoryBean<T> {

    private Class<T> mockType;

    public void setMockType(Class<T> mockType) {
        this.mockType = mockType;
    }

    @Override
    @SuppressWarnings("unchecked")
    public T getObject() {
        return Mockito.mock(mockType);
    }

    @Override
    public Class<T> getObjectType() {
        return mockType;
    }

    @Override
    public boolean isSingleton() {
        return true;
    }
}
