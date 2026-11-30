package org.mpashka.vocabulary.importer.llm;

/** Текст ответа и цена запроса в токенах, как её назвал поставщик. */
// @tag:llm
public record LlmAnswer(String text, int promptTokens, int completionTokens) {
}
