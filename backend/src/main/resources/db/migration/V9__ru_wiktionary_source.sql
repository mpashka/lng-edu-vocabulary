-- Русский викисловарь (ru.wiktionary.org) — источник связи с русским словом и праформами.
-- Отдельное значение, а не WIKTIONARY: у него своя выгрузка и своя уборка прошлого прогона,
-- а строки WIKTIONARY снимает и пишет заново :importer:wiktionaryRoots.
-- Замысел и числа: docs/implementation/word-roots-sources.md, «Русская сторона».
-- @tag:word-roots @tag:wiktionary

alter type data_source add value 'RU_WIKTIONARY';
