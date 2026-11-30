package org.mpashka.vocabulary.core;

import java.util.List;
import java.util.Optional;

/**
 * Одно слово из сербохорватского раздела статьи викисловаря: статья может нести несколько
 * таких — по части речи и по происхождению ({@code bez} — предлог и существительное).
 *
 * @param title        заголовок статьи — латиница без ударения; по нему строится ссылка
 * @param partOfSpeech часть речи по заголовку раздела; {@code UNKNOWN} — раздел есть, но
 *                     нашей части речи у него нет (приставка, оборот)
 * @param headword     заглавное слово с ударением, латиницей; пусто, если ударения нет
 * @param forms        формы из таблицы склонения или спряжения: латиница, ударение — где
 *                     его дал викисловарь
 * @param etymons      предки, источники заимствования и родственные слова других языков
 */
// @tag:wiktionary
public record WiktionaryEntry(String title, PartOfSpeech partOfSpeech, Optional<String> headword,
                              List<Form> forms, List<Etymon> etymons) {

    /**
     * Предок слова из шаблона {@code {{inh|sh|sla-pro|*voda}}} или родственное слово из
     * {@code {{cog|ru|вода́}}}.
     *
     * @param relation {@code inh} — унаследовано, {@code der} — произведено, {@code bor} —
     *                 заимствовано, {@code cal} — калька, {@code cog} — родственное слово,
     *                 не предок
     * @param language код языка викисловаря: {@code sla-pro}, {@code ine-pro}, {@code ota}
     * @param term     слово, как написано в источнике — у арабописьменных языков арабицей
     * @param transliteration читаемая запись слова, если шаблон её дал ({@code tr=kahve})
     */
    public record Etymon(String relation, String language, String term,
                         Optional<String> transliteration) {
    }
}
