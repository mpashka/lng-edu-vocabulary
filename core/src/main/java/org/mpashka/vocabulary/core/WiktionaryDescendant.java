package org.mpashka.vocabulary.core;

import java.util.Optional;

/**
 * Потомок из раздела «Descendants» страницы викисловаря: так праславянская реконструкция и
 * древнерусская статья называют слова, которые из них вышли.
 *
 * @param language  код языка викисловаря: {@code ru}, {@code sh}, {@code orv}
 * @param term      слово, как его пишет викисловарь, — с ударением и в своей графике
 * @param qualifier помета викисловаря ({@code dialectal}, {@code archaic}); пусто, если пометы нет
 */
// @tag:wiktionary @tag:word-roots
public record WiktionaryDescendant(String language, String term, Optional<String> qualifier) {
}
