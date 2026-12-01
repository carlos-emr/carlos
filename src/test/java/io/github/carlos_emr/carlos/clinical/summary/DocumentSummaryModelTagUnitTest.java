/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The local model tags the Ollama adapter accepts: the production model (Qwen 3.5 35B-A3B, tag {@code qwen3.5:35b};
 * Ben, 1 Dec 2026) and the smaller development sizes, and nothing else. No server is started.
 */
@Tag("unit")
class DocumentSummaryModelTagUnitTest {

    @Test
    void shouldAcceptTheProductionModelTag_andTheSmallerDevelopmentSizes() {
        assertThat(new OllamaClinicalSummaryAgent(11434, "qwen3.5:35b", 1000).displayName())
                .isEqualTo("qwen3.5:35b via local Ollama");
        for (String tag : new String[]{"qwen3.5:0.8b", "qwen3.5:2b", "qwen3.5:4b", "qwen3.5:9b"}) {
            assertThat(new OllamaClinicalSummaryAgent(11434, tag, 1000).displayName()).startsWith(tag);
        }
    }

    @Test
    void shouldRefuseTheOtherSizesAndCloudTags_withoutAChange() {
        for (String tag : new String[]{"qwen3.5:122b", "qwen3.5:397b", "qwen3.5:35b-cloud", "qwen3:30b", "qwen3.5:27b", ""}) {
            assertThatThrownBy(() -> new OllamaClinicalSummaryAgent(11434, tag, 1000))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldDefaultTheConfiguredModelToTheProductionModel() {
        assertThat(ClinicalSummaryAgents.configured(new Properties()).displayName())
                .isEqualTo("qwen3.5:35b via local Ollama");
        Properties small = new Properties();
        small.setProperty("clinical.ai_summary_generation.ollama.model", "qwen3.5:9b");
        assertThat(ClinicalSummaryAgents.configured(small).displayName()).isEqualTo("qwen3.5:9b via local Ollama");
    }
}
