package org.mpashka.vocabulary.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Разметка — сокращённые подлинные страницы ru.wiktionary.org (выгрузка 2026-11-01). */
class RuWiktionaryParserTest {

    private static final String BITKA = """
            = {{-ru-}} =
            === Этимология ===
            Происходит от сущ. [[бита]] от гл. [[бить]], далее {{этимология:бить|да}}

            = {{-bg-}} =
            === Этимология ===
            От {{этимология:бить|bg}}

            = {{-sr-}} =
            === Морфологические и синтаксические свойства ===
            {{сущ sr f|слоги={{по-слогам|бит|ка}}|битк|}}

            === Этимология ===
            От {{этимология:бить|sr}}

            = {{-hr-}} =
            === Этимология ===
            Происходит от {{этимология:|}}
            {{multilang|4}}
            """;

    @Test
    @DisplayName("ссылка берётся только из южнославянских разделов, пустая заготовка пропускается")
    void readsSouthSlavicReferencesOnly() {
        assertThat(RuWiktionaryParser.references(BITKA))
                .containsExactly(new RuWiktionaryParser.Reference("sr", "бить"));
    }

    @Test
    @DisplayName("одна ссылка в двух разделах — две записи с языком раздела")
    void keepsSectionLanguage() {
        String text = """
                = {{-sr-}} =
                Происходит от {{этимология:акула|sr}}
                = {{-bs-}} =
                Происходит от {{этимология:акула|bs}}
                """;

        assertThat(RuWiktionaryParser.references(text)).containsExactly(
                new RuWiktionaryParser.Reference("sr", "акула"),
                new RuWiktionaryParser.Reference("bs", "акула"));
    }

    @Test
    @DisplayName("русское слово — имя шаблона без номера омонима; латинская праформа и морфемы — не слово")
    void russianWordIsTemplateName() {
        assertThat(new RuWiktionaryParser.Reference("sr", "лук-2").russianWord()).contains("лук");
        assertThat(new RuWiktionaryParser.Reference("sr", "auferre").russianWord()).isEmpty();
        assertThat(new RuWiktionaryParser.Reference("sr", "орган-изм").russianWord()).isEmpty();
    }

    @Test
    @DisplayName("праформы: цель ссылки, первая из перечня; помета внутри #switch не мешает")
    void readsProtoForms() {
        String voda = "{{праслав|[[*voda|*vodā]]}} {{lang|orv}} и {{lang|cu|вода}}, {{lang|sr|вода}}; "
                + "{{праиндоевр|[[*wodor]] ([[*wedor]], [[*uder]])}}, от корня {{lang||*wed-}}{{#if:{{{1|}}}|. }} {{Ф}}";

        assertThat(RuWiktionaryParser.etymology(voda)).isEqualTo(
                new RuWiktionaryParser.Etymology(Optional.of("*voda"), Optional.of("*wodor")));
    }

    @Test
    @DisplayName("праформа без ссылки, с переводом и именованным параметром; звёздочка добавляется")
    void readsBareForms() {
        assertThat(RuWiktionaryParser.etymology("{{праслав|*němьcь|[[чужестранец]]}}").protoSlavic())
                .contains("*němьcь");
        assertThat(RuWiktionaryParser.etymology("{{праиндоевр|no=1|*pre(s)-|[[давить]]}}").protoIndoEuropean())
                .contains("*pre(s)-");
        assertThat(RuWiktionaryParser.etymology("{{праиндоевр|kʷoynéh₂|[[плата]]}}").protoIndoEuropean())
                .contains("*kʷoynéh₂");
        assertThat(RuWiktionaryParser.etymology("{{праиндоевр|*[[ṷеġh-]]}}").protoIndoEuropean())
                .contains("*ṷeġh-");
    }

    @Test
    @DisplayName("якорь ссылки отрезается, кириллические двойники в латинской записи заменяются")
    void normalizesForms() {
        assertThat(RuWiktionaryParser.etymology("{{праслав|[[*jьgra#Праславянский|*jьgra]]}}").protoSlavic())
                .contains("*jьgra");
        assertThat(RuWiktionaryParser.etymology("{{праслав|*роltьnо}}").protoSlavic()).contains("*poltьno");
        assertThat(RuWiktionaryParser.etymology("{{праслав|*оvьса}}").protoSlavic()).contains("*ovьca");
    }

    @Test
    @DisplayName("форма без единой латинской буквы — не праформа")
    void rejectsNonLatinForms() {
        assertThat(RuWiktionaryParser.etymology("{{праслав|*буд.}}").protoSlavic()).isEmpty();
        assertThat(RuWiktionaryParser.etymology("{{праслав|*?}}").protoSlavic()).isEmpty();
    }

    @Test
    @DisplayName("пустая помета и её отсутствие — праформы нет")
    void emptyProtoForm() {
        assertThat(RuWiktionaryParser.etymology("{{праслав|}} др.-русск.")).isEqualTo(
                new RuWiktionaryParser.Etymology(Optional.empty(), Optional.empty()));
    }
}
