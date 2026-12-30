package com.lastwave.app.ui.setup

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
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
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        imported = setup.imported
    }
    val steps = setupSteps(imported)
    val index = steps.indexOf(step)
    fun move(next: SetupStep, guest: Boolean = setup.guest) {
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
    SetupFrame(step, index, steps.size, ::back, {
        when {
            step == SetupStep.ACCOUNT && !youtube.isConnected -> login("youtube")
            else -> next()
        }
    }, busy, youtube.isConnected) { page ->
        when (page) {
            SetupStep.WELCOME -> Welcome(imported) {
                val intent = Intent(context, SettingsFileActivity::class.java).setAction(SettingsFileActivity.IMPORT)
                launchSafely(picker, intent, context)
            }
            SetupStep.ACCOUNT -> Account(youtube.isConnected, youtube.accountName) { next(guest = true) }
            SetupStep.SERVICES -> Services(vm) { login("spotify") }
            SetupStep.TASTE, SetupStep.ARTISTS -> Taste(setup, page == SetupStep.ARTISTS)
            SetupStep.APPEARANCE, SetupStep.PLAYER -> PlayerPreview(vm, page == SetupStep.PLAYER)
            SetupStep.ACCESS -> Access()
        }
    }
}
