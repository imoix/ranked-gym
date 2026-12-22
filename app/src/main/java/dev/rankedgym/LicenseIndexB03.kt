package dev.rankedgym

import android.content.res.AssetManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class LicenseNoticeB03(val display: String, val path: String, val sha256: String)

@Serializable
internal data class LicenseEntryB03(
    val kind: String,
    val id: String,
    val file: String,
    val bytes: Long,
    val sha256: String,
    val status: String,
    val source: String = "",
    val terms: List<String> = emptyList(),
    val parent: String = "",
    val notices: List<LicenseNoticeB03> = emptyList(),
    val candidates: List<String> = emptyList(),
    val details: String = "",
) {
    val key get() = "$kind|$id|$file"
}

@Serializable
internal data class LicenseIndexB03(
    val format: Int,
    val runtimeSource: String,
    val sampleName: String,
    val sampleSha256: String,
    val sampleNotices: List<String> = emptyList(),
    val entries: List<LicenseEntryB03>,
)

private const val INDEX_B03 = "licenses/index.json"
private val NOTICE_B03 = Regex("licenses/notices/[a-f0-9]{64}\\.txt")
private val ORIGINAL_NOTICES_B03 = setOf(
    "credits/ATTRIBUTION.md", "credits/CC-BY-SA-4.0.txt", "credits/inter-OFL.txt", "credits/manrope-OFL.txt",
    "rig/ATTRIBUTION.md", "label21/tessdata/LICENSE",
)

internal fun licenseNoticePathB03(path: String): Boolean = NOTICE_B03.matches(path) || path in ORIGINAL_NOTICES_B03

private fun AssetManager.readTextB03(path: String, maxBytes: Int): String {
    require(path == INDEX_B03 || licenseNoticePathB03(path))
    return open(path).use {
        val bytes = it.readNBytes(maxBytes + 1)
        require(bytes.size <= maxBytes)
        bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    }
}

private fun AssetManager.readIndexB03(): LicenseIndexB03 =
    Json.decodeFromString<LicenseIndexB03>(readTextB03(INDEX_B03, 1024 * 1024)).also { result ->
        require(result.format == 1 && result.entries.isNotEmpty())
        require(result.entries.map { it.key }.distinct().size == result.entries.size)
        require(result.entries.all { row -> row.notices.all { licenseNoticePathB03(it.path) } })
    }

private fun licenseStatusB03(status: String, en: Boolean) = when (status) {
    "ARCHIVE_TEXT" -> if (en) "Text found in the dependency archive" else "Текст из архива зависимости"
    "UPSTREAM_TEXT" -> if (en) "Version-specific upstream notice included" else "Вложен текст лицензии конкретной версии"
    "UPSTREAM_PARTIAL" -> if (en) "Upstream notices included; full binary attribution unverified" else "Вложены исходные уведомления; полная атрибуция бинарника не подтверждена"
    "POM_ONLY" -> if (en) "Declared by publisher in POM; matching notice not verified" else "Заявлено в POM; текст уведомления не подтверждён"
    "SOURCE_NOTICE" -> if (en) "Notice included with the source asset" else "Уведомление вложено с ресурсом"
    "SOURCE_REFERENCE" -> if (en) "Official source declaration" else "Условия указаны первичным источником"
    "NATIVE_EXACT_SAMPLE" -> if (en) "Binary matches a resolved package byte for byte" else "Бинарник совпадает с файлом пакета побайтно"
    "NATIVE_NAME_ONLY" -> if (en) "Name and ABI match only; binary attribution needs verification" else "Совпали только имя и ABI; происхождение нужно сверить"
    "PROJECT_UNVERIFIED" -> if (en) "Project resource; rights not independently confirmed" else "Ресурс проекта; права не подтверждены отдельно"
    else -> if (en) "License evidence unresolved" else "Сведения о лицензии не подтверждены"
}

