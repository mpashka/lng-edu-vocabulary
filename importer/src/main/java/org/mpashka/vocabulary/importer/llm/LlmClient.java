package org.mpashka.vocabulary.importer.llm;

// @tag:llm
public interface LlmClient {

    /**
     * @param instructions что модель делает и в каком виде отвечает — одно на весь прогон
     * @param question     вопрос про одно слово
     * @return ответ, который модель обязана дать JSON-объектом
     */
    LlmAnswer ask(String instructions, String question);
}
