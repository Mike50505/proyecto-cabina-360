@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.CustomCredential
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cabina360.operator.AppContainer
import com.cabina360.operator.BuildConfig
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.remote.SessionProfile
import com.cabina360.operator.data.remote.SubscriptionDto
import com.cabina360.operator.data.remote.EventSettingsDto
import kotlinx.serialization.json.Json

@Composable
fun AppRoot(container: AppContainer, auth: AuthViewModel, authState: AuthState) {
    val language by container.preferences.language.collectAsStateWithLifecycle(initialValue = "es")
    CompositionLocalProvider(LocalAppLanguage provides if (language == "en") AppLanguage.EN else AppLanguage.ES) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (authState) {
                AuthState.Loading -> LoadingScreen()
                AuthState.SignedOut -> LoginScreen(auth)
                is AuthState.SignedIn -> MainShell(container, auth, authState.profile)
            }
        }
    }
}

@Composable
private fun LoginScreen(viewModel: AuthViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showReset by remember { mutableStateOf(false) }
    var showRegister by remember { mutableStateOf(false) }
    val working by viewModel.working.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val resetMessage by viewModel.resetMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.primary) {
                Icon(Icons.Default.Videocam, null, tint = Color.White, modifier = Modifier.padding(17.dp).size(32.dp))
            }
            Spacer(Modifier.height(22.dp))
            Text("Cabina 360", style = MaterialTheme.typography.headlineLarge)
            Text(
                tr("Todo tu evento, listo para compartir.", "Your entire event, ready to share."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(30.dp))
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(
                        email,
                        { email = it },
                        label = { Text(tr("Correo electrónico", "Email")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    OutlinedTextField(
                        password,
                        { password = it },
                        label = { Text(tr("Contraseña", "Password")) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                    Button(
                        { viewModel.login(email, password) },
                        enabled = !working,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (working) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        else Text(tr("Iniciar sesión", "Sign in"))
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                runCatching {
                                    val option = GetGoogleIdOption.Builder()
                                        .setServerClientId(BuildConfig.GOOGLE_WEB_CLIENT_ID)
                                        .setFilterByAuthorizedAccounts(false)
                                        .build()
                                    val result = CredentialManager.create(context).getCredential(
                                        context,
                                        GetCredentialRequest.Builder().addCredentialOption(option).build(),
                                    )
                                    val credential = result.credential
                                    if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                        viewModel.googleLogin(GoogleIdTokenCredential.createFrom(credential.data).idToken)
                                    } else {
                                        error("No se recibió una credencial de Google.")
                                    }
                                }.onFailure { viewModel.googleLoginError("No se pudo iniciar sesión con Google.") }
                            }
                        },
                        enabled = !working,
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text(tr("Continuar con Google", "Continue with Google")) }
                    TextButton(onClick = { showReset = true }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("¿Olvidaste tu contraseña?", "Forgot your password?"))
                    }
                    TextButton(onClick = { showRegister = true }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                        Text(tr("Crear cuenta de operador", "Create operator account"))
                    }
                }
            }
            resetMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp)) }
            Spacer(Modifier.height(14.dp))
            Text(tr("Acceso seguro para operadores", "Secure operator access"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (showReset) {
        PasswordResetDialog(
            initialEmail = email,
            working = working,
            onDismiss = { if (!working) showReset = false },
            onRequest = { requestedEmail ->
                email = requestedEmail
                viewModel.requestPasswordReset(requestedEmail)
                showReset = false
            },
        )
    }
    if (showRegister) {
        RegistrationDialog(
            working = working,
            onDismiss = { if (!working) showRegister = false },
            onRegister = { first, last, operator, registerEmail, registerPassword, confirmation ->
                email = registerEmail
                password = registerPassword
                viewModel.register(registerEmail, registerPassword, confirmation, first, last, operator)
                showRegister = false
            },
        )
    }
}

@Composable
private fun RegistrationDialog(
    working: Boolean,
    onDismiss: () -> Unit,
    onRegister: (String, String, String, String, String, String) -> Unit,
) {
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var operatorName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val canRegister = firstName.isNotBlank() && operatorName.isNotBlank() && email.contains("@") && password.length >= 8 && password == confirmation && !working
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Crear cuenta", "Create account")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Configura tu operador en menos de un minuto.", "Set up your operator in under a minute."), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(firstName, { firstName = it }, label = { Text(tr("Nombre", "First name")) }, singleLine = true)
                OutlinedTextField(lastName, { lastName = it }, label = { Text(tr("Apellidos (opcional)", "Last name (optional)")) }, singleLine = true)
                OutlinedTextField(operatorName, { operatorName = it }, label = { Text(tr("Nombre del operador o negocio", "Operator or business name")) }, singleLine = true)
                OutlinedTextField(email, { email = it }, label = { Text(tr("Correo electrónico", "Email")) }, singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text(tr("Contraseña (mínimo 8 caracteres)", "Password (at least 8 characters)")) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(confirmation, { confirmation = it }, label = { Text(tr("Repetir contraseña", "Repeat password")) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            }
        },
        confirmButton = { TextButton(onClick = { onRegister(firstName, lastName, operatorName, email, password, confirmation) }, enabled = canRegister) { Text(tr("Crear", "Create")) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

@Composable
private fun PasswordResetDialog(
    initialEmail: String,
    working: Boolean,
    onDismiss: () -> Unit,
    onRequest: (String) -> Unit,
) {
    var email by remember { mutableStateOf(initialEmail) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Restablecer contraseña", "Reset password")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Te enviaremos instrucciones si el correo está registrado.", "We will send instructions if the email is registered."))
                OutlinedTextField(email, { email = it }, label = { Text(tr("Correo electrónico", "Email")) }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onRequest(email) }, enabled = email.contains("@") && !working) { Text(tr("Enviar", "Send")) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

private data class Destination(val route: String, val label: String, val icon: ImageVector)
private val destinations = listOf(
    Destination("home", "Inicio", Icons.Default.Home),
    Destination("plan", "Plan", Icons.Default.CreditCard),
    Destination("account", "Cuenta", Icons.Default.AccountCircle),
    Destination("help", "Ayuda", Icons.Default.HelpOutline),
)

@Composable
private fun MainShell(container: AppContainer, auth: AuthViewModel, profile: SessionProfile) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (route in destinations.map { it.route }) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                    destinations.forEach { destination ->
                        NavigationBarItem(
                            selected = route == destination.route,
                            onClick = {
                                nav.navigate(destination.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(destination.icon, null) },
                            label = {
                                Text(when (destination.route) {
                                    "home" -> tr("Inicio", "Home")
                                    "plan" -> tr("Plan", "Plan")
                                    else -> tr("Cuenta", "Account")
                                })
                            },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, "home", Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(
                    container = container,
                    profile = profile,
                    onCreate = { nav.navigate("create") },
                    onOpenEvent = { nav.navigate("event/$it") },
                )
            }
            composable("create") { EventSetupScreen(container) { nav.popBackStack() } }
            composable("event/{eventId}") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                EventScreen(
                    container,
                    eventId,
                    onBack = { nav.popBackStack() },
                    onRecord = { nav.navigate("camera/$eventId") },
                    onConfigure = { nav.navigate("event/$eventId/settings") },
                )
            }
            composable("event/{eventId}/settings") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                PersonalizeEventScreen(
                    container = container,
                    eventId = eventId,
                    onBack = { nav.popBackStack() },
                    onStartRecording = { presetId -> nav.navigate("camera/$eventId/$presetId") },
                )
            }
            composable("camera/{eventId}") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                CameraScreen(container, eventId, onBack = { nav.popBackStack() })
            }
            composable("camera/{eventId}/{presetId}") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                val presetId = requireNotNull(entry.arguments?.getString("presetId"))
                CameraScreen(container, eventId, presetId = presetId, onBack = { nav.popBackStack() })
            }
            composable("plan") { SubscriptionScreen(container) }
            composable("account") {
                AccountScreen(container, auth, profile, onHelp = { nav.navigate("help") }) { auth.logout() }
            }
            composable("help") { HelpScreen { nav.navigate("home") { popUpTo("home") { inclusive = false } } } }
        }
    }
}

