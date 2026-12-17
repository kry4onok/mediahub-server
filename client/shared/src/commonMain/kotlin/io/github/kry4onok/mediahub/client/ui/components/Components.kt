package io.github.kry4onok.mediahub.client.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kry4onok.mediahub.client.core.network.MediaDto

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenFrame(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(topBar = {
        TopAppBar(title = { Text(title, style = MaterialTheme.typography.titleLarge) }, navigationIcon = {
            if (onBack != null) TextButton(onClick = onBack) { Text("Назад") }
        }, actions = actions)
    }) { padding -> content(Modifier.fillMaxSize().padding(padding)) }
}

@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    ScreenFrame(title, onBack, actions) { modifier ->
        Column(
            modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
fun Heading(
    title: String,
    subtitle: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FormField(
    value: String,
    change: (String) -> Unit,
    label: String,
    error: String? = null,
    help: String? = null,
    enabled: Boolean = true,
    keyboard: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
) {
    if (password) {
        PasswordField(value, change, label, error, help, enabled)
        return
    }
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        isError = error != null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        supportingText =
            if (error != null || help != null) {
                { Text(error ?: help.orEmpty()) }
            } else {
                null
            },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PasswordField(
    value: String,
    change: (String) -> Unit,
    label: String,
    error: String?,
    help: String?,
    enabled: Boolean,
) {
    // Deliberately no rememberTextFieldState/Saver: passwords must never enter saved instance state.
    val field = remember { TextFieldState(value) }
    val onChange = rememberUpdatedState(change)
    LaunchedEffect(value) { if (field.text.toString() != value) field.edit { replace(0, length, value) } }
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect { onChange.value(it) } }
    OutlinedSecureTextField(
        state = field,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        enabled = enabled,
        isError = error != null,
        supportingText =
            if (error != null || help != null) {
                { Text(error ?: help.orEmpty()) }
            } else {
                null
            },
    )
}

@Composable
fun ProgressButton(
    label: String,
    pending: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, enabled = enabled && !pending, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(if (pending) "Выполняем…" else label)
        }
    }
}

@Composable
fun Notice(
    text: String,
    error: Boolean = false,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun Loading(text: String = "Загружаем…") {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Confirm(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Отмена") } },
    )
}

@Composable
fun ChoiceChips(
    options: List<Pair<String?, String>>,
    selected: String?,
    select: (String?) -> Unit,
    enabled: Boolean = true,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { select(value) }, label = { Text(label) }, enabled = enabled)
        }
    }
}

@Composable
fun MediaCard(
    media: MediaDto,
    onClick: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { MediaSymbol("catalog") }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(media.title, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${mediaType(media.type)} · ${media.totalUnits} ${if (media.totalUnits == 1) "часть" else "частей"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text("Сообщество: ${rating(media.communityRating)} · оценок: ${media.ratingsCount}", style = MaterialTheme.typography.bodySmall)
            Text("Внешняя оценка: ${rating(media.externalRating)}", style = MaterialTheme.typography.bodySmall)
            extra()
        }
    }
}

@Composable
fun MediaSymbol(kind: String) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(24.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx())
        when (kind) {
            "profile" -> {
                drawCircle(color, size.width * .18f, Offset(size.width / 2, size.height * .28f), style = stroke)
                drawArc(
                    color,
                    180f,
                    180f,
                    false,
                    Offset(
                        size.width * .12f,
                        size.height * .48f,
                    ),
                    Size(size.width * .76f, size.height * .66f),
                    style = stroke,
                )
            }
            "library" -> {
                for (i in 0..2) {
                    val x =
                        size.width * (.16f + .3f * i)
                    drawLine(color, Offset(x, size.height * .18f), Offset(x, size.height * .85f), 2.5.dp.toPx())
                }
            }
            else -> {
                drawRoundRect(
                    color,
                    Offset(size.width * .08f, size.height * .15f),
                    Size(size.width * .84f, size.height * .7f),
                    CornerRadius(3.dp.toPx()),
                    style = stroke,
                )
                drawLine(
                    color,
                    Offset(
                        size.width * .3f,
                        size.height * .15f,
                    ),
                    Offset(size.width * .3f, size.height * .85f),
                    1.8.dp.toPx(),
                )
                drawLine(
                    color,
                    Offset(
                        size.width * .7f,
                        size.height * .15f,
                    ),
                    Offset(size.width * .7f, size.height * .85f),
                    1.8.dp.toPx(),
                )
            }
        }
    }
}

fun mediaType(type: String): String =
    when (type) {
        "MOVIE" -> "Фильм"
        "SERIES" -> "Сериал"
        "ANIME" -> "Аниме"
        else -> type
    }

fun libraryStatus(status: String): String =
    when (status) {
        "PLANNED" -> "В планах"
        "IN_PROGRESS" -> "Смотрю"
        "ON_HOLD" -> "На паузе"
        "COMPLETED" -> "Завершено"
        "DROPPED" -> "Брошено"
        else -> status
    }

fun rating(value: Double?): String = value?.let { (kotlin.math.round(it * 10) / 10).toString().replace('.', ',') } ?: "пока нет"
