package com.lastwave.app.ui.setup

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.lastwave.app.R
import com.lastwave.app.SettingsFileActivity
import com.lastwave.app.data.local.*
import com.lastwave.app.ui.common.launchSafely
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.SpotifyLoginScreen
import com.lastwave.app.ui.settings.YouTubeLoginScreen
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

@Composable
internal fun SetupHost(setup: FirstRun, onDone: () -> Unit) {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "setup") {
        composable("setup") {
            Setup(setup, hiltViewModel(), { nav.navigate(it) { launchSingleTop = true } }, onDone)
        }
        composable("youtube") {
            YouTubeLoginScreen(onBack = { nav.popBackStack() }, onConnected = { nav.popBackStack() })
        }
        composable("spotify") {
            SpotifyLoginScreen(onBack = { nav.popBackStack() }, onConnected = { nav.popBackStack() })
        }
    }
}

@Composable
private fun Setup(setup: FirstRun, vm: SettingsViewModel, login: (String) -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val youtube by vm.ytConnection.collectAsStateWithLifecycle()
    var step by remember { mutableStateOf(setup.step ?: SetupStep.WELCOME) }
    var imported by remember { mutableStateOf(setup.imported) }
    var busy by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(setup.name) }
    var genres by remember { mutableStateOf(setup.genres) }
    var moods by remember { mutableStateOf(setup.moods) }
    var picked by remember { mutableStateOf(setup.artists) }
    val artists: SetupArtistsViewModel = hiltViewModel()
    val focus = LocalFocusManager.current
    fun saveTaste() = setup.taste(genres, moods, picked)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        imported = setup.imported
    }
    val steps = setupSteps(imported)
    val index = steps.indexOf(step)
    fun move(next: SetupStep, guest: Boolean = setup.guest) {
        focus.clearFocus()
        setup.move(next, guest)
        step = next
    }
    fun back() {
        if (!busy && index > 0) move(steps[index - 1])
    }
    fun next(guest: Boolean = setup.guest) {
        if (busy || !canContinue(step, youtube.isConnected, guest)) return
        if (index < steps.lastIndex) {
            move(steps[index + 1], guest && !youtube.isConnected)
            return
        }
        busy = true
        scope.launch {
            try {
                if (vm.finishSetup(setup)) onDone() else move(SetupStep.ACCOUNT)
            } catch (e: Exception) {
                ensureActive()
                Toast.makeText(context, R.string.setup_save_error, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    BackHandler(enabled = index > 0) { back() }
    val signIn = step == SetupStep.ACCOUNT && !youtube.isConnected
    val untouched = when (step) {
        SetupStep.NAME -> name.isBlank()
        SetupStep.TASTE -> genres.isEmpty() && moods.isEmpty()
        SetupStep.ARTISTS -> picked.isEmpty()
        else -> false
    }
    val action = stringResource(
        when {
            signIn -> R.string.setup_sign_in
            step == SetupStep.WELCOME -> R.string.setup_start
            step == SetupStep.READY -> R.string.setup_open
            untouched -> R.string.setup_skip
            else -> R.string.ytlogin_continue
        },
    )
    SetupFrame(
        step, index, steps.size, action,
        // The header logo jumps on every new step and every pick.
        beat = index * 100 + genres.size + moods.size + picked.size,
        busy = busy,
        back = ::back,
        forward = { if (signIn) login("youtube") else next() },
    ) { page ->
        when (page) {
            SetupStep.WELCOME -> WelcomePage(imported) {
                val intent = Intent(context, SettingsFileActivity::class.java).setAction(SettingsFileActivity.IMPORT)
                launchSafely(picker, intent, context)
            }
            SetupStep.NAME -> NamePage(name, { name = it; setup.name = it }) { next() }
            SetupStep.ACCOUNT -> AccountPage(youtube.isConnected, youtube.accountName) { next(guest = true) }
            SetupStep.SERVICES -> ServicesPage(vm) { login("spotify") }
            SetupStep.TASTE -> TastePage(artists, genres, moods, { genres = it; saveTaste() }, { moods = it; saveTaste() })
            SetupStep.ARTISTS -> ArtistsPage(artists, genres, picked) { picked = it; saveTaste() }
            SetupStep.SOUND -> SoundPage(vm)
            SetupStep.APPEARANCE -> AppearancePage(vm)
            SetupStep.PLAYER -> PlayerPage(vm)
            SetupStep.ACCESS -> AccessPage()
            SetupStep.READY -> ReadyPage(artists, name, picked, genres.sorted() + moods.sorted())
        }
    }
}