@Composable
private fun HomeScreen(
    container: AppContainer,
    profile: SessionProfile,
    onCreate: () -> Unit,
    onOpenEvent: (String) -> Unit,
) {
    val vm: HomeViewModel = viewModel(factory = AppViewModelFactory(container))
    val events by vm.events.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val firstName = profile.user.firstName.ifBlank { profile.operator.name.substringBefore(' ') }
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(EventStatusFilter.ALL) }
    val visibleEvents = filterEvents(events, query, statusFilter)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Hola, $firstName", "Hello, $firstName"), style = MaterialTheme.typography.headlineMedium)
                    Text(tr("Listo para tu próximo evento.", "Ready for your next event."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        firstName.take(1).uppercase(),
                        modifier = Modifier.padding(horizontal = 17.dp, vertical = 13.dp),
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        item {
            CabinaHeroAction(
                title = tr("Iniciar un evento", "Start an event"),
                subtitle = tr("Configura la experiencia y empieza a grabar", "Set up the experience and start recording"),
                icon = Icons.Default.Add,
                onClick = onCreate,
            )
        }
        error?.let {
            item {
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)) {
                    Text(it, Modifier.padding(14.dp), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("Buscar eventos", "Search events")) },
                placeholder = { Text(tr("Nombre o categoría", "Name or category")) },
                shape = RoundedCornerShape(14.dp),
            )
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EventStatusFilter.entries.forEach { filter ->
                    item {
                        FilterChip(
                            selected = statusFilter == filter,
                            onClick = { statusFilter = filter },
                            label = { Text(filter.label()) },
                        )
                    }
                }
            }
        }
        item { SectionHeading(tr("Eventos recientes", "Recent events"), if (refreshing) tr("Actualizando…", "Refreshing…") else "${visibleEvents.size}/${events.size}") }
        if (events.isEmpty() && refreshing) item { LoadingCard() }
        else if (events.isEmpty()) item { EmptyEventCard(onCreate) }
        else if (visibleEvents.isEmpty()) item { EmptySearchCard() }
        items(visibleEvents, key = { it.id }) { event ->
            val coverId = remember(event.settingsJson) {
                runCatching { eventSettingsJson.decodeFromString<EventSettingsDto>(event.settingsJson).coverAssetId }.getOrDefault("")
            }
            val coverPath = coverId.takeIf(String::isNotBlank)
                ?.let(container.brandingAssetStore::fileFor)
                ?.takeIf { it.isFile }
                ?.absolutePath
            EventCard(event, coverPath) { onOpenEvent(event.id) }
        }
        item {
            TextButton(vm::refresh, enabled = !refreshing, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                Text("  Actualizar eventos")
            }
        }
    }
}

