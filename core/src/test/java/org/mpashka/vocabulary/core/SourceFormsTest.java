package org.mpashka.vocabulary.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Формы, выписанные в статье. Разметка подлинная, из исходной базы. */
class SourceFormsTest {

    private static List<Form> formsOf(String markup) {
        var chunks = MarkupParser.parse(markup);
        var entry = EntryParser.parse("", "", markup);
        return SourceForms.inArticle(entry, Gender.fromMarks(entry.grammar()), chunks);
    }

    /** Ударение единственной выписанной формы так, как его записывает перенос в базу. */
    private static Optional<String> accentOf(String markup) {
        var entry = EntryParser.parse("", "", markup);
        Form form = formsOf(markup).getFirst();
        return form.accented().or(() -> SourceForms.stemTone(entry.headword(), form));
    }

    private static String nfd(String value) {
        return java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD);
    }

    @Nested
    class Nouns {

        @Test
        @DisplayName("родительный падеж выписан целиком — ударение своё")
        void genitiveWrittenInFull() {
            assertThat(formsOf("аба‛жу_р$C#,#абажу’ра$C#м$#.#абажу’р$RV#.#"))
                    .containsExactly(new Form("gen.sg", "абажура",
                            Optional.of("абажу́ра")));
        }

        @Test
        @DisplayName("тильда вместо основы: буквы из словаря, ударения нет")
        void tildeKeepsLettersOnly() {
            assertThat(formsOf("бе‛збедн||о_ст$C#,#~ости$C#ж$#.#безопа’сность$RV#.#"))
                    .containsExactly(new Form("gen.sg", "безбедности"));
        }

        @Test
        @DisplayName("тильда, но тон напечатан в видимой части — ударение своё")
        void tildeWithPrintedTone() {
            assertThat(formsOf("пи“п||авац$C#,#~а’вца$C#м$#.#копу’ша$RV#.#"))
                    .containsExactly(new Form("gen.sg", "пипавца",
                            Optional.of("пипа́вца")));
        }

        @Test
        @DisplayName("повтор заглавного слова — это вариант ударения, а не форма")
        void accentVariantIsNotAForm() {
            assertThat(formsOf("го‛ра$C#ж$#.#,#го“ра$C#ж$#.#гора’$RV#.#")).isEmpty();
        }

        @Test
        @DisplayName("многословное название: второй фрагмент — второе слово, не форма")
        void secondWordOfNameIsNotAForm() {
            assertThat(formsOf(
                    "Аралско Је“зеро$C#(#а‛ралско_$C#)#с$#.#Ара’льское$RV#мо’ре$RV#.#"))
                    .isEmpty();
        }

        @Test
        @DisplayName("слово только во множественном числе: помета у формы своя")
        void pluralOnlyGetsItsOwnGrammar() {
            assertThat(formsOf("би‛саге$C#,#би“са_га_$C#ж$#.#мн$#.#перемётные$RV#су’мки$RV#.#"))
                    .containsExactly(new Form("gen.pl", "бисага",
                            Optional.of("би̏са̄га̄")));
        }
    }

    @Nested
    class Verbs {

        @Test
        @DisplayName("настоящее время выписано целиком")
        void presentWrittenInFull() {
            assertThat(formsOf("ра’дити$C#,#ра^ди_м$C#рабо’тать$RV#.#"))
                    .containsExactly(new Form("praes.1sg", "радим",
                            Optional.of("ра̑дӣм")));
        }

        @Test
        @DisplayName("сокращённая запись: буквы начала берутся из инфинитива, тона в хвосте нет")
        void abbreviatedTakesLettersFromInfinitive() {
            assertThat(formsOf("а‛ванзовати$C#,#-#зује_м$C#продвига’ться$RV#.#"))
                    .containsExactly(new Form("praes.1sg", "аванзујем",
                            Optional.empty(), Optional.of(nfd("аванзује̄м"))));
        }

        @Test
        @DisplayName("сокращённая запись с тоном в хвосте: ударение формы своё")
        void abbreviatedKeepsPrintedTone() {
            assertThat(formsOf("обезоружа’вати$C#,#-#ру‛жа_ва_м$C#обезору’живать$RV#.#"))
                    .containsExactly(new Form("praes.1sg", "обезоружавам",
                            Optional.of(nfd("обезору̀жа̄ва̄м"))));
        }

        @Test
        @DisplayName("’ на последнем слоге формы — долгота: тон берётся у основы, долгота хвоста остаётся")
        void finalRisingInTailIsLength() {
            assertThat(accentOf("и‛стерати$C#,#-$PC#ра’м$CL#вы’гнать$RV#.#"))
                    .contains(nfd("ѝстера̄м"));
            assertThat(accentOf("ко‛мплетовати$C#,#-$PC#тује’м$C#комплектова’ть$RV#.#"))
                    .contains(nfd("ко̀мплетује̄м"));
        }

        @Test
        @DisplayName("’ на последнем слоге формы, выписанной целиком, — тоже долгота")
        void finalRisingInFullFormIsLength() {
            assertThat(accentOf("чо‛пати$C#,#чопље’м$C#см$#.#чупати$CL#.#"))
                    .contains(nfd("чо̀пље̄м"));
            assertThat(accentOf("фр’кати$C#,#фрка’м$C#верте’ть$RV#.#"))
                    .contains(nfd("фр́ка̄м"));
        }
    }

    @Nested
    class Adjectives {

        @Test
        @DisplayName("формы родов берутся готовыми, тильда раскрывается")
        void genderFormsFromEntry() {
            assertThat(formsOf("а‛псурд||ан$C#,#~ни_$C#,#~на$C#,#~но$C#абсу’рдный$RV#.#"))
                    .containsExactly(
                            new Form("adj", "апсурдни", Optional.empty(), Optional.of(nfd("апсурднӣ"))),
                            new Form("adj", "апсурдна"),
                            new Form("adj", "апсурдно"));
        }

        @Test
        @DisplayName("’ на последнем слоге формы рода — долгота, а не тон")
        void finalRisingIsLength() {
            assertThat(formsOf("че“ко_вн||и_$C#,#~а’$C#,#~о_$C#че’ковый$RV#.#"))
                    .contains(new Form("adj", "чековна", Optional.empty(), Optional.of(nfd("чековна̄"))));
        }
    }

    @Test
    @DisplayName("у прочих частей речи выписанных форм не бывает")
    void otherPartsOfSpeechHaveNoForms() {
        assertThat(formsOf("за$C#предл$#.#за$RV#.#")).isEmpty();
    }

    @Nested
    class StemTone {

        @Test
        @DisplayName("тон основы переходит на форму, долгота — нет: в форме она меняется")
        void toneWithoutLength() {
            assertThat(SourceForms.stemTone(nfd("бо̏ле̄ст"), "болести")).contains(nfd("бо̏лести"));
            assertThat(SourceForms.stemTone(nfd("бѐзбедно̄ст"), "безбедности")).contains(nfd("бѐзбедности"));
        }

        @Test
        @DisplayName("беглое «а» за тоном не мешает: тон стоит в общем начале")
        void fleetingA() {
            assertThat(SourceForms.stemTone(nfd("ба̏лавац"), "балавца")).contains(nfd("ба̏лавца"));
        }

        @Test
        @DisplayName("на несверенной помете тон основы не выводится: форм родов викисловарь не даёт")
        void onlyCheckedGrammar() {
            assertThat(SourceForms.stemTone(nfd("бо̏ле̄ст"), new Form("gen.sg", "болести"))).isPresent();
            assertThat(SourceForms.stemTone(nfd("абеце̏дан"), new Form("adj", "абецедна"))).isEmpty();
        }

        @Test
        @DisplayName("буквы разошлись раньше тона — тона нет")
        void toneOutsideCommonStart() {
            assertThat(SourceForms.stemTone(nfd("човѐк"), "људи")).isEmpty();
            assertThat(SourceForms.stemTone("за", "за")).isEmpty();
        }
    }
}
