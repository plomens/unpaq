// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright 2026, Unbolt Inc.

package com.unbolt.unpaq.ui

import com.unbolt.suite.SuiteMotion

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.unbolt.unpaq.R
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unbolt.unpaq.Haptics
import com.unbolt.unpaq.BuildConfig
import com.unbolt.unpaq.SuiteLink
import com.unbolt.unpaq.DropBus
import com.unbolt.unpaq.data.Catalogue
import com.unbolt.unpaq.data.CommunityStore
import com.unbolt.unpaq.data.PackArchive
import com.unbolt.unpaq.data.PackEntry
import com.unbolt.unpaq.data.StoreRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One tab per host shelf plus a Store on the far right.
 *
 * Each shelf shows only the packs that declare that host in their `hosts` array and whose
 * `minHost` floor the installed host can meet — the same gate every host enforces on import,
 * surfaced up front so a user never taps "apply" on a pack that would be refused.
 */
private enum class Destination(val label: String, val hostId: String?) {
    POLYQON("PolyQon", "polyqon-app"),
    MANAGER("Manager", "unbolt-manager"),
    HOME("Home", "unbolt-home"),
    STORE("Store", null),
    // Hub left the dock: it renders no pack of its own, so a shelf
    // for it was a tab with nothing to customise. More took the slot.
    MORE("More", null);