internal enum class EventStatusFilter {
    ALL,
    ACTIVE,
    FINISHED,
}

internal fun filterEvents(events: List<LocalEvent>, query: String, status: EventStatusFilter): List<LocalEvent> {
    val normalizedQuery = query.trim().lowercase()
    return events.filter { event ->
        val matchesQuery = normalizedQuery.isBlank() ||
            event.name.lowercase().contains(normalizedQuery) ||
            event.typeName.lowercase().contains(normalizedQuery)
        val matchesStatus = status == EventStatusFilter.ALL || event.status == status.name
        matchesQuery && matchesStatus
    }
}

@Composable
private fun EventStatusFilter.label(): String = when (this) {
    EventStatusFilter.ALL -> tr("Todos", "All")
    EventStatusFilter.ACTIVE -> tr("Activos", "Active")
    EventStatusFilter.FINISHED -> tr("Finalizados", "Finished")
}

@Composable
private fun EventCard(event: LocalEvent, coverPath: String?, onOpen: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column {
            if (coverPath != null) {
                EventCoverImage(coverPath, Modifier.fillMaxWidth().height(138.dp))
            }
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(event.name, style = MaterialTheme.typography.titleLarge)
                        Text(event.typeName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    StatusPill(
                        label = if (event.status == "ACTIVE") "Activo" else event.status.lowercase().replaceFirstChar(Char::uppercase),
                        positive = event.status == "ACTIVE",
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(event.eventDate.substringBefore('T'), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (event.status == "ACTIVE") "Continuar  →" else "Ver evento  →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private val eventSettingsJson = Json { ignoreUnknownKeys = true }

@Composable
private fun EmptyEventCard(onCreate: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tu primer evento empieza aquí", style = MaterialTheme.typography.titleMedium)
            Text("Crea el evento, configura el video y deja que la app se encargue de guardar y sincronizar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onCreate) { Text("Crear evento") }
        }
    }
}

@Composable
private fun EmptySearchCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Text(
            tr("No encontramos eventos con esos filtros.", "No events match those filters."),
            modifier = Modifier.padding(20.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoadingCard() {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(24.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            Text("Cargando eventos…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CreateEventScreen(container: AppContainer, onDone: () -> Unit) {
    val vm: CreateEventViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("") }
    var effectMode by remember { mutableStateOf("NORMAL") }
    var overlayText by remember { mutableStateOf("") }
    val brandingPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importBranding)
    }
    LaunchedEffect(state.created) { if (state.created) onDone() }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CabinaTopBar("Nuevo evento", onDone) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Text("Crea la experiencia", style = MaterialTheme.typography.headlineMedium)
                Text("Solo necesitamos lo esencial. Podrás ajustar el resto después.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { Text("Nombre del evento") },
                    placeholder = { Text("Ej. Boda Ana y Carlos") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            }
            item { SectionHeading("Tipo de evento") }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.types, key = { it.id }) { type ->
                        FilterChip(
                            selected = selectedType == type.id,
                            onClick = { selectedType = type.id },
                            label = { Text(type.name) },
                            leadingIcon = if (selectedType == type.id) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null,
                        )
                    }
                }
            }
            item { SectionHeading("Experiencia de video") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChoiceCard(
                        title = "Video normal",
                        description = "Conserva el ritmo original de la grabación.",
                        selected = effectMode == "NORMAL",
                        onClick = { effectMode = "NORMAL" },
                    )
                    ChoiceCard(
                        title = "Cámara lenta 0.5x",
                        description = "Exporta una versión suave y conserva el original.",
                        selected = effectMode == "SLOW_MOTION",
                        onClick = { effectMode = "SLOW_MOTION" },
                    )
                    ChoiceCard(
                        title = "Reversa",
                        description = "Reproduce el movimiento de atrás hacia adelante, sin audio.",
                        selected = effectMode == "REVERSE",
                        onClick = { effectMode = "REVERSE" },
                    )
                    ChoiceCard(
                        title = "Boomerang",
                        description = "Reproduce el clip hacia adelante y de regreso, sin audio.",
                        selected = effectMode == "BOOMERANG",
                        onClick = { effectMode = "BOOMERANG" },
                    )
                }
            }
            item { SectionHeading("Firma del evento", "Opcional") }
            item {
                OutlinedTextField(
                    value = overlayText,
                    onValueChange = { overlayText = it.take(80) },
                    label = { Text("Texto sobre el video") },
                    placeholder = { Text("Ej. Ana & Carlos · 2026") },
                    supportingText = { Text("Se coloca abajo y se adapta a vertical u horizontal.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                )
            }
            item { SectionHeading("Logo sobre el video", "Opcional") }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        Modifier.fillMaxWidth().padding(17.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            if (state.brandingAssetId.isBlank()) "Sin logo seleccionado" else "Logo listo para exportar",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "PNG, JPG o WebP de hasta 5 MB. Se coloca en la esquina inferior derecha.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (state.importingBranding) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { brandingPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) },
                                ) {
                                    Text(if (state.brandingAssetId.isBlank()) "Elegir imagen" else "Cambiar imagen")
                                }
                                if (state.brandingAssetId.isNotBlank()) {
                                    TextButton(onClick = vm::removeBranding) { Text("Quitar") }
                                }
                            }
                        }
                    }
                }
            }
            state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            item {
                Button(
                    {
                        vm.create(
                            EventSetupDraft(
                                name = name,
                                typeId = selectedType,
                                effectMode = effectMode,
                                overlayText = overlayText,
                            )
                        )
                    },
                    enabled = !state.saving && !state.loading && !state.importingBranding,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(15.dp),
                ) { Text(if (state.saving) "Creando…" else "Crear e iniciar evento") }
            }
        }
    }
}

