package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.Serbian;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Вопрос модели о связи сербского слова с праславянским корнем и русскими словами, и разбор
 * её ответа. Формат ответа описан здесь один раз и от поставщика не зависит.
 */
// @tag:word-roots @tag:llm
final class RootQuestion {

    static final String INSTRUCTIONS = """
            Ты — этимолог-славист. Тебе называют сербское слово. Ответь одним JSON-объектом с полями:
            "proto_slavic" — праславянская реконструкция, от которой слово происходит, со звёздочкой \
            (например "*voda"), или null;
            "russian" — массив русских слов того же праславянского корня в начальной форме, \
            не обязательно с тем же значением; пустой массив, если таких нет;
            "borrowed_from" — если слово заимствовано из неславянского языка: язык и исходное слово \
            одной строкой (например "турецкий kapı"), иначе null.
            Не выдумывай. Не уверен — null или пустой массив: неверный корень хуже отсутствующего.""";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private RootQuestion() {
    }

    static String about(String lemma) {
        return "Слово: %s (%s)".formatted(lemma, Serbian.toLatin(lemma));
    }

    /** Пусто, если ответ не JSON-объект с ожидаемыми полями. */
    static Optional<Guess> parse(String answer) {
        JsonNode root;
        try {
            root = JSON.readTree(answer);
        } catch (JacksonException e) {
            return Optional.empty();
        }
        if (!root.isObject()) {
            return Optional.empty();
        }
        List<String> russian = new ArrayList<>();
        for (JsonNode word : root.path("russian")) {
            if (word.isString() && !word.asString().isBlank()) {
                russian.add(word.asString().trim());
            }
        }
        return Optional.of(new Guess(text(root.path("proto_slavic")), russian, text(root.path("borrowed_from"))));
    }

    private static Optional<String> text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() ? Optional.of(node.asString().trim()) : Optional.empty();
    }

    record Guess(Optional<String> protoSlavic, List<String> russian, Optional<String> borrowedFrom) {
    }
}
