@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cabina360.operator.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cabina360.operator.AppContainer
import com.cabina360.operator.BuildConfig
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.filled.Refresh
import com.cabina360.operator.data.local.LocalEvent
import com.cabina360.operator.data.remote.EventSettingsDto
import com.cabina360.operator.data.remote.SessionProfile
import com.cabina360.operator.data.remote.SubscriptionDto
import com.cabina360.operator.data.security.RecordingAccess
import com.cabina360.operator.data.security.RecordingStatus
import com.cabina360.operator.ui.theme.LocalCabinaExtraColors
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

@Composable
fun AppRoot(container: AppContainer, auth: AuthViewModel, authState: AuthState) {
    val language by container.preferences.language.collectAsStateWithLifecycle(initialValue = "es")
    var introFinished by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalAppLanguage provides if (language == "en") AppLanguage.EN else AppLanguage.ES) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                !introFinished || authState is AuthState.Loading ->
                    BrandSplash(introFinished) { introFinished = true }
                authState is AuthState.SignedOut -> LoginScreen(auth)
                authState is AuthState.SignedIn -> MainShell(container, auth, authState.profile)
            }
        }
    }
}

/** Ícono de la app: el símbolo de bingla360 sobre un cuadro blanco redondeado, como en el lanzador. */
@Composable
private fun AppMark(size: Int = 76) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape((size * 0.24f).dp))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        BrandMark(Modifier.size((size * 0.82f).dp))
    }
}

