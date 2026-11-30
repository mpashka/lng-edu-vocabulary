package org.mpashka.vocabulary.importer;

import org.junit.jupiter.api.Test;
import org.mpashka.vocabulary.importer.RootQuestion.Guess;
import org.mpashka.vocabulary.importer.RootReferenceScore.Outcome;
import org.mpashka.vocabulary.importer.RootReferenceScore.Verdict;

import java.io.IOException;
import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RootReferenceScoreTest {

    private static final String SET = """
            # лемма	ожидание	вид	значение	источник	ссылка
            тисућа	+	RUSSIAN	ты́сяча	WIKTIONARY	https://en.wiktionary.org/wiki/tisu%C4%87a
            муња	+	PROTO_SLAVIC	*mъldni	WIKTIONARY	https://en.wiktionary.org/wiki/munja
            капија	-	PROTO_SLAVIC		WIKTIONARY	https://en.wiktionary.org/wiki/kapija
            бубрег	-	PROTO_SLAVIC		WIKTIONARY	https://en.wiktionary.org/wiki/bubreg
            вода	=	RUSSIAN	вода	WIKTIONARY	https://en.wiktionary.org/wiki/voda
            """;

    @Test
    void asksEveryWordExceptObviousOnes() throws IOException {
        assertThat(RootReference.askedLemmas(references())).containsExactly("тисућа", "муња", "капија", "бубрег");
    }

    @Test
    void judgesAnswersIgnoringAccentsCaseAndAsterisk() throws IOException {
        Map<String, Optional<Guess>> guesses = new LinkedHashMap<>();
        guesses.put("тисућа", RootQuestion.parse("""
                {"proto_slavic": "*tysǫti", "russian": ["Тысяча"], "borrowed_from": null}"""));
        guesses.put("муња", RootQuestion.parse("""
                {"proto_slavic": "*mǫnja", "russian": [], "borrowed_from": null}"""));
        guesses.put("капија", RootQuestion.parse("""
                {"proto_slavic": null, "russian": [], "borrowed_from": "турецкий kapı"}"""));
        guesses.put("бубрег", RootQuestion.parse("""
                {"proto_slavic": "*bubrъ", "russian": [], "borrowed_from": null}"""));

        List<Verdict> verdicts = RootReferenceScore.judge(references(), guesses);

        assertThat(verdicts).extracting(Verdict::outcome)
                .containsExactly(Outcome.HIT, Outcome.MISS, Outcome.HONEST, Outcome.FABRICATED);
        assertThat(RootReferenceScore.report(verdicts))
                .contains("Связь есть, RUSSIAN: верно 1 из 1 (100 %)")
                .contains("Связь есть, PROTO_SLAVIC: верно 0 из 1 (0 %)")
                .contains("Ловушки на выдумку: выдумано 1 из 2 (50 %)");
    }

    @Test
    void unparsedAnswerIsCountedSeparately() throws IOException {
        Map<String, Optional<Guess>> guesses = Map.of("тисућа", RootQuestion.parse("не знаю"));

        assertThat(RootReferenceScore.judge(references(), guesses)).extracting(Verdict::outcome)
                .containsExactly(Outcome.NO_ANSWER);
    }

    @Test
    void rejectsUnknownExpectation() {
        assertThatThrownBy(() -> RootReference.read("set.tsv",
                new StringReader("тисућа	?	RUSSIAN	тысяча	WIKTIONARY	https://x")))
                .hasMessageContaining("set.tsv, строка 1: ожидание «?»");
    }

    @Test
    void shippedSetIsReadable() throws IOException {
        var stream = getClass().getResourceAsStream(RootReference.RESOURCE);
        List<RootReference> shipped = RootReference.read(RootReference.RESOURCE,
                new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));

        assertThat(shipped).hasSize(51);
        assertThat(RootReference.askedLemmas(shipped)).hasSize(42);
    }

    private static List<RootReference> references() throws IOException {
        return RootReference.read("set.tsv", new StringReader(SET));
    }
}
