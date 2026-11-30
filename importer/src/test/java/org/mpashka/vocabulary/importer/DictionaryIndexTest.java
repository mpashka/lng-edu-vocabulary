package org.mpashka.vocabulary.importer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DictionaryIndexTest {

    private static final DictionaryIndex INDEX =
            DictionaryIndex.of(List.of("вода", "воде", "њива", "мле̑ко"));

    @Test
    void findsCyrillicSpellingAndItsLatin() {
        assertThat(INDEX.contains("вода")).isTrue();
        assertThat(INDEX.contains("voda")).isTrue();
        assertThat(INDEX.contains("njiva")).isTrue();
    }

    @Test
    void dropsAccentMarksOfSource() {
        assertThat(INDEX.contains("млеко")).isTrue();
        assertThat(INDEX.contains("mleko")).isTrue();
    }

    @Test
    void doesNotFindWordOutsideIndex() {
        assertThat(INDEX.contains("mlijeko")).isFalse();
        assertThat(INDEX.contains("шума")).isFalse();
    }

    @Test
    void commonPrefixLengthShowsHowMuchOfWordIsKnown() {
        assertThat(INDEX.commonPrefixLength("vodama")).isEqualTo(4);
        assertThat(INDEX.commonPrefixLength("voda")).isEqualTo(4);
        assertThat(INDEX.commonPrefixLength("tišina")).isZero();
    }
}
