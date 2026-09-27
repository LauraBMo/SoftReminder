package com.softreminders

import android.app.AlarmManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.softreminders.ui.theme.SoftReminderTheme
import com.softreminders.ui.theme.SoftTheme
import kotlinx.coroutines.launch
import com.softreminders.data.Reminder
import com.softreminders.ui.MainViewModel
import com.softreminders.ui.components.ExactTimingDialog
import com.softreminders.ui.rememberNow
import com.softreminders.ui.screens.AddEditScreen
import com.softreminders.ui.screens.HomeScreen
import com.softreminders.widget.SoftReminderProvider
import com.softreminders.widget.Ticker
import com.softreminders.widget.WidgetAsk

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Read on every creation and NOT consumed here, so a rotation shows the
        // same thing rather than swallowing the offer. It is settled only when the
        // user acts on it or the permission is already held.
        val offerExactAlarms = exactAlarmsMissing() && WidgetAsk.isPending(this)
        if (!exactAlarmsMissing()) WidgetAsk.clear(applicationContext)
        setContent {
            SoftReminderTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = SoftTheme.colors.page) {
                    SoftReminderApp(
                        offerExactAlarms = offerExactAlarms,
                        onAllowExactAlarms = ::openExactAlarmSettings,
                        // Settle the ask on "Not now" / Back / tap-outside too, so
                        // the offer does not come back on the next launch. Allow
                        // clears the same flag inside openExactAlarmSettings.
                        onDismissExactAlarms = { WidgetAsk.clear(applicationContext) },
                    )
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

    /**
     * Push a full widget repaint on the way out, so the home screen is correct the
     * moment the user arrives at it.
     *
     * The rows tick every second, but that clock only exists while this app is in
     * front of the user — the widget's whole job is to be right when the app is
     * closed, and there nothing of ours is running. An automatic colour crossing is
     * not a mutation, so it never reaches `ReminderStore.commit`'s refresh, and the
     * only other repaint levers are the boundary alarm (inexact: up to an hour late,
     * rate-limited in Doze) and the widget's 30-minute updatePeriodMillis net. So a
     * crossing that happens while this activity is open would otherwise sit
     * unpainted for up to half an hour after the user swipes home.
     *
     * Called SYNCHRONOUSLY, deliberately. A full push is a handful of small binder
     * calls, and doing it inline means it is guaranteed to finish before this
     * activity's teardown lets the process be reclaimed — a coroutine launch here
     * could be killed unrun. The neighbouring [onStart] does its binder work on the
     * main thread for the same reason.
     */
    override fun onStop() {
        super.onStop()
        SoftReminderProvider.refreshAll(applicationContext)
    }

    /**
     * True when exact alarms are gated AND not held. Below API 31 there is no such
     * permission to request and the platform grants exact alarms unconditionally,
     * so this is false there — the case [useExactAlarms] spells out.
     */
    private fun exactAlarmsMissing(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val am = getSystemService(AlarmManager::class.java) ?: return false
        return !am.canScheduleExactAlarms()
    }

    /**
     * The act of asking: the system settings screen, which is the only place this
     * special app access can be granted. There is no runtime dialog for it, so this
     * is all an app can do.
     *
     * Settles the offer FIRST, so backing out without granting counts as declining
     * and the line does not come straight back. Adding a widget again re-arms it,
     * and that is the deliberate re-ask path.
     */
    private fun openExactAlarmSettings() {
        WidgetAsk.clear(applicationContext)
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (_: ActivityNotFoundException) {
            // Some builds ship without that settings screen. The inexact path is
            // the default and needs no permission, so there is nothing to report
            // and nothing lost.
        }
    }
}

