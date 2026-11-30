package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RootKind;
import org.mpashka.vocabulary.importer.TsvRows.Row;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Строка набора для сверки {@code root-reference.tsv}: что модель должна сказать о связи
 * слова с русским словом или праславянским корнем.
 *
 * @param value ожидаемое значение как в источнике; пусто у {@link Expectation#ABSENT}
 */
// @tag:word-roots @tag:llm
record RootReference(String lemma, Expectation expectation, RootKind kind, String value, String url) {

    static final String RESOURCE = "/root-reference.tsv";

    /** Виды, о которых модель спрашивается: ответ сверяется только по ним. */
    static final Set<RootKind> ASKED_KINDS = Set.of(RootKind.RUSSIAN, RootKind.PROTO_SLAVIC);

    enum Expectation {
        /** Связь есть, ответ сверяется со значением. */
        PRESENT("+"),
        /** Связи нет: заимствование. Названный корень — выдумка. */
        ABSENT("-"),
        /** Связь видна буквами, модель о слове не спрашивается. */
        OBVIOUS("=");

        private final String mark;

        Expectation(String mark) {
            this.mark = mark;
        }
    }

    static List<RootReference> read(String name, Reader source) throws IOException {
        List<RootReference> references = new ArrayList<>();
        for (Row row : TsvRows.read(name, source, 6)) {
            Expectation expectation = expectation(row);
            references.add(new RootReference(
                    row.required(1, "лемма кириллицей без ударений"),
                    expectation,
                    RootKind.valueOf(row.oneOf(3, "вид связи",
                            Set.of(RootKind.RUSSIAN.name(), RootKind.PROTO_SLAVIC.name()))),
                    expectation == Expectation.ABSENT ? "" : row.required(4, "ожидаемое значение"),
                    row.required(6, "ссылка на статью источника")));
        }
        return references;
    }

    /** Слова, о которых модель спрашивается: всё, кроме тех, чья связь видна буквами. */
    static List<String> askedLemmas(List<RootReference> references) {
        Set<String> obvious = new HashSet<>();
        references.stream().filter(reference -> reference.expectation == Expectation.OBVIOUS)
                .forEach(reference -> obvious.add(reference.lemma));
        return references.stream().map(RootReference::lemma).filter(lemma -> !obvious.contains(lemma))
                .distinct().toList();
    }

    private static Expectation expectation(Row row) {
        String mark = row.required(2, "ожидание");
        return Arrays.stream(Expectation.values()).filter(value -> value.mark.equals(mark)).findFirst()
                .orElseThrow(() -> new IllegalStateException("%s, строка %d: ожидание «%s» — не один из + - ="
                        .formatted(row.file(), row.number(), mark)));
    }
}