@Composable
internal fun LicenseIndexPageB03(en: Boolean, close: () -> Unit) {
    val assets = LocalContext.current.assets
    var index by remember { mutableStateOf<LicenseIndexB03?>(null) }
    var indexError by remember { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf("ASSET") }
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var noticePath by rememberSaveable { mutableStateOf<String?>(null) }
    var noticeText by remember { mutableStateOf<String?>(null) }
    var noticeError by remember { mutableStateOf(false) }
    fun tr(ru: String, english: String) = if (en) english else ru
    fun back() {
        when {
            noticePath != null -> noticePath = null
            selected != null -> selected = null
            else -> close()
        }
    }

    BackHandler { back() }
    LaunchedEffect(assets) {
        try {
            index = withContext(Dispatchers.IO) { assets.readIndexB03() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            indexError = true
        }
    }
    LaunchedEffect(assets, noticePath) {
        noticeText = null
        noticeError = false
        val path = noticePath ?: return@LaunchedEffect
        try {
            noticeText = withContext(Dispatchers.IO) { assets.readTextB03(path, 256 * 1024) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            noticeError = true
        }
    }
    val active = index
    val current = active?.entries?.firstOrNull { it.key == selected }
    Column(
        Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = { back() }) { Text(tr("Назад", "Back")) }
        Text(tr("Лицензии и источники", "Licenses and sources"), style = MaterialTheme.typography.titleLarge)
        when {
            indexError -> Text(tr("Не удалось прочитать встроенный список. Старые уведомления остаются в профиле.",
                "Couldn't read the embedded list. Original notices remain in Profile."))
            active == null -> Text(tr("Читаем список…", "Loading index…"))
            noticePath != null -> {
                val body = noticeText
                if (body == null) Text(if (noticeError) tr("Текст уведомления недоступен.", "Notice text unavailable.")
                    else tr("Читаем уведомление…", "Loading notice…"))
                else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(body.chunked(3000)) { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
            current != null -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    Text(current.id, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(current.file)
                    Text(licenseStatusB03(current.status, en))
                }
                if (current.details.isNotBlank()) item { Text(current.details) }
                if (current.terms.isNotEmpty()) item { Text(current.terms.joinToString("\n")) }
                if (current.parent.isNotBlank()) item { Text(tr("Родительский POM: ", "Parent POM: ") + current.parent) }
                if (current.source.isNotBlank()) item { Text(tr("Сведения об источнике: ", "Source reference: ") + current.source) }
                if (current.candidates.isNotEmpty()) item { Text(current.candidates.joinToString("\n")) }
                item { Text("SHA-256: " + current.sha256, style = MaterialTheme.typography.bodySmall) }
                if (current.notices.isEmpty()) item { Text(tr("Отдельный текст для этой записи не вложен.", "No standalone text is embedded for this row.")) }
                items(current.notices) { notice ->
                    Button(onClick = { noticePath = notice.path }, modifier = Modifier.fillMaxWidth()) { Text(notice.display) }
                }
            }
            else -> {
                Text(tr(
                    "Список доступен без сети. Сведения о пакете не подтверждают включение всех уведомлений в APK.",
                    "This index is available offline. Package evidence does not verify every notice in the APK.",
                ), style = MaterialTheme.typography.bodySmall)
                val labels = listOf("ASSET" to tr("Ресурсы", "Assets"), "RUNTIME" to tr("Пакеты", "Packages"), "NATIVE" to "JNI")
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    labels.forEach { (key, label) ->
                        if (category == key) Button(onClick = {}, modifier = Modifier.weight(1f)) { Text(label) }
                        else TextButton(onClick = { category = key }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
                OutlinedTextField(
                    value = query, onValueChange = { query = it.take(120) }, singleLine = true,
                    label = { Text(tr("Поиск по названию или версии", "Search name or version")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                val rows = remember(active, category, query) {
                    active.entries.filter {
                        it.kind == category && (it.id.contains(query.trim(), ignoreCase = true) || it.file.contains(query.trim(), ignoreCase = true))
                    }
                }
                if (rows.isEmpty()) Text(tr("Ничего не найдено.", "No entries found."))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    item {
                        Text(active.runtimeSource, style = MaterialTheme.typography.bodySmall)
                        Text(tr("Образец APK: ", "APK sample: ") + active.sampleName, style = MaterialTheme.typography.bodySmall)
                        if (category == "NATIVE") Text(
                            tr("Встроенные META-INF тексты в этом образце: ", "META-INF texts in the sample: ") + active.sampleNotices.size,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    items(rows, key = { it.key }) { entry ->
                        TextButton(onClick = { selected = entry.key }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(entry.id, fontWeight = FontWeight.SemiBold)
                                Text(licenseStatusB03(entry.status, en), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
