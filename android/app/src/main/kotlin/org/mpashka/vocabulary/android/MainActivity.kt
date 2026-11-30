package org.mpashka.vocabulary.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.mpashka.vocabulary.dictionary.FoundWord
import org.mpashka.vocabulary.dictionary.WordCard
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import java.util.Locale

/**
 * Минимальный интерфейс для проверки руками: первый запуск, поиск, карточка. Оформление —
 * следующая веха.
 *
 * @tag:android
 */
class MainActivity : ComponentActivity() {
    private val model: DictionaryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    val screen by model.screen.collectAsStateWithLifecycle()
                    Column(Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
                        when (val current = screen) {
                            Screen.Loading -> Text("Открываю словарь…")
                            is Screen.NoDictionary -> NoDictionary(current, model::download)
                            is Screen.CannotDownload -> CannotDownload(current)
                            is Screen.Downloading -> Downloading(current)
                            is Screen.Search -> if (current.card == null) {
                                Search(current, model::search, model::open)
                            } else {
                                BackHandler(onBack = model::closeCard)
                                Cards(current.card)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoDictionary(screen: Screen.NoDictionary, onDownload: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Словаря на телефоне ещё нет. Он скачивается один раз, дальше работает без сети.")
        screen.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (screen.downloadSize == null) {
            Text("Узнаю размер…")
        } else {
            Button(onClick = onDownload) { Text("Скачать ${megabytes(screen.downloadSize)}") }
        }
    }
}

/** Скачивать нечего: кнопки «Скачать 0,0 МБ» тут быть не должно — только причина и что делать. */
@Composable
private fun CannotDownload(screen: Screen.CannotDownload) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Словаря на телефоне ещё нет, и скачать его пока нельзя.")
        Text(screen.plan.reason, color = MaterialTheme.colorScheme.error)
        if (screen.plan is UpdatePlan.AppOutdated) {
            Text("Новая версия приложения — на $SITE")
        }
    }
}

@Composable
private fun Downloading(screen: Screen.Downloading) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Скачиваю словарь: ${megabytes(screen.downloaded)} из ${megabytes(screen.total)}")
        if (screen.total > 0) {
            LinearProgressIndicator(progress = { screen.downloaded.toFloat() / screen.total }, Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Search(screen: Screen.Search, onQuery: (String) -> Unit, onOpen: (Long) -> Unit) {
    OutlinedTextField(screen.query, onQuery, Modifier.fillMaxWidth(), label = { Text("Слово, форма или перевод") })
    UpdateLine(screen.update)
    LazyColumn {
        items(screen.found, key = FoundWord::id) { word ->
            Column(Modifier.fillMaxWidth().clickable { onOpen(word.id) }.padding(vertical = 8.dp)) {
                Text(word.headword, style = MaterialTheme.typography.titleMedium)
                word.matchedForm?.let { Text("${it.value()} — ${it.grammar()}", style = MaterialTheme.typography.bodySmall) }
                Text(word.translations.joinToString(", "))
            }
            HorizontalDivider()
        }
    }
}

/**
 * Строка состояния обновления над списком: пока обновление идёт или кончилось отказом —
 * одна строка мелким шрифтом, на норме — ничего.
 */
@Composable
private fun UpdateLine(update: UpdateState) {
    val text = when (update) {
        UpdateState.Idle, UpdateState.Done -> return
        is UpdateState.Running -> if (update.total > 0) {
            "Обновляю словарь: ${megabytes(update.downloaded)} из ${megabytes(update.total)}"
        } else {
            "Обновляю словарь…"
        }
        UpdateState.HoldsDictionary -> "Словарь обновляется — поиск вернётся, когда обновление закончится"
        is UpdateState.Failed -> update.message
    }
    val color = if (update is UpdateState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    Text(text, Modifier.padding(vertical = 4.dp), color = color, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Cards(cards: List<WordCard>) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) {
            item {
                Text("${card.headword}  ${card.headwordLatin}  ${card.grammar.joinToString(" ")}",
                    style = MaterialTheme.typography.headlineSmall)
            }
            items(card.senses) { sense ->
                Column {
                    Text("${sense.number ?: "•"} ${sense.translations.joinToString(", ")}")
                    sense.examples.forEach { Text("${it.serbian} — ${it.russian}", style = MaterialTheme.typography.bodySmall) }
                }
            }
            items(card.idioms) { Text("◊ ${it.serbian} — ${it.russian}", style = MaterialTheme.typography.bodySmall) }
            items(card.forms) { Text("${it.grammar ?: ""}  ${it.form}", style = MaterialTheme.typography.bodySmall) }
            items(card.roots) { Text("${it.kind}: ${it.value}", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun megabytes(bytes: Long) = String.format(Locale.ROOT, "%.1f МБ", bytes / 1_000_000.0)

// Раздачи APK ещё нет (docs/plan.md, «Ключ подписи release-APK в vault, APK на сайте»),
// поэтому адрес — текстом, а не ссылкой: открывать пока нечего.
private const val SITE = "recnik.srpski.pasha-home.ru"