    companion object {
        fun shelves() = listOf(POLYQON, MANAGER, HOME)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
    @Suppress("UnusedContentLambdaTargetStateParameter")
@Composable
fun UnpaqApp(deepLinkPackId: String? = null) {
    val context = LocalContext.current
    val repo = remember { StoreRepository(context) }
    val community = remember { CommunityStore(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var destination by remember { mutableStateOf(Destination.STORE) }
    var catalogue by remember { mutableStateOf<Catalogue?>(null) }
    // Empty until the first IO pass fills it: reading and validating every stored archive is
    // disk work, and it used to happen on the main thread before the first frame.
    var installed by remember { mutableStateOf(emptyList<StoreRepository.InstalledPack>()) }
    val importTick = DropBus.tick
    var posts by remember { mutableStateOf(community.posts()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var openPack by remember { mutableStateOf<StoreRepository.InstalledPack?>(null) }
    var showAppearance by remember { mutableStateOf(false) }
    var showTutorial by remember { mutableStateOf(false) }
    // First install only: the tour shows itself once, then lives under More.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (!Tutorial.seen(context)) showTutorial = true
    }
    // Null while the first read is in flight; set when both the bundled and the published
    // catalogue fail to parse, so the screen can say so instead of claiming to still load.
    var catalogueError by remember { mutableStateOf<String?>(null) }
    var catalogueTick by remember { mutableIntStateOf(0) }

    fun refresh() {
        installed = repo.installed()
        posts = community.posts()
    }
    LaunchedEffect(importTick) {
        if (importTick > 0L) refresh()
    }

    LaunchedEffect(catalogueTick) {
        catalogueError = null
        val loaded = withContext(Dispatchers.IO) { runCatching { repo.catalogue() } }
        // Render what we have first, then let the published list land in the background.
        catalogue = loaded.getOrNull()
        catalogueError = loaded.exceptionOrNull()?.let { it.message ?: it::class.java.simpleName }
        installed = withContext(Dispatchers.IO) { repo.installed() }
        withContext(Dispatchers.IO) { runCatching { repo.refreshCatalogue() } }
            .getOrNull()
            ?.let { fetched ->
                if (fetched.packs.isNotEmpty()) catalogue = fetched
            }
    }

    fun say(message: String) { scope.launch { snackbar.showSnackbar(message) } }

    // A .ubpack picked from storage goes through the same validator as a download.
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "import"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                readCapped(context, uri, PackArchive.MAX_BYTES)?.let { repo.install(it) }
            }
            busy = null
            when (result) {
                is StoreRepository.InstallResult.Ok -> {
                    refresh(); Haptics.success(context)
                    say("${result.pack.name} ${result.pack.version} added")
                }
                is StoreRepository.InstallResult.Rejected -> {
                    Haptics.click(context)
                    say("Refused: ${result.errors.firstOrNull() ?: "invalid pack"}")
                }
                else -> say("Could not read that file")
            }
        }
    }

    // unpaq://pack/<id> opens the pack if installed.
    LaunchedEffect(deepLinkPackId, installed) {
        val id = deepLinkPackId ?: return@LaunchedEffect
        val match = installed.firstOrNull { it.id == id }
        if (match != null) openPack = match
        else if (installed.isNotEmpty()) say("Pack $id is not installed on this device")
    }

    // System back closes a pack detail before it leaves the app.
    BackHandler(enabled = openPack != null) { openPack = null }
    // ...and any host shelf returns to the Store home first, so back never skips two levels.
    BackHandler(enabled = openPack == null && destination != Destination.STORE) {
        destination = Destination.STORE
    }

    fun install(entry: PackEntry) {
        busy = entry.id
        scope.launch {
            val result = withContext(Dispatchers.IO) { repo.download(entry) }
            busy = null
            when (result) {
                is StoreRepository.InstallResult.Ok -> {
                    refresh(); Haptics.success(context)
                    say("${result.pack.name} ${result.pack.version} installed")
                }
                is StoreRepository.InstallResult.Rejected -> {
                    Haptics.click(context)
                    say("Refused: ${result.errors.firstOrNull() ?: "invalid pack"}")
                }
                is StoreRepository.InstallResult.Offline -> {
                    Haptics.click(context)
                    say("Download failed: ${result.detail}")
                }
            }
        }
    }

    fun applyPack(pack: StoreRepository.InstalledPack, host: SuiteLink.Host) {
        val hosts = repo.apply(pack, listOf(host))
        if (hosts.isEmpty()) {
            Haptics.click(context)
            say("${host.label} did not accept the pack")
        } else {
            Haptics.success(context)
            say("Sent to ${host.label}")
        }
    }

    /** A host may receive a pack only when the pack names it and the host meets its floor. */
    fun hostReady(pack: StoreRepository.InstalledPack, host: SuiteLink.Host): Boolean {
        if (host.hostId !in pack.hosts) return false
        val floor = pack.hostMin[host.hostId]
        if (floor.isNullOrEmpty()) return true
        val version = SuiteLink.versionName(context, host.pkg) ?: return true
        return compareSemver(version, floor) >= 0
    }

    fun applyAll(pack: StoreRepository.InstalledPack) {
        val targets = SuiteLink.installedHosts(context).filter { hostReady(pack, it) }
        if (targets.isEmpty()) {
            Haptics.click(context)
            say("No installed host declares ${pack.name}")
            return
        }
        val hosts = repo.apply(pack, targets)
        if (hosts.isEmpty()) {
            Haptics.click(context)
            say("No installed host accepted this pack")
        } else {
            Haptics.success(context)
            say("Sent to " + hosts.joinToString { it.label })
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            FamilyTopBar(
                title = openPack?.name ?: destination.label,
                subtitle = "",
                onAppearance = { showAppearance = true },
                onTutorial = { showTutorial = true },
            )
        },
        bottomBar = {
            PolyQonDock(
                selected = destination,
                onSelect = { destination = it; openPack = null },
            )
        },
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize()) {
            val selected = openPack
            val screenKey = selected?.id ?: destination.name
            AnimatedContent(
                targetState = screenKey,
                transitionSpec = {
                    // Suite motion: same 180/220 in, 120/160 out as Dev/Hub.
                    (fadeIn(tween(SuiteMotion.ENTER_MS)) + slideInHorizontally(tween(SuiteMotion.SLIDE_MS)) { it / 12 })
                        .togetherWith(fadeOut(tween(SuiteMotion.EXIT_MS)) + slideOutHorizontally(tween(SuiteMotion.EXIT_SLIDE_MS)) { -it / 12 })
                },
                label = "screen",
            ) { _ ->
                when {
                    selected != null -> PackDetail(
                        pack = selected,
                        keyFingerprint = repo.keyFingerprint(selected.keyId),
                        canApply = { host -> hostReady(selected, host) },
                        onBack = { openPack = null },
                        onApply = { applyAll(selected) },
                        onApplyTo = { host -> applyPack(selected, host) },
                        onDelete = {
                            repo.delete(selected)
                            // No PACK_REMOVED broadcast: that receipt is the host's too. Unpaq
                            // removing its own stored copy does not change what a host applies.
                            Haptics.click(context)
                            refresh(); openPack = null
                            say("${selected.name} removed")
                        },
                        onShare = { sharePack(context, selected) { say(it) } },
                        onOpenInDev = {
                            if (SuiteLink.openInDev(context, selected.file)) {
                                Haptics.tick(context); say("Opening ${selected.name} in Unbolt Dev")
                            } else {
                                Haptics.click(context); say("Unbolt Dev is not installed")
                            }
                        },
                    )
                    destination == Destination.MORE -> MoreScreen(
                        onShowTutorial = { showTutorial = true },
                        onAppearance = { showAppearance = true },
                    )
                    destination == Destination.STORE -> StoreScreen(
                        catalogue = catalogue,
                        catalogueError = catalogueError,
                        onRetryCatalogue = { catalogueTick++ },
                        installed = installed,
                        installedIds = installed.map { it.id }.toSet(),
                        posts = posts,
                        busy = busy,
                        hostsFor = repo::hostsFor,
                        minHostFor = repo::minHostFor,
                        onInstall = ::install,
                        onImport = { importer.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                        onSubmitPost = { pack, author, note ->
                            community.add(pack.id, pack.name, author, note)
                            posts = community.posts()
                            say("Draft saved on this device")
                        },
                        onLike = { id -> posts = community.toggleLike(id) },
                        onDeletePost = { id -> posts = community.remove(id) },
                    )
                    else -> HostShelf(
                        hostId = destination.hostId.orEmpty(),
                        label = destination.label,
                        catalogue = catalogue,
                        catalogueError = catalogueError,
                        onRetryCatalogue = { catalogueTick++ },
                        installed = installed,
                        installedIds = installed.map { it.id }.toSet(),
                        busy = busy,
                        accent = dockColorFor(destination),
                        hostsFor = repo::hostsFor,
                        onOpen = { openPack = it },
                        onInstall = ::install,
                    )
                }
            }
        }
    }

    if (showAppearance) {
        AppearanceSheet(onDismiss = { showAppearance = false })
    }

    if (showTutorial) {
        TutorialOverlay(unpaqTutorialSteps) {
            Tutorial.markSeen(context)
            showTutorial = false
        }
    }
}

/**
 * Cardless family app bar: no card surface, no shadow, no outline — the title row sits on the
 * page background, with a short accent rule under the headline. Same shape Manager, Dev and
 * Home use (ManagerTopBar), so the four apps read as one product.
 */
@Composable
private fun FamilyTopBar(
    title: String,
    subtitle: String,
    onAppearance: () -> Unit,
    onTutorial: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .padding(vertical = 8.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // Below 400 dp (the test phone zoom lands at ~369 dp) the bar switches to
            // its compact form: no subtitle, a short status chip, a 20 sp title. The chip
            // itself always stays, because it is a suite element (2026-12-07 parity pass).
            val compactBar = maxWidth < 400.dp
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (compactBar) 12.dp else 18.dp,
                        // 12 dp right inset, the same gutter the U mark keeps on
                        // the left in every app.
                        end = 12.dp,
                        top = 8.dp,
                        bottom = 8.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("U", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 16.sp)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = FamilyType.AppTitle.copy(
                            fontSize = if (compactBar) 20.sp else FamilyType.AppTitle.fontSize,
                            letterSpacing = (-0.5).sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier
                            .width(42.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                    // The subtitle is the first thing to go at phone-zoom widths: the
                    // title and the status chip are what a user reads (2026-12-07).
                    if (!compactBar) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            subtitle,
                            style = FamilyType.AppSubtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                BarAction(label = "Tutorial", onClick = onTutorial) {
                    Text(
                        "?",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFFE9EEFF) else Color(0xFF1B2438),
                    )
                }
                PolyQonThemeButton(
                    dark = when (Appearance.mode) {
                        "dark", "amoled" -> true
                        "light" -> false
                        else -> isSystemInDarkTheme()
                    },
                    mode = Appearance.mode,
                    onClick = {
                        val next = when (Appearance.mode) {
                            "dark", "amoled" -> "light"
                            "light" -> "system"
                            else -> "dark"
                        }
                        Appearance.updateMode(next)
                    },
                )
            }
        }
    }
}

/** 44 dp family bar action (Manager's `actionSize`), with a spoken label. */
@Composable
private fun BarAction(
    label: String,
    onClick: () -> Unit,
    onClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (dark) Color(0x0FFFFFFF) else Color(0x0D000000))
            .border(1.dp, if (dark) Color(0xFF36415C) else Color(0xFFD9DCE3), RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = Color(0x33FFFFFF)),
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * Appearance, the way Manager exposes it: one sheet, three stored knobs. Unpaq already stored
 * preset and density and had no way to reach them from the UI.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceSheet(onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dark = when (Appearance.mode) {
        "dark", "amoled" -> true
        "light" -> false
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val edge = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val card = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.appearance), style = FamilyType.SectionHeading, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    stringResource(R.string.appearance_scope_note),
                    style = FamilyType.Body,
                    color = muted,
                )
            }

            // Theme — the same four choices, in the same order the suite uses.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mode), style = FamilyType.SubHeading, color = muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Appearance.modes().forEach { (id, label) ->
                        val sel = Appearance.mode == id
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (sel) accent.copy(alpha = 0.18f) else card)
                                .border(1.dp, if (sel) accent else edge, RoundedCornerShape(12.dp))
                                .clickable { Appearance.updateMode(id) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (sel) accent else muted,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Suite palette — identical six skins and the same swatch card as Hub, Door,
            // Dev and Manager, so a preset picked anywhere looks the same everywhere.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.palette), style = FamilyType.SubHeading, color = muted)
                Appearance.palettes().chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { (id, label) ->
                            val pal = paletteFor(id, dark) ?: return@forEach
                            val sel = Appearance.preset == id
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                    .background(pal.background)
                                    .border(1.5.dp, if (sel) pal.primary else edge, RoundedCornerShape(14.dp))
                                    .clickable { Appearance.updatePreset(id) }
                                    .padding(10.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        label,
                                        color = pal.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        listOf(pal.primary, pal.secondary, pal.tertiary, pal.surfaceVariant).forEach { c ->
                                            Box(Modifier.size(12.dp).clip(CircleShape).background(c))
                                        }
                                    }
                                }
                            }
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            }

            // Density — Manager's two values, same chips.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.density), style = FamilyType.SubHeading, color = muted)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "comfortable" to stringResource(R.string.comfortable),
                        "compact" to stringResource(R.string.compact),
                    ).forEach { (id, label) ->
                        val sel = Appearance.density == id
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (sel) accent.copy(alpha = 0.18f) else card)
                                .border(1.dp, if (sel) accent else edge, RoundedCornerShape(12.dp))
                                .clickable { Appearance.updateDensity(id) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (sel) accent else muted,
                                fontSize = 12.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Live preview: the sheet shows what the choice does before it is dismissed.
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(card)
                    .border(1.dp, edge, RoundedCornerShape(16.dp))
                    .padding(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Unbolt Unpaq", color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.appearance_preview_line),
                        color = muted,
                        fontSize = 11.5.sp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier.clip(CircleShape).background(accent.copy(alpha = 0.20f))
                                .border(1.dp, accent, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text(stringResource(R.string.appearance_preview_selected), color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                        Box(
                            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.18f))
                                .border(1.dp, MaterialTheme.colorScheme.tertiary, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                        ) { Text(stringResource(R.string.appearance_preview_apply), color = MaterialTheme.colorScheme.tertiary, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }

            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(card)
                    .border(1.dp, edge, RoundedCornerShape(12.dp))
                    .clickable {
                        Appearance.updateMode("dark")
                        Appearance.updatePreset("orbit")
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.appearance_reset), color = muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * More: the three things that are not a pack shelf — haptics, the tour, and what this
 * build actually is. Hub sat here until 2026-12-11; it had no packs of its own, so the
 * swapped a dead shelf for a screen that does something.
 */
@Composable
private fun MoreScreen(onShowTutorial: () -> Unit, onAppearance: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(Haptics.enabled(context)) }
    var level by remember { mutableIntStateOf(Haptics.intensity(context)) }
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val edge = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val card = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("More", color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Haptics, the tour and this build.", color = muted, fontSize = 12.sp)
        }

        // Appearance moved here when its bar button became the tutorial button.
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card)
                .border(1.dp, edge, RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Appearance", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Theme, the nine palette cards and density. Same sheet as before.",
                color = muted, fontSize = 11.5.sp,
            )
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onAppearance() }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Open appearance", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }

        // One haptics card, identical in every app (HapticsCard.kt).
        HapticsCard()

        // Tour
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card)
                .border(1.dp, edge, RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Tutorial", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(
                "Five steps: where packs come from, which app each one fits, and where the appearance lives.",
                color = muted, fontSize = 11.5.sp,
            )
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onShowTutorial() }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Show the tour again", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
        }

        // About
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card)
                .border(1.dp, edge, RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Unbolt Unpaq", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("Version ${BuildConfig.VERSION_NAME}", color = muted, fontSize = 11.5.sp)
            Text(
                "The pack source for the suite. Packs are stored on this device; applying one " +
                    "writes it into the app it was built for.",
                color = muted, fontSize = 11.5.sp, lineHeight = 17.sp,
            )
            Text(
                "Signed builds only. A pack that fails its signature is refused before it is applied.",
                color = muted, fontSize = 11.sp,
            )
        }
    }
}

