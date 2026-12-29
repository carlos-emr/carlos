/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Copyright 1999-2004 The Apache Software Foundation.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * This product includes software developed by
 * The Apache Software Foundation (http://www.apache.org/).
 *
 * Derived from org.apache.struts.util.LabelValueBean in Apache Struts 1.2.9.
 * Changed in 2024, when Struts 1 was removed: reduced to the label and value
 * properties and moved out of the Struts package. Now maintained by the
 * CARLOS EMR Project, https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.util;

public class LabelValueBean {

    public LabelValueBean() {

    }
    public LabelValueBean(String label, String value) {
        this.label = label;
        this.value = value;
    }

    private String label = null;

    public String getLabel() {
        return this.label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    /**
     * The property which supplies the value returned to the server.
     */
    private String value = null;

    public String getValue() {
        return this.value;
    }

    public void setValue(String value) {
        this.value = value;
    }
}
