-- Помета «тур» исходного словаря называет язык-источник, но не само турецкое слово:
-- такая связь хранится без value. Пустая строка вместо него выдавала бы отсутствие за значение.
-- Замер: docs/implementation/word-roots-sources.md, «Исходная база: одна помета, 398 статей».
-- @tag:word-roots

alter table word_root alter column value drop not null;

alter table word_root drop constraint word_root_word_id_kind_value_key;
alter table word_root add constraint word_root_word_id_kind_value_key
    unique nulls not distinct (word_id, kind, value);

comment on column word_root.value is
    'Сам корень либо слово языка-источника: ''*voda'', ''kahve'', ''вода''; пусто, когда источник '
        'называет только язык (помета «тур» исходного словаря)';