@Composable
private fun PasswordToggle(visible: Boolean, onToggle: () -> Unit) {
    IconButton(onToggle, Modifier.size(36.dp)) {
        Icon(
            if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
            if (visible) tr("Ocultar contraseña", "Hide password") else tr("Mostrar contraseña", "Show password"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoginScreen(viewModel: AuthViewModel) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        // La app propone el último usuario que entró (sin pisar lo que ya se haya escrito).
        val last = viewModel.lastEmail()
        if (email.isBlank()) email = last
    }
    var passwordVisible by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showRegister by remember { mutableStateOf(false) }
    val working by viewModel.working.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val resetMessage by viewModel.resetMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandLogo(
                modifier = Modifier.fillMaxWidth(0.78f),
                textColor = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                tr("Graba, entrega y comparte cada momento.", "Record, deliver and share every moment."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(36.dp))
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                CabinaTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = tr("Correo electrónico", "Email"),
                    placeholder = "nombre@ejemplo.com",
                    keyboardOptions = EmailKeyboard,
                    fieldModifier = Modifier.autofill(ContentType.Username + ContentType.EmailAddress),
                )
                CabinaTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = tr("Contraseña", "Password"),
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = PasswordDoneKeyboard,
                    keyboardActions = KeyboardActions(onDone = { if (!working) viewModel.login(email, password) }),
                    fieldModifier = Modifier.autofill(ContentType.Password),
                    trailing = { PasswordToggle(passwordVisible) { passwordVisible = !passwordVisible } },
                )
                error?.let { InlineMessage(it) }
                resetMessage?.let { InlineMessage(it, tone = BadgeTone.INFO) }
                Spacer(Modifier.height(4.dp))
                PrimaryButton(
                    text = tr("Iniciar sesión", "Sign in"),
                    onClick = { viewModel.login(email, password) },
                    loading = working,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
                    SecondaryButton(
                        text = tr("Continuar con Google", "Continue with Google"),
                        tint = MaterialTheme.colorScheme.onSurface,
                        enabled = !working,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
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
                    )
                }
                TextButton(onClick = { showReset = true }, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn48()) {
                    Text(tr("¿Olvidaste tu contraseña?", "Forgot your password?"), style = MaterialTheme.typography.bodyLarge)
                }
            }
            Spacer(Modifier.height(20.dp))
            HorizontalDivider(thickness = 0.5.dp, color = LocalCabinaExtraColors.current.separator)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("¿Eres nuevo?", "New here?"), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { showRegister = true }, enabled = !working) {
                    Text(tr("Crear cuenta de operador", "Create operator account"), fontWeight = FontWeight.SemiBold)
                }
            }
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
        RegistrationSheet(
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

private fun Modifier.heightIn48() = this.defaultMinSize(minHeight = 48.dp)

@Composable
private fun RegistrationSheet(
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
    val mismatch = confirmation.isNotEmpty() && password != confirmation
    val canRegister = firstName.isNotBlank() && operatorName.isNotBlank() && email.contains("@") && password.length >= 8 && password == confirmation && !working
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(tr("Crear cuenta", "Create account"), style = MaterialTheme.typography.headlineLarge)
            Text(
                tr("Configura tu negocio en menos de un minuto.", "Set up your business in under a minute."),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            CabinaTextField(firstName, { firstName = it }, tr("Nombre", "First name"), keyboardOptions = NameKeyboard, fieldModifier = Modifier.autofill(ContentType.PersonFirstName))
            CabinaTextField(lastName, { lastName = it }, tr("Apellidos (opcional)", "Last name (optional)"), keyboardOptions = NameKeyboard, fieldModifier = Modifier.autofill(ContentType.PersonLastName))
            CabinaTextField(operatorName, { operatorName = it }, tr("Nombre del negocio", "Business name"), placeholder = tr("Cabinas Fiesta", "Party Booths"), keyboardOptions = NameKeyboard)
            CabinaTextField(email, { email = it }, tr("Correo electrónico", "Email"), keyboardOptions = EmailKeyboard, fieldModifier = Modifier.autofill(ContentType.EmailAddress))
            CabinaTextField(
                password,
                { password = it },
                tr("Contraseña", "Password"),
                supportingText = tr("Al menos 8 caracteres.", "At least 8 characters."),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = PasswordNextKeyboard,
                fieldModifier = Modifier.autofill(ContentType.NewPassword),
            )
            CabinaTextField(
                confirmation,
                { confirmation = it },
                tr("Repetir contraseña", "Repeat password"),
                isError = mismatch,
                supportingText = if (mismatch) tr("Las contraseñas no coinciden.", "Passwords do not match.") else null,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = PasswordDoneKeyboard,
                fieldModifier = Modifier.autofill(ContentType.NewPassword),
            )
            PrimaryButton(
                text = tr("Crear cuenta", "Create account"),
                onClick = { onRegister(firstName, lastName, operatorName, email, password, confirmation) },
                enabled = canRegister,
                loading = working,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = onDismiss, enabled = !working, modifier = Modifier.fillMaxWidth().heightIn48()) { Text(tr("Cancelar", "Cancel")) }
            Spacer(Modifier.height(8.dp))
        }
    }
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
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(tr("Restablecer contraseña", "Reset password")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Te enviaremos un enlace si el correo está registrado.", "We will send a link if the email is registered."), style = MaterialTheme.typography.bodyMedium)
                CabinaTextField(email, { email = it }, tr("Correo electrónico", "Email"), keyboardOptions = EmailKeyboard, fieldModifier = Modifier.autofill(ContentType.EmailAddress))
            }
        },
        confirmButton = {
            TextButton(onClick = { onRequest(email) }, enabled = email.contains("@") && !working) {
                Text(tr("Enviar enlace", "Send link"), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

private data class Destination(val route: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val destinations = listOf(
    Destination("home", Icons.Outlined.Videocam, Icons.Default.Videocam),
    Destination("plan", Icons.Outlined.CreditCard, Icons.Default.CreditCard),
    Destination("account", Icons.Default.PersonOutline, Icons.Default.Person),
    Destination("help", Icons.Outlined.HelpOutline, Icons.Default.HelpOutline),
)

/** La edición local no tiene suscripción: la pestaña Plan solo existe con servidor. */
private val tabs = if (BuildConfig.LOCAL_ONLY) destinations.filter { it.route != "plan" } else destinations

@Composable
private fun Destination.label(): String = when (route) {
    "home" -> tr("Eventos", "Events")
    "plan" -> tr("Plan", "Plan")
    "account" -> tr("Cuenta", "Account")
    else -> tr("Ayuda", "Help")
}

@Composable
private fun MainShell(container: AppContainer, auth: AuthViewModel, profile: SessionProfile) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (route in tabs.map { it.route }) {
                Column {
                    HorizontalDivider(thickness = 0.5.dp, color = LocalCabinaExtraColors.current.separator)
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f), tonalElevation = 0.dp) {
                        tabs.forEach { destination ->
                            val selected = route == destination.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    nav.navigate(destination.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(if (selected) destination.selectedIcon else destination.icon, null) },
                                label = { Text(destination.label(), style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.outline,
                                    unselectedTextColor = MaterialTheme.colorScheme.outline,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, "home", Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable("home") {
                HomeScreen(
                    container = container,
                    profile = profile,
                    onCreate = { nav.navigate("create") },
                    onOpenEvent = { nav.navigate("event/$it") },
                )
            }
            composable("create") {
                EventConfiguratorScreen(
                    container = container,
                    eventId = null,
                    onClose = { nav.popBackStack() },
                    // Al crear, se abre el evento listo para grabar.
                    onSaved = { id -> nav.navigate("event/$id") { popUpTo("create") { inclusive = true } } },
                )
            }
            composable("event/{eventId}") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                EventScreen(
                    container,
                    eventId,
                    onBack = { nav.popBackStack() },
                    onRecord = { nav.navigate("camera/$eventId") },
                    onConfigure = { nav.navigate("event/$eventId/settings") },
                    onKiosk = { nav.navigate("event/$eventId/kiosk") },
                )
            }
            composable("event/{eventId}/kiosk") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                KioskScreen(container, eventId) { nav.popBackStack() }
            }
            composable("event/{eventId}/settings") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                EventConfiguratorScreen(
                    container = container,
                    eventId = eventId,
                    onClose = { nav.popBackStack() },
                    onSaved = { nav.popBackStack() },
                )
            }
            composable("camera/{eventId}") { entry ->
                val eventId = requireNotNull(entry.arguments?.getString("eventId"))
                CameraScreen(container, eventId, onBack = { nav.popBackStack() })
            }
            composable("plan") { SubscriptionScreen(container) }
            composable("account") {
                AccountScreen(container, auth, profile, onHelp = { nav.navigate("help") }) { auth.logout() }
            }
            composable("help") { HelpScreen(container) }
        }
    }
}

/** Contenido de una pestaña principal: título grande y respeto de la barra de estado. */
@Composable
private fun rootContentPadding(): PaddingValues {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return PaddingValues(start = 16.dp, end = 16.dp, top = top + 20.dp, bottom = 28.dp)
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
    val recording by container.offlineAccess.recordingStatus.collectAsStateWithLifecycle(initialValue = null as RecordingStatus?)
    val recordingMessage = recording?.message()
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = rootContentPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "title") {
                LargeTitle(
                    title = tr("Eventos", "Events"),
                    subtitle = if (BuildConfig.LOCAL_ONLY) {
                        tr("Guardados en este teléfono", "Saved on this phone")
                    } else {
                        "${greetingFor(java.time.LocalTime.now().hour, LocalAppLanguage.current == AppLanguage.EN)}, $firstName"
                    },
                    trailing = {
                        SecondaryButton(tr("Nuevo", "New"), onCreate, icon = Icons.Default.Add)
                    },
                )
            }
            recordingMessage?.let { message ->
                item(key = "plan-status") { InlineMessage(message, tone = BadgeTone.INFO) }
            }
            item(key = "search") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
                    SearchField(query, { query = it.take(80) }, tr("Buscar por nombre o categoría", "Search by name or category"))
                    SegmentedControl(
                        options = EventStatusFilter.entries.map { it to it.label() },
                        selected = statusFilter,
                        onSelect = { statusFilter = it },
                    )
                }
            }
            error?.let { message ->
                item(key = "error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InlineMessage(message, tone = BadgeTone.WARNING)
                        SecondaryButton(tr("Reintentar", "Retry"), { vm.refresh() }, Modifier.fillMaxWidth(), enabled = !refreshing, icon = Icons.Default.Refresh)
                    }
                }
            }
            when {
                events.isEmpty() && refreshing -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                events.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Outlined.Videocam,
                        title = tr("Tu primer evento empieza aquí", "Your first event starts here"),
                        message = if (BuildConfig.LOCAL_ONLY) {
                            tr(
                                "Crea el evento, elige el efecto y la música, y la app guarda cada video en este teléfono.",
                                "Create the event, pick the effect and music, and the app saves every video on this phone.",
                            )
                        } else {
                            tr(
                                "Crea el evento, elige el efecto y la música, y la app guarda y sincroniza cada video.",
                                "Create the event, pick the effect and music, and the app saves and syncs every video.",
                            )
                        },
                        action = { PrimaryButton(tr("Crear evento", "Create event"), onCreate, icon = Icons.Default.Add) },
                    )
                }
                visibleEvents.isEmpty() -> item(key = "no-results") {
                    EmptyState(
                        icon = Icons.Default.QuestionAnswer,
                        title = tr("Sin resultados", "No results"),
                        message = tr("No hay eventos con esos filtros.", "No events match those filters."),
                    )
                }
            }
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
        if (event.status in setOf("DELETED", "PENDING_DELETE")) return@filter false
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
internal fun eventStatusLabel(status: String): Pair<String, BadgeTone> = when (status) {
    "ACTIVE" -> tr("Activo", "Active") to BadgeTone.SUCCESS
    "FINISHED" -> tr("Finalizado", "Finished") to BadgeTone.NEUTRAL
    "DRAFT" -> tr("Borrador", "Draft") to BadgeTone.INFO
    else -> status.lowercase().replaceFirstChar(Char::uppercase) to BadgeTone.NEUTRAL
}