@Composable
private fun ChoiceCard(title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        ),
        border = CardDefaults.outlinedCardBorder().takeIf { !selected },
    ) {
        Row(Modifier.fillMaxWidth().padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (selected) Icon(Icons.Default.Check, "Seleccionado", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SubscriptionScreen(container: AppContainer) {
    val vm: SubscriptionViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Plan") },
                actions = { IconButton(vm::refresh) { Icon(Icons.Default.Refresh, "Actualizar") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).padding(20.dp)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.data != null -> SubscriptionContent(state.data!!)
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    Button(vm::refresh) { Text("Reintentar") }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionContent(subscription: SubscriptionDto) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Tu suscripción", style = MaterialTheme.typography.headlineMedium)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                StatusPill(if (subscription.grantsAccess) "Activo" else subscription.status, positive = subscription.grantsAccess)
                Text(subscription.plan?.name ?: "Sin plan activo", color = Color.White, style = MaterialTheme.typography.headlineMedium)
                subscription.plan?.let { Text("${it.price} ${it.currency}", color = Color.White.copy(alpha = 0.8f)) }
            }
        }
        subscription.plan?.let { plan ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    UsageMetric("Eventos este mes", subscription.usage.eventsThisMonth, plan.maxEventsPerMonth)
                    UsageMetric("Dispositivos activos", subscription.usage.activeDevices, plan.maxDevices)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Metric("Retención en la nube", "${plan.retentionDays} días")
                }
            }
        }
    }
}

