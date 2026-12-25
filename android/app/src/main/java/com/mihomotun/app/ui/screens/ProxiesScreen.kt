package com.mihomotun.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mihomotun.app.data.Formatters
import com.mihomotun.app.data.ProxyGroup
import com.mihomotun.app.data.ProxyNode
import com.mihomotun.app.data.ProxyProviderInfo
import com.mihomotun.app.ui.MainUiState
import com.mihomotun.app.ui.theme.StatusOkDark
import com.mihomotun.app.ui.theme.StatusOkLight
import com.mihomotun.app.ui.theme.StatusWarnDark
import com.mihomotun.app.ui.theme.StatusWarnLight

private enum class NodeSort(val label: String) {
    DEFAULT("默认"),
    LATENCY("延迟"),
    NAME("名称");

    fun next(): NodeSort = entries[(ordinal + 1) % entries.size]
}

/**
 * Web-dashboard (FlDash / MetaCubeXD / Zashboard) style Proxies tab:
 * - Segmented switcher: 策略组 (vertical collapsible accordion cards) | 代理提供者
 * - Each group header shows name, type/count, resolved active chain + live latency,
 *   mini latency status dot preview strip when collapsed, inline group delay test & expand chevron
 * - Virtualized 2-column node cards rendered directly in the LazyColumn (120Hz smooth scrolling)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxiesScreen(
    state: MainUiState,
    isDark: Boolean,
    onRefresh: () -> Unit,
    onSelectNode: (group: String, node: String) -> Unit,
    onUnfixGroup: (String) -> Unit,
    onTestGroup: (String) -> Unit,
    onTestNode: (String) -> Unit,
    onUpdateProvider: (String) -> Unit,
    onUpdateAllProviders: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var section by rememberSaveable { mutableIntStateOf(0) } // 0 = 策略组, 1 = 代理提供者
    var query by rememberSaveable { mutableStateOf("") }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var hideUnavailable by rememberSaveable { mutableStateOf(false) }
    var sortMode by rememberSaveable { mutableStateOf(NodeSort.DEFAULT) }
    var expandedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var expandedProviders by remember { mutableStateOf<Set<String>>(emptySet()) }
    var initializedExpand by remember { mutableStateOf(false) }

    LaunchedEffect(state.info.running, state.info.port) {
        onRefresh()
    }

    val groupMap = remember(state.proxies.groups) {
        state.proxies.groups.associateBy { it.name }
    }

    val visibleGroups = remember(state.proxies.groups, showHidden) {
        state.proxies.groups.filter { showHidden || !it.hidden }
    }

    val hasHidden = remember(state.proxies.groups) {
        state.proxies.groups.any { it.hidden }
    }

    // Auto-expand the first visible group once when data first arrives (classic Web dashboard UX)
    LaunchedEffect(visibleGroups) {
        if (!initializedExpand && visibleGroups.isNotEmpty()) {
            expandedGroups = setOf(visibleGroups.first().name)
            initializedExpand = true
        }
    }

    val okColor = if (isDark) StatusOkDark else StatusOkLight
    val warnColor = if (isDark) StatusWarnDark else StatusWarnLight

    fun resolveDelay(nodeName: String): Int? =
        state.measuredDelays[nodeName] ?: state.proxies.nodes[nodeName]?.delay

    fun resolveChain(group: ProxyGroup): Pair<String, Int?> {
        if (group.now.isBlank()) return "-" to null
        val chain = mutableListOf(group.now)
        var cur = group.now
        var hops = 0
        while (hops < 4) {
            val next = groupMap[cur]?.now
            if (next.isNullOrBlank() || next in chain) break
            chain += next
            cur = next
            hops++
        }
        val label = if (chain.size <= 2) {
            chain.joinToString(" → ")
        } else {
            "${chain.first()} → … → ${chain.last()}"
        }
        return label to resolveDelay(cur)
    }

    fun filterAndSortNodes(rawNodes: List<String>, q: String): List<String> {
        var list = if (q.isEmpty()) rawNodes else rawNodes.filter { it.lowercase().contains(q) }
        if (hideUnavailable) {
            list = list.filter { name ->
                val d = resolveDelay(name)
                val node = state.proxies.nodes[name]
                node?.isGroup == true || d == null || d > 0
            }
        }
        return when (sortMode) {
            NodeSort.DEFAULT -> list
            NodeSort.NAME -> list.sortedBy { it.lowercase() }
            NodeSort.LATENCY -> list.sortedWith(
                compareBy<String> { name ->
                    val d = resolveDelay(name)
                    when {
                        d != null && d > 0 -> d
                        d == null -> Int.MAX_VALUE - 1
                        else -> Int.MAX_VALUE
                    }
                }.thenBy { it.lowercase() }
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Segmented Switcher (策略组 | 代理提供者) when providers exist
        if (state.proxies.providers.isNotEmpty()) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                SegmentedButton(
                    selected = section == 0,
                    onClick = { section = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    label = { Text("策略组 (${visibleGroups.size})", maxLines = 1) }
                )
                SegmentedButton(
                    selected = section == 1,
                    onClick = { section = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    label = { Text("代理提供者 (${state.proxies.providers.size})", maxLines = 1) }
                )
            }
        }

        // 2. Full-width symmetric Search Bar (single Refresh stays in TopAppBar)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    if (section == 0) "搜索策略组或节点名…" else "搜索提供者或节点…",
                    maxLines = 1
                )
            },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "清空", modifier = Modifier.size(18.dp))
                    }
                }
            } else null,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = if (state.proxies.providers.isEmpty()) 8.dp else 0.dp, bottom = 8.dp)
        )

        // 3. Full-width symmetric filter / sort / expand toolbar (flush with search bar & cards)
        if (section == 0 && visibleGroups.isNotEmpty()) {
            val allExpanded = visibleGroups.isNotEmpty() && visibleGroups.all { it.name in expandedGroups }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
            ) {
                SymmetricToolbarChip(
                    selected = sortMode != NodeSort.DEFAULT,
                    icon = Icons.AutoMirrored.Outlined.Sort,
                    label = if (hasHidden) sortMode.label else "排序:${sortMode.label}",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        sortMode = sortMode.next()
                    }
                )
                SymmetricToolbarChip(
                    selected = hideUnavailable,
                    icon = Icons.Outlined.FilterAlt,
                    label = "隐藏超时",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        hideUnavailable = !hideUnavailable
                    }
                )
                SymmetricToolbarChip(
                    selected = allExpanded,
                    icon = if (allExpanded) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore,
                    label = if (allExpanded) "全部收起" else "全部展开",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expandedGroups = if (allExpanded) emptySet() else visibleGroups.map { it.name }.toSet()
                    }
                )
                if (hasHidden) {
                    SymmetricToolbarChip(
                        selected = showHidden,
                        icon = if (showHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                        label = "隐藏组",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showHidden = !showHidden
                        }
                    )
                }
            }
        }

        // 4. Main Content
        when {
            state.proxiesLoading && state.proxies.groups.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }

            state.proxiesError != null && state.proxies.groups.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            state.proxiesError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = onRefresh, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重新加载")
                        }
                    }
                }
            }

            section == 0 -> {
                val q = query.trim().lowercase()
                val matchingEntries = remember(visibleGroups, q, hideUnavailable, sortMode, state.measuredDelays, state.proxies.nodes) {
                    visibleGroups.mapNotNull { group ->
                        val groupNameMatches = q.isNotEmpty() && group.name.lowercase().contains(q)
                        val memberQuery = if (groupNameMatches) "" else q
                        val filteredMembers = filterAndSortNodes(group.all, memberQuery)
                        if (q.isEmpty() || groupNameMatches || filteredMembers.isNotEmpty()) {
                            group to filteredMembers
                        } else {
                            null
                        }
                    }
                }

                if (matchingEntries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (q.isEmpty()) "当前配置没有可显示的策略组" else "未找到匹配「$query」的策略组或节点",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        matchingEntries.forEach { (group, filteredMembers) ->
                            val isExpanded = if (q.isNotEmpty()) true else group.name in expandedGroups
                            val (chainLabel, chainDelay) = resolveChain(group)
                            val testingGroup = group.name in state.testingGroups

                            item(key = "hdr:${group.name}") {
                                GroupAccordionHeader(
                                    group = group,
                                    chainLabel = chainLabel,
                                    chainDelay = chainDelay,
                                    isExpanded = isExpanded,
                                    isTesting = testingGroup,
                                    nodesMap = state.proxies.nodes,
                                    measuredDelays = state.measuredDelays,
                                    okColor = okColor,
                                    warnColor = warnColor,
                                    onToggleExpand = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        expandedGroups = if (group.name in expandedGroups) {
                                            expandedGroups - group.name
                                        } else {
                                            expandedGroups + group.name
                                        }
                                    },
                                    onTestGroup = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTestGroup(group.name)
                                    },
                                    onUnfix = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUnfixGroup(group.name)
                                    }
                                )
                            }

                            if (isExpanded) {
                                if (filteredMembers.isEmpty()) {
                                    item(key = "empty:${group.name}") {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "当前筛选条件下暂无可用节点",
                                                modifier = Modifier.padding(14.dp),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                } else {
                                    val pairs = filteredMembers.chunked(2)
                                    items(
                                        items = pairs,
                                        key = { row -> "row:${group.name}:${row.first()}:${row.getOrNull(1).orEmpty()}" }
                                    ) { rowNodes ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            rowNodes.forEach { nodeName ->
                                                val node = state.proxies.nodes[nodeName]
                                                val delayMs = resolveDelay(nodeName)
                                                val isSelected = group.now == nodeName
                                                val isTesting = nodeName in state.testingNodes

                                                Box(modifier = Modifier.weight(1f)) {
                                                    WebStyleNodeCard(
                                                        name = nodeName,
                                                        protocol = node?.type ?: "",
                                                        delayMs = delayMs,
                                                        isSelected = isSelected,
                                                        isTesting = isTesting,
                                                        selectable = group.isSelectable,
                                                        okColor = okColor,
                                                        warnColor = warnColor,
                                                        onSelect = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onSelectNode(group.name, nodeName)
                                                        },
                                                        onTest = {
                                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            onTestNode(nodeName)
                                                        }
                                                    )
                                                }
                                            }
                                            if (rowNodes.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                // Providers View (Web-dashboard Providers tab)
                val q = query.trim().lowercase()
                val filteredProviders = remember(state.proxies.providers, q) {
                    if (q.isEmpty()) state.proxies.providers
                    else state.proxies.providers.filter { pv ->
                        pv.name.lowercase().contains(q) || pv.proxyNames.any { it.lowercase().contains(q) }
                    }
                }
                val anyUpdating = state.updatingProviders.isNotEmpty()
                val hasHttpProvider = state.proxies.providers.any { it.vehicleType.equals("HTTP", ignoreCase = true) }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (hasHttpProvider) {
                        item(key = "pv_toolbar") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "外部节点集合 (${filteredProviders.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = onUpdateAllProviders,
                                    enabled = !anyUpdating,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (anyUpdating) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text("更新全部", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }

                    filteredProviders.forEach { pv ->
                        val isExpanded = if (q.isNotEmpty()) true else pv.name in expandedProviders
                        val updating = pv.name in state.updatingProviders

                        item(key = "pv:${pv.name}") {
                            ProviderAccordionCard(
                                provider = pv,
                                isExpanded = isExpanded,
                                isUpdating = updating,
                                onToggleExpand = {
                                    expandedProviders = if (pv.name in expandedProviders) {
                                        expandedProviders - pv.name
                                    } else {
                                        expandedProviders + pv.name
                                    }
                                },
                                onUpdate = { onUpdateProvider(pv.name) }
                            )
                        }

                        if (isExpanded && pv.proxyNames.isNotEmpty()) {
                            val matchingNodes = if (q.isEmpty() || pv.name.lowercase().contains(q)) {
                                pv.proxyNames
                            } else {
                                pv.proxyNames.filter { it.lowercase().contains(q) }
                            }
                            val pairs = matchingNodes.chunked(2)
                            items(
                                items = pairs,
                                key = { row -> "pvrow:${pv.name}:${row.first()}:${row.getOrNull(1).orEmpty()}" }
                            ) { rowNodes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowNodes.forEach { nodeName ->
                                        val node = state.proxies.nodes[nodeName]
                                        val delayMs = resolveDelay(nodeName)
                                        val isTesting = nodeName in state.testingNodes

                                        Box(modifier = Modifier.weight(1f)) {
                                            WebStyleNodeCard(
                                                name = nodeName,
                                                protocol = node?.type ?: "",
                                                delayMs = delayMs,
                                                isSelected = false,
                                                isTesting = isTesting,
                                                selectable = false,
                                                okColor = okColor,
                                                warnColor = warnColor,
                                                onSelect = {},
                                                onTest = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onTestNode(nodeName)
                                                }
                                            )
                                        }
                                    }
                                    if (rowNodes.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymmetricToolbarChip(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GroupAccordionHeader(
    group: ProxyGroup,
    chainLabel: String,
    chainDelay: Int?,
    isExpanded: Boolean,
    isTesting: Boolean,
    nodesMap: Map<String, ProxyNode>,
    measuredDelays: Map<String, Int>,
    okColor: Color,
    warnColor: Color,
    onToggleExpand: () -> Unit,
    onTestGroup: () -> Unit,
    onUnfix: () -> Unit
) {
    val arrowRot by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(220),
        label = "groupChevron"
    )
    val cardBg by animateColorAsState(
        targetValue = if (isExpanded) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(200),
        label = "groupCardBg"
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isExpanded) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        animationSpec = tween(200),
        label = "groupCardBorder"
    )

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
            width = if (isExpanded) 1.25.dp else 1.dp,
            color = cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggleExpand)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = group.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "${group.type} · ${group.all.size}",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = chainLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        DelayPill(
                            delayMs = chainDelay,
                            isTesting = false,
                            okColor = okColor,
                            warnColor = warnColor,
                            showUntestedText = false
                        )
                    }
                }

                if (group.fixed.isNotEmpty()) {
                    IconButton(
                        onClick = onUnfix,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Restore,
                            contentDescription = "恢复自动",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                IconButton(
                    onClick = onTestGroup,
                    enabled = !isTesting,
                    modifier = Modifier.size(34.dp)
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Outlined.Speed,
                            contentDescription = "整组测速",
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = if (isExpanded) "收起" else "展开",
                    modifier = Modifier
                        .size(22.dp)
                        .rotate(arrowRot),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Collapsed mini latency status bar (Web dashboard signature overview)
            if (!isExpanded && group.all.isNotEmpty()) {
                val preview = group.all.take(28)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    preview.forEach { member ->
                        val d = measuredDelays[member] ?: nodesMap[member]?.delay
                        val isNow = group.now == member
                        val dotColor = when {
                            d == null -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            d <= 0 -> MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                            d < 200 -> okColor
                            d < 500 -> warnColor
                            else -> MaterialTheme.colorScheme.error
                        }
                        Box(
                            modifier = Modifier
                                .size(if (isNow) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                    if (group.all.size > preview.size) {
                        Text(
                            text = "+${group.all.size - preview.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderAccordionCard(
    provider: ProxyProviderInfo,
    isExpanded: Boolean,
    isUpdating: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: () -> Unit
) {
    val arrowRot by animateFloatAsState(if (isExpanded) 180f else 0f, label = "pvChevron")

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onToggleExpand)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = provider.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "${provider.vehicleType} · ${provider.count}",
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    if (provider.updatedAt.isNotBlank()) {
                        Text(
                            text = "更新于 ${provider.updatedAt.take(19).replace('T', ' ')}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (provider.vehicleType.equals("HTTP", ignoreCase = true)) {
                    IconButton(
                        onClick = onUpdate,
                        enabled = !isUpdating,
                        modifier = Modifier.size(34.dp)
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.CloudSync, contentDescription = "更新提供者", modifier = Modifier.size(19.dp))
                        }
                    }
                }

                if (provider.proxyNames.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = if (isExpanded) "收起" else "展开",
                        modifier = Modifier
                            .size(22.dp)
                            .rotate(arrowRot),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            provider.traffic?.let { tf ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${Formatters.formatBytes(tf.used)} / ${Formatters.formatBytes(tf.total)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "到期：${Formatters.formatExpireDate(tf.expire)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (tf.total > 0L) {
                        LinearProgressIndicator(
                            progress = { tf.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebStyleNodeCard(
    name: String,
    protocol: String,
    delayMs: Int?,
    isSelected: Boolean,
    isTesting: Boolean,
    selectable: Boolean,
    okColor: Color,
    warnColor: Color,
    onSelect: () -> Unit,
    onTest: () -> Unit
) {
    val cardBg by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(180),
        label = "nodeCardBg"
    )
    val cardBorder by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        animationSpec = tween(180),
        label = "nodeCardBorder"
    )
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = selectable, onClick = onSelect)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = protocol.ifBlank { "-" },
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable(onClick = onTest)
                ) {
                    DelayPill(
                        delayMs = delayMs,
                        isTesting = isTesting,
                        okColor = okColor,
                        warnColor = warnColor,
                        showUntestedText = true
                    )
                }
            }
        }
    }
}

@Composable
private fun DelayPill(
    delayMs: Int?,
    isTesting: Boolean,
    okColor: Color,
    warnColor: Color,
    showUntestedText: Boolean
) {
    if (!isTesting && delayMs == null && !showUntestedText) return
    Surface(
        shape = RoundedCornerShape(7.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    ) {
        Box(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
            if (isTesting) {
                CircularProgressIndicator(modifier = Modifier.size(11.dp), strokeWidth = 1.5.dp)
            } else {
                val (label, color) = when {
                    delayMs == null -> "测速" to MaterialTheme.colorScheme.onSurfaceVariant
                    delayMs <= 0 -> "超时" to MaterialTheme.colorScheme.error
                    delayMs < 200 -> "${delayMs}ms" to okColor
                    delayMs < 500 -> "${delayMs}ms" to warnColor
                    else -> "${delayMs}ms" to MaterialTheme.colorScheme.error
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.5.sp,
                    color = color,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
