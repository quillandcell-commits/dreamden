package com.quillandcell.den128.ui.player

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.remember
import androidx.compose.foundation.selection.toggleable
import com.quillandcell.den128.ui.common.InitialFocus
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import com.quillandcell.den128.ui.common.focusOutline
import com.quillandcell.den128.ui.common.launchSafely
import android.app.Activity
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.FilterChip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.quillandcell.den128.input.ExtraButton
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quillandcell.den128.core.GameOptions
import com.quillandcell.den128.core.PadType
import com.quillandcell.den128.ui.common.GameOptionSection
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import com.quillandcell.den128.core.ShaderPreset
import com.quillandcell.den128.core.AspectMode
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.quillandcell.den128.den128
import com.quillandcell.den128.input.Controls
import com.quillandcell.den128.input.GamepadRouter
import com.quillandcell.den128.ui.common.EmulatorSurface
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(gameId: Long, onExit: () -> Unit, resume: Boolean = false) {
    val app = LocalContext.current.den128
    // Scoped to this back-stack entry (AppRoot): a fresh ViewModel for every launch.
    val vm: PlayerViewModel = viewModel { PlayerViewModel(app, gameId, resume) }
    val state by vm.state.collectAsStateWithLifecycle()
    val controls by vm.controls.collectAsStateWithLifecycle()
    val exit = { vm.exit(); onExit() }
    val view = LocalView.current

    // Back opens the menu while playing, so a stray swipe never quits. Back again closes the menu
    // (the sheet handles that itself); leaving is "Exit to library" in the menu.
    BackHandler {
        when {
            state.resumePrompt != null -> vm.answerResume(false)
            state.statesOpen -> vm.closeStates()
            state.cheatsOpen -> vm.closeCheats()
            state.editingLayout -> vm.finishEditLayout()
            state.menuOpen -> vm.closeMenu()
            !state.running -> exit()
            else -> vm.openMenu()
        }
    }
    LifecycleStartEffect(Unit) {
        vm.onVisible(true)
        onStopOrDispose { vm.onVisible(false) }
    }
    // Physical controllers: MainActivity -> GamepadRouter -> this game while it's on screen.
    DisposableEffect(vm) {
        val handler: (android.view.InputEvent) -> Boolean = vm::onInputEvent
        GamepadRouter.handler = handler
        onDispose { if (GamepadRouter.handler === handler) GamepadRouter.handler = null }
    }
    ImmersiveMode()
    // Controller players may not touch the screen for a long time: don't let it dim/lock.
    DisposableEffect(state.running) {
        view.keepScreenOn = state.running
        onDispose { view.keepScreenOn = false }
    }

    val showTouch = state.running && (state.touchOverride ?: !(controls.hideWithController && state.pads.isNotEmpty()))
    val touchStyle = TouchStyle(
        arcade = controls.arcadeTouch || state.padType == PadType.ARCADE_STICK,
        secondStick = state.padType.extended,
    )
    // Light gun: overlay pixels -> fraction of the emulator surface (they differ around cutouts).
    val surfaceBox = remember { floatArrayOf(0f, 0f, 1f, 1f) }
    val overlayAt = remember { floatArrayOf(0f, 0f) }
    val gun = state.padType == PadType.LIGHT_GUN
    val onAim: ((androidx.compose.ui.geometry.Offset?) -> Unit)? = if (!gun) null else { p ->
        vm.onAim(p?.let { (it.x + overlayAt[0] - surfaceBox[0]) / surfaceBox[2] to (it.y + overlayAt[1] - surfaceBox[1]) / surfaceBox[3] })
    }
    val surfaceMod = Modifier.onGloballyPositioned {
        val r = it.positionInRoot(); surfaceBox[0] = r.x; surfaceBox[1] = r.y
        surfaceBox[2] = it.size.width.toFloat().coerceAtLeast(1f); surfaceBox[3] = it.size.height.toFloat().coerceAtLeast(1f)
    }
    val overlayMod = Modifier.onGloballyPositioned { val r = it.positionInRoot(); overlayAt[0] = r.x; overlayAt[1] = r.y }
    // Portrait: the overlay sits below the picture, so the picture itself listens for the finger.
    val pictureTouch = if (!gun) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val p = awaitPointerEvent().changes.firstOrNull { it.pressed }?.position
                vm.onAim(p?.let { it.x / size.width.coerceAtLeast(1) to it.y / size.height.coerceAtLeast(1) })
            }
        }
    }
    val haptic = { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); Unit }

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val landscape = maxWidth > maxHeight
        if (showTouch && !landscape) {
            // Portrait: game on top, controls in the space below it.
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().safeDrawingPadding().aspectRatio(4f / 3f)) {
                    EmulatorSurface(vm::onSurface, Modifier.fillMaxSize())
                    if (gun) Box(Modifier.fillMaxSize().then(pictureTouch))
                }
                TouchController(
                    controls = controls, landscape = false, layout2 = touchStyle, editing = state.editingLayout,
                    onState = vm::onTouchState, onHaptic = haptic,
                    onMoveGroup = { g, dx, dy -> vm.moveGroup(false, g, dx, dy) }, onMoveFinished = vm::persistControls,
                    modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
                )
            }
        } else {
            EmulatorSurface(vm::onSurface, Modifier.fillMaxSize().then(surfaceMod))
            if (!showTouch && gun) Box(Modifier.fillMaxSize().then(pictureTouch))
            if (showTouch) TouchController(
                controls = controls, landscape = true, layout2 = touchStyle, editing = state.editingLayout,
                onState = vm::onTouchState, onAim = onAim, onHaptic = haptic,
                onMoveGroup = { g, dx, dy -> vm.moveGroup(true, g, dx, dy) }, onMoveFinished = vm::persistControls,
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars)).then(overlayMod),
            )
        }

        val unzip = state.unzipping
        if (unzip != null && state.loading) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large,
                modifier = Modifier.align(Alignment.Center).padding(32.dp),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Unzipping ${state.title.ifEmpty { "game" }}…", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator(progress = { unzip }, modifier = Modifier.fillMaxWidth())
                    Text("${(unzip * 100).toInt()}% · first launch only — next time it starts instantly.",
                        style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = exit, modifier = Modifier.align(Alignment.End).focusOutline()) { Text("Cancel") }
                }
            }
        } else if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center))

        if (state.running && !state.editingLayout) FilledIconButton(
            onClick = vm::openMenu,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.45f)),
            // Portrait: in the corners below the picture, so nothing covers the game.
            modifier = Modifier.align(if (landscape) Alignment.TopEnd else Alignment.BottomEnd).safeDrawingPadding().padding(8.dp).focusOutline(),
        ) { Icon(Icons.Filled.MoreVert, contentDescription = "Menu", tint = Color.White) }

        if (state.running && controls.showFps && !state.editingLayout) Text(
            "%.0f fps".format(state.fps), color = Color.White, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = if (landscape) 64.dp else 12.dp)
                .background(Color.Black.copy(alpha = 0.45f), MaterialTheme.shapes.small)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )

        if (state.running && !state.editingLayout) {
            // Landscape: in the black bar, just right of the L trigger.
            SpeedButtons(
                state = state, rewindOn = controls.rewind, ffSpeed = controls.ffSpeed,
                onRewind = vm::setRewinding, onFastForward = { vm.setFastForward(!state.fastForward) },
                modifier = if (landscape) Modifier.align(Alignment.TopStart).safeDrawingPadding()
                    .padding(start = if (showTouch) (116 * controls.scale).dp else 8.dp, top = 8.dp)
                else Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(8.dp),
            )
            if (controls.quickButtons) {
                val save = @Composable { HudChip("Save", "Quick save to slot 1", { vm.quickSave() }) }
                val load = @Composable { HudChip("Load", "Quick load slot 1", { vm.quickLoad() }) }
                if (landscape) Row(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) { save(); load() }
                else Column(Modifier.align(Alignment.BottomEnd).safeDrawingPadding().padding(end = 8.dp, bottom = 64.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.End) { save(); load() }
            }
        }

        if (state.editingLayout) EditLayoutBar(
            onReset = { vm.resetLayout(landscape) }, onDone = vm::finishEditLayout,
            modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(8.dp),
        )

        state.message?.let { msg ->
            LaunchedEffect(msg) { delay(2200); vm.messageShown() }
            Text(msg, color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.Center).padding(24.dp)
                    .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 12.dp, vertical = 6.dp))
        }
    }

    if (state.menuOpen) {
        ModalBottomSheet(onDismissRequest = vm::closeMenu, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            GameMenu(state, controls, vm, exit)
        }
    }

    if (state.cheatsOpen) {
        ModalBottomSheet(onDismissRequest = vm::closeCheats, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            CheatsSheet(state, vm)
        }
    }

    if (state.statesOpen) {
        ModalBottomSheet(onDismissRequest = vm::closeStates, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            SaveStatesSheet(state, vm)
        }
    }

    state.resumePrompt?.takeIf { !state.resumeSilently }?.let { auto ->
        val continueFocus = remember { FocusRequester() }
        InitialFocus(continueFocus)
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Continue where you left off?") },
            text = { Text("Saved " + android.text.format.DateUtils.getRelativeTimeSpanString(auto.createdAt) + ".") },
            confirmButton = { TextButton(modifier = Modifier.focusOutline().focusRequester(continueFocus), onClick = { vm.answerResume(true) }) { Text("Continue") } },
            dismissButton = { TextButton(modifier = Modifier.focusOutline(), onClick = { vm.answerResume(false) }) { Text("Start over") } },
        )
    }

    state.error?.let { msg ->
        AlertDialog(
            onDismissRequest = exit,
            confirmButton = { TextButton(modifier = Modifier.focusOutline(), onClick = exit) { Text("Back to library") } },
            title = { Text("Can't start game") },
            text = { Text(msg) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun GameMenu(state: PlayerUiState, controls: Controls, vm: PlayerViewModel, exit: () -> Unit) {
    val ctx = LocalContext.current
    val defaults = remember(controls.gameDefaults) { GameOptions.parse(controls.gameDefaults) }
    val resumeFocus = remember { FocusRequester() }
    InitialFocus(resumeFocus)   // controller players land on Resume; D-pad scrolls the rest
    val exportCard = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        it?.let(vm::exportMemoryCard)
    }
    val importCard = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(vm::importMemoryCard) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(state.title, style = MaterialTheme.typography.titleLarge)
        Text("%.1f fps".format(state.fps), style = MaterialTheme.typography.labelMedium)
        FilledTonalButton(onClick = vm::closeMenu, modifier = Modifier.focusOutline().focusRequester(resumeFocus).fillMaxWidth()) { Text("Resume") }

        HorizontalDivider()
        Text("Save states", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { vm.quickSaveAndResume() }, modifier = Modifier.focusOutline().weight(1f)) { Text("Quick save") }
            OutlinedButton(onClick = { vm.quickLoadAndResume() }, modifier = Modifier.focusOutline().weight(1f)) { Text("Quick load") }
        }
        FilledTonalButton(onClick = vm::openStates, modifier = Modifier.focusOutline().fillMaxWidth()) {
            Text("All save states (${state.states.size})")
        }

        OutlinedButton(onClick = vm::openCheats, modifier = Modifier.focusOutline().fillMaxWidth()) {
            val on = state.cheats.count { it.enabled }
            Text(if (on > 0) "Cheats ($on on)" else "Cheats…")
        }

        HorizontalDivider()
        Text("Speed", style = MaterialTheme.typography.titleSmall)
        ToggleRow("Fast-forward", state.fastForward) { vm.setFastForward(it) }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val speeds = listOf(2, 3, 4)
            speeds.forEachIndexed { i, x ->
                SegmentedButton(modifier = Modifier.focusOutline(8), selected = controls.ffSpeed == x, onClick = { vm.setFastForwardSpeed(x) },
                    shape = SegmentedButtonDefaults.itemShape(i, speeds.size),
                ) { Text("$x×") }
            }
        }
        ToggleRow("Rewind (hold ⏪)", controls.rewind) { vm.setRewindEnabled(it) }
        Text("Goes back in half-second steps. Needs a fast phone and about 250 MB of free memory.", style = MaterialTheme.typography.bodySmall)
        ToggleRow("Show FPS counter", controls.showFps) { vm.setShowFps(it) }

        listOf(GameOptions.Section.PICTURE, GameOptions.Section.SPEED, GameOptions.Section.GAME, GameOptions.Section.CARD).forEach { sec ->
            HorizontalDivider()
            GameOptionSection(sec, picked = { o -> GameOptions.effective(o, state.options, defaults) }, onPick = vm::setGameOption)
        }
        Text("These are saved for this game only. Your defaults for every game are in Settings.", style = MaterialTheme.typography.bodySmall)
        if (state.options.isNotEmpty()) TextButton(onClick = vm::clearGameOptions, modifier = Modifier.focusOutline()) { Text("Use my defaults for this game") }

        HorizontalDivider()
        Text("Screen", style = MaterialTheme.typography.titleSmall)
        Text("Screen filter", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ShaderPreset.entries.forEachIndexed { i, p ->
                SegmentedButton(modifier = Modifier.focusOutline(8), selected = state.shader == p, onClick = { vm.setShader(p) },
                    shape = SegmentedButtonDefaults.itemShape(i, ShaderPreset.entries.size),
                ) { Text(p.label) }
            }
        }
        ToggleRow("Smooth pixels", controls.smooth) { vm.setSmooth(it) }
        Text("Picture size", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AspectMode.entries.forEachIndexed { i, m ->
                SegmentedButton(modifier = Modifier.focusOutline(8), selected = controls.aspect == m.name, onClick = { vm.setAspect(m) },
                    shape = SegmentedButtonDefaults.itemShape(i, AspectMode.entries.size),
                ) { Text(when (m) { AspectMode.ORIGINAL -> "Original"; AspectMode.STRETCH -> "Stretch"; AspectMode.INTEGER -> "Integer" }) }
            }
        }

        HorizontalDivider()
        Text("Memory card", style = MaterialTheme.typography.titleSmall)
        Text("Back up or move this game's saves. Works with cards from Flycast, RetroArch and Redream (.bin, .vmu).",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { exportCard.launchSafely(ctx, vm.exportName()) }, modifier = Modifier.focusOutline().weight(1f)) { Text("Export…") }
            OutlinedButton(onClick = { importCard.launchSafely(ctx, arrayOf("*/*")) }, modifier = Modifier.focusOutline().weight(1f)) { Text("Import…") }
        }

        if (state.discCount > 1) {
            HorizontalDivider()
            Text("Swap disc", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in 0 until state.discCount) {
                    if (i == state.currentDisc) {
                        FilledTonalButton(modifier = Modifier.focusOutline(), onClick = {}, enabled = false) { Text("Disc ${i + 1} ✓") }
                    } else {
                        FilledTonalButton(modifier = Modifier.focusOutline(), onClick = { vm.swapDisc(i) }) { Text("Disc ${i + 1}") }
                    }
                }
            }
            Text("Swap when the game asks for the next disc.", style = MaterialTheme.typography.bodySmall)
        }

        HorizontalDivider()
        Text("Controller", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PadType.entries.forEach { t ->
                FilterChip(selected = state.padType == t, onClick = { vm.setPadType(t) }, label = { Text(t.label) }, modifier = Modifier.focusOutline())
            }
        }
        Text(state.padType.help, style = MaterialTheme.typography.bodySmall)
        ToggleRow("Stick also works as D-pad", controls.stickAsDpad) { v -> vm.updateControls { it.copy(stickAsDpad = v) } }
        ToggleRow("D-pad also works as stick", controls.dpadAsStick) { v -> vm.updateControls { it.copy(dpadAsStick = v) } }
        val p1 = state.pads.firstOrNull { it.port == 0 }
        ToggleRow(
            if (p1 != null) "Nintendo layout for ${p1.name}" else "Nintendo layout (swap A/B and X/Y)",
            controls.forDevice(p1?.descriptor).nintendoLayout,
        ) { vm.setNintendoLayout(it) }
        Text("Turn on if Confirm/Cancel feel swapped on a Switch Pro or 8BitDo controller in Switch mode. " +
            (if (p1 != null) "Saved for this controller only. " else "") +
            "Remap individual buttons in Settings.", style = MaterialTheme.typography.bodySmall)
        if (state.pads.isEmpty()) {
            Text("No controller connected — pair one over Bluetooth or plug in USB, it's detected automatically.",
                style = MaterialTheme.typography.bodySmall)
        } else {
            state.pads.forEach { Text("🎮 Player ${it.port + 1}: ${it.name}", style = MaterialTheme.typography.bodyMedium) }
            Text("Up to 4 players. Hotkeys (hold Select): Start this menu · right trigger fast-forward · left trigger rewind · " +
                "R1 quick save · L1 quick load. Home/Back also open this menu; B closes it.", style = MaterialTheme.typography.bodySmall)
        }

        HorizontalDivider()
        Text("Touch controls", style = MaterialTheme.typography.titleSmall)
        val autoVisible = !(controls.hideWithController && state.pads.isNotEmpty())
        ToggleRow("Show touch controls", state.touchOverride ?: autoVisible) { vm.setTouchVisible(it) }
        ToggleRow("Hide when a controller is connected", controls.hideWithController) { v -> vm.updateControls { it.copy(hideWithController = v) } }
        ToggleRow("Show C and Z buttons", controls.arcadeTouch) { v -> vm.updateControls { it.copy(arcadeTouch = v) } }
        ToggleRow("Haptic feedback", controls.haptics) { v -> vm.updateControls { it.copy(haptics = v) } }
        ToggleRow("Rumble on phone", controls.rumbleOnPhone) { v -> vm.updateControls { it.copy(rumbleOnPhone = v) } }
        ToggleRow("Quick Save / Load buttons (slot 1)", controls.quickButtons) { v -> vm.updateControls { it.copy(quickButtons = v) } }
        Text("Opacity", style = MaterialTheme.typography.labelLarge)
        Slider(value = controls.opacity, onValueChange = { v -> vm.previewControls { it.copy(opacity = v) } },
            onValueChangeFinished = vm::persistControls, valueRange = 0.2f..1f)
        Text("Size", style = MaterialTheme.typography.labelLarge)
        Slider(value = controls.scale, onValueChange = { v -> vm.previewControls { it.copy(scale = v) } },
            onValueChangeFinished = vm::persistControls, valueRange = 0.7f..1.4f)
        Text("Extra button", style = MaterialTheme.typography.labelLarge)
        Text("Adds one on-screen button that presses a combo, or repeats a button fast while you hold it (turbo).",
            style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExtraButton.entries.forEach { b ->
                FilterChip(modifier = Modifier.focusOutline(), selected = controls.extraButton == b, onClick = { vm.setExtraButton(b) }, label = { Text(b.label) })
            }
        }
        OutlinedButton(onClick = vm::startEditLayout, modifier = Modifier.focusOutline().fillMaxWidth()) { Text("Edit layout…") }

        HorizontalDivider()
        OutlinedButton(onClick = vm::reset, modifier = Modifier.focusOutline().fillMaxWidth()) { Text("Reset game") }
        OutlinedButton(onClick = exit, modifier = Modifier.focusOutline().fillMaxWidth()) { Text("Exit to library") }
    }
}