@Composable
private fun UsageMetric(label: String, value: Int, maximum: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Metric(label, "$value / $maximum")
        LinearProgressIndicator(
            progress = { if (maximum > 0) (value.toFloat() / maximum).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(7.dp),
        )
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun AccountScreen(container: AppContainer, auth: AuthViewModel, profile: SessionProfile, onHelp: () -> Unit, onLogout: () -> Unit) {
    val vm: AccountViewModel = viewModel(factory = AppViewModelFactory(container))
    val mobileUpload by vm.uploadOnMobile.collectAsStateWithLifecycle()
    val retentionDays by vm.retentionDays.collectAsStateWithLifecycle()
    val language by vm.language.collectAsStateWithLifecycle()
    val kioskMode by vm.kioskMode.collectAsStateWithLifecycle()
    val authWorking by auth.working.collectAsStateWithLifecycle()
    val authError by auth.error.collectAsStateWithLifecycle()
    var editProfile by remember { mutableStateOf(false) }
    var changePassword by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { TopAppBar(title = { Text(tr("Cuenta", "Account")) }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Icon(Icons.Default.AccountCircle, null, Modifier.padding(12.dp).size(28.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(listOf(profile.user.firstName, profile.user.lastName).filter(String::isNotBlank).joinToString(" ").ifBlank { profile.operator.name }, style = MaterialTheme.typography.titleLarge)
                            Text(profile.user.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(profile.operator.role, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    OutlinedButton(onClick = { editProfile = true }, modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
                        Text(tr("Editar perfil", "Edit profile"))
                    }
                    TextButton(onClick = { changePassword = true }, modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 10.dp)) {
                        Text(tr("Cambiar contraseña", "Change password"))
                    }
                }
            }
            item { SectionHeading(tr("Sincronización", "Sync")) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Usar datos móviles", "Use mobile data"), style = MaterialTheme.typography.titleMedium)
                            Text(tr("Desactívalo para esperar una conexión Wi-Fi.", "Turn this off to wait for Wi-Fi."), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(mobileUpload, vm::setUploadOnMobile)
                    }
                }
            }
            item { SectionHeading(tr("Conservar originales", "Keep originals")) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "1 día", 3 to "3 días", 7 to "7 días", 0 to "Siempre").forEach { (days, label) ->
                        FilterChip(
                            selected = retentionDays == days,
                            onClick = { vm.setRetentionDays(days) },
                            label = { Text(label) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            item { Text(tr("Solo se eliminan archivos confirmados por el servidor.", "Only files confirmed by the server are deleted."), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            item { SectionHeading(tr("Idioma", "Language")) }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = language == "es",
                        onClick = { vm.setLanguage("es") },
                        label = { Text("Español") },
                        leadingIcon = { Icon(Icons.Default.Language, null, Modifier.size(18.dp)) },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = language == "en",
                        onClick = { vm.setLanguage("en") },
                        label = { Text("English") },
                        leadingIcon = { Icon(Icons.Default.Language, null, Modifier.size(18.dp)) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item { SectionHeading(tr("Operación", "Operation")) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Modo kiosco", "Kiosk mode"), style = MaterialTheme.typography.titleMedium)
                            Text(
                                tr("Oculta las barras del sistema para operar a pantalla completa.", "Hides system bars for full-screen event operation."),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Switch(kioskMode, vm::setKioskMode)
                    }
                }
            }
            item { SectionHeading(tr("Soporte", "Support")) }
            item {
                Card(onClick = onHelp, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(tr("Ayuda y preguntas frecuentes", "Help and frequently asked questions"), style = MaterialTheme.typography.titleMedium)
                            Text(tr("Contacta al equipo por WhatsApp.", "Contact the team on WhatsApp."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("→", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item { OutlinedButton(onLogout, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(tr("Cerrar sesión", "Sign out")) } }
        }
    }
    if (editProfile) {
        ProfileDialog(
            profile = profile,
            working = authWorking,
            error = authError,
            onDismiss = { if (!authWorking) editProfile = false },
            onSave = { first, last -> auth.updateProfile(first, last); editProfile = false },
        )
    }
    if (changePassword) {
        PasswordDialog(
            working = authWorking,
            error = authError,
            onDismiss = { if (!authWorking) changePassword = false },
            onSave = { current, next, confirmation ->
                auth.changePassword(current, next, confirmation)
                changePassword = false
            },
        )
    }
}

@Composable
private fun ProfileDialog(
    profile: SessionProfile,
    working: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var firstName by remember(profile.user.id) { mutableStateOf(profile.user.firstName) }
    var lastName by remember(profile.user.id) { mutableStateOf(profile.user.lastName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Editar perfil", "Edit profile")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(firstName, { firstName = it.take(150) }, label = { Text(tr("Nombre", "First name")) }, singleLine = true)
                OutlinedTextField(lastName, { lastName = it.take(150) }, label = { Text(tr("Apellidos", "Last name")) }, singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(firstName, lastName) }, enabled = firstName.isNotBlank() && !working) {
                Text(if (working) tr("Guardando…", "Saving…") else tr("Guardar", "Save"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

@Composable
private fun PasswordDialog(
    working: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val valid = current.isNotBlank() && next.length >= 8 && next == confirmation && !working
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Cambiar contraseña", "Change password")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(current, { current = it }, label = { Text(tr("Contraseña actual", "Current password")) }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                OutlinedTextField(next, { next = it }, label = { Text(tr("Nueva contraseña", "New password")) }, supportingText = { Text(tr("Usa al menos 8 caracteres.", "Use at least 8 characters.")) }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                OutlinedTextField(confirmation, { confirmation = it }, label = { Text(tr("Confirmar contraseña", "Confirm password")) }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(current, next, confirmation) }, enabled = valid) {
                Text(if (working) tr("Guardando…", "Saving…") else tr("Actualizar", "Update"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

private data class HelpQuestion(val esQuestion: String, val enQuestion: String, val esAnswer: String, val enAnswer: String)

@Composable
private fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val questions = listOf(
        HelpQuestion("¿Qué hago si un video no se sube?", "What if a video does not upload?", "Mantén la aplicación abierta y revisa la conexión. La carga se reintenta automáticamente.", "Keep the app open and check the connection. Uploads retry automatically."),
        HelpQuestion("¿Puedo grabar sin internet?", "Can I record offline?", "Sí. La captura se guarda en el teléfono y se sincroniza cuando vuelve la conexión.", "Yes. Captures are saved on the phone and synced when the connection returns."),
        HelpQuestion("¿Cómo cambio el diseño de un evento?", "How do I change an event design?", "Abre el evento, toca Editar evento y avanza hasta Diseño. Los cambios se aplican a las capturas nuevas.", "Open the event, tap Edit event and continue to Design. Changes apply to new captures."),
        HelpQuestion("¿Dónde encuentra el invitado su video?", "Where does a guest find their video?", "Abre el QR del video o el QR general del evento y compártelo con el invitado.", "Open the video QR or the event QR and share it with the guest."),
    )
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { CabinaTopBar(tr("Ayuda", "Help"), onBack) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(tr("¿Necesitas ayuda?", "Need help?"), style = MaterialTheme.typography.headlineMedium)
                Text(tr("Encuentra una respuesta rápida o habla con nuestro equipo.", "Find a quick answer or talk to our team."), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Button(
                    onClick = {
                        val number = BuildConfig.WHATSAPP_NUMBER
                        if (number.isNotBlank()) {
                            val message = Uri.encode("Hola, necesito ayuda con Cabina 360")
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number?text=$message")))
                        }
                    },
                    enabled = BuildConfig.WHATSAPP_NUMBER.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Default.Chat, null)
                    Text(tr("Contactar por WhatsApp", "Contact on WhatsApp"), Modifier.padding(start = 10.dp))
                }
                if (BuildConfig.WHATSAPP_NUMBER.isBlank()) {
                    Text(
                        tr("El número de soporte aún no está configurado.", "The support number has not been configured yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            item { SectionHeading(tr("Preguntas frecuentes", "Frequently asked questions")) }
            items(questions) { question -> HelpQuestionCard(question) }
        }
    }
}

@Composable
private fun HelpQuestionCard(question: HelpQuestion) {
    var expanded by remember { mutableStateOf(false) }
    Card(onClick = { expanded = !expanded }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (LocalAppLanguage.current == AppLanguage.EN) question.enQuestion else question.esQuestion,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (expanded) {
                Text(
                    if (LocalAppLanguage.current == AppLanguage.EN) question.enAnswer else question.esAnswer,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun CabinaTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun LoadingScreen(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}
