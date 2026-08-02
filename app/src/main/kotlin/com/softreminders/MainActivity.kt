package com.softreminders

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.softreminders.ui.theme.Ink
import kotlinx.coroutines.launch
import com.softreminders.data.Reminder
import com.softreminders.ui.MainViewModel
import com.softreminders.ui.rememberNow
import com.softreminders.ui.screens.AddEditSheet
import com.softreminders.ui.screens.HomeScreen
import com.softreminders.ui.theme.Paper
import com.softreminders.ui.theme.SoftReminderTheme
import com.softreminders.widget.Ticker

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SoftReminderTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = Paper) {
                    SoftReminderApp()
                }
            }
        }
    }

    /**
     * Re-arm the boundary tick on every entry, not just a cold start. The alarm
     * chain can be broken by Doze or app-standby while the app sits in the
     * background; opening the app is the strongest signal we have that the user
     * expects correct colors, and onCreate alone missed every warm resume.
     */
    override fun onStart() {
        super.onStart()
        Ticker.scheduleNextBoundary(applicationContext)
    }
}

@Composable
fun SoftReminderApp(vm: MainViewModel = viewModel()) {
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val now = rememberNow(reminders)
    var showSheet by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<Reminder?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun toast(message: String) = scope.launch {
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(message)
    }
    fun closeSheet() {
        showSheet = false
        editTarget = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeScreen(
            reminders = reminders,
            now = now,
            onReset = { vm.reset(it); toast("Reset") },
            onPause = { vm.pause(it); toast("Paused") },
            onResume = { vm.resume(it); toast("Reactivated") },
            onDelete = { vm.delete(it); toast("Deleted") },
            onAdd = { editTarget = null; showSheet = true },
            onEdit = { editTarget = it; showSheet = true },
        )

        // Paper-on-ink snackbar, above the FAB.
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { data ->
            Snackbar(containerColor = Ink, contentColor = Paper) { Text(data.visuals.message) }
        }
    }

    if (showSheet) {
        AddEditSheet(
            reminder = editTarget,
            onSave = { text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle ->
                val target = editTarget
                if (target == null) {
                    vm.add(text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle)
                } else {
                    vm.update(target, text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle)
                }
                closeSheet()
                toast(if (target == null) "Added" else "Updated")
            },
            onDelete = {
                editTarget?.let { vm.delete(it.id) }
                closeSheet()
                toast("Deleted")
            },
            onCancel = ::closeSheet,
        )
    }
}
