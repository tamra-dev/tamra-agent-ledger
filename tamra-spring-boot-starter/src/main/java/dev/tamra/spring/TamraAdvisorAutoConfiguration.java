/*
 * Copyright 2026 The Tamra Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.tamra.spring;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Registers the Spring AI capture advisor, but only when Spring AI's advisor API is on the
 * classpath (Spring AI is an optional dependency). Kept separate from
 * {@link TamraAutoConfiguration} so the ledger, writer, approval API, and checkpointer work
 * in apps that don't use Spring AI at all.
 */
@AutoConfiguration(after = TamraAutoConfiguration.class)
@ConditionalOnClass(name = "org.springframework.ai.chat.client.advisor.api.CallAdvisor")
@EnableConfigurationProperties(TamraProperties.class)
public class TamraAdvisorAutoConfiguration {

    @Bean
    @ConditionalOnBean(AsyncLedgerWriter.class)
    @ConditionalOnMissingBean
    public TamraChatAdvisor tamraChatAdvisor(AsyncLedgerWriter writer, TamraProperties properties) {
        return new TamraChatAdvisor(writer, properties);
    }
}
