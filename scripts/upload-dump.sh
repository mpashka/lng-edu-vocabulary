#!/usr/bin/env bash
# Перенос выгрузки словаря для телефона на сервер: .data/android-dump/ -> каталог, который
# nginx отдаёт как https://recnik.srpski.pasha-home.ru/android-dump/.
# Договор с телефоном — docs/specification/dump.md, перенос — docs/implementation/deploy.md.
set -euo pipefail

# @tag:deploy @tag:dump
repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
local_dir="$repo/.data/android-dump"
public_url="https://recnik.srpski.pasha-home.ru/android-dump"

shopt -s nullglob
data_files=("$local_dir"/*.sqlite.gz)
if [[ ${#data_files[@]} -eq 0 || ! -f "$local_dir/manifest.json" ]]; then
    echo "В $local_dir нет готовой выгрузки (сжатых файлов *.sqlite.gz и manifest.json)." >&2
    echo "Собери её и повтори:" >&2
    echo "  JAVA_HOME=/opt/java/jdk-25 ./gradlew :importer:dumpSqlite" >&2
    exit 1
fi

server="${VOCABULARY_SERVER:?Задайте VOCABULARY_SERVER — SSH-пользователя и адрес app-oracle из реестра home-infra}"
remote_dir="${VOCABULARY_DUMP_DIR:-/var/www/vocabulary-android-dump}"

# Описание не должно ссылаться на файл, которого нет: телефон получил бы 404 вместо обновления.
python3 - "$local_dir" <<'CHECK'
import json, pathlib, sys
directory = pathlib.Path(sys.argv[1])
manifest = json.loads((directory / "manifest.json").read_text())
named = [manifest["full"]["file"]] + [patch["file"] for patch in manifest.get("patches", [])]
missing = [name for name in named if not (directory / name).is_file()]
if missing:
    sys.exit(f"manifest.json ссылается на файлы, которых нет в {directory}: {', '.join(missing)}.\n"
             "Пересобери выгрузку: JAVA_HOME=/opt/java/jdk-25 ./gradlew :importer:dumpSqlite")
CHECK

echo "Сверка с $server:$remote_dir…"
if ! ssh "$server" "test -d '$remote_dir' -a -w '$remote_dir'"; then
    echo "На $server нет каталога $remote_dir или в него нельзя писать." >&2
    echo "Его заводит роль app_vocabulary home-infra:" >&2
    echo "  cd ~/Projects/home/home-infra/app-server && ansible-playbook playbooks/vocabulary.yml --tags android-dump" >&2
    exit 1
fi
remote_sums="$(ssh "$server" "cd '$remote_dir' && { sha256sum -- *.sqlite.gz manifest.json 2>/dev/null || true; }")"

changed=()
for path in "${data_files[@]}" "$local_dir/manifest.json"; do
    name="$(basename "$path")"
    sum="$(sha256sum "$path" | cut -d' ' -f1)"
    grep -qxF "$sum  $name" <<<"$remote_sums" || changed+=("$path")
done

# Файл кладётся рядом под временным именем и подменяется переименованием: телефон, который
# в этот момент докачивает файл с тем же именем, не получит половину старого и половину нового.
# manifest.json идёт последним — к его появлению все файлы, на которые он ссылается, уже на месте.
if [[ ${#changed[@]} -gt 0 ]]; then
    echo "Отправка: $(for path in "${changed[@]}"; do basename "$path"; done | paste -sd' ')"
    ssh "$server" "mkdir -p '$remote_dir/.incoming'"
    for path in "${changed[@]}"; do
        name="$(basename "$path")"
        scp -q "$path" "$server:$remote_dir/.incoming/$name"
        ssh "$server" "chmod 0644 '$remote_dir/.incoming/$name' && mv -f '$remote_dir/.incoming/$name' '$remote_dir/$name'"
    done
else
    echo "На сервере уже то же самое — отправлять нечего."
fi

# Устаревшие полные выгрузки и разницы, которых больше нет локально, — только после нового
# описания: прежнее ещё могло на них ссылаться.
keep=()
for path in "${data_files[@]}"; do keep+=("$(basename "$path")"); done
ssh "$server" bash -euo pipefail -s "$remote_dir" "${keep[@]}" <<'REMOTE'
cd "$1"
shift
rm -rf .incoming
for name in *.sqlite.gz; do
    [[ -e "$name" ]] || continue
    printf '%s\n' "$@" | grep -qxF "$name" || { rm -f -- "$name"; echo "  удалён устаревший $name"; }
done
REMOTE

echo "Проверка через $public_url/…"
published="$(curl -fsS "$public_url/manifest.json")" || {
    echo "manifest.json по $public_url/manifest.json не отдаётся." >&2
    echo "Есть ли на сервере каталог и location /android-dump/ — docs/implementation/deploy.md." >&2
    exit 1
}
read -r full_file full_sha full_size < <(python3 -c '
import json, sys
full = json.loads(sys.argv[1])["full"]
print(full["file"], full["sha256"], full["size"])' "$published")

local_sha="$(sha256sum "$local_dir/$full_file" | cut -d' ' -f1)"
if [[ "$full_sha" != "$local_sha" ]]; then
    echo "Сервер описывает $full_file с sha256 $full_sha, а локальный файл — $local_sha." >&2
    echo "Опубликован не тот manifest.json; повтори перенос." >&2
    exit 1
fi

served_size="$(curl -fsSI "$public_url/$full_file" | tr -d '\r' \
               | sed -n 's/^[Cc]ontent-[Ll]ength: *//p')"
if [[ "$served_size" != "$full_size" ]]; then
    echo "$public_url/$full_file отдаётся размером «${served_size:-нет ответа}», а в описании $full_size." >&2
    exit 1
fi
echo "Готово: телефон видит $full_file ($full_size байт), sha256 совпадает с локальным."
