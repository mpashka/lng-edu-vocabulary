package org.mpashka.vocabulary.importer.llm;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;

/**
 * Поставщик с интерфейсом OpenAI Chat Completions — его понимают и Yandex AI Studio, и
 * OpenAI. Адрес службы поставщика — {@code llm-providers.properties}, ключ —
 * {@code secrets.properties}.
 */
// @tag:llm
public final class ChatCompletionsClient implements LlmClient {

    private static final String PROVIDERS = "/llm-providers.properties";
    private static final Duration TIMEOUT = Duration.ofMinutes(3);
    private static final int ERROR_EXCERPT = 500;

    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30)).sslContext(OsTrust.sslContext()).build();
    private final URI endpoint;
    private final String apiKey;
    private final String model;

    public ChatCompletionsClient(URI baseUrl, String apiKey, String model) {
        this.endpoint = URI.create(baseUrl.toString().replaceAll("/+$", "") + "/chat/completions");
        this.apiKey = apiKey;
        this.model = model;
    }

    /**
     * @param provider имя поставщика из {@code llm-providers.properties}: {@code openai}, {@code yandex}
     * @param model    имя модели, как его ждёт поставщик; у Yandex — с каталогом:
     *                 {@code gpt://<folder_id>/qwen3.6-35b-a3b/latest}
     * @param secrets  {@code secrets.properties}; ключ — {@code vocabulary.llm.<provider>.api-key}
     */
    public static ChatCompletionsClient of(String provider, String model, Properties secrets) {
        Properties providers = readProviders();
        String baseUrl = providers.getProperty(provider + ".base-url");
        if (baseUrl == null) {
            throw new IllegalArgumentException("Поставщик «%s» не описан в %s; есть: %s"
                    .formatted(provider, PROVIDERS, providers.stringPropertyNames().stream()
                            .map(name -> name.substring(0, name.indexOf('.'))).distinct().sorted().toList()));
        }
        return new ChatCompletionsClient(URI.create(baseUrl), apiKey(provider, secrets), model);
    }

    @Override
    public LlmAnswer ask(String instructions, String question) {
        ObjectNode body = json.createObjectNode().put("model", model);
        body.putArray("messages")
                .add(json.createObjectNode().put("role", "system").put("content", instructions))
                .add(json.createObjectNode().put("role", "user").put("content", question));
        body.putObject("response_format").put("type", "json_object");

        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = send(request);
        if (response.statusCode() != 200) {
            throw new IllegalStateException("%s ответил %d на модель «%s»: %s".formatted(endpoint,
                    response.statusCode(), model, excerpt(response.body())));
        }
        JsonNode reply = json.readTree(response.body());
        JsonNode content = reply.path("choices").path(0).path("message").path("content");
        if (!content.isString()) {
            throw new IllegalStateException("%s: в ответе нет choices[0].message.content — %s"
                    .formatted(endpoint, excerpt(response.body())));
        }
        JsonNode usage = reply.path("usage");
        return new LlmAnswer(content.asString(), usage.path("prompt_tokens").asInt(),
                usage.path("completion_tokens").asInt());
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new UncheckedIOException("Не достучаться до " + endpoint, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Запрос к " + endpoint + " прерван", e);
        }
    }

    private static String apiKey(String provider, Properties secrets) {
        String secretName = "vocabulary.llm." + provider + ".api-key";
        String environmentName = provider.toUpperCase(Locale.ROOT) + "_API_KEY";
        String fromSecrets = secrets.getProperty(secretName, "").trim();
        if (!fromSecrets.isEmpty()) {
            return fromSecrets;
        }
        String fromEnvironment = Objects.requireNonNullElse(System.getenv(environmentName), "").trim();
        if (!fromEnvironment.isEmpty()) {
            return fromEnvironment;
        }
        throw new IllegalStateException("Нет ключа к поставщику «%s»: впишите %s в secrets.properties "
                .formatted(provider, secretName) + "или задайте переменную окружения " + environmentName
                + " (README.md, раздел «Секреты»).");
    }

    private static Properties readProviders() {
        Properties properties = new Properties();
        try (InputStream stream = Objects.requireNonNull(
                ChatCompletionsClient.class.getResourceAsStream(PROVIDERS), PROVIDERS)) {
            properties.load(stream);
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается " + PROVIDERS, e);
        }
        return properties;
    }

    private static String excerpt(String body) {
        return body.length() <= ERROR_EXCERPT ? body : body.substring(0, ERROR_EXCERPT) + "…";
    }
}
