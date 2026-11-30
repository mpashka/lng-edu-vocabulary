package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.importer.RootQuestion.Guess;
import org.mpashka.vocabulary.importer.llm.ChatCompletionsClient;
import org.mpashka.vocabulary.importer.llm.LlmAnswer;
import org.mpashka.vocabulary.importer.llm.LlmClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Прогон модели по набору для сверки {@code root-reference.tsv} и отчёт по меркам.
 *
 * <pre>
 * ./gradlew :importer:runRootReference --args="openai gpt-5-mini"
 * ./gradlew :importer:runRootReference --args="--answers .data/llm/root-reference/openai-….jsonl"
 * </pre>
 *
 * Ответы ложатся в {@code .data/llm/root-reference/} до сверки: пересчитать мерки по ним
 * можно без повторной оплаты.
 */
// @tag:word-roots @tag:llm
public final class RootReferenceRun {

    private static final Path ANSWERS = Path.of(".data", "llm", "root-reference");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private RootReferenceRun() {
    }

    public static void main(String[] args) throws IOException {
        List<RootReference> references = readReferences();
        Map<String, Optional<Guess>> guesses;
        if (args.length == 2 && args[0].equals("--answers")) {
            guesses = readAnswers(Path.of(args[1]));
        } else if (args.length == 2) {
            LlmClient client = ChatCompletionsClient.of(args[0], args[1], Secrets.read());
            guesses = ask(client, args[0], args[1], RootReference.askedLemmas(references));
        } else {
            throw new IllegalArgumentException("Нужно: <поставщик> <модель> — спросить модель, "
                    + "или --answers <файл.jsonl> — пересчитать мерки по сохранённым ответам");
        }
        System.out.println();
        System.out.print(RootReferenceScore.report(RootReferenceScore.judge(references, guesses)));
    }

    private static Map<String, Optional<Guess>> ask(LlmClient client, String provider, String model,
                                                    List<String> lemmas) throws IOException {
        Path file = answersFile(provider, model);
        Files.createDirectories(file.getParent());
        Map<String, Optional<Guess>> guesses = new LinkedHashMap<>();
        long promptTokens = 0;
        long completionTokens = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            for (String lemma : lemmas) {
                LlmAnswer answer = client.ask(RootQuestion.INSTRUCTIONS, RootQuestion.about(lemma));
                writer.write(JSON.writeValueAsString(JSON.createObjectNode()
                        .put("provider", provider).put("model", model).put("lemma", lemma)
                        .put("content", answer.text())
                        .put("prompt_tokens", answer.promptTokens())
                        .put("completion_tokens", answer.completionTokens())));
                writer.newLine();
                writer.flush();
                promptTokens += answer.promptTokens();
                completionTokens += answer.completionTokens();
                Optional<Guess> guess = RootQuestion.parse(answer.text());
                guesses.put(lemma, guess);
                System.out.printf("%2d/%d %-12s %s%n", guesses.size(), lemmas.size(), lemma,
                        guess.isPresent() ? "" : "ответ не разобран: " + answer.text());
            }
        }
        System.out.printf("%nОтветы: %s%nТокены: входящие %d, исходящие %d%n", file, promptTokens, completionTokens);
        return guesses;
    }

    private static Map<String, Optional<Guess>> readAnswers(Path file) throws IOException {
        Map<String, Optional<Guess>> guesses = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) {
                continue;
            }
            JsonNode answer = JSON.readTree(line);
            if (guesses.isEmpty()) {
                System.out.printf("Ответы %s, модель %s%n", answer.path("provider").asString(),
                        answer.path("model").asString());
            }
            guesses.put(answer.path("lemma").asString(), RootQuestion.parse(answer.path("content").asString()));
        }
        return guesses;
    }

    private static Path answersFile(String provider, String model) {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        return ANSWERS.resolve("%s-%s-%s.jsonl".formatted(provider, model.replaceAll("[^A-Za-z0-9.-]", "_"), stamp));
    }

    private static List<RootReference> readReferences() throws IOException {
        var stream = Objects.requireNonNull(RootReferenceRun.class.getResourceAsStream(RootReference.RESOURCE),
                RootReference.RESOURCE);
        return RootReference.read(RootReference.RESOURCE, new InputStreamReader(stream, StandardCharsets.UTF_8));
    }
}
