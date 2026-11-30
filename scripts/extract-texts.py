#!/usr/bin/env python3
# Подготовка живого сербского текста к прогону покрытия словаря.
# @tag:text-coverage
#
# Читает список источников scripts/text-coverage-sources.tsv, достаёт из каждого
# простой текст и оставляет в нём только сербскую половину.
#
# Запуск: python3 scripts/extract-texts.py [--root ~/Documents/Srpski]
#                                          [--out .data/text-coverage/texts]
#                                          [--sources scripts/text-coverage-sources.tsv]
#
# Исходные файлы открываются только на чтение. Измеряет покрытие
# ./gradlew :importer:runTextCoverage — docs/testing/text-coverage.md.

import argparse
import re
import subprocess
import sys
import zipfile
from pathlib import Path
from xml.etree import ElementTree

OFFICE_NS = '{urn:oasis:names:tc:opendocument:xmlns:office:1.0}'
TEXT_NS = '{urn:oasis:names:tc:opendocument:xmlns:text:1.0}'

SERBIAN_CYRILLIC_ONLY = set('јљњћђџЈЉЊЋЂЏ')
RUSSIAN_ONLY = set('ыэщъёйьЫЭЩЪЁЙЬ')

WORD = re.compile(r"[^\W\d_]+(?:[-’'][^\W\d_]+)*")
CYRILLIC = re.compile(r'[Ѐ-ӿ]')
ACCENT_MARKS = re.compile(r'[`´̀-ͯ]')
PARENTHESES = re.compile(r'\([^()]*\)')
YAML_SERBIAN = re.compile(r'^\s*-?\s*sr:\s*"(.*)"\s*$')

PDFTOTEXT_TIMEOUT_SECONDS = 120


def read_odt(path):
    with zipfile.ZipFile(path) as archive:
        root = ElementTree.fromstring(archive.read('content.xml'))
    body = root.find(OFFICE_NS + 'body')
    return [''.join(element.itertext())
            for element in body.iter()
            if element.tag in (TEXT_NS + 'p', TEXT_NS + 'h')]


def read_pdf(path):
    try:
        done = subprocess.run(['pdftotext', '-enc', 'UTF-8', str(path), '-'],
                              capture_output=True, check=True,
                              timeout=PDFTOTEXT_TIMEOUT_SECONDS)
    except FileNotFoundError:
        sys.exit('Нет программы pdftotext. Поставьте пакет poppler-utils.')
    except subprocess.TimeoutExpired:
        sys.exit(f'{path}: pdftotext не ответил за {PDFTOTEXT_TIMEOUT_SECONDS} с.')
    except subprocess.CalledProcessError as error:
        sys.exit(f'{path}: pdftotext вышел с кодом {error.returncode}: '
                 f'{error.stderr.decode("utf-8", errors="replace").strip()}')
    return done.stdout.decode('utf-8', errors='replace').split('\n')


def read_yaml_serbian(path):
    lines = path.read_text(encoding='utf-8').splitlines()
    return [match.group(1) for match in map(YAML_SERBIAN.match, lines) if match]


def script_of(paragraph):
    """
    Письмо абзаца: 'lat', 'cyr-srb', 'cyr-rus', 'cyr' или None, когда слов нет.

    Сербская кириллица отличается от русской буквами, которых нет во втором языке.
    В коротком абзаце ни одной такой буквы может не быть — тогда ответ 'cyr',
    и чей это язык, решает столбец письма в манифесте.
    """
    words = WORD.findall(paragraph)
    if not words:
        return None
    cyrillic = sum(1 for word in words if CYRILLIC.search(word))
    if cyrillic * 2 < len(words):
        return 'lat'
    if any(letter in RUSSIAN_ONLY for letter in paragraph):
        return 'cyr-rus'
    if any(letter in SERBIAN_CYRILLIC_ONLY for letter in paragraph):
        return 'cyr-srb'
    return 'cyr'


def keep(paragraph, serbian_script):
    """
    Абзацем, а не словом: в параллельной книге стороны разведены по абзацам, и
    отбор по слову увёз бы латинские имена из русского абзаца в сербский текст.
    """
    script = script_of(paragraph)
    if script is None:
        return False
    if serbian_script == 'lat':
        return script == 'lat'
    return script in ('cyr', 'cyr-srb')


def clean(paragraph, steps):
    if 'parens' in steps:
        # Подстрочник Франка бывает вложенным: «(…; лепо – красиво)».
        previous = None
        while previous != paragraph:
            previous = paragraph
            paragraph = PARENTHESES.sub(' ', paragraph)
    if 'accents' in steps:
        paragraph = ACCENT_MARKS.sub('', paragraph)
    return paragraph


def sources(path):
    for number, line in enumerate(path.read_text(encoding='utf-8').splitlines(), 1):
        if not line.strip() or line.startswith('#'):
            continue
        fields = line.split('\t')
        if len(fields) < 5:
            sys.exit(f'{path}:{number}: столбцов меньше пяти (нужны id, путь, письмо, '
                     f'чистка, жанр, разделитель — табуляция): {line}')
        yield fields[0], fields[1], fields[2], fields[3], fields[4]


def extract(file, steps):
    if 'yaml-sr' in steps:
        return read_yaml_serbian(file)
    suffix = file.suffix.lower()
    if suffix == '.odt':
        return read_odt(file)
    if suffix == '.pdf':
        return read_pdf(file)
    sys.exit(f'{file}: не умею читать {suffix}; умею .odt, .pdf и yaml с полями sr:.')


def main():
    parser = argparse.ArgumentParser(description='Готовит сербские тексты к прогону покрытия')
    parser.add_argument('--root', default='~/Documents/Srpski', help='корень текстов человека')
    parser.add_argument('--out', default='.data/text-coverage/texts',
                        help='куда писать подготовленные .txt')
    parser.add_argument('--sources', default='scripts/text-coverage-sources.tsv',
                        help='список источников')
    options = parser.parse_args()

    root = Path(options.root).expanduser()
    out = Path(options.out).expanduser()
    out.mkdir(parents=True, exist_ok=True)

    total_words = 0
    missing = []
    for name, relative, serbian_script, cleaning, genre in sources(Path(options.sources)):
        file = Path(relative).expanduser() if relative.startswith('~') else root / relative
        if not file.exists():
            missing.append(str(file))
            continue
        steps = set(cleaning.split(',')) - {'-'}
        kept = [clean(paragraph, steps) for paragraph in extract(file, steps)
                if keep(paragraph, serbian_script)]
        words = sum(len(WORD.findall(paragraph)) for paragraph in kept)
        total_words += words
        (out / f'{name}.txt').write_text('\n'.join(kept) + '\n', encoding='utf-8')
        print(f'  {name:30} {genre:7} {serbian_script:4} {words:7} слов')

    print(f'\nВсего {total_words} сербских слов в {out}')
    if missing:
        sys.exit('Не нашлись файлы (путь считается от --root):\n  ' + '\n  '.join(missing))


if __name__ == '__main__':
    main()
