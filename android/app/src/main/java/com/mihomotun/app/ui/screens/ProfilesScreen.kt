package com.mihomotun.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mihomotun.app.data.Formatters
import com.mihomotun.app.data.ProfileItem
import com.mihomotun.app.ui.MainUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesScreen(
    state: MainUiState,
    onRefresh: () -> Unit,
    onSaveProfile: (
        id: String,
        type: String,
        name: String,
        url: String,
        ua: String,
        fetchMode: String,
        fetchNow: Boolean,
        activateNow: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onUpdateProfile: (ProfileItem) -> Unit,
    onUpdateAll: () -> Unit,
    onSwitchProfile: (ProfileItem) -> Unit,
    onDeleteProfile: (ProfileItem) -> Unit,
    onReadYaml: suspend (String) -> String,
    onSaveYaml: (ProfileItem, String, () -> Unit) -> Unit,
    onCopied: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var showAddDialog by remember { mutableStateOf(false) }
    var addInitialType by remember { mutableStateOf("remote") }
    var editingProfile by remember { mutableStateOf<ProfileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<ProfileItem?>(null) }
    var yamlEditorItem by remember { mutableStateOf<ProfileItem?>(null) }
    var yamlText by remember { mutableStateOf("") }
    var yamlLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onRefresh() }

    val openYaml: (ProfileItem) -> Unit = { item ->
        yamlEditorItem = item
        yamlLoading = true
        yamlText = ""
        scope.launch {
            yamlText = onReadYaml(item.id)
            yamlLoading = false
        }
    }

    if (showAddDialog || editingProfile != null) {
        ProfileFormDialog(
            initial = editingProfile,
            defaultType = addInitialType,
            onDismiss = {
                showAddDialog = false
                editingProfile = null
            },
            onSubmit = { id, type, name, url, ua, fetchMode, fetchNow, activateNow ->
                onSaveProfile(id, type, name, url, ua, fetchMode, fetchNow, activateNow) {
                    showAddDialog = false
                    editingProfile = null
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除配置「${target.name}」？") },
            text = { Text("此操作会删除该配置及本地 YAML 文件，无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    val t = target
                    deleteTarget = null
                    onDeleteProfile(t)
                }) {
                    Text("确认删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    yamlEditorItem?.let { item ->
        Dialog(
            onDismissRequest = { yamlEditorItem = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (yamlLoading) "正在读取…" else "${yamlText.lines().size} 行 · 保存前执行 mihomo -t 校验",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { yamlEditorItem = null }) {
                                Icon(Icons.Outlined.Close, contentDescription = "关闭")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(yamlText))
                                    onCopied("已复制完整 YAML 配置")
                                },
                                enabled = !yamlLoading && yamlText.isNotEmpty()
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = "复制")
                            }
                            TextButton(
                                onClick = {
                                    onSaveYaml(item, yamlText) { yamlEditorItem = null }
                                },
                                enabled = !yamlLoading && yamlText.isNotBlank()
                            ) {
                                Text("保存并校验", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    )
                }
            ) { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .padding(12.dp)
                ) {
                    if (yamlLoading) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    } else {
                        OutlinedTextField(
                            value = yamlText,
                            onValueChange = { yamlText = it },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 18.sp
                            ),
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }
        }
    }

    val remoteCount = state.profiles.count { it.type == "remote" }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            addInitialType = "remote"
                            showAddDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新增订阅", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            addInitialType = "local"
                            showAddDialog = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("新建本地", maxLines = 1)
                    }
                }
                if (remoteCount > 0) {
                    FilledTonalButton(
                        onClick = onUpdateAll,
                        enabled = !state.updatingAllProfiles,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.updatingAllProfiles) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text("更新全部远程订阅 ($remoteCount)", maxLines = 1)
                    }
                }
            }
        }

        if (state.profilesLoading && state.profiles.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        } else {
            items(state.profiles, key = { it.id }) { item ->
                val isActive = item.id == state.activeProfileId
                val isUpdating = state.updatingProfileId == item.id || state.updatingAllProfiles
                val isSwitching = state.switchingProfileId == item.id

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (item.type == "remote") Icons.Outlined.Public else Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isActive) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = MaterialTheme.colorScheme.primary
                                            ) {
                                                Text(
                                                    "当前使用",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (item.type == "remote") item.url else "/data/adb/mihomo_tun/profiles/${item.id}.yaml",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (state.profiles.size > 1) {
                                IconButton(onClick = { deleteTarget = item }) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "删除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        item.traffic?.takeIf { it.total > 0L }?.let { t ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "已用 ${Formatters.formatBytes(t.used)} / ${Formatters.formatBytes(t.total)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "到期 ${Formatters.formatExpireDate(t.expire)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { t.progress },
                                    modifier = Modifier.fillMaxWidth().height(5.dp)
                                )
                            }
                        }

                        if (item.lastErr.isNotBlank()) {
                            Text(
                                item.lastErr,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Text(
                            text = buildString {
                                append("更新于 ").append(Formatters.formatRelativeTime(item.updatedAt))
                                append(" · ").append(Formatters.formatBytes(item.size))
                                if (item.type == "remote") append(" · UA: ").append(item.ua)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { openYaml(item) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("YAML")
                            }
                            if (item.type == "remote") {
                                OutlinedButton(
                                    onClick = { onUpdateProfile(item) },
                                    enabled = !isUpdating,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    if (isUpdating) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("更新")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (!isActive) {
                                Button(
                                    onClick = { onSwitchProfile(item) },
                                    enabled = !isSwitching && !isUpdating,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    if (isSwitching) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text("启用")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileFormDialog(
    initial: ProfileItem?,
    defaultType: String,
    onDismiss: () -> Unit,
    onSubmit: (
        id: String,
        type: String,
        name: String,
        url: String,
        ua: String,
        fetchMode: String,
        fetchNow: Boolean,
        activateNow: Boolean
    ) -> Unit
) {
    var type by remember { mutableStateOf(initial?.type ?: defaultType) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember { mutableStateOf(initial?.url.orEmpty()) }
    var ua by remember { mutableStateOf(initial?.ua ?: "mihomo") }
    var fetchMode by remember { mutableStateOf(initial?.fetchMode ?: "auto") }
    var fetchNow by remember { mutableStateOf(initial == null && type == "remote") }
    var activateNow by remember { mutableStateOf(initial == null) }
    var urlErr by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial != null) "编辑配置" else if (type == "remote") "新增远程订阅" else "新建本地配置") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (initial == null) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("remote" to "远程订阅", "local" to "本地配置").forEachIndexed { idx, (v, label) ->
                            SegmentedButton(
                                selected = type == v,
                                onClick = {
                                    type = v
                                    fetchNow = v == "remote"
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, 2)
                            ) { Text(label) }
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称") },
                    placeholder = { Text(if (type == "remote") "我的自建订阅" else "自写分流配置") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (type == "remote") {
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            urlErr = null
                        },
                        label = { Text("订阅链接") },
                        placeholder = { Text("https://...") },
                        isError = urlErr != null,
                        supportingText = urlErr?.let { err -> { Text(err) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ua,
                        onValueChange = { ua = it },
                        label = { Text("User-Agent") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf("auto" to "自动", "direct" to "直连", "proxy" to "代理").forEachIndexed { idx, (v, label) ->
                            SegmentedButton(
                                selected = fetchMode == v,
                                onClick = { fetchMode = v },
                                shape = SegmentedButtonDefaults.itemShape(idx, 3)
                            ) { Text(label) }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("保存后立即拉取校验", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = fetchNow, onCheckedChange = { fetchNow = it })
                    }
                }

                if (initial == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("保存后立即启用", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = activateNow, onCheckedChange = { activateNow = it })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanUrl = url.trim()
                if (type == "remote" && !cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
                    urlErr = "请输入有效的 http:// 或 https:// 链接"
                    return@Button
                }
                val id = initial?.id ?: "${if (type == "remote") "sub" else "local"}_${java.lang.Long.toString(System.currentTimeMillis(), 36)}"
                val finalName = name.trim().ifBlank { if (type == "remote") "远程订阅" else "本地配置" }
                onSubmit(id, type, finalName, if (type == "remote") cleanUrl else "", ua.trim().ifBlank { "mihomo" }, fetchMode, fetchNow, activateNow)
            }) {
                Text(if (type == "remote" && fetchNow) "保存并拉取" else "保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
