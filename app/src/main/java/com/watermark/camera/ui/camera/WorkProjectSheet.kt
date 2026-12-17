package com.watermark.camera.ui.camera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.watermark.camera.R
import com.watermark.camera.data.project.WorkProject
import com.watermark.camera.data.project.WorkProjects
import com.watermark.camera.data.project.projectLabel
import com.watermark.camera.ui.design.WmTheme
import com.watermark.camera.ui.design.components.WmActionLabel
import com.watermark.camera.ui.design.components.WmBottomSheet
import com.watermark.camera.ui.design.components.WmPrimaryButton
import com.watermark.camera.ui.design.tokens.WmTypography

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkProjectSheet(
    projects: List<WorkProject>,
    active: WorkProject?,
    currentTemplate: String,
    onSelect: (WorkProject?) -> Unit,
    onCreate: (String, String) -> Unit,
    onEdit: (String, String, String) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var place by rememberSaveable { mutableStateOf("") }
    val editing = projects.firstOrNull { it.id == editingId }
    val selected = projects.firstOrNull { it.id == selectedId }
    val toRemove = projects.firstOrNull { it.id == confirmId }
    val inForm = adding || editing != null
    WmBottomSheet(
        onDismiss = onDismiss,
        title = when { adding -> "新建工作项目"; editing != null -> "编辑工作项目"; else -> "工作项目" },
        subtitle = if (inForm) "固定地点是水印文字，不会改写 GPS。" else "点按切换，长按管理。",
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (!inForm) {
                ProjectCard("普通拍摄", "照片不归入项目", active == null, { onSelect(null) })
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 500.dp && LocalDensity.current.fontScale <= 1.3f) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        projects.chunked(columns).forEach { line ->
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                line.forEach { project ->
                                    Column(Modifier.weight(1f)) {
                                        val expanded = selected?.id == project.id
                                        ProjectCard(
                                            label = project.name,
                                            detail = listOf(project.template.activeDesign().displayName, project.place)
                                                .filter(String::isNotBlank).joinToString(" · "),
                                            active = active?.id == project.id,
                                            onClick = { onSelect(project) },
                                            managing = expanded,
                                            onManage = { selectedId = if (expanded) null else project.id },
                                        )
                                        if (expanded) {
                                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                                TextButton(onClick = {
                                                    editingId = project.id; name = project.name; place = project.place
                                                }) { WmActionLabel(R.drawable.ic_ui_edit, "编辑") }
                                                TextButton(onClick = { confirmId = project.id }) {
                                                    Icon(painterResource(R.drawable.ic_ui_delete), null,
                                                        Modifier.size(16.dp), tint = WmTheme.colors.error)
                                                    Text("删除项目", Modifier.padding(start = 5.dp), color = WmTheme.colors.error)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (line.size < columns) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (projects.size < WorkProjects.MAX_PROJECTS) {
                    WmPrimaryButton(
                        text = "新建项目",
                        onClick = { name = ""; place = ""; adding = true },
                        modifier = Modifier.fillMaxWidth(),
                        icon = painterResource(R.drawable.ic_ui_add),
                    )
                } else {
                    Text("已保存 12 个项目。可以长按删除不用的项目。", style = WmTypography.bodySmall)
                }
            } else {
                Text(
                    "水印模板：${editing?.template?.activeDesign()?.displayName ?: currentTemplate}",
                    style = WmTypography.bodySmall,
                    color = WmTheme.colors.onSurfaceVariant,
                )
                OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth().cameraImeVisibleField(),
                    label = { Text("项目名称") }, singleLine = true)
                OutlinedTextField(place, { place = it.take(40) }, Modifier.fillMaxWidth().cameraImeVisibleField(),
                    label = { Text("固定地点（可选）") }, singleLine = true)
                val label = projectLabel(name)
                val duplicate = projects.any { it.id != editingId && it.name == label }
                if (duplicate) Text("已有同名项目", color = WmTheme.colors.error, style = WmTypography.bodySmall)
                WmPrimaryButton(
                    text = if (adding) "保存并切换" else "保存修改",
                    onClick = {
                        if (adding) onCreate(label, place) else editing?.let { onEdit(it.id, label, place) }
                        editingId = null; adding = false; selectedId = null
                    },
                    enabled = label.isNotBlank() && !duplicate,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { adding = false; editingId = null }) { Text("返回项目列表") }
            }
        }
    }
    if (toRemove != null) {
        AlertDialog(
            onDismissRequest = { confirmId = null },
            title = { Text("删除项目？") },
            text = { Text("「${toRemove.name}」将从拍摄项目列表移除。已拍照片和原有水印不会改变，相册里仍能按这个项目筛选。") },
            confirmButton = {
                TextButton(onClick = {
                    onRemove(toRemove.id); confirmId = null; selectedId = null
                }) { Text("确认删除", color = WmTheme.colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmId = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ProjectCard(
    label: String,
    detail: String,
    active: Boolean,
    onClick: () -> Unit,
    managing: Boolean = false,
    onManage: (() -> Unit)? = null,
) {
    val colors = WmTheme.colors
    val shape = RoundedCornerShape(17.dp)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (active) colors.primaryContainer else colors.surface,
        shape = shape,
        border = BorderStroke(1.dp, if (active || managing) colors.primary else colors.outline),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 64.dp)
                .clip(shape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = onManage,
                    onLongClickLabel = if (onManage != null) "管理项目" else null,
                )
                .semantics {
                    selected = active
                    if (managing) stateDescription = "已选中管理"
                }
                .padding(start = 12.dp, top = 7.dp, bottom = 7.dp, end = if (onManage != null) 3.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (active) colors.primary else colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (onManage == null) R.drawable.ic_ui_camera else R.drawable.ic_ui_project),
                    null,
                    tint = if (active) colors.onPrimary else colors.primaryText,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, style = WmTypography.titleSmall, color = colors.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(detail, style = WmTypography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (active) {
                Icon(painterResource(R.drawable.ic_ui_check_circle), "当前项目",
                    Modifier.size(18.dp), tint = colors.primaryText)
            }
            if (onManage != null) {
                IconButton(onClick = onManage, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.ic_ui_more_vert), "管理项目 $label",
                        Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}
