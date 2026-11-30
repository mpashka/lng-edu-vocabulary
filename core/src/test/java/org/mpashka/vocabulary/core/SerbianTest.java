package org.mpashka.vocabulary.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class SerbianTest {

    /**
     * Соответствие знаков ударения сербской норме. Слова взяты из исходной базы,
     * норма — из сербской акцентологии.
     */
    @ParameterizedTest(name = "{0} — {2}")
    @CsvSource({
            "vo‛da,   vòda,  краткое восходящее",
            "ru’ka,   rúka,  долгое восходящее",
            "bra“t,   brȁt,  краткое нисходящее",
            "ma^jka,  mȃjka, долгое нисходящее",
            "ju‛na_k, jùnāk, краткое восходящее и заударная долгота",
            "пче“ла’р, пче̏ла̄р, ’ на последнем слоге многосложного слова — долгота",
            "diploma’t, diplomāt, то же в латинице",
            "фрка’м, фрка̄м, слогообразующее р — слог",
            "диплома’т, диплома̄т, тон потерян исходником — остаётся одна долгота",
            "ру’ка, ру́ка, ’ не на последнем слоге — долгое восходящее",
            "кло’вн, кло́вн, ’ в односложном слове — долгое восходящее",
            "вр’ба, вр́ба, ’ над слогообразующим р — первый слог из двух",
            "дина’момаши’на, дина́момаши́на, ’ в составном слове не на последнем слоге не трогается",
            "чо‛пати чопље’м, чо̀пати чопље̄м, слоги считаются в каждом слове отдельно",
    })
    @DisplayName("знаки ударения переходят в комбинируемые знаки Unicode")
    void rendersAccents(String source, String expected, String description) {
        assertThat(Serbian.renderAccents(source))
                .as(description)
                .isEqualTo(java.text.Normalizer.normalize(expected, java.text.Normalizer.Form.NFD));
    }

    @Test
    @DisplayName("кириллица переходит в латиницу, диграфы разворачиваются")
    void transliterates() {
        assertThat(Serbian.toLatin("вода")).isEqualTo("voda");
        assertThat(Serbian.toLatin("љубав")).isEqualTo("ljubav");
        assertThat(Serbian.toLatin("њива")).isEqualTo("njiva");
        assertThat(Serbian.toLatin("џеп")).isEqualTo("džep");
        assertThat(Serbian.toLatin("ђак")).isEqualTo("đak");
        assertThat(Serbian.toLatin("Београд")).isEqualTo("Beograd");
    }

    @Test
    @DisplayName("знаки ударения проходят транслитерацию насквозь")
    void keepsAccentsWhileTransliterating() {
        assertThat(Serbian.toLatin("во‛да")).isEqualTo("vo‛da");
    }

    @Test
    @DisplayName("тильда заменяет основу — часть до ||")
    void expandsTildeToStem() {
        assertThat(Serbian.expandTilde("~а", "во‛д||а")).isEqualTo("во‛да");
        assertThat(Serbian.expandTilde("слатка ~а", "во‛д||а")).isEqualTo("слатка во‛да");
    }

    @Test
    @DisplayName("без || тильда заменяет слово целиком")
    void expandsTildeToWholeWordWithoutStemMarker() {
        assertThat(Serbian.expandTilde("~ се", "ра’дити")).isEqualTo("ра’дити се");
    }

    @Test
    @DisplayName("знаки ударения снимаются")
    void stripsAccents() {
        assertThat(Serbian.stripAccents("ju‛na_k")).isEqualTo("junak");
    }

    @ParameterizedTest(name = "{0} + {1} → {2}")
    @CsvSource({
            "воду,   vȍdu,    во̏ду",
            "кућа,   kúća,    ку́ћа",
            "љубав,  ljȕbav,  љу̏бав",
            "џеп,    džȅp,    џе̏п",
            "радећи, rádēći,  ра́де̄ћи",
            "прст,   pȑst,    пр̏ст",
            "Африка, Áfrika,  А́фрика",
    })
    @DisplayName("ударение с латинской записи ложится на кириллические буквы, ć ударением не считается")
    void placesLatinAccentsOnCyrillic(String cyrillic, String latin, String expected) {
        assertThat(Serbian.withLatinAccents(cyrillic, latin))
                .contains(java.text.Normalizer.normalize(expected, java.text.Normalizer.Form.NFD));
    }

    @Test
    @DisplayName("буквы не совпали — ударение не переносится")
    void refusesOtherLetters() {
        assertThat(Serbian.withLatinAccents("вода", "vȍdu")).isEmpty();
        assertThat(Serbian.withLatinAccents("вод", "vȍdu")).isEmpty();
    }
}
