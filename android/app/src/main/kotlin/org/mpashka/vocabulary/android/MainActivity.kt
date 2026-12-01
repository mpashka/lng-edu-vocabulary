package org.mpashka.vocabulary.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.mpashka.vocabulary.dictionary.AccentNote
import org.mpashka.vocabulary.dictionary.Example
import org.mpashka.vocabulary.dictionary.FormLabels
import org.mpashka.vocabulary.dictionary.FoundWord
import org.mpashka.vocabulary.dictionary.Sense
import org.mpashka.vocabulary.dictionary.WordCard
import org.mpashka.vocabulary.dictionary.WordForm
import org.mpashka.vocabulary.dictionary.accentNote
import org.mpashka.vocabulary.dictionary.formLabel
import org.mpashka.vocabulary.dictionary.foundByForm
import org.mpashka.vocabulary.dictionary.partOfSpeechName
import org.mpashka.vocabulary.dictionary.reviewWarning
import org.mpashka.vocabulary.dictionary.rootName
import org.mpashka.vocabulary.dictionary.statusNote
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import java.text.Normalizer
import java.util.Locale

/**
 * Поиск и карточка слова на телефоне. Правила показа — docs/specification/ui.md, оформления
 * (своя тема, значки) пока нет.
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
                    val labels by model.formLabels.collectAsStateWithLifecycle()
                    Column(Modifier.padding(padding).padding(16.dp).fillMaxSize()) {
                        when (val current = screen) {
                            Screen.Loading -> Text("Открываю словарь…")
                            is Screen.NoDictionary -> NoDictionary(current, model::download, model::retry)
                            is Screen.CannotDownload -> CannotDownload(current)
                            is Screen.Downloading -> Downloading(current)
                            is Screen.Search -> if (current.card == null) {
                                Search(current, model::search, model::open)
                            } else {
                                BackHandler(onBack = model::closeCard)
                                Cards(current.card, labels, model::chooseFormLabels)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoDictionary(screen: Screen.NoDictionary, onDownload: () -> Unit, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Словаря на телефоне ещё нет. Он скачивается один раз, дальше работает без сети.")
        screen.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        when (val offer = screen.offer()) {
            DownloadOffer.WaitingSize -> Text("Узнаю размер…")
            is DownloadOffer.Download -> Button(onClick = onDownload) { Text("Скачать ${megabytes(offer.size)}") }
            DownloadOffer.TryAgain -> Button(onClick = onRetry) { Text("Попробовать снова") }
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

/** Полоса — только когда есть что мерить: у работы, которая ещё ждёт сети, хода нет. */
@Composable
private fun Downloading(screen: Screen.Downloading) {
    val running = screen.update as? UpdateState.Running
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            when {
                running == null -> "Скачивание начнётся, как только появится сеть"
                running.total > 0 -> "Скачиваю словарь: ${megabytes(running.downloaded)} из ${megabytes(running.total)}"
                else -> "Скачиваю словарь…"
            },
        )
        if (running != null) {
            if (running.total > 0) {
                LinearProgressIndicator(progress = { running.downloaded.toFloat() / running.total },
                    Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Search(screen: Screen.Search, onQuery: (String) -> Unit, onOpen: (Long) -> Unit) {
    val field = remember { FocusRequester() }
    // Словарь открывают, чтобы набрать слово, поэтому клавиатура поднимается сама. С возвратом
    // из карточки запрос уже набран — там поле в фокус не просится и список не закрывается.
    LaunchedEffect(Unit) {
        if (screen.query.isEmpty()) {
            field.requestFocus()
        }
    }
    OutlinedTextField(screen.query, onQuery, Modifier.fillMaxWidth().focusRequester(field),
        label = { Text("Слово, форма или перевод") })
    UpdateLine(screen.update)
    LazyColumn {
        items(screen.found, key = FoundWord::id) { word ->
            Column(Modifier.fillMaxWidth().clickable { onOpen(word.id) }.padding(vertical = 8.dp)) {
                Text(accented(word.headword), style = MaterialTheme.typography.titleMedium)
                Text(word.translations.joinToString(", "))
                word.matchedForm?.let {
                    Text(foundByForm(it), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline)
                }
            }
            HorizontalDivider()
        }
    }
}

/**
 * Строка состояния над списком: пока обновление идёт, кончилось отказом или поиск не прошёл —
 * одна строка мелким шрифтом, на норме — ничего.
 */
@Composable
private fun UpdateLine(update: UpdateState) {
    val refusal = update is UpdateState.Failed || update is UpdateState.SearchFailed
    val text = when (update) {
        // Очередь скачивания первой базы видна на своём экране, а поиску сказать о ней нечего.
        UpdateState.Idle, UpdateState.Done, UpdateState.Queued -> return
        is UpdateState.Running -> if (update.total > 0) {
            "Обновляю словарь: ${megabytes(update.downloaded)} из ${megabytes(update.total)}"
        } else {
            "Обновляю словарь…"
        }
        UpdateState.HoldsDictionary -> "Словарь обновляется — поиск вернётся, когда обновление закончится"
        is UpdateState.Failed -> update.message
        is UpdateState.SearchFailed -> update.message
    }
    val color = if (refusal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    Text(text, Modifier.padding(vertical = 4.dp), color = color, style = MaterialTheme.typography.bodySmall)
}

/** Под одним написанием бывает несколько самостоятельных слов — показываются все. */
@Composable
private fun Cards(card: OpenCard, labels: FormLabels, onChooseLabels: (FormLabels) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        card.words.forEachIndexed { index, word ->
            item { WordHead(word, if (card.words.size > 1) HOMONYM_NUMBER.getOrNull(index) else null) }
            reviewWarning(word)?.let { warning ->
                item { Text(warning, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall) }
            }
            if (word.senses.isEmpty()) {
                item { Text("У этой статьи пока нет разобранных значений.") }
            }
            itemsIndexed(word.senses) { number, sense -> SenseBody(sense, number, word.senses.size > 1) }
            if (word.forms.isNotEmpty()) {
                item { FormsHead(labels, onChooseLabels) }
                items(word.forms) { FormLine(it, labels) }
            }
            if (word.idioms.isNotEmpty()) {
                item { SectionTitle("Устойчивые обороты") }
                items(word.idioms) { Phrase(it) }
            }
            if (word.roots.isNotEmpty()) {
                item { SectionTitle("Связь с корнями") }
                items(word.roots) { root ->
                    Text("${rootName(root.kind)}: ${root.value}${root.note?.let { " — $it" }.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun WordHead(word: WordCard, homonymNumber: String?) {
    val marks = word.grammar + listOfNotNull(
        partOfSpeechName(word.partOfSpeech).ifEmpty { null }, statusNote(word.status))
    Column {
        homonymNumber?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text("${accented(word.headword)}  ${accented(word.headwordLatin)}",
            style = MaterialTheme.typography.headlineSmall)
        if (marks.isNotEmpty()) {
            Text(marks.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Номер значения показывается, только когда значений больше одного. */
@Composable
private fun SenseBody(sense: Sense, index: Int, numbered: Boolean) {
    Column {
        val prefix = if (numbered) "${sense.number ?: index + 1}. " else ""
        Text(prefix + sense.translations.joinToString(", ").ifEmpty { "—" })
        sense.examples.forEach { Phrase(it) }
    }
}

@Composable
private fun Phrase(example: Example) {
    Text("${accented(example.serbian)} — ${example.russian}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall)
}

/** Подпись падежей выбирается там, где падежи и подписаны, а не в отдельных настройках. */
@Composable
private fun FormsHead(labels: FormLabels, onChoose: (FormLabels) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle("Словоформы")
        TextButton(onClick = { open = true }) { Text("падежи: ${labels.title}") }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            FormLabels.entries.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(choice.title) },
                    onClick = {
                        onChoose(choice)
                        open = false
                    },
                )
            }
        }
    }
}

/**
 * Форма с пометой и, если ударение не из словаря, с его источником. У формы, полученной
 * правилом, ударения нет вовсе — сказано об этом пометкой «по правилу», а не пустым местом.
 */
@Composable
private fun FormLine(form: WordForm, labels: FormLabels) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(formLabel(form.grammar, labels), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline)
        Text(accented(form.form), style = MaterialTheme.typography.bodyMedium)
        accentNote(form)?.let { AccentSource(it) }
        if (form.rule != null) {
            Text("по правилу", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Источник ударения — ссылкой на саму статью: это условие лицензии викисловаря и HJP. */
@Composable
private fun AccentSource(note: AccentNote) {
    val context = LocalContext.current
    val url = note.url
    if (url == null) {
        Text(note.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    } else {
        Text(note.name, Modifier.clickable { openArticle(context, url) },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline)
    }
}

private fun openArticle(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "Открыть статью нечем: браузера на устройстве нет", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Ударения в словаре стоят комбинируемыми знаками. Нормальная форма NFC собирает их с буквой,
 * с которой они стоят: у латинской записи для этого есть готовые символы, и с ними отрисовка
 * надёжнее.
 */
private fun accented(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)

private fun megabytes(bytes: Long) = String.format(Locale.ROOT, "%.1f МБ", bytes / 1_000_000.0)

private val HOMONYM_NUMBER = listOf("I", "II", "III", "IV", "V", "VI")

// Раздачи APK ещё нет (docs/plan.md, «Ключ подписи release-APK в vault, APK на сайте»),
// поэтому адрес — текстом, а не ссылкой: открывать пока нечего.
private const val SITE = "recnik.srpski.pasha-home.ru"