@Composable
fun SoftReminderApp(
    vm: MainViewModel = viewModel(),
    offerExactAlarms: Boolean = false,
    onAllowExactAlarms: () -> Unit = {},
    onDismissExactAlarms: () -> Unit = {},
) {
    val reminders by vm.reminders.collectAsStateWithLifecycle()
    val now = rememberNow(reminders)
    // Saved, not merely remembered. Rotation recreates the activity, and a plain
    // `remember` here dismissed the whole add/edit screen back to the list before
    // AddEditScreen's own state could matter - so saving the fields inside that
    // screen alone would have changed nothing on the phone.
    // The target is saved as its ID, never the Reminder object: the object is not
    // Bundle-friendly, and the store's update() reads only the id.
    var showScreen by rememberSaveable { mutableStateOf(false) }
    var editTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editTarget: Reminder? = editTargetId?.let { id -> reminders.firstOrNull { it.id == id } }
    // What the screen is FOR is the saved id, not what it resolves to. An edit
    // whose reminder no longer resolves (deleted from a split-screen session, say)
    // must CLOSE rather than fall through to add mode, which would quietly turn a
    // restored edit into a duplicate.
    val editing = editTargetId != null
    // Plain `remember`, deliberately, beside the saved two above: the offer is
    // re-derived from `offerExactAlarms` on every creation, so rotating with it
    // outstanding shows the dialog again instead of swallowing it, and declining
    // clears the offer itself. Saving this would freeze one of those answers at
    // rotation time.
    var showExactAsk by remember { mutableStateOf(offerExactAlarms) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun toast(message: String) = scope.launch {
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(message)
    }
    fun closeScreen() {
        showScreen = false
        editTargetId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        HomeScreen(
            reminders = reminders,
            now = now,
            onReset = { vm.reset(it); toast("Reset") },
            onPause = { vm.pause(it); toast("Paused") },
            onResume = { vm.resume(it); toast("Reactivated") },
            onDelete = { vm.delete(it); toast("Deleted") },
            onAdd = { editTargetId = null; showScreen = true },
            onEdit = { editTargetId = it.id; showScreen = true },
            onDuplicate = { vm.duplicate(it); toast("Duplicated") },
            // The mode deliberately STAYS OPEN after either action, so several can
            // be done in one visit; Done (or back) is how it ends. The toast is the
            // confirmation that the tap landed, since in this mode nothing on the
            // row changes colour to say so.
            onUndoReset = { vm.undoReset(it); toast("Reset undone") },
            onMove = { id, to -> vm.move(id, to) },
        )

        // Theme-inverted snackbar - dark on cream by day, cream on dark at night - above
        // the FAB. Its LIGHT appearance is unchanged, deliberately.
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) { data ->
            Snackbar(containerColor = SoftTheme.colors.text, contentColor = SoftTheme.colors.page) { Text(data.visuals.message) }
        }

        // The exact-timing offer, shown once per widget the user adds. An
        // AlertDialog lives in its own window, so unlike the add/edit screen below
        // it does NOT depend on being the last child of this Box.
        if (showExactAsk) {
            ExactTimingDialog(
                onAllow = { showExactAsk = false; onAllowExactAlarms() },
                onDismiss = { showExactAsk = false; onDismissExactAlarms() },
            )
        }

        // Last child of the Box, so it covers both the list and the snackbar. The
        // order did not matter while this was a ModalBottomSheet — a sheet lives in
        // its own window and floats above its caller regardless. A full screen is
        // ordinary content, so being last is what puts it on top.
        // Nothing is painted while an edit has not resolved yet, which also covers
        // the moment after a process-death restore if the list has not arrived.
        if (showScreen && (!editing || editTarget != null)) {
            AddEditScreen(
                reminder = editTarget,
                onSave = { text, durationMinutes, orangeThreshold, elapsedMs, steadyCycle ->
                    val target = editTarget
                    if (editing && target != null) {
                        vm.update(target, text, durationMinutes, orangeThreshold, steadyCycle)
                        // Only a moved slider restages the countdown ("when needed");
                        // an untouched edit (elapsedMs == null) leaves the anchor alone.
                        if (elapsedMs != null) vm.restoreElapsed(target.id, elapsedMs)
                    } else {
                        vm.add(text, durationMinutes, orangeThreshold, elapsedMs ?: 0L, steadyCycle)
                    }
                    closeScreen()
                    toast(if (editing) "Updated" else "Added")
                },
                onDelete = {
                    editTarget?.let { vm.delete(it.id) }
                    closeScreen()
                    toast("Deleted")
                },
                onCancel = ::closeScreen,
            )
        }
    }
}
