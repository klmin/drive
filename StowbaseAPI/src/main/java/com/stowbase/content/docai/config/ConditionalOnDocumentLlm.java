package com.stowbase.content.docai.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;

/** LLM·임베딩 제공자(STOWBASE_DOCUMENT_AI_PROVIDER)를 넣은 서버에만 두는 빈 — {@link DocumentAiProperty.Embedding#isConfigured()} 와 같은 판정 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnExpression("!{'', 'none'}.contains('${stowbase.document.embedding.provider:none}'.strip().toLowerCase())")
public @interface ConditionalOnDocumentLlm {}
