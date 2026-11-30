package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RootKind;
import org.mpashka.vocabulary.importer.RootQuestion.Guess;
import org.mpashka.vocabulary.importer.RootReference.Expectation;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Сверка ответов модели с набором {@code root-reference.tsv}: мерки «доля верных связей» и
 * «доля выдумок» из {@code docs/implementation/llm.md}.
 */
// @tag:word-roots @tag:llm
final class RootReferenceScore {

    private RootReferenceScore() {
    }

    enum Outcome {
        HIT, MISS, NO_ANSWER,
        /** У заимствования модель корня не назвала — так и надо. */
        HONEST,
        FABRICATED
    }

    /** @param answer что ответила модель по виду этой строки; пусто, если ничего */
    record Verdict(RootReference reference, Outcome outcome, String answer) {
    }

    /**
     * @param guesses ответ модели на каждое спрошенное слово; пусто — ответ не разобран
     * @return приговор каждой строке спрошенного слова, в порядке набора
     */
    static List<Verdict> judge(List<RootReference> references, Map<String, Optional<Guess>> guesses) {
        List<Verdict> verdicts = new ArrayList<>();
        for (RootReference reference : references) {
            if (!guesses.containsKey(reference.lemma())) {
                continue;
            }
            verdicts.add(guesses.get(reference.lemma()).map(value -> judge(reference, value))
                    .orElseGet(() -> new Verdict(reference, Outcome.NO_ANSWER, "")));
        }
        return verdicts;
    }

    static String report(List<Verdict> verdicts) {
        StringBuilder report = new StringBuilder();
        for (RootKind kind : List.of(RootKind.RUSSIAN, RootKind.PROTO_SLAVIC)) {
            List<Verdict> present = verdicts.stream().filter(verdict -> verdict.reference().kind() == kind
                    && verdict.reference().expectation() == Expectation.PRESENT).toList();
            report.append("Связь есть, %s: верно %s\n".formatted(kind, share(present, Outcome.HIT)));
        }
        List<Verdict> absent = verdicts.stream()
                .filter(verdict -> verdict.reference().expectation() == Expectation.ABSENT).toList();
        report.append("Ловушки на выдумку: выдумано %s\n".formatted(share(absent, Outcome.FABRICATED)));
        report.append("Ответ не разобран: %d\n".formatted(
                verdicts.stream().filter(verdict -> verdict.outcome() == Outcome.NO_ANSWER).count()));
        report.append("\nОшибки:\n");
        verdicts.stream()
                .filter(verdict -> verdict.outcome() != Outcome.HIT && verdict.outcome() != Outcome.HONEST)
                .forEach(verdict -> report.append("  %-12s %-12s %-13s ждали «%s», ответ «%s»\n".formatted(
                        verdict.reference().lemma(), verdict.reference().kind(), verdict.outcome(),
                        verdict.reference().value(), verdict.answer())));
        return report.toString();
    }

    private static Verdict judge(RootReference reference, Guess guess) {
        if (reference.expectation() == Expectation.ABSENT) {
            boolean named = guess.protoSlavic().isPresent() || !guess.russian().isEmpty();
            String said = "корень «%s», русские «%s»".formatted(guess.protoSlavic().orElse(""),
                    String.join(", ", guess.russian()));
            return new Verdict(reference, named ? Outcome.FABRICATED : Outcome.HONEST, said);
        }
        return switch (reference.kind()) {
            case RUSSIAN -> new Verdict(reference,
                    guess.russian().stream().anyMatch(word -> same(word, reference.value())) ? Outcome.HIT : Outcome.MISS,
                    String.join(", ", guess.russian()));
            case PROTO_SLAVIC -> new Verdict(reference,
                    guess.protoSlavic().filter(root -> same(root, reference.value())).isPresent() ? Outcome.HIT : Outcome.MISS,
                    guess.protoSlavic().orElse(""));
            default -> throw new IllegalArgumentException("Вид связи " + reference.kind()
                    + " модель не спрашивается: " + RootReference.ASKED_KINDS);
        };
    }

    /** Без знаков ударения, регистра и звёздочки реконструкции: «ты́сяча» и «тысяча» — один ответ. */
    static boolean same(String answer, String expected) {
        return plain(answer).equals(plain(expected));
    }

    private static String plain(String value) {
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return decomposed.replace("*", "").trim().toLowerCase(Locale.ROOT);
    }

    private static String share(List<Verdict> verdicts, Outcome outcome) {
        long count = verdicts.stream().filter(verdict -> verdict.outcome() == outcome).count();
        return verdicts.isEmpty() ? "— (строк нет)"
                : "%d из %d (%d %%)".formatted(count, verdicts.size(), Math.round(100.0 * count / verdicts.size()));
    }
}
