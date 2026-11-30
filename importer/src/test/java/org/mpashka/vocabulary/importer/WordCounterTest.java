package org.mpashka.vocabulary.importer;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WordCounterTest {

    @Test
    void lowercasesAndDropsAccentMarks() {
        WordCounter counter = count("Во̀да и во́да — Вода.");

        assertThat(counter.occurrences()).isEqualTo(4);
        assertThat(counter.uses().keySet()).containsExactly("вода", "и");
        assertThat(counter.uses().get("вода").occurrences()).isEqualTo(3);
    }

    @Test
    void keepsHyphenAndApostropheInsideWord() {
        WordCounter counter = count("Dresiran k'o kuče, crno-belo.");

        assertThat(counter.uses().keySet()).containsExactly("dresiran", "k'o", "kuče", "crno-belo");
    }

    @Test
    void capitalizedOnlyInsideSentenceLooksProperName() {
        WordCounter counter = count("Idem u Bremen. Bremen je grad.");

        assertThat(counter.uses().get("bremen").looksProperName()).isTrue();
        assertThat(counter.uses().get("grad").looksProperName()).isFalse();
    }

    @Test
    void wordSeenLowercaseIsNotProperName() {
        WordCounter counter = count("Vidim Grad i grad.");

        assertThat(counter.uses().get("grad").looksProperName()).isFalse();
    }

    @Test
    void capitalAfterLineBreakIsNotProperName() {
        WordCounter counter = count("Siromasi ovog kraja\nCekaju da sunce sine");

        assertThat(counter.uses().get("cekaju").looksProperName()).isFalse();
    }

    @Test
    void capitalAfterOpeningQuoteIsNotProperName() {
        WordCounter counter = count("Upita magarac: „Sarove, sto dahtis?“ Sarove.");

        assertThat(counter.uses().get("sarove").looksProperName()).isFalse();
    }

    @Test
    void addAllMergesCountsAndSpelling() {
        WordCounter first = count("Grad je lep.");
        WordCounter second = count("Vidim grad.");

        first.addAll(second);

        assertThat(first.occurrences()).isEqualTo(5);
        assertThat(first.uses().get("grad").occurrences()).isEqualTo(2);
        assertThat(first.uses().get("grad").looksProperName()).isFalse();
    }

    private static WordCounter count(String text) {
        WordCounter counter = new WordCounter();
        counter.add(text);
        return counter;
    }
}