/** One labelled row of chips inside the appearance sheet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetGroup(label: String, content: @Composable FlowRowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = FamilyType.SubHeading, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun iconsFor(item: Destination) = when (item) {
    Destination.POLYQON -> Icons.Filled.ShoppingCart
    Destination.MANAGER -> Icons.Filled.Palette
    Destination.HOME -> Icons.Filled.People
    Destination.STORE -> Icons.Filled.Info
    Destination.MORE -> Icons.Filled.MoreHoriz
}

/** A shelf: the installed packs a single host can actually render (declared + version floor met). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HostShelf(
    hostId: String,
    label: String,
    installed: List<StoreRepository.InstalledPack>,
    catalogue: Catalogue?,
    catalogueError: String? = null,
    onRetryCatalogue: () -> Unit = {},
    installedIds: Set<String>,
    busy: String?,
    accent: Color,
    hostsFor: (PackEntry) -> Set<String>,
    onOpen: (StoreRepository.InstalledPack) -> Unit,
    onInstall: (PackEntry) -> Unit,
) {
    val context = LocalContext.current
    var section by remember { mutableStateOf(0) } // 0 = My packs, 1 = Store packs
    val hostVersion = remember(hostId) {
        SuiteLink.HOSTS.firstOrNull { it.hostId == hostId }
            ?.let { SuiteLink.versionName(context, it.pkg) }
    }
    val mine = remember(installed, hostId, hostVersion) {
        installed.filter { pack ->
            shelfCovers(hostId, pack.hosts) &&
                run {
                    val floor = pack.hostMin[hostId]
                    floor.isNullOrEmpty() ||
                        hostVersion == null ||
                        compareSemver(hostVersion, floor) >= 0
                }
        }
    }
    val storePacks = remember(catalogue, hostId) {
        catalogue?.packs.orEmpty().filter { shelfCovers(hostId, hostsFor(it)) }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
            fontWeight = FontWeight.Bold,
            color = accent.copy(alpha = 0.9f),
        )
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.packs_label, label), fontWeight = FontWeight.SemiBold, fontSize = 22.sp)
        Text(
            stringResource(R.string.packs_counts, mine.size, storePacks.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = section == 0,
                onClick = { section = 0 },
                label = { Text(stringResource(R.string.my_packs_count, mine.size)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = accent.copy(alpha = 0.18f),
                    selectedLabelColor = accent,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = section == 0,
                    selectedBorderColor = accent.copy(alpha = 0.55f),
                ),
            )
            FilterChip(
                selected = section == 1,
                onClick = { section = 1 },
                label = { Text(stringResource(R.string.store_count, storePacks.size)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = accent.copy(alpha = 0.18f),
                    selectedLabelColor = accent,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = section == 1,
                    selectedBorderColor = accent.copy(alpha = 0.55f),
                ),
            )
        }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            targetState = section,
            transitionSpec = {
                (fadeIn(tween(SuiteMotion.ENTER_MS)) + slideInHorizontally(tween(SuiteMotion.SLIDE_MS)) { it / 12 })
                    .togetherWith(fadeOut(tween(SuiteMotion.EXIT_MS)) + slideOutHorizontally(tween(SuiteMotion.EXIT_SLIDE_MS)) { -it / 12 })
            },
            label = "shelf-section",
        ) { sec ->
            if (sec == 0) {
                if (mine.isEmpty()) {
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.no_packs_installed_yet), fontWeight = FontWeight.SemiBold)
                            Text(
                                "Browse Store packs for $label, or import a .ubpack file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(Appearance.cardSpacing)) {
                        // A pack id must be unique in this list: two rows sharing a key
                        // crashed the app with "Key ... was already used" in a LazyColumn
                        // (2026-12-07). Dedupe instead of trusting the source.
                        items(mine.distinctBy { it.id }, key = { it.id }) { pack ->
                            PackRow(pack, accent = accent) { onOpen(pack) }
                        }
                    }
                }
            } else {
                if (storePacks.isEmpty()) {
                    if (catalogue == null) {
                        SuiteEmptyState(
                            title = if (catalogueError == null) "Reading the catalogue" else "Catalogue unavailable",
                            body = if (catalogueError == null) "Bundled packs first, then the published list."
                            else "The bundled catalogue could not be read: $catalogueError",
                            actionLabel = if (catalogueError == null) null else "Try again",
                            onAction = if (catalogueError == null) null else onRetryCatalogue,
                        )
                    } else {
                        SuiteEmptyState(
                            title = stringResource(R.string.no_store_packs_available),
                            body = "Check back later for $label packs, or import a .ubpack file.",
                        )
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(Appearance.cardSpacing)) {
                        items(storePacks, key = { it.id }) { entry ->
                            CatalogueRow(
                                entry = entry,
                                installing = busy == entry.id,
                                installed = entry.id in installedIds,
                                onInstall = { onInstall(entry) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** MAJOR.MINOR.PATCH comparison; a malformed version sorts below everything. */
