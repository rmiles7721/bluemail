package io.github.rmiles7721.bluemail.ui

import androidx.compose.material3.ListItem
import androidx.compose.foundation.clickable
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Outbox
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DoneAll
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.Button
import androidx.compose.material3.Badge
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rmiles7721.bluemail.packet.Ansi
import io.github.rmiles7721.bluemail.packet.Area
import io.github.rmiles7721.bluemail.packet.BbsText
import io.github.rmiles7721.bluemail.packet.Message
import io.github.rmiles7721.bluemail.packet.OutgoingReply
import io.github.rmiles7721.bluemail.packet.Packet
import io.github.rmiles7721.bluemail.sync.SyncMode
import kotlinx.coroutines.launch

private const val PERSONAL = "@personal"
private const val OUTBOX = "@outbox"
private const val BULLETINS = "@bulletins"
private const val SEARCH = "@search"

private enum class Filter(val label: String) { ALL("All"), UNREAD("Unread"), MINE("To me") }

/** A list shown in the detail pane: a real area or one of the pseudo areas, newest first. */
private fun messagesFor(packet: Packet, listId: String): List<Message> = when (listId) {
    PERSONAL -> packet.areas.flatMap { a -> a.messages.filter { it.isPersonal } }
    else -> packet.area(listId)?.messages.orEmpty()
}.newestFirst()

/** Newest first by date; messages without a usable date keep their packet order among themselves. */
private fun List<Message>.newestFirst(): List<Message> =
    withIndex().sortedWith(compareByDescending<IndexedValue<Message>> { it.value.epochMillis ?: Long.MIN_VALUE }
        .thenByDescending { it.index }).map { it.value }