/** ⏪ hold-to-rewind and ⏩ fast-forward toggle, kept off the picture. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedButtons(
    state: PlayerUiState, rewindOn: Boolean, ffSpeed: Int,
    onRewind: (Boolean) -> Unit, onFastForward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rewindOn) Surface(
            color = if (state.rewinding) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .semantics {
                    contentDescription = "Rewind, hold to go back in time"
                    role = Role.Button
                    stateDescription = if (state.rewinding) "Rewinding" else ""
                }
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        onRewind(true)
                        try { tryAwaitRelease() } finally { onRewind(false) }
                    })
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("⏪", color = Color.White, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).clearAndSetSemantics {})
            }
        }
        Surface(
            color = if (state.fastForward) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
            shape = MaterialTheme.shapes.extraLarge,
            onClick = onFastForward,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics {
                contentDescription = "Fast-forward $ffSpeed times"
                stateDescription = if (state.fastForward) "On" else "Off"
            },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(if (state.fastForward) "⏩ $ffSpeed×" else "⏩", color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).clearAndSetSemantics {})
            }
        }
    }
}

@Composable
private fun HudChip(label: String, description: String, onClick: () -> Unit) {
    Surface(
        color = Color.Black.copy(alpha = 0.45f),
        shape = MaterialTheme.shapes.extraLarge,
        onClick = onClick,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = description },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).clearAndSetSemantics {})
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    // The whole row is one toggle: a bigger touch target, and one D-pad stop that A flips.
    Row(
        Modifier.fillMaxWidth().focusOutline(12)
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun EditLayoutBar(onReset: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, tonalElevation = 4.dp) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Drag controls to move them", style = MaterialTheme.typography.labelLarge)
            TextButton(modifier = Modifier.focusOutline(), onClick = onReset) { Text("Reset") }
            FilledTonalButton(modifier = Modifier.focusOutline(), onClick = onDone) { Text("Done") }
        }
    }
}

@Composable
private fun ImmersiveMode() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()?.window ?: return@DisposableEffect onDispose { }
        val ctl = WindowCompat.getInsetsController(window, view)
        ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctl.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { ctl.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