private fun compareSemver(a: String, b: String): Int {
    fun parse(v: String): IntArray? {
        val parts = v.trim().split('.')
        if (parts.size != 3) return null
        val nums = IntArray(3)
        for (i in 0..2) nums[i] = parts[i].toIntOrNull() ?: return null
        return nums
    }
    val xa = parse(a) ?: return -1
    val xb = parse(b) ?: return 1
    for (i in 0..2) if (xa[i] != xb[i]) return xa[i].compareTo(xb[i])
    return 0
}

/**
 * Whether a shelf covers a pack. PolyQon's tab also covers `polyqon-module`: the SystemUI module
 * has no importer of its own, so a pack that declares only the module would otherwise be
 * invisible in every shelf and in the store (spec/objects.json lists it as a host).
 */
private fun shelfCovers(shelfHostId: String, declared: Collection<String>): Boolean =
    shelfHostId in declared || (shelfHostId == "polyqon-app" && "polyqon-module" in declared)

@Composable
private fun PackRow(pack: StoreRepository.InstalledPack, accent: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, accent.copy(alpha = 0.55f).compositeOver(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)), shape)
            .clickable(onClick = onClick),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.08f), Color.Transparent),
                            center = androidx.compose.ui.geometry.Offset(size.width * 0.1f, 0f),
                            radius = size.width * 1.25f,
                        )
                    )
                }
        ) {
            Column(Modifier.padding(Appearance.cardPadding)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(pack.name.take(1), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        // The name owns the full row width; the trust verdict rides on the
                        // meta line. Trailing it on the same row ellipsised real names
                        // ("Obsidian …") once a key id was shown (2026-12-07).
                        Text(pack.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.pack_author_version, pack.author, pack.version), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        // A verified pack keeps its short provenance inline; anything else
                        // (unverified key, unsigned, tampered) gets its own line so the reason
                        // is never cut off — a truncated "unverified key ·" says nothing.
                        if (pack.trust == PackArchive.Trust.VALID) {
                            Text(trustLabel(pack.trust, pack.keyId), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        } else {
                            Text(trustLabel(pack.trust, pack.keyId), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error, maxLines = 2)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.pack_objects_hosts, pack.objects, pack.hosts.joinToString(", ").ifEmpty { "none" }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun trustLabel(trust: PackArchive.Trust, keyId: String? = null, fingerprint: String? = null): String = when (trust) {
    PackArchive.Trust.VALID -> buildString {
        append("verified")
        if (!keyId.isNullOrBlank()) append(" · ").append(keyId)
        if (!fingerprint.isNullOrBlank()) append(" · ").append(fingerprint)
    }
    PackArchive.Trust.UNKNOWN_KEY -> "unverified key" + if (!keyId.isNullOrBlank()) " · $keyId" else ""
    PackArchive.Trust.NONE -> "unsigned"
    PackArchive.Trust.INVALID -> "tampered"
    PackArchive.Trust.MALFORMED -> "malformed"
    PackArchive.Trust.REVOKED -> "signing key revoked"
    PackArchive.Trust.EXPIRED -> "signing key expired"
    PackArchive.Trust.TOOL_TOO_OLD -> "needs a newer Unpaq"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoreScreen(
    catalogue: Catalogue?,
    catalogueError: String? = null,
    onRetryCatalogue: () -> Unit = {},
    installed: List<StoreRepository.InstalledPack>,
    installedIds: Set<String>,
    posts: List<CommunityStore.Post>,
    busy: String?,
    hostsFor: (PackEntry) -> Set<String>,
    minHostFor: (PackEntry, String) -> String = { _, _ -> "" },
    onInstall: (PackEntry) -> Unit,
    onImport: () -> Unit,
    onSubmitPost: (StoreRepository.InstalledPack, String, String) -> Unit,
    onLike: (String) -> Unit,
    onDeletePost: (String) -> Unit,
) {
    val appTabs = listOf(Destination.POLYQON, Destination.MANAGER, Destination.HOME)
    var selectedApp by remember { mutableStateOf(Destination.POLYQON) }
    var searchQuery by remember { mutableStateOf("") }
    var showAbout by remember { mutableStateOf(false) }
    var composing by remember { mutableStateOf(false) }
    val packs = remember(catalogue, selectedApp, searchQuery) {
        val q = searchQuery.trim().lowercase()
        catalogue?.packs.orEmpty()
            .filter { entry -> selectedApp.hostId?.let { shelfCovers(it, hostsFor(entry)) } == true }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) || it.author.lowercase().contains(q) || it.description.lowercase().contains(q) }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(Appearance.cardSpacing),
    ) {
        item {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.browse),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.design_packs_for_your_suite),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.discover_import_and_apply_ubpack),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onImport, modifier = Modifier.heightIn(min = 44.dp)) { Text(stringResource(R.string.import_ubpack)) }
                        TextButton(onClick = { showAbout = true }, modifier = Modifier.heightIn(min = 44.dp)) { Text(stringResource(R.string.about)) }
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text(stringResource(R.string.search_packs)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Text(stringResource(R.string.tip_drag_a_ubpack_onto_this_window),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Text(stringResource(R.string.browse_packs_by_app), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 16.dp),
            ) {
                items(appTabs, key = { it.name }) { app ->
                    val accent = dockColorFor(app)
                    val selected = selectedApp == app
                    FilterChip(
                        selected = selected,
                        onClick = { selectedApp = app },
                        label = { Text(app.label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.18f),
                            selectedLabelColor = accent,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            selectedBorderColor = accent.copy(alpha = 0.55f),
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        ),
                    )
                }
            }
        }
        if (catalogue == null) {
            item {
                SuiteEmptyState(
                    title = if (catalogueError == null) "Reading the catalogue" else "Catalogue unavailable",
                    body = if (catalogueError == null) "The bundled packs are read first, then the published list if the network answers."
                    else "The bundled catalogue could not be read: $catalogueError",
                    actionLabel = if (catalogueError == null) null else "Try again",
                    onAction = if (catalogueError == null) null else onRetryCatalogue,
                )
            }
        } else if (packs.isEmpty()) {
            item {
                SuiteEmptyState(
                    title = stringResource(R.string.nothing_here_yet),
                    body = "No store packs for ${selectedApp.label} right now. Import a .ubpack, or try another app above.",
                    actionLabel = "Import .ubpack",
                    onAction = onImport,
                )
            }
        } else {
            items(packs, key = { it.id }) { entry ->
                CatalogueRow(
                    entry = entry,
                    installing = busy == entry.id,
                    installed = entry.id in installedIds,
                    minHost = minHostFor(entry, selectedApp.hostId ?: ""),
                    onInstall = { onInstall(entry) },
                )
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.community_drafts), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(stringResource(R.string.kept_on_this_device_nothing_is),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (posts.isNotEmpty()) {
                    TextButton(onClick = { composing = true }, enabled = installed.isNotEmpty()) {
                        Text(stringResource(R.string.write))
                    }
                }
            }
        }
        if (posts.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("◇", fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.no_drafts_yet), fontWeight = FontWeight.SemiBold)
                    Text(
                        if (installed.isEmpty()) "Install a pack first, then write about it."
                        else "Write a short note about a pack you have installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { composing = true },
                        enabled = installed.isNotEmpty(),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) { Text(stringResource(R.string.write_a_draft), fontSize = 12.sp) }
                }
            }
        } else {
            items(posts, key = { it.id }) { post ->
                CommunityRow(post, onLike = { onLike(post.id) }, onDelete = { onDeletePost(post.id) })
            }
        }
    }
    if (composing) {
        CommunityComposer(
            installed = installed,
            onDismiss = { composing = false },
            onSave = { pack, author, note ->
                composing = false
                onSubmitPost(pack, author, note)
            },
        )
    }
    if (showAbout) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text(stringResource(R.string.unpaq)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Family About lead: the installed version, first line (Manager's pattern).
                    Text(
                        "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(stringResource(R.string.gpl_3_0_or_later_no_ads_no),
                        style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.a_catalogue_client_for_ubpack),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.credits_unbolt_inc_pack_authors),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = {
                        val text = "Unpaq ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                            "Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})\n" +
                            "Device ${android.os.Build.MODEL}\nPacks ${installed.size}"
                        (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText(ctx.resources.getString(R.string.unpaq_diagnostics), text))
                        showAbout = false
                    }) { Text(stringResource(R.string.copy_diagnostics)) }
                }
            },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text(stringResource(R.string.close)) } },
        )
    }
}

