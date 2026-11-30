package org.mpashka.vocabulary.core;

import java.util.Optional;

/**
 * Словоформа с грамматической пометой.
 *
 * <p>Помета — внутреннее обозначение указателя, а не помета словаря:
 * {@code nom.sg}, {@code gen.sg}, {@code loc.pl} у существительных,
 * {@code praes.1sg} у глаголов, {@code adj} у форм прилагательного, род которых
 * из статьи не выводится.
 *
 * @param grammar  помета формы
 * @param value    сама форма без знаков ударения — по ней ищут
 * @param accented та же форма с комбинируемыми знаками ударения; пусто, когда ударение
 *                 неизвестно: правила его не выводят, а словарь выписывает его не у
 *                 каждой формы ([docs/implementation/word-forms.md])
 * @param printedLengths форма с заударной долготой, которую словарь напечатал без тона
 *                       ({@code -ра_м} → {@code истера̄м}); пусто, если тон напечатан или
 *                       долготы нет
 */
// @tag:word-forms
public record Form(String grammar, String value, Optional<String> accented, Optional<String> printedLengths) {

    public Form(String grammar, String value, Optional<String> accented) {
        this(grammar, value, accented, Optional.empty());
    }

    /** Форма, у которой известны только буквы: такими их дают правила. */
    public Form(String grammar, String value) {
        this(grammar, value, Optional.empty());
    }
}