@Composable
internal fun formatEventDate(raw: String): String {
    val locale = if (LocalAppLanguage.current == AppLanguage.EN) Locale.ENGLISH else Locale.forLanguageTag("es-MX")
    return runCatching {
        LocalDate.parse(raw.take(10)).format(DateTimeFormatter.ofPattern("d MMM yyyy", locale)).replace(".", "")
    }.getOrDefault(raw.substringBefore('T'))
}

@Composable
private fun EventCard(event: LocalEvent, coverPath: String?, onOpen: () -> Unit) {
    val (statusLabel, statusTone) = eventStatusLabel(event.status)
    CabinaCard(onClick = onOpen) {
        if (coverPath != null) {
            EventCoverImage(coverPath, Modifier.fillMaxWidth().height(140.dp))
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (coverPath == null) IconTile(Icons.Default.Videocam, if (event.status == "ACTIVE") TileColors.Blue else TileColors.Gray, size = 42.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(event.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${event.typeName} · ${formatEventDate(event.eventDate)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            StatusBadge(statusLabel, statusTone)
        }
    }
}

private val eventSettingsJson = Json { ignoreUnknownKeys = true }

@Composable
private fun SubscriptionScreen(container: AppContainer) {
    val vm: SubscriptionViewModel = viewModel(factory = AppViewModelFactory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val recording by container.offlineAccess.recordingStatus.collectAsStateWithLifecycle(initialValue = null as RecordingStatus?)
    PullToRefreshBox(isRefreshing = state.loading && (state.data != null || state.store != null), onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = rootContentPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            item { LargeTitle(tr("Plan", "Plan")) }
            val data = state.data
            when {
                data != null -> subscriptionContent(data, recording)
                state.loading -> item { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                else -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        InlineMessage(state.error ?: tr("No se pudo cargar el plan.", "The plan could not be loaded."))
                        SecondaryButton(tr("Reintentar", "Retry"), { vm.refresh() })
                    }
                }
            }
            if (state.data != null) state.error?.let { message ->
                item(key = "plan-refresh-error") { InlineMessage(message, tone = BadgeTone.INFO) }
            }
            paidPlans(state.store)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.subscriptionContent(
    subscription: SubscriptionDto,
    recording: RecordingStatus?,
) {
    item {
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF0A84FF), Color(0xFF5E5CE6))))
                .padding(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        recording?.access == RecordingAccess.VERIFY_PLAN -> tr("Verifica tu plan", "Verify your plan")
                        recording?.access == RecordingAccess.PLAN_EXPIRED -> tr("Plan vencido", "Plan expired")
                        recording?.access == RecordingAccess.PLAN_INACTIVE -> tr("Plan inactivo", "Inactive plan")
                        subscription.status == "TRIAL" -> tr("En prueba", "Trial")
                        subscription.grantsAccess -> tr("Activo", "Active")
                        else -> subscription.status
                    }.uppercase(),
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(subscription.plan?.name ?: tr("Sin plan activo", "No active plan"), color = Color.White, style = MaterialTheme.typography.headlineLarge)
                subscription.plan?.let { Text("${it.price} ${it.currency}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodyLarge) }
                subscription.expiresAt?.let {
                    Text(tr("Vigente hasta ${it.take(10)}", "Valid until ${it.take(10)}"), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    if (recording != null && (!recording.canRecord || recording.trialLimit > 0)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                recording.message()?.let { InlineMessage(it, tone = BadgeTone.INFO) }
            }
        }
    }
    subscription.plan?.let { plan ->
        item {
            GroupedSection(header = tr("Uso este mes", "Usage this month")) {
                row { UsageRow(tr("Eventos", "Events"), subscription.usage.eventsThisMonth.toLong(), plan.maxEventsPerMonth.toLong()) { "$it" } }
                row { UsageRow(tr("Dispositivos activos", "Active devices"), subscription.usage.activeDevices.toLong(), plan.maxDevices.toLong()) { "$it" } }
                row { UsageRow(tr("Almacenamiento", "Storage"), subscription.usage.storageBytes, plan.maxStorageBytes, ::formatStorage) }
            }
        }
        item {
            GroupedSection(header = tr("Incluye", "Includes")) {
                row { GroupedRow(tr("Retención en la nube", "Cloud retention"), value = tr("${plan.retentionDays} días", "${plan.retentionDays} days")) }
                row { GroupedRow(tr("Marca personalizada", "Custom branding"), value = if (plan.brandingEnabled) tr("Sí", "Yes") else tr("No", "No")) }
            }
        }
    }
}

@Composable
private fun UsageRow(label: String, value: Long, maximum: Long, format: (Long) -> String) {
    val fraction = if (maximum > 0) (value.toFloat() / maximum).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("${format(value)} / ${format(maximum)}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = if (fraction > 0.9f) LocalCabinaExtraColors.current.warning else MaterialTheme.colorScheme.primary,
            trackColor = LocalCabinaExtraColors.current.fill,
            drawStopIndicator = {},
        )
    }
}

internal fun formatStorage(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "${bytes / (1L shl 20)} MB"
    bytes >= 1L shl 10 -> "${bytes / (1L shl 10)} KB"
    else -> "$bytes B"
}

@Composable
private fun AccountScreen(container: AppContainer, auth: AuthViewModel, profile: SessionProfile, onHelp: () -> Unit, onLogout: () -> Unit) {
    val vm: AccountViewModel = viewModel(factory = AppViewModelFactory(container))
    val mobileUpload by vm.uploadOnMobile.collectAsStateWithLifecycle()
    val retentionDays by vm.retentionDays.collectAsStateWithLifecycle()
    val language by vm.language.collectAsStateWithLifecycle()
    val kioskMode by vm.kioskMode.collectAsStateWithLifecycle()
    val kioskWelcomeMessage by vm.kioskWelcomeMessage.collectAsStateWithLifecycle()
    var kioskWelcomeDraft by remember(kioskWelcomeMessage) { mutableStateOf(kioskWelcomeMessage) }
    val authWorking by auth.working.collectAsStateWithLifecycle()
    val authError by auth.error.collectAsStateWithLifecycle()
    var editProfile by remember { mutableStateOf(false) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val fullName = listOf(profile.user.firstName, profile.user.lastName).filter(String::isNotBlank).joinToString(" ").ifBlank { profile.operator.name }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = rootContentPadding(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item { LargeTitle(tr("Cuenta", "Account")) }
        if (!BuildConfig.LOCAL_ONLY) item {
            CabinaCard(onClick = { editProfile = true }) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier.size(58.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF8E8E93), Color(0xFF636366)))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            fullName.split(' ').filter(String::isNotBlank).take(2).joinToString("") { it.take(1).uppercase() },
                            color = Color.White,
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(fullName, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(profile.user.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${profile.operator.name} · ${if (profile.operator.role == "OWNER") tr("Propietario", "Owner") else tr("Empleado", "Employee")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (!BuildConfig.LOCAL_ONLY) item {
            GroupedSection {
                row { GroupedRow(tr("Editar perfil", "Edit profile"), icon = Icons.Default.Person, iconColor = TileColors.Blue, onClick = { editProfile = true }) }
                row { GroupedRow(tr("Cambiar contraseña", "Change password"), icon = Icons.Default.Key, iconColor = TileColors.Gray, onClick = { changePassword = true }) }
            }
        }
        if (!BuildConfig.LOCAL_ONLY) item {
            GroupedSection(
                header = tr("Sincronización", "Sync"),
                footer = tr("Solo se borran del teléfono los videos que el servidor ya confirmó.", "Only videos already confirmed by the server are removed from the phone."),
            ) {
                row {
                    SwitchRow(
                        title = tr("Usar datos móviles", "Use mobile data"),
                        subtitle = tr("Apágalo para subir solo con Wi-Fi", "Turn off to upload only on Wi-Fi"),
                        icon = Icons.Default.SignalCellularAlt,
                        iconColor = TileColors.Green,
                        checked = mobileUpload,
                        onCheckedChange = vm::setUploadOnMobile,
                    )
                }
                row {
                    SegmentedRow(tr("Conservar originales en el teléfono", "Keep originals on the phone"), content = {
                        SegmentedControl(
                            options = listOf(1 to tr("1 día", "1 day"), 3 to tr("3 días", "3 days"), 7 to tr("7 días", "7 days"), 0 to tr("Siempre", "Always")),
                            selected = retentionDays,
                            onSelect = vm::setRetentionDays,
                        )
                    })
                }
            }
        }
        item {
            GroupedSection(header = tr("Idioma", "Language")) {
                row {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconTile(Icons.Default.Language, TileColors.Indigo)
                        SegmentedControl(
                            options = listOf("es" to "Español", "en" to "English"),
                            selected = language,
                            onSelect = vm::setLanguage,
                        )
                    }
                }
            }
        }
        if (!BuildConfig.LOCAL_ONLY) item {
            GroupedSection(
                header = tr("Kiosco", "Kiosk"),
                footer = tr("El nombre del evento se muestra automáticamente en el kiosco.", "The event name is shown automatically in the kiosk."),
            ) {
                row {
                    SwitchRow(
                        title = tr("Modo kiosco", "Kiosk mode"),
                        subtitle = tr("Oculta las barras del sistema y fija la app", "Hides system bars and pins the app"),
                        icon = Icons.Default.Lock,
                        iconColor = TileColors.Orange,
                        checked = kioskMode,
                        onCheckedChange = vm::setKioskMode,
                    )
                }
                row {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CabinaTextField(
                            value = kioskWelcomeDraft,
                            onValueChange = { kioskWelcomeDraft = it.take(140) },
                            label = tr("Mensaje de bienvenida", "Welcome message"),
                            placeholder = tr("¡Bienvenidos! Graba tu video 360", "Welcome! Record your 360 video"),
                            singleLine = false,
                            minLines = 2,
                        )
                        AnimatedVisibility(kioskWelcomeDraft != kioskWelcomeMessage) {
                            SecondaryButton(tr("Guardar mensaje", "Save message"), { vm.setKioskWelcomeMessage(kioskWelcomeDraft) }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        item {
            GroupedSection(header = tr("Soporte", "Support")) {
                row { GroupedRow(tr("Ayuda y preguntas frecuentes", "Help and FAQ"), icon = Icons.Default.HelpOutline, iconColor = TileColors.Teal, onClick = onHelp) }
            }
        }
        if (!BuildConfig.LOCAL_ONLY) item {
            GroupedSection {
                row {
                    Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).pressable { confirmLogout = true }, contentAlignment = Alignment.Center) {
                        Text(tr("Cerrar sesión", "Sign out"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        item {
            Text(
                "bingla360 · ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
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
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr("¿Cerrar sesión?", "Sign out?")) },
            text = { Text(tr("Los videos pendientes se seguirán subiendo cuando vuelvas a entrar.", "Pending videos will keep uploading when you sign in again.")) },
            confirmButton = {
                TextButton({ confirmLogout = false; onLogout() }) {
                    Text(tr("Cerrar sesión", "Sign out"), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton({ confirmLogout = false }) { Text(tr("Cancelar", "Cancel")) } },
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
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(tr("Editar perfil", "Edit profile")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CabinaTextField(firstName, { firstName = it.take(150) }, tr("Nombre", "First name"), keyboardOptions = NameKeyboard, fieldModifier = Modifier.autofill(ContentType.PersonFirstName))
                CabinaTextField(lastName, { lastName = it.take(150) }, tr("Apellidos", "Last name"), keyboardOptions = NameKeyboard, fieldModifier = Modifier.autofill(ContentType.PersonLastName))
                error?.let { InlineMessage(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(firstName, lastName) }, enabled = firstName.isNotBlank() && !working) {
                Text(if (working) tr("Guardando…", "Saving…") else tr("Guardar", "Save"), fontWeight = FontWeight.SemiBold)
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
    val mismatch = confirmation.isNotEmpty() && next != confirmation
    val valid = current.isNotBlank() && next.length >= 8 && next == confirmation && !working
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(tr("Cambiar contraseña", "Change password")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                CabinaTextField(current, { current = it }, tr("Contraseña actual", "Current password"), visualTransformation = PasswordVisualTransformation(), keyboardOptions = PasswordNextKeyboard, fieldModifier = Modifier.autofill(ContentType.Password))
                CabinaTextField(next, { next = it }, tr("Nueva contraseña", "New password"), supportingText = tr("Al menos 8 caracteres. Se cerrará la sesión en tus otros dispositivos.", "At least 8 characters. Your other devices will be signed out."), visualTransformation = PasswordVisualTransformation(), keyboardOptions = PasswordNextKeyboard, fieldModifier = Modifier.autofill(ContentType.NewPassword))
                CabinaTextField(confirmation, { confirmation = it }, tr("Confirmar contraseña", "Confirm password"), isError = mismatch, supportingText = if (mismatch) tr("No coincide.", "Does not match.") else null, visualTransformation = PasswordVisualTransformation(), keyboardOptions = PasswordDoneKeyboard, fieldModifier = Modifier.autofill(ContentType.NewPassword))
                error?.let { InlineMessage(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(current, next, confirmation) }, enabled = valid) {
                Text(if (working) tr("Guardando…", "Saving…") else tr("Actualizar", "Update"), fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !working) { Text(tr("Cancelar", "Cancel")) } },
    )
}

private data class HelpQuestion(val esQuestion: String, val enQuestion: String, val esAnswer: String, val enAnswer: String)

private val helpQuestions = listOf(
    HelpQuestion("¿Qué hago si un video no se sube?", "What if a video does not upload?", "Mantén la app abierta y revisa la conexión. La subida se reanuda sola donde se quedó.", "Keep the app open and check the connection. The upload resumes where it stopped."),
    HelpQuestion("¿Puedo grabar sin internet?", "Can I record offline?", "Sí. El video se graba y se procesa en el teléfono, y se envía cuando vuelve la conexión. Solo si un teléfono no puede hacer Reversa, Boomerang o Ritmo 360, esos efectos se terminan en el servidor.", "Yes. The video is recorded and processed on the phone, and sent when the connection returns. Only if a phone can't do Reverse, Boomerang or Ritmo 360 does the server finish them."),
    HelpQuestion("¿Cómo cambio el efecto, la música o el diseño?", "How do I change the effect, music or design?", "Abre el evento y toca Configurar. Es la misma pantalla que al crearlo; los cambios aplican a los videos nuevos.", "Open the event and tap Configure. It is the same screen used to create it; changes apply to new videos."),
    HelpQuestion("¿Dónde encuentra el invitado su video?", "Where does a guest find their video?", "Al terminar cada video aparece su QR. También puedes mostrar el QR general del evento con todos los videos.", "Each video shows its QR when it is ready. You can also show the event QR with every video."),
)

/** En la edición local no hay subidas ni QR: solo aplican estas preguntas. */
private val localHelpQuestions = listOf(
    HelpQuestion(
        "¿Puedo grabar sin internet?",
        "Can I record offline?",
        "Sí. Todo ocurre en el teléfono: el video se graba, se aplican los efectos y se guarda aquí. No necesita internet ni cuenta.",
        "Yes. Everything happens on the phone: the video is recorded, effects are applied and it is saved here. No internet or account needed.",
    ),
    helpQuestions[2],
)

@Composable
private fun HelpScreen(container: AppContainer) {
    val context = LocalContext.current
    val store by produceState(container.storeRepository.cached(), container) {
        if (!BuildConfig.LOCAL_ONLY) {
            runCatching { container.storeRepository.refresh() }.onSuccess { value = it }
        }
    }
    val number = store?.whatsapp ?: BuildConfig.WHATSAPP_NUMBER
    val language = LocalAppLanguage.current
    var expanded by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = rootContentPadding(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        item { LargeTitle(tr("Ayuda", "Help")) }
        item {
            CabinaCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(Icons.Default.Chat, TileColors.Green, size = 44.dp)
                    Text(tr("¿Necesitas ayuda?", "Need help?"), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        tr("Escríbenos por WhatsApp y te respondemos lo antes posible.", "Message us on WhatsApp and we will reply as soon as possible."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryButton(
                        text = tr("Contactar por WhatsApp", "Contact on WhatsApp"),
                        onClick = {
                            openStoreWhatsApp(context, number, "Hola, necesito ayuda con bingla360.")
                        },
                        enabled = number.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (number.isBlank()) {
                        Text(tr("El número de soporte aún no está configurado.", "The support number has not been configured yet."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            GroupedSection(header = tr("Preguntas frecuentes", "Frequently asked questions")) {
                (if (BuildConfig.LOCAL_ONLY) localHelpQuestions else helpQuestions).forEach { question ->
                    row {
                        val open = expanded == question.esQuestion
                        Column(
                            Modifier.fillMaxWidth().pressable(onClickLabel = if (open) tr("Ocultar respuesta", "Hide answer") else tr("Ver respuesta", "Show answer")) {
                                expanded = if (open) null else question.esQuestion
                            }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (language == AppLanguage.EN) question.enQuestion else question.esQuestion,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.outline)
                            }
                            AnimatedVisibility(open) {
                                Text(
                                    if (language == AppLanguage.EN) question.enAnswer else question.esAnswer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