/** Writes a local draft about one installed pack. Nothing leaves the device. */
@Composable
private fun CommunityComposer(
    installed: List<StoreRepository.InstalledPack>,
    onDismiss: () -> Unit,
    onSave: (StoreRepository.InstalledPack, String, String) -> Unit,
) {
    var pack by remember(installed) { mutableStateOf(installed.firstOrNull()) }
    var author by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.draft_about_a_pack)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.pack), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(installed.distinctBy { it.id }, key = { it.id }) { candidate ->
                        FilterChip(
                            selected = candidate.id == pack?.id,
                            onClick = { pack = candidate },
                            label = { Text(candidate.name, maxLines = 1) },
                        )
                    }
                }
                OutlinedTextField(
                    value = author,
                    onValueChange = { author = it },
                    label = { Text(stringResource(R.string.your_name_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.what_works_what_does_not)) },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.saved_in_this_app_only_publishing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { pack?.let { onSave(it, author, note) } },
                enabled = pack != null && note.isNotBlank(),
            ) { Text(stringResource(R.string.save_draft)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Family empty/loading state — same shape as Manager's EmptyState: title, explanation and an
 *  optional action inside a card. One component so no screen invents its own wording. */
@Composable
private fun SuiteEmptyState(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(body, fontSize = 13.sp, lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (actionLabel != null && onAction != null) {
                OutlinedButton(onClick = onAction, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(actionLabel, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Decoded catalogue previews, keyed by asset name, so scrolling never re-decodes. */
private val previewCache = HashMap<String, android.graphics.Bitmap>()

/**
 * Decodes a catalogue preview from assets/packs/<preview> off the main thread;
 * null until it lands (or when the pack carries none). Decoding inside
 * composition stalled the first frame of the Store on every row.
 */
@Composable
private fun rememberPreview(preview: String?): android.graphics.Bitmap? {
    if (preview.isNullOrBlank()) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    var bitmap by remember(preview) { mutableStateOf(previewCache[preview]) }
    LaunchedEffect(preview) {
        if (bitmap != null) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("packs/$preview").use(android.graphics.BitmapFactory::decodeStream)
            }.getOrNull()
        }
        if (decoded != null) previewCache[preview] = decoded
        bitmap = decoded
    }
    return bitmap
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CatalogueRow(entry: PackEntry, installing: Boolean, installed: Boolean, minHost: String = "", onInstall: () -> Unit) {
    val accent = dockColorFor(Destination.STORE)
    // PolyQon .look-card, verbatim in Compose: radius 18, 1 dp outline, 14 dp padding,
    // 187 dp min height, 4 dp rhythm, outline-only — no bloom, no radial fill.
    val shape = RoundedCornerShape(18.dp)
    val edge = if (installed) accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    Card(
        Modifier
            .fillMaxWidth()
            .border(1.dp, edge, shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Column(
            Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                rememberPreview(entry.preview)?.let { bmp ->
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = entry.name + " preview",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 180.dp).clip(RoundedCornerShape(12.dp)),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        Text(stringResource(R.string.pack_author_version, entry.author, entry.version), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        // The catalogue's signature field is a claim, not proof: the archive is
                        // verified when it lands, so the row must not wear a signer's name yet.
                        if (installed) stringResource(R.string.state_installed) else stringResource(R.string.state_verified_on_install),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (minHost.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.min_host, minHost), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (entry.description.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(entry.description, fontSize = 13.sp, lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onInstall,
                        enabled = !installing && !installed,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Text(
                            if (installed) "Installed" else if (installing) "Installing…" else "Install",
                            fontSize = 11.sp,
                        )
                }
            }
        }
    }
}

@Composable
private fun CommunityRow(post: CommunityStore.Post, onLike: () -> Unit, onDelete: () -> Unit) {
    val accent = dockColorFor(Destination.STORE)
    val shape = RoundedCornerShape(18.dp)
    Card(
        Modifier
            .fillMaxWidth()
            .border(1.5.dp, accent.copy(alpha = 0.50f).compositeOver(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)), shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)),
    ) {
        Box(
            Modifier.fillMaxWidth().drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.06f), Color.Transparent),
                        center = androidx.compose.ui.geometry.Offset(size.width * 0.1f, 0f),
                        radius = size.width * 1.25f,
                    )
                )
            }
        ) {
            Column(Modifier.padding(Appearance.cardPadding)) {
                Text(post.packName, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.post_by_author, post.author), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (post.note.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(post.note, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onLike) {
                        Text(if (post.liked) "Liked ${post.likes}" else "Like ${post.likes}")
                    }
                    OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.remove)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackDetail(
    pack: StoreRepository.InstalledPack,
    keyFingerprint: String? = null,
    canApply: (SuiteLink.Host) -> Boolean = { it.hostId in pack.hosts },
    onBack: () -> Unit,
    onApply: () -> Unit,
    onApplyTo: (SuiteLink.Host) -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onOpenInDev: () -> Unit,
) {
    val context = LocalContext.current
    val hosts = remember { SuiteLink.installedHosts(context) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(Appearance.cardSpacing),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                Text(stringResource(R.string.pack_details), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(pack.name.take(1).uppercase(), fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pack.name, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(stringResource(R.string.pack_author_version, pack.author, pack.version), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(trustLabel(pack.trust, pack.keyId, keyFingerprint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.pack_objects_hosts, pack.objects, pack.hosts.joinToString(", ").ifEmpty { "none" }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (pack.description.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(pack.description, style = MaterialTheme.typography.bodySmall)
                    }
                    if (pack.license.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(stringResource(R.string.licence_label, pack.license),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Text(stringResource(R.string.apply_to), fontWeight = FontWeight.SemiBold)
        }
        if (hosts.isEmpty()) {
            item {
                Text(stringResource(R.string.no_host_app_that_accepts_packs_is),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(hosts, key = { it.pkg }) { host ->
                val declared = host.hostId in pack.hosts
                val ready = canApply(host)
                OutlinedButton(
                    onClick = { onApplyTo(host) },
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            ready -> "Apply to ${host.label}"
                            declared -> "${host.label} — needs a newer version"
                            else -> "${host.label} — not in this pack"
                        },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        item {
            Button(
                onClick = onApply,
                enabled = hosts.any(canApply),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.apply_to_all)) }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.share)) }
                OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.remove)) }
            }
        }
        item {
            OutlinedButton(onClick = onOpenInDev, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.edit_in_dev)) }
        }
    }
}

/** PolyQon-style floating dock: 66dp, 20dp radius, tinted border/bg/shadow, sliding pill. */
@Composable
private fun PolyQonDock(
    selected: Destination,
    onSelect: (Destination) -> Unit,
) {
    val items = Destination.entries
    val selectedIndex = items.indexOf(selected).coerceAtLeast(0)
    val dockColor = dockColorFor(selected)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // Edge-to-edge: a custom bottom bar must inset itself or it sits under the
            // gesture bar (Manager's dock does the same).
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp, top = 4.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = dockColor.copy(alpha = 0.20f),
                    spotColor = dockColor.copy(alpha = 0.26f),
                )
                .clip(RoundedCornerShape(20.dp))
                .background(dockColor.copy(alpha = 0.16f).compositeOver(MaterialTheme.colorScheme.surface))
                .border(1.dp, dockColor.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
        ) {
            val itemWidth = maxWidth / items.size
            val pillOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
                label = "dock-pill",
            )
            // Slide on the render thread instead of recomposing the dock every frame.
            val pillOffsetPx = with(LocalDensity.current) { (pillOffset + 4.dp).toPx() }

            // Sliding pill indicator (PolyQon .gnav-pill)
            Box(
                modifier = Modifier
                    .graphicsLayer { translationX = pillOffsetPx; translationY = 6.dp.toPx() }
                    .width(itemWidth - 8.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(dockColor.copy(alpha = 0.14f))
                    .border(1.dp, dockColor.copy(alpha = 0.62f), RoundedCornerShape(16.dp))
            )

            Row(Modifier.fillMaxSize()) {
                items.forEachIndexed { index, item ->
                    val isSelected = index == selectedIndex
                    val base = dockRamp(index)
                    val itemColor = if (isSelected) base else base.copy(alpha = 0.70f)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(color = dockColor),
                                role = Role.Tab,
                                onClickLabel = item.label,
                            ) { onSelect(item) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            iconsFor(item),
                            contentDescription = item.label,
                            tint = itemColor,
                            modifier = Modifier.size(21.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.label,
                            color = itemColor,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Per-position dock colour, the family ramp Manager uses (docked order, not per-tab hue):
 * rearranging or adding a tab must not read as a random scatter. Values copied from
 * Manager's `ManagerDock` dark/light ramps.
 */
private val DOCK_RAMP_DARK = listOf(
    Color(0xFF4F7DFF), Color(0xFFB183FF), Color(0xFF22D3EE),
    Color(0xFF4ADE80), Color(0xFFFFC46B), Color(0xFFFF6A3D),
)
private val DOCK_RAMP_LIGHT = listOf(
    Color(0xFF2F55C8), Color(0xFF6A1FB0), Color(0xFF006B7A),
    Color(0xFF1B8A44), Color(0xFF8A5100), Color(0xFFB3261E),
)

@Composable
private fun dockRamp(index: Int): Color {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ramp = if (dark) DOCK_RAMP_DARK else DOCK_RAMP_LIGHT
    return ramp[index % ramp.size]
}

/** Dock accent follows the selected tab's position in the family ramp. */
@Composable
private fun dockColorFor(dest: Destination): Color = dockRamp(dest.ordinal)

/** Reads a picked document with the pack cap, so a 2 GB file cannot be loaded to be rejected. */
private fun readCapped(context: Context, uri: android.net.Uri, cap: Long): ByteArray? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n <= 0) break
            total += n
            if (total > cap) return null
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }
}.getOrNull()

/** Share a pack file out through the system sheet. */
private fun sharePack(context: Context, pack: StoreRepository.InstalledPack, say: (String) -> Unit) {
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context, "com.unbolt.unpaq.files", pack.file,
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${pack.name}"))
    }.onFailure { say("Could not share this pack") }
}
