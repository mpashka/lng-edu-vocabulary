package org.mpashka.vocabulary.importer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** {@code secrets.properties} в корне репозитория: пароль базы и ключи к моделям. */
// @tag:secrets
final class Secrets {

    private Secrets() {
    }

    /**
     * Читает файл из текущего каталога. Запуск через Gradle идёт из корня репозитория
     * ({@code workingDir} задан в корневом {@code build.gradle.kts}), поэтому файл находится
     * там же, где шаблон.
     */
    static Properties read() {
        Path path = Path.of("secrets.properties").toAbsolutePath();
        if (!Files.exists(path)) {
            throw new IllegalStateException("Нет файла " + path + ". Скопируйте "
                    + "secrets.properties.template под этим именем и впишите значения "
                    + "(README.md, раздел «Секреты»).");
        }
        Properties properties = new Properties();
        try (var reader = Files.newBufferedReader(path)) {
            properties.load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается " + path, e);
        }
        return properties;
    }
}