@Composable
fun MailboxScreen(
    vm: AppViewModel,
    profileId: String,
    onBack: () -> Unit,
    onEditProfile: () -> Unit,
    onCompose: (Draft) -> Unit,
) {
    LaunchedEffect(profileId) { vm.openMailbox(profileId) }
    val state by vm.mailbox.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val profile = vm.profile(profileId)
    val packet = state.packet
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val navigator = rememberListDetailPaneScaffoldNavigator<String>()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var showKludges by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.consumeMessage() }
    }

    // Leaving with replies still in the outbox: offer to send them.
    var askSend by remember { mutableStateOf(false) }
    val leave: () -> Unit = { if (state.outbox.isNotEmpty()) askSend = true else onBack() }
    BackHandler(enabled = state.outbox.isNotEmpty() && !navigator.canNavigateBack()) { askSend = true }
    if (askSend) {
        val n = state.outbox.size
        AlertDialog(
            onDismissRequest = { askSend = false },
            icon = { Icon(Icons.Outlined.Outbox, null) },
            title = { Text("Send $n unsent ${if (n == 1) "reply" else "replies"}?") },
            text = { Text("${if (n == 1) "It's" else "They're"} still in the Outbox. Sending runs in the background, so you can leave right away.") },
            confirmButton = {
                Button(onClick = { askSend = false; vm.sendInBackground(listOf(profileId)); onBack() }) { Text("Send now") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { askSend = false }) { Text("Cancel") }
                    TextButton(onClick = { askSend = false; onBack() }) { Text("Leave unsent") }
                }
            },
        )
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::importPacket)
    }

    // Selection is derived from the navigator so back (incl. predictive back) restores it.
    val key = navigator.currentDestination?.contentKey
    val listId: String? = key?.substringBefore('|')
    val extraKey: String? = key?.takeIf { it.contains('|') }
    // The message actually on screen (changes as you swipe in the reader).
    var viewingKey by remember(extraKey) { mutableStateOf(extraKey?.substringAfter('|')) }

    fun openList(id: String) = scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id) }
    fun openItem(list: String, item: String) =
        scope.launch { navigator.navigateTo(ListDetailPaneScaffoldRole.Extra, "$list|$item") }

    fun reply(m: Message, quote: Boolean) {
        val p = packet ?: return
        val area = p.area(m.areaNumber)
        onCompose(
            Draft(
                profileId = profileId,
                areaNumber = m.areaNumber,
                to = m.from,
                subject = if (m.subject.startsWith("Re:", true)) m.subject else "Re: ${m.subject}",
                body = if (quote) BbsText.quote(m.from, m.body) + "\n\n" else "",
                replyTo = m.number,
                isPrivate = m.isPrivate,
                netAddress = if (area?.isNetmail == true) m.netAddress else null,
            )
        )
    }

    /** Answer an echomail message privately, by netmail to the address it came from. */
    fun netmailReply(m: Message) {
        val p = packet ?: return
        val net = p.areas.firstOrNull { it.isNetmail && !it.isInternet && it.canPost }
        if (net == null) {
            android.widget.Toast.makeText(ctx, "This BBS has no netmail area in your mail packet", android.widget.Toast.LENGTH_LONG).show()
            return
        }
        onCompose(
            Draft(
                profileId = profileId,
                areaNumber = net.number,
                to = m.from,
                subject = if (m.subject.startsWith("Re:", true)) m.subject else "Re: ${m.subject}",
                body = BbsText.quote(m.from, m.body) + "\n\n",
                isPrivate = true,
                netAddress = m.netAddress ?: BbsText.originAddress(m.body),
            )
        )
    }

    // ---- search, combined with the app bar ----
    val searchState = rememberSearchBarState()
    val query = rememberTextFieldState()
    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = query,
            searchBarState = searchState,
            onSearch = {},
            placeholder = { Text(if (packet != null) "Search ${packet.bbsName.ifBlank { "mail" }}" else "Search mail", maxLines = 1) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            AppBarWithSearch(
                state = searchState,
                inputField = inputField,
                navigationIcon = { TipIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", leave) },
                actions = {
                    PacketMenu(state.packets, vm::deletePacket,
                        onShare = { name -> vm.packetFile(name)?.let { sharePacket(ctx, it) } })
                    TipIconButton(Icons.Outlined.Edit, "BBS settings", onEditProfile)
                },
            )
            ExpandedFullScreenSearchBar(state = searchState, inputField = inputField) {
                val q = query.text.toString().trim()
                // Searches every stored message: area/echo names, subjects, from/to names,
                // node numbers (sender, recipient, and origin lines in the text) and message text.
                val (areaHits, results) = remember(q, packet) {
                    if (q.length < 2 || packet == null) emptyList<Area>() to emptyList()
                    else {
                        val areas = packet.areas.filter {
                            it.displayName.contains(q, true) || it.tag.contains(q, true) || it.number == q
                        }
                        val msgs = packet.areas.flatMap { it.messages }.filter {
                            it.subject.contains(q, true) || it.from.contains(q, true) || it.to.contains(q, true) ||
                                it.netAddress?.contains(q, true) == true || it.toAddress?.contains(q, true) == true ||
                                it.body.contains(q, true)
                        }.sortedByDescending { it.epochMillis ?: 0L }.take(500)
                        areas to msgs
                    }
                }
                val total = remember(packet) { packet?.areas?.sumOf { it.messages.size } ?: 0 }
                Column {
                    if (q.length < 2) {
                        Text(
                            "Search $total stored messages by area name, subject, person, node number (e.g. 1:3634/12) or text.",
                            Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        if (areaHits.isNotEmpty()) {
                            Text("Areas", Modifier.padding(start = 16.dp, top = 8.dp),
                                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            areaHits.take(20).forEach { a ->
                                ListItem(
                                    headlineContent = { Text(a.displayName) },
                                    supportingContent = { Text("${a.messages.size} messages" + if (a.tag.isNotBlank() && a.tag != a.displayName) " · ${a.tag}" else "") },
                                    modifier = Modifier.clickable {
                                        scope.launch { searchState.animateToCollapsed() }
                                        openList(a.number)
                                    },
                                )
                            }
                        }
                        Text(
                            if (results.size >= 500) "Messages (first 500)" else "Messages (${results.size})",
                            Modifier.padding(start = 16.dp, top = 8.dp),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        )
                        if (results.isEmpty()) {
                            Text("No messages match", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            MessageList(results, state.read, showArea = packet, selectedKey = null) { m ->
                                scope.launch { searchState.animateToCollapsed() }
                                openItem(SEARCH, m.key)
                            }
                        }
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            NavigableListDetailPaneScaffold(
                navigator = navigator,
                listPane = {
                    AnimatedPane {
                        AreaPane(
                            packet = packet,
                            outboxCount = state.outbox.size,
                            read = state.read,
                            loading = state.loading,
                            selected = listId,
                            onSelect = ::openList,
                            syncStep = state.syncStep,
                            lastSync = state.lastSync,
                            hasProfile = profile != null,
                            onSync = vm::sync,
                            onImport = { importer.launch(arrayOf("*/*")) },
                        )
                    }
                },
                detailPane = {
                    AnimatedPane {
                        when {
                            packet == null && listId != OUTBOX -> Placeholder(Icons.Outlined.Inventory2, "No packet yet")
                            listId == null -> Placeholder(Icons.Outlined.Forum, "Pick an area")
                            listId == OUTBOX -> OutboxPane(
                                state.outbox,
                                onOpen = { r -> onCompose(Draft.edit(profileId, r)) },
                                onDelete = { vm.deleteReply(it.id) },
                            )
                            listId == BULLETINS -> BulletinList(packet!!) { i -> openItem(BULLETINS, "b:$i") }
                            listId == SEARCH -> Placeholder(Icons.Outlined.Search, "Search results")
                            else -> {
                                val all = remember(packet, listId) { messagesFor(packet!!, listId) }
                                val shown = all.filter {
                                    when (filter) {
                                        Filter.ALL -> true
                                        Filter.UNREAD -> it.key !in state.read
                                        Filter.MINE -> it.isPersonal
                                    }
                                }
                                Column(Modifier.fillMaxSize()) {
                                    val area = packet!!.area(listId)
                                    AreaHeader(
                                        title = if (listId == PERSONAL) "Personal" else area?.displayName ?: listId,
                                        count = all.size,
                                        filter = filter,
                                        onFilter = { filter = it },
                                        onMarkAllRead = { vm.setRead(all.map { it.key }, true) },
                                        onNew = area?.takeIf { it.canPost }?.let {
                                            { onCompose(Draft(profileId = profileId, areaNumber = it.number, to = "All")) }
                                        },
                                    )
                                    MessageList(
                                        shown, state.read,
                                        showArea = if (listId == PERSONAL) packet else null,
                                        selectedKey = viewingKey,
                                    ) { m -> openItem(listId, m.key) }
                                }
                            }
                        }
                    }
                },
                extraPane = {
                    AnimatedPane {
                        val p = packet
                        val item = extraKey?.substringAfter('|')
                        when {
                            p == null || item == null -> Placeholder(Icons.Outlined.Mail, "Select a message")
                            item.startsWith("b:") -> p.bulletins.getOrNull(item.removePrefix("b:").toIntOrNull() ?: -1)
                                ?.let { BulletinReader(it.name, it.text) }
                            else -> {
                                // item is the message key: "area:index", or "packet|area:index" for
                                // unread mail carried over from an older packet. Look it up by key,
                                // since carried-over messages shift positions within an area.
                                val aNum = item.substringAfterLast('|').substringBefore(':')
                                val msg = p.area(aNum)?.messages?.firstOrNull { it.key == item }
                                if (msg == null) Placeholder(Icons.Outlined.Mail, "Message not in this packet")
                                else {
                                    // Siblings for previous/next: the list the message was opened from.
                                    val siblings = when (listId) {
                                        null, SEARCH -> p.area(aNum)?.messages.orEmpty().newestFirst()
                                        else -> messagesFor(p, listId)
                                    }
                                    val pos = siblings.indexOfFirst { it.key == msg.key }
                                    key(extraKey, listId) {
                                        Reader(
                                            packet = p,
                                            siblings = if (pos >= 0) siblings else listOf(msg),
                                            startIndex = pos.coerceAtLeast(0),
                                            showKludges = showKludges,
                                            onToggleKludges = { showKludges = !showKludges },
                                            onShown = { m -> viewingKey = m.key; vm.setRead(listOf(m.key), true) },
                                            onMarkUnread = { m ->
                                                vm.setRead(listOf(m.key), false)
                                                scope.launch { navigator.navigateBack() }
                                            },
                                            onReply = { m, quote -> reply(m, quote) },
                                            onNetmailReply = { m -> netmailReply(m) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        }
    }
}

// ---------------------------------------------------------------- areas pane

@Composable
private fun AreaPane(
    packet: Packet?,
    outboxCount: Int,
    read: Set<String>,
    loading: Boolean,
    selected: String?,
    onSelect: (String) -> Unit,
    syncStep: String?,
    lastSync: String?,
    hasProfile: Boolean,
    onSync: (SyncMode) -> Unit,
    onImport: () -> Unit,
) {
    var showEmpty by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        val rows = buildList {
            if (packet != null) {
                val personal = packet.areas.sumOf { a -> a.messages.count { it.isPersonal } }
                val personalUnread = packet.areas.sumOf { a -> a.messages.count { it.isPersonal && it.key !in read } }
                add(Row(PERSONAL, "Personal", "Messages to you", Icons.Outlined.Person, personalUnread, personal))
            }
            add(Row(OUTBOX, "Outbox", if (outboxCount == 0) "Nothing waiting" else "Sent on next sync",
                Icons.Outlined.Outbox, outboxCount, outboxCount))
            if (packet != null && packet.bulletins.isNotEmpty())
                add(Row(BULLETINS, "Bulletins", "${packet.bulletins.size} from the BBS", Icons.AutoMirrored.Outlined.Article, 0, 0))
        }
        val areas = packet?.areas.orEmpty()
        val withMail = areas.filter { it.messages.isNotEmpty() }
        val visibleAreas = if (showEmpty) areas else withMail

        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (packet != null) {
                item(key = "hdr") {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                        Text(packet.bbsName.ifBlank { packet.packetId }, style = MaterialTheme.typography.headlineSmallEmphasized)
                        Text(
                            "${packet.format.label} · ${packet.userName}" + (if (packet.sysop.isNotBlank()) " · Sysop ${packet.sysop}" else ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (lastSync != null) Text(
                            "Last sync: $lastSync",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            itemsIndexed(rows, key = { _, r -> r.id }) { i, r ->
                AreaRow(r, i, rows.size, selected == r.id) { onSelect(r.id) }
            }
            if (packet != null) {
                item(key = "areas-label") {
                    Text("Areas", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 4.dp))
                }
                itemsIndexed(visibleAreas, key = { _, a -> "a" + a.number }) { i, a ->
                    val unread = a.messages.count { it.key !in read }
                    AreaRow(
                        Row(a.number, a.displayName, areaSubtitle(a), null, unread, a.messages.size),
                        i, visibleAreas.size, selected == a.number,
                    ) { onSelect(a.number) }
                }
                if (areas.size > withMail.size) item(key = "toggle-empty") {
                    TextButton(onClick = { showEmpty = !showEmpty }, modifier = Modifier.padding(start = 4.dp)) {
                        Text(if (showEmpty) "Hide empty areas" else "Show ${areas.size - withMail.size} empty areas")
                    }
                }
            } else if (!loading) {
                if (lastSync != null) item(key = "last") {
                    Text("Last sync: $lastSync", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                }
                item(key = "empty") {
                    Text(
                        "Sync to fetch your first packet" + if (hasProfile) "." else " (set up the BBS first).",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        if (loading) ContainedLoadingIndicator(Modifier.align(Alignment.Center))

        SyncControls(
            syncStep = syncStep,
            onSync = onSync,
            onImport = onImport,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp),
        )
    }
}

private class Row(val id: String, val title: String, val subtitle: String, val icon: androidx.compose.ui.graphics.vector.ImageVector?,
                  val unread: Int, val total: Int)

private fun areaSubtitle(a: Area): String = buildList {
    if (a.tag.isNotBlank() && a.tag != a.title) add(a.tag)
    add("${a.messages.size} msgs")
    if (a.isNetmail) add(if (a.isInternet) "e-mail" else "netmail")
    if (!a.canPost) add("read-only")
}.joinToString(" · ")

@Composable
private fun AreaRow(r: Row, index: Int, count: Int, selected: Boolean, onClick: () -> Unit) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        leadingContent = r.icon?.let { { Icon(it, null) } },
        supportingContent = { Text(r.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = if (r.unread > 0) { { Badge { Text(r.unread.toString()) } } } else null,
    ) {
        Text(
            r.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = if (r.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

/** Expressive split button: Sync (send + fetch), with a menu for the single directions and import. */
@Composable
private fun SyncControls(syncStep: String?, onSync: (SyncMode) -> Unit, onImport: () -> Unit, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(syncStep != null) {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.padding(bottom = 12.dp),
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ContainedLoadingIndicator(Modifier.size(36.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(syncStep.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Box {
            SplitButtonLayout(
                leadingButton = {
                    SplitButtonDefaults.LeadingButton(onClick = { onSync(SyncMode.BOTH) }, enabled = syncStep == null) {
                        Icon(Icons.Filled.Sync, null, Modifier.size(SplitButtonDefaults.LeadingIconSize))
                        Spacer(Modifier.width(ButtonGroupDefaults.ConnectedSpaceBetween * 4))
                        Text("Sync")
                    }
                },
                trailingButton = {
                    SplitButtonDefaults.TrailingButton(
                        checked = menu, onCheckedChange = { menu = it }, enabled = syncStep == null,
                    ) {
                        val rot by animateFloatAsState(if (menu) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec())
                        Icon(Icons.Filled.KeyboardArrowDown, "More sync options",
                            Modifier.size(SplitButtonDefaults.TrailingIconSize).rotate(rot))
                    }
                },
            )
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.large) {
                DropdownMenuItem(text = { Text("Download new packet") }, leadingIcon = { Icon(Icons.Outlined.Download, null) },
                    onClick = { menu = false; onSync(SyncMode.DOWNLOAD) })
                DropdownMenuItem(text = { Text("Send replies only") }, leadingIcon = { Icon(Icons.Outlined.Upload, null) },
                    onClick = { menu = false; onSync(SyncMode.UPLOAD) })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("Open packet file…") }, leadingIcon = { Icon(Icons.Outlined.FileOpen, null) },
                    onClick = { menu = false; onImport() })
            }
        }
    }
}

@Composable
private fun PacketMenu(packets: List<String>, onDelete: (String) -> Unit, onShare: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TipIconButton(Icons.Outlined.Inventory2, "Downloaded packets", { open = true }, enabled = packets.isNotEmpty())
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.large) {
            packets.forEach { name ->
                DropdownMenuItem(
                    // Messages live in the database; packet files are only kept to share or re-import.
                    text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { open = false; onShare(name) },
                    trailingIcon = {
                        Row {
                            TipIconButton(Icons.Outlined.Share, "Share this packet", { open = false; onShare(name) })
                            TipIconButton(Icons.Outlined.Delete, "Delete this packet", { open = false; onDelete(name) })
                        }
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- messages pane

@Composable
private fun AreaHeader(
    title: String, count: Int, filter: Filter, onFilter: (Filter) -> Unit, onMarkAllRead: () -> Unit, onNew: (() -> Unit)?,
) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$count messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TipIconButton(Icons.Outlined.DoneAll, "Mark all read", onMarkAllRead)
            if (onNew != null) TipIconButton(Icons.AutoMirrored.Outlined.Send, "New message", onNew)
        }
        Spacer(Modifier.height(8.dp))
        // Connected button group as a filter
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            Filter.entries.forEachIndexed { i, f ->
                ToggleButton(
                    checked = filter == f,
                    onCheckedChange = { onFilter(f) },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        Filter.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                ) { Text(f.label) }
            }
        }
    }
}

@Composable
private fun MessageList(
    messages: List<Message>, read: Set<String>, showArea: Packet?, selectedKey: String?, onOpen: (Message) -> Unit,
) {
    if (messages.isEmpty()) {
        Placeholder(Icons.Outlined.Mail, "Nothing here")
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(messages, key = { _, m -> m.key }) { i, m ->
            val unread = m.key !in read
            SegmentedListItem(
                selected = m.key == selectedKey,
                onClick = { onOpen(m) },
                shapes = ListItemDefaults.segmentedShapes(i, messages.size),
                overlineContent = {
                    Text(
                        buildString {
                            append(m.from)
                            if (showArea != null) showArea.area(m.areaNumber)?.let { append(" · ").append(it.displayName) }
                        },
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                },
                supportingContent = {
                    Text("To ${m.to} · ${friendlyDate(m)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                leadingContent = {
                    Box(Modifier.size(10.dp).background(
                        if (unread) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                        CircleShape,
                    ))
                },
                trailingContent = when {
                    m.isPrivate -> { { Icon(Icons.Outlined.Lock, "Private", Modifier.size(18.dp)) } }
                    m.isPersonal -> { { Icon(Icons.Outlined.Person, "To you", Modifier.size(18.dp)) } }
                    else -> null
                },
            ) {
                Text(m.subject.ifBlank { "(no subject)" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

private fun friendlyDate(m: Message): String =
    m.epochMillis?.let {
        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    } ?: m.date

@Composable
private fun OutboxPane(replies: List<OutgoingReply>, onOpen: (OutgoingReply) -> Unit, onDelete: (OutgoingReply) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("Outbox", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(16.dp))
        if (replies.isEmpty()) { Placeholder(Icons.Outlined.Outbox, "No replies waiting"); return }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            itemsIndexed(replies, key = { _, r -> r.id }) { i, r ->
                SegmentedListItem(
                    onClick = { onOpen(r) },
                    shapes = ListItemDefaults.segmentedShapes(i, replies.size),
                    overlineContent = { Text(r.areaTag.ifBlank { "Area ${r.areaNumber}" }) },
                    supportingContent = { Text("To ${r.to}", maxLines = 1) },
                    trailingContent = { IconButton(onClick = { onDelete(r) }) { Icon(Icons.Outlined.Delete, "Delete") } },
                ) { Text(r.subject.ifBlank { "(no subject)" }, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
private fun BulletinList(packet: Packet, onOpen: (Int) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(packet.bulletins) { i, b ->
            SegmentedListItem(onClick = { onOpen(i) }, shapes = ListItemDefaults.segmentedShapes(i, packet.bulletins.size),
                leadingContent = { Icon(Icons.AutoMirrored.Outlined.Article, null) }) { Text(b.name) }
        }
    }
}

// ---------------------------------------------------------------- reader pane

@Composable
private fun Reader(
    packet: Packet,
    siblings: List<Message>,
    startIndex: Int,
    showKludges: Boolean,
    onToggleKludges: () -> Unit,
    onShown: (Message) -> Unit,
    onMarkUnread: (Message) -> Unit,
    onReply: (Message, Boolean) -> Unit,
    onNetmailReply: (Message) -> Unit,
) {
    // Swipe left/right between messages of the list the message was opened from.
    val pager = rememberPagerState(initialPage = startIndex.coerceAtLeast(0)) { siblings.size }
    val scope = rememberCoroutineScope()
    val current = siblings.getOrNull(pager.currentPage) ?: return
    LaunchedEffect(pager.settledPage) { siblings.getOrNull(pager.settledPage)?.let(onShown) }
    val area = packet.area(current.areaNumber)
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(
            state = pager,
            key = { siblings[it].key },
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxSize(),
        ) { page -> MessagePage(packet, siblings[page], showKludges) }

        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                WithTooltip("Reply with quote") {
                    FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = { onReply(current, true) }) {
                        Icon(Icons.AutoMirrored.Filled.Reply, "Reply with quote")
                    }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().offset(y = (-16).dp),
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        ) {
            TipIconButton(Icons.Outlined.ChevronLeft, "Previous message",
                { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0)
            TipIconButton(Icons.Outlined.ChevronRight, "Next message",
                { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < siblings.lastIndex)
            TipIconButton(Icons.AutoMirrored.Outlined.Send, "Reply without quote", { onReply(current, false) },
                enabled = area?.canPost != false)
            if (area?.isNetmail != true) {
                TipIconButton(Icons.Outlined.AlternateEmail, "Reply by netmail", { onNetmailReply(current) })
            }
            TipIconButton(Icons.Outlined.MarkEmailUnread, "Mark unread", { onMarkUnread(current) })
            TipIconButton(
                if (showKludges) Icons.Outlined.Close else Icons.Outlined.Code,
                if (showKludges) "Hide kludge lines" else "Show kludge lines (MSGID, SEEN-BY…)",
                onToggleKludges,
            )
        }
    }
}

@Composable
private fun MessagePage(packet: Packet, msg: Message, showKludges: Boolean) {
    val area = packet.area(msg.areaNumber)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 96.dp)) {
        Text(msg.subject.ifBlank { "(no subject)" }, style = MaterialTheme.typography.headlineSmallEmphasized)
        Spacer(Modifier.height(12.dp))
        Card(shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = MaterialShapes.Clover4Leaf.toShape(), color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(BbsText.initials(msg.from), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(msg.from + (msg.netAddress?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.titleSmall)
                    Text("to ${msg.to}" + (msg.toAddress?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                    Text("Subject: ${msg.subject}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        listOfNotNull(msg.date, area?.displayName, "#${msg.number}".takeIf { msg.number > 0 },
                            "re #${msg.replyTo}".takeIf { msg.replyTo > 0 }, "private".takeIf { msg.isPrivate })
                            .joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val shown = if (showKludges) msg.body.replace('\u0001', '@') else BbsText.stripKludges(msg.body)
        // tapping a link asks whether to open it in the browser or copy it
        var linkMenu by remember(msg.key) { mutableStateOf<String?>(null) }
        linkMenu?.let { LinkMenu(it) { linkMenu = null } }
        if (Ansi.hasAnsi(shown)) {
            AnsiText(shown, Modifier.fillMaxWidth())
        } else SelectionContainer {
            Text(
                styledBody(shown, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary,
                    linkColor = MaterialTheme.colorScheme.secondary, onLink = { linkMenu = it }),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/** Quote lines (" XX> ...") and tear/origin lines get their own colour; links are underlined and tappable. */
private fun styledBody(body: String, quoteColor: androidx.compose.ui.graphics.Color,
                       tearColor: androidx.compose.ui.graphics.Color,
                       linkColor: androidx.compose.ui.graphics.Color = quoteColor,
                       onLink: (String) -> Unit = {}): AnnotatedString = buildAnnotatedString {
    val quoteRx = Regex("^ ?[A-Za-z0-9]{0,4}>")
    body.lines().forEachIndexed { i, line ->
        if (i > 0) append('\n')
        when {
            quoteRx.containsMatchIn(line) -> withStyle(SpanStyle(color = quoteColor)) { append(line) }
            line.startsWith("---") || line.startsWith(" * Origin:") || line.startsWith("___") ->
                withStyle(SpanStyle(color = tearColor)) { append(line) }
            else -> append(line)
        }
    }
    for (link in Links.findAll(body)) {
        addLink(
            androidx.compose.ui.text.LinkAnnotation.Clickable(
                tag = link.url,
                styles = androidx.compose.ui.text.TextLinkStyles(
                    SpanStyle(color = linkColor, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)),
                linkInteractionListener = { onLink(link.url) },
            ),
            link.start, link.end,
        )
    }
}

@Composable
private fun BulletinReader(name: String, text: String) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(name, style = MaterialTheme.typography.headlineSmallEmphasized)
        Spacer(Modifier.height(12.dp))
        if (Ansi.hasAnsi(text)) AnsiText(text, Modifier.fillMaxWidth())
        else SelectionContainer {
            Text(text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Placeholder(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = MaterialShapes.SoftBurst.toShape(), color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(40.dp)) }
        }
        Spacer(Modifier.height(16.dp))
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Hand a stored packet to Android's share sheet (e.g. to attach it to a chat or save it elsewhere). */
private fun sharePacket(context: android.content.Context, file: java.io.File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    // Stored as "yyyyMMdd-HHmmss-SHADOW9.QWK"; offer the BBS's own name.
    val niceName = file.name.drop(16).ifEmpty { file.name }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND)
        .setType("application/octet-stream")
        .putExtra(android.content.Intent.EXTRA_STREAM, uri)
        .putExtra(android.content.Intent.EXTRA_TITLE, niceName)
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = android.content.ClipData.newRawUri(niceName, uri)
    context.startActivity(android.content.Intent.createChooser(send, "Share $niceName"))
}
