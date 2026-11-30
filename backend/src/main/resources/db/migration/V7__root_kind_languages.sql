-- Виды связи под языки, которые викисловарь нашим словам называет чаще всего: без них
-- половина полезного (2 839 слов) уехала бы одним видом OTHER.
-- Замер по языкам: docs/implementation/word-roots-sources.md, «Язык-источник».
-- @tag:word-roots

alter type root_kind add value 'PROTO_BALTO_SLAVIC';
alter type root_kind add value 'OLD_CHURCH_SLAVONIC';
alter type root_kind add value 'SLAVIC';
alter type root_kind add value 'GREEK';
alter type root_kind add value 'GERMAN';
alter type root_kind add value 'TURKISH';
alter type root_kind add value 'ARABIC';
alter type root_kind add value 'PERSIAN';
alter type root_kind add value 'HUNGARIAN';

comment on column word_root.kind is
    'Чем слову родня: PROTO_SLAVIC, PROTO_INDO_EUROPEAN, PROTO_BALTO_SLAVIC, RUSSIAN, '
        'OLD_CHURCH_SLAVONIC, SERBIAN, SLAVIC (прочие славянские), LATIN, GREEK, ROMANCE, '
        'GERMAN, ENGLISH, TURKISH, ARABIC, PERSIAN, HUNGARIAN; остальные языки-источники — '
        'OTHER, сам язык в note';

comment on column word_root.note is
    'Пояснение связи для человека: язык и вид связи («османско-турецкий, заимствовано»), '
        'у цепочки заимствования — её порядок, у арабописьменного источника — исходное письмо';
