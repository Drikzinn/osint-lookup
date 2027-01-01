package com.piwi.osintlookup

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.piwi.osintlookup.data.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private val TABS = listOf("Discord", "WhatsApp", "Histórico")

private fun fmtUtc(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy 'às' HH:mm 'UTC'", Locale("pt", "BR"))
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(millis))

private fun fmtLocal(millis: Long): String =
    SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var token by remember { mutableStateOf(Prefs.getToken(context)) }

    Scaffold(topBar = { TopAppBar(title = { Text("OSINT Lookup") }) }) { inner ->
        Column(Modifier.padding(inner)) {
            TabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { index, title ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = { Text(title) }
                    )
                }
            }
            when (tab) {
                0 -> DiscordTab(token = token, onTokenChange = { token = it })
                1 -> WhatsAppTab()
                else -> HistoryTab()
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CopyButton(content: String) {
    val clipboard = LocalClipboardManager.current
    TextButton(onClick = { clipboard.setText(AnnotatedString(content)) }) {
        Icon(Icons.Filled.ContentCopy, contentDescription = "Copiar")
        Spacer(Modifier.width(6.dp))
        Text("Copiar")
    }
}

@Composable
private fun OpenButton(text: String, url: String) {
    if (url.isBlank()) return
    val context = LocalContext.current
    TextButton(onClick = {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }) { Text(text) }
}

@Composable
private fun AttemptsBlock(attempts: List<Attempt>) {
    if (attempts.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Text("Tentativas", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    attempts.forEach { attempt ->
        val http = if (attempt.httpStatus == 0) "sem resposta" else "HTTP ${attempt.httpStatus}"
        Text(
            "• ${attempt.source} → $http — ${attempt.detail}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DiscordTab(token: String, onTokenChange: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<DiscordLookupResult?>(null) }
    var showToken by remember { mutableStateOf(false) }
    var tokenDraft by remember { mutableStateOf(token) }
    var tokenMessage by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Username ou snowflake") },
            placeholder = { Text("ex.: neonfish ou 123456789012345678") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (query.isBlank()) return@Button
                    loading = true
                    scope.launch {
                        val found = DiscordLookup.lookup(query, token)
                        result = found
                        loading = false
                        HistoryStore.add(
                            context,
                            HistoryItem(
                                id = UUID.randomUUID().toString(),
                                kind = "Discord",
                                query = found.query,
                                summary = if (found.found) "Encontrado: ${found.user?.displayName}"
                                else "Não encontrado",
                                detailJson = found.toJson(),
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                },
                enabled = !loading,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Buscar")
            }
            TextButton(onClick = { showToken = !showToken }) { Text("Token") }
        }

        if (showToken) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tokenDraft,
                onValueChange = { tokenDraft = it },
                label = { Text("Token de usuário (opcional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Sem token os endpoints públicos do Discord são limitados. Com token a taxa " +
                    "de acerto sobe e dá para obter o objeto completo.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    Prefs.setToken(context, tokenDraft)
                    onTokenChange(tokenDraft)
                    tokenMessage = null
                }) { Text("Salvar") }
                TextButton(onClick = {
                    loading = true
                    scope.launch {
                        tokenMessage = DiscordLookup.whoAmI(tokenDraft)
                        loading = false
                    }
                }) { Text("Testar") }
            }
            tokenMessage?.let {
                Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
        }

        Spacer(Modifier.height(12.dp))

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        val current = result ?: return@Column

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (current.found) "Encontrado" else "Não encontrado",
                    fontWeight = FontWeight.Bold
                )
                Text(current.message, fontSize = 13.sp)

                current.user?.let { user ->
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            model = user.avatarUrl ?: user.defaultAvatarUrl,
                            contentDescription = "Avatar",
                            modifier = Modifier.size(56.dp).clip(CircleShape)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(user.displayName, fontWeight = FontWeight.Bold)
                            user.tag?.let { Text(it, fontSize = 12.sp) }
                            user.id?.let { Text("ID: $it", fontSize = 12.sp) }
                        }
                    }
                    user.createdAtUtcMillis?.let { Field("Conta criada", fmtUtc(it)) }
                    user.premiumType?.let {
                        Field("Premium", if (it == 0) "Nenhum" else "Tipo $it")
                    }
                    user.accentColor?.let { Field("Cor de destaque", "#%06X".format(it)) }
                    user.bannerUrl?.let { OpenButton("Abrir banner", it) }
                    user.profileUrl?.let { OpenButton("Abrir perfil no Discord", it) }
                }

                AttemptsBlock(current.attempts)

                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CopyButton(current.toJson())
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatsAppTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var input by remember { mutableStateOf("") }
    var iso by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var checkPresence by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<PhoneResult?>(null) }

    val isoList = remember { listOf("") + PhoneMeta.countries().map { it.iso2 }.sorted() }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Número") },
            placeholder = { Text("ex.: +55 11 91234-5678") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(8.dp))

        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            val label = iso.ifBlank { "Automático (detectar pelo DDI)" }
            OutlinedTextField(
                value = label,
                onValueChange = {},
                readOnly = true,
                label = { Text("País") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                isoList.forEach { code ->
                    val country = code.takeIf { it.isNotBlank() }?.let { PhoneMeta.byIso(it) }
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (code.isBlank()) "Automático (detectar pelo DDI)"
                                else "$code — ${country?.namePt ?: code}"
                            )
                        },
                        onClick = {
                            iso = code
                            expanded = false
                        }
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checkPresence, onCheckedChange = { checkPresence = it })
            Text("Checar existência no WhatsApp (heurística)", fontSize = 13.sp)
        }

        Button(
            onClick = {
                if (input.isBlank()) return@Button
                loading = true
                scope.launch {
                    val analyzed = PhoneLookup.analyze(input, iso, checkPresence)
                    result = analyzed
                    loading = false
                    HistoryStore.add(
                        context,
                        HistoryItem(
                            id = UUID.randomUUID().toString(),
                            kind = "WhatsApp",
                            query = analyzed.rawInput,
                            summary = "${analyzed.countryName} · ${analyzed.internationalFormat}",
                            detailJson = analyzed.toJson(),
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            },
            enabled = !loading,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Analisar") }

        Spacer(Modifier.height(12.dp))

        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        val current = result ?: return@Column

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Identificação", fontWeight = FontWeight.Bold)
                Field("País", current.countryName)
                Field("DDI", current.dialCode)
                Field("E.164", current.e164)
                Field("Internacional", current.internationalFormat)
                Field("Nacional", current.nationalFormat)
                Field("Total de dígitos", current.totalDigits.toString())
                Field("E.164 válido", if (current.validE164) "Sim" else "Não")

                Spacer(Modifier.height(8.dp))
                Text("Classificação", fontWeight = FontWeight.Bold)
                Field("Tipo", current.lineTypeGuess)
                Field("Comprimento", current.lengthVerdict)
                Field("DDD", current.dddRegion)

                Spacer(Modifier.height(8.dp))
                Text("Fuso e hora", fontWeight = FontWeight.Bold)
                current.timezones.forEach { Field("Zona", it) }
                Field("Hora local", current.localDateTimeText)
                Field("Deslocamento", current.utcOffsetText)

                Spacer(Modifier.height(8.dp))
                Text("WhatsApp", fontWeight = FontWeight.Bold)
                current.presence?.let { Field("Checagem", it.verdict) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OpenButton("wa.me", current.waMeUrl)
                    OpenButton("api.whatsapp.com", current.apiShareUrl)
                    OpenButton("app", current.deepLinkUrl)
                }

                if (current.notes.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Observações", fontWeight = FontWeight.Bold)
                    current.notes.forEach {
                        Text("• $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }

                Spacer(Modifier.height(6.dp))
                CopyButton(current.toJson())
            }
        }
    }
}

@Composable
private fun HistoryTab() {
    val context = LocalContext.current
    var items by remember { mutableStateOf(HistoryStore.all(context)) }
    var open by remember { mutableStateOf<HistoryItem?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        if (items.isEmpty()) {
            Text("Nenhuma consulta salva ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${items.size} itens", fontWeight = FontWeight.Bold)
            TextButton(onClick = {
                HistoryStore.clear(context)
                items = HistoryStore.all(context)
            }) { Text("Limpar tudo") }
        }

        items.forEach { item ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("${item.kind} · ${item.query}", fontWeight = FontWeight.SemiBold)
                    Text(item.summary, fontSize = 12.sp)
                    Text(
                        fmtLocal(item.timestamp),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.fillMaxWidth()) {
                        TextButton(onClick = { open = item }) { Text("Ver detalhes") }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = {
                            HistoryStore.remove(context, item.id)
                            items = HistoryStore.all(context)
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Excluir")
                        }
                    }
                }
            }
        }
    }

    open?.let { item ->
        AlertDialog(
            onDismissRequest = { open = null },
            confirmButton = {
                TextButton(onClick = { open = null }) { Text("Fechar") }
            },
            dismissButton = {
                val clipboard = LocalClipboardManager.current
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(item.toJson()))
                }) { Text("Copiar") }
            },
            title = { Text("${item.kind} · ${item.query}") },
            text = {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(item.detailJson.ifBlank { "{}" }, fontSize = 11.sp)
                }
            }
        )
    }
}
