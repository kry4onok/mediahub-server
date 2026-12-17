package io.github.kry4onok.mediahub.client

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.github.kry4onok.mediahub.client.core.network.UserDto
import io.github.kry4onok.mediahub.client.core.session.SessionState
import io.github.kry4onok.mediahub.client.feature.auth.AuthScreen
import io.github.kry4onok.mediahub.client.feature.auth.AuthViewModel
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogRepository
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogScreen
import io.github.kry4onok.mediahub.client.feature.catalog.CatalogViewModel
import io.github.kry4onok.mediahub.client.feature.catalog.MediaDetailScreen
import io.github.kry4onok.mediahub.client.feature.catalog.MediaDetailViewModel
import io.github.kry4onok.mediahub.client.feature.library.EntryEditorScreen
import io.github.kry4onok.mediahub.client.feature.library.EntryEditorViewModel
import io.github.kry4onok.mediahub.client.feature.library.LibraryRepository
import io.github.kry4onok.mediahub.client.feature.library.LibraryScreen
import io.github.kry4onok.mediahub.client.feature.library.LibraryViewModel
import io.github.kry4onok.mediahub.client.feature.profile.ProfileScreen
import io.github.kry4onok.mediahub.client.feature.profile.ProfileViewModel
import io.github.kry4onok.mediahub.client.feature.settings.ServerConnectionScreen
import io.github.kry4onok.mediahub.client.feature.settings.ServerConnectionViewModel
import io.github.kry4onok.mediahub.client.ui.components.Heading
import io.github.kry4onok.mediahub.client.ui.components.Loading
import io.github.kry4onok.mediahub.client.ui.components.MediaSymbol
import io.github.kry4onok.mediahub.client.ui.components.Notice
import io.github.kry4onok.mediahub.client.ui.components.Page
import io.github.kry4onok.mediahub.client.ui.components.ProgressButton
import io.github.kry4onok.mediahub.client.ui.theme.MediaHubTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable private data object SignIn

@Serializable private data object Catalog

@Serializable private data object Library

@Serializable private data object Profile

@Serializable private data object Connection

@Serializable private data class Detail(
    val mediaId: String,
)

@Serializable private data class Editor(
    val entryId: String,
)

@Composable
fun App(container: ApplicationContainer) {
    val session by container.session.state.collectAsStateWithLifecycle()
    var starting by remember(container) { mutableStateOf(true) }
    LaunchedEffect(container) {
        try {
            if (container.session.state.value.user == null) container.session.restore()
        } finally {
            starting = false
        }
    }
    MediaHubTheme {
        Surface(Modifier.fillMaxSize()) {
            if (session.changingServer) {
                Page("MediaHub") { Loading("Меняем сервер…") }
            } else if (starting ||
                session.restoring
            ) {
                Page("MediaHub") {
                    Heading("Открываем вашу медиатеку", "Проверяем сохранённую сессию")
                    Loading()
                }
            } else {
                key(session.generation) {
                    val user = session.user
                    if (user == null) AnonymousNavigation(container, session) else AuthorizedNavigation(container, user)
                }
            }
        }
    }
}

@Composable
private fun AnonymousNavigation(
    container: ApplicationContainer,
    state: SessionState,
) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = SignIn) {
        composable<SignIn> {
            val settings = { nav.navigate(Connection) }
            if (state.canRestore || state.cleanupRequired) {
                Page("MediaHub", actions = { TextButton(onClick = settings) { Text("Сервер") } }) {
                    Heading(
                        if (state.cleanupRequired) "Завершаем выход" else "Ваша сессия сохранена",
                        if (state.cleanupRequired) {
                            "Не удалось удалить токен на устройстве. Повторите выход"
                        } else {
                            "Не удалось проверить сессию. Повторите подключение или войдите в другой аккаунт"
                        },
                    )
                    state.error?.let { Notice(it, error = true) }
                    if (state.cleanupRequired) {
                        ProgressButton("Повторить выход", false) { container.scope.launch { container.session.signOut() } }
                    } else {
                        ProgressButton("Повторить подключение", false) { container.scope.launch { container.session.restore() } }
                        TextButton(onClick = { container.scope.launch { container.session.signOut() } }) { Text("Войти в другой аккаунт") }
                    }
                }
            } else {
                val vm = viewModel { AuthViewModel(container.session.authRepository()) }
                AuthScreen(vm, state.address.origin, state.error, settings)
            }
        }
        composable<Connection> {
            val vm = viewModel { ServerConnectionViewModel(container.session, container.apiFactory, container.allowHttp) }
            ServerConnectionScreen(vm) { nav.popBackStack() }
        }
    }
}

@Composable
private fun AuthorizedNavigation(
    container: ApplicationContainer,
    user: UserDto,
) {
    val nav = rememberNavController()
    val catalog = remember { CatalogRepository(container.session) }
    val library = remember { LibraryRepository(container.session) }
    val revision by library.revision.collectAsStateWithLifecycle()
    val current by nav.currentBackStackEntryAsState()
    val destination = current?.destination
    val atCatalog = destination?.hasRoute<Catalog>() == true
    val atLibrary = destination?.hasRoute<Library>() == true
    val atProfile = destination?.hasRoute<Profile>() == true
    val top: (Any) -> Unit = { route ->
        nav.navigate(route) {
            popUpTo<Catalog> { saveState = true }
            launchSingleTop = true
            restoreState =
                true
        }
    }
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), bottomBar = {
        if (atCatalog || atLibrary || atProfile) {
            NavigationBar {
                NavigationBarItem(
                    selected = atCatalog,
                    onClick = { top(Catalog) },
                    icon = { MediaSymbol("catalog") },
                    label = { Text("Каталог") },
                )
                NavigationBarItem(
                    selected = atLibrary,
                    onClick = { top(Library) },
                    icon = { MediaSymbol("library") },
                    label = { Text("Медиатека") },
                )
                NavigationBarItem(
                    selected = atProfile,
                    onClick = { top(Profile) },
                    icon = { MediaSymbol("profile") },
                    label = { Text("Профиль") },
                )
            }
        }
    }) { padding ->
        NavHost(nav, startDestination = Catalog, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable<Catalog> {
                val vm = viewModel { CatalogViewModel(catalog) }
                CatalogScreen(vm) { nav.navigate(Detail(it)) }
            }
            composable<Library> {
                val vm = viewModel { LibraryViewModel(library, catalog) }
                LibraryScreen(vm, revision, { nav.navigate(Editor(it)) }, { top(Catalog) })
            }
            composable<Detail> { entry ->
                val route = entry.toRoute<Detail>()
                val vm = viewModel { MediaDetailViewModel(route.mediaId, catalog, library) }
                MediaDetailScreen(vm, revision, { nav.popBackStack() }, { nav.navigate(Editor(it)) })
            }
            composable<Editor> { entry ->
                val route = entry.toRoute<Editor>()
                val vm = viewModel { EntryEditorViewModel(route.entryId, catalog, library) }
                EntryEditorScreen(vm) { nav.popBackStack() }
            }
            composable<Profile> {
                val vm = viewModel { ProfileViewModel(container.session) }
                ProfileScreen(vm, user, container.session.state.value.address.origin, {
                    nav.navigate(Connection)
                }) { container.scope.launch { container.session.signOut() } }
            }
            composable<Connection> {
                val vm = viewModel { ServerConnectionViewModel(container.session, container.apiFactory, container.allowHttp) }
                ServerConnectionScreen(vm) { nav.popBackStack() }
            }
        }
    }
}
