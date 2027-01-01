package com.iris.localai.ui.icons

import com.iris.localai.ui.theme.IrisDimens
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes

/**
 * IRIDIS 自己的一整套图标（4.0.0 Beta4 第 7 包起：v3「A 圆润线条」，RJ 选定）。
 * 24 网格 / 留边 2 / 线宽 2 / 圆端点圆转角 / 连续曲率大圆角；填充（"F:" 前缀）只在形状本身就是含义时用
 * （停止、播放、已勾选、已收藏、灵动岛、纯色、深浅、关态斜杠的底图）。由 Icon(tint = …) 着色。
 * 全 App 不再用 Material Icons；方向类（返回、‹ ›、撤销、帮助）autoMirror，RTL 下自动镜像。
 * 路径由 work/icons-v3 的脚本生成（defs.py → icons-A.json），改图标改那里再重新生成本文件。
 */
object IrisIcons {
    /** 线宽：全套统一 2（v2 及以前 1.75）。 */
    const val STROKE_WIDTH = 2f

    private fun icon(name: String, vararg paths: String, mirror: Boolean = false): ImageVector = ImageVector.Builder(
        name = "Iris.$name", defaultWidth = IrisDimens.space24, defaultHeight = IrisDimens.space24, viewportWidth = 24f, viewportHeight = 24f,
        autoMirror = mirror,
    ).apply {
        paths.forEach { p ->
            if (p.startsWith("F:")) addPath(addPathNodes(p.removePrefix("F:")), fill = SolidColor(Color.Black))
            else addPath(
                addPathNodes(p), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = STROKE_WIDTH,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    /** 思考按钮用哪个图标：关着 = 空灯泡；开着按档位亮 1 / 3 / 5 颗光点（0 当中档）。 */
    fun think(on: Boolean, level: Int): ImageVector = if (!on) Think else when (level) { 1 -> ThinkLow; 3 -> ThinkHigh; else -> ThinkMid }

    // ---- 基础 ----
    /** 关闭（取代 Outlined.Close, Rounded.Close, 旧 Close） */
    val Close: ImageVector by lazy { icon("Close", "M7 7l10 10 M17 7L7 17") }
    /** 添加（取代 Outlined.Add, 旧 Plus） */
    val Plus: ImageVector by lazy { icon("Plus", "M12 5.5v13 M5.5 12h13") }
    /** 完成/选中（取代 Outlined.Check, 旧 Check） */
    val Check: ImageVector by lazy { icon("Check", "M5.5 12.75l4.1 4L18.5 7.5") }
    /** 删除（取代 Outlined.DeleteOutline, 旧 Trash） */
    val Trash: ImageVector by lazy { icon("Trash", "M4.5 7h15 M9.25 7V5.75a2 2 0 0 1 2-2h1.5a2 2 0 0 1 2 2V7", "M6.25 7l.75 10.8a3 3 0 0 0 3 2.7h4a3 3 0 0 0 3-2.7L17.75 7 M10.25 11v5.5 M13.75 11v5.5") }
    /** 永久删除（取代 Outlined.DeleteForever） */
    val TrashX: ImageVector by lazy { icon("TrashX", "M4.5 7h15 M9.25 7V5.75a2 2 0 0 1 2-2h1.5a2 2 0 0 1 2 2V7", "M6.25 7l.75 10.8a3 3 0 0 0 3 2.7h4a3 3 0 0 0 3-2.7L17.75 7 M10.25 11.5l3.5 3.75 M13.75 11.5l-3.5 3.75") }
    /** 清除（取代 Outlined.DeleteSweep） */
    val Eraser: ImageVector by lazy { icon("Eraser", "M 6.2,11.45 L 12.05,5.6 C 14,3.64 15.3,3.64 17.25,5.6 L 17.25,5.6 C 19.21,7.55 19.21,8.85 17.25,10.8 L 11.4,16.65 C 9.45,18.61 8.15,18.61 6.2,16.65 L 6.2,16.65 C 4.24,14.7 4.24,13.4 6.2,11.45 z", "M 7.33,10.31 l 5.2,5.2", "M12.5 20.25h7") }
    /** 复制（取代 Outlined.ContentCopy, 旧 Copy） */
    val Copy: ImageVector by lazy { icon("Copy", "M14.35 8.5H14.65C19.04 8.5 20.5 9.96 20.5 14.35V14.65C20.5 19.04 19.04 20.5 14.65 20.5H14.35C9.96 20.5 8.5 19.04 8.5 14.65V14.35C8.5 9.96 9.96 8.5 14.35 8.5z", "M4.5 15V8.5a4 4 0 0 1 4-4H15") }
    /** 粘贴（取代 Outlined.ContentPaste） */
    val Paste: ImageVector by lazy { icon("Paste", "M9 5H8.75A3.75 3.75 0 0 0 5 8.75v8A3.75 3.75 0 0 0 8.75 20.5h6.5A3.75 3.75 0 0 0 19 16.75v-8A3.75 3.75 0 0 0 15.25 5H15", "M11 3H13C14.5 3 15 3.5 15 5V5C15 6.5 14.5 7 13 7H11C9.5 7 9 6.5 9 5V5C9 3.5 9.5 3 11 3z") }
    /** 剪断/新上下文（取代 Outlined.ContentCut） */
    val Scissors: ImageVector by lazy { icon("Scissors", "M4 17a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M14 17a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z", "M9 14.75L16.5 4 M15 14.75L7.5 4") }
    /** 编辑（取代 Outlined.Edit, 旧 Edit） */
    val Edit: ImageVector by lazy { icon("Edit", "M5 19l.75-3.75c.08-.4.27-.77.56-1.06L15.4 5.1a2.4 2.4 0 0 1 3.4 0l.1.1a2.4 2.4 0 0 1 0 3.4l-9.1 9.1c-.29.29-.66.48-1.06.56z", "M13.75 6.75l3.5 3.5") }
    /** 重命名（取代 Outlined.DriveFileRenameOutline） */
    val Rename: ImageVector by lazy { icon("Rename", "M13 7H6.38C3.85 7 3 7.84 3 10.38V13.62C3 16.16 3.85 17 6.38 17H13 M17 7H17.62C20.16 7 21 7.84 21 10.38V13.62C21 16.16 20.16 17 17.62 17H17", "M15 4.25v15.5 M13.25 4.25h3.5 M13.25 19.75h3.5") }
    /** 撤销（取代 AutoMirrored.Outlined.Undo） */
    val Undo: ImageVector by lazy { icon("Undo", "M8.75 13.5l-4-4 4-4 M4.75 9.5h9.5a5.5 5.5 0 0 1 0 11H11", mirror = true) }
    /** 刷新/重试（取代 Outlined.Refresh, 旧 Reload, 旧 Retry） */
    val Reload: ImageVector by lazy { icon("Reload", "M19.25 12A7.25 7.25 0 1 1 17 6.75 M19.25 4.5V8h-3.5") }
    /** 恢复（取代 Outlined.Restore） */
    val Restore: ImageVector by lazy { icon("Restore", "M4.75 12A7.25 7.25 0 1 0 7 6.75 M4.75 4.5V8h3.5", "M12 8.75V12l2.5 1.75") }
    /** 搜索（取代 Outlined.Search, 旧 Search） */
    val Search: ImageVector by lazy { icon("Search", "M4.25 11a6.75 6.75 0 1 0 13.5 0a6.75 6.75 0 1 0 -13.5 0z", "M16.1 16.1l3.65 3.65") }
    /** 无结果（取代 Outlined.SearchOff） */
    val SearchOff: ImageVector by lazy { icon("SearchOff", "M4.25 11a6.75 6.75 0 1 0 13.5 0a6.75 6.75 0 1 0 -13.5 0z", "M16.1 16.1l3.65 3.65 M9.1 9.1l3.8 3.8 M12.9 9.1l-3.8 3.8") }
    /** 分享（取代 Outlined.IosShare, Outlined.Share, 旧 Share） */
    val Share: ImageVector by lazy { icon("Share", "M12 13.75V3.75 M8.75 7L12 3.75 15.25 7", "M8.5 10H8a3.75 3.75 0 0 0-3.75 3.75v3A3.75 3.75 0 0 0 8 20.5h8a3.75 3.75 0 0 0 3.75-3.75v-3A3.75 3.75 0 0 0 16 10h-.5") }
    /** 下载/保存（取代 旧 Download） */
    val Download: ImageVector by lazy { icon("Download", "M12 3.75v10 M8.25 10.25L12 14l3.75-3.75", "M4.25 14.5v1.75A4.25 4.25 0 0 0 8.5 20.5h7a4.25 4.25 0 0 0 4.25-4.25V14.5") }
    /** 导出到手机（取代 Outlined.FileUpload） */
    val Upload: ImageVector by lazy { icon("Upload", "M12 14V4 M8.25 7.75L12 4l3.75 3.75", "M4.25 14.5v1.75A4.25 4.25 0 0 0 8.5 20.5h7a4.25 4.25 0 0 0 4.25-4.25V14.5") }
    /** 下载模型（取代 Outlined.CloudDownload） */
    val CloudDownload: ImageVector by lazy { icon("CloudDownload", "M 8.64,18.24 L 7.44,18.24 a 4.08,4.08 0 0,1 -0.58,-8.12 a 5.52,5.52 0 0,1 10.66,0.92 A 3.62,3.62 0 0,1 16.8,18.24 l -1.44,0", "M 12,11.52 l 0,8.64 M 9.36,17.52 L 12,20.16 l 2.64,-2.64") }
    /** 用其他应用打开（取代 旧 OpenExternal, w31_ic_open） */
    val OpenExternal: ImageVector by lazy { icon("OpenExternal", "M14.25 4h5.75v5.75 M19.75 4.25L12 12", "M18.5 14v2a4.5 4.5 0 0 1-4.5 4.5H8A4.5 4.5 0 0 1 3.5 16V10A4.5 4.5 0 0 1 8 5.5h2") }
    /** 置顶（取代 Outlined.PushPin） */
    val Pin: ImageVector by lazy { icon("Pin", "M 15.2,4.25 l 4.6,3.86 M 16.16,5.06 l -3.15,3.75 c -0.39,0.46 -0.96,0.76 -1.56,0.78 L 8.77,9.75 a 1.6,1.6 40 0,0 -0.93,2.81 l 5.06,4.24 a 1.6,1.6 40 0,0 2.61,-1.4 l -0.3,-2.67 c -0.09,-0.6 0.11,-1.22 0.49,-1.68 l 3.15,-3.75 M 10.37,14.68 l -3.79,4.52") }
    /** 筛选（取代 Outlined.FilterList） */
    val Filter: ImageVector by lazy { icon("Filter", "M4.5 7h15 M7.5 12h9 M10.5 17h3") }
    /** 排序（取代 旧 Sort） */
    val Sort: ImageVector by lazy { icon("Sort", "M8 4.75v14.5 M4.75 16l3.25 3.25L11.25 16 M16 19.25V4.75 M12.75 8L16 4.75 19.25 8") }
    /** 压缩上下文（取代 Outlined.Compress） */
    val Compress: ImageVector by lazy { icon("Compress", "M12 3.5V9 M9 6.25L12 9l3-2.75 M12 20.5V15 M9 17.75L12 15l3 2.75 M5 12h14") }
    /** 撤销压缩（取代 Outlined.UnfoldMore） */
    val Uncompress: ImageVector by lazy { icon("Uncompress", "M12 9.5V3.75 M9 6.5l3-2.75 3 2.75 M12 14.5v5.75 M9 17.5l3 2.75 3-2.75 M5 12h14") }
    /** 取消分隔（取代 Outlined.LinkOff） */
    val Unlink: ImageVector by lazy { icon("Unlink", "M9.5 7.25H8.25a4.75 4.75 0 0 0 0 9.5H9.5 M14.5 7.25h1.25a4.75 4.75 0 0 1 0 9.5H14.5 M12 3.75v2 M12 18.25v2") }
    /** 卸载模型（取代 Outlined.Eject） */
    val Eject: ImageVector by lazy { icon("Eject", "M13.26 6.62L16.99 11.42A1.6 1.6 0 0 1 15.73 14L8.27 14A1.6 1.6 0 0 1 7.01 11.42L10.74 6.62A1.6 1.6 0 0 1 13.26 6.62z", "M5.5 19h13") }

    // ---- 导航 ----
    /** 返回（取代 AutoMirrored.Outlined.ArrowBack） */
    val ArrowLeft: ImageVector by lazy { icon("ArrowLeft", "M19.25 12H5 M10.5 6.5L5 12l5.5 5.5", mirror = true) }
    /** 上一个（取代 旧 ChevronLeft） */
    val ChevronLeft: ImageVector by lazy { icon("ChevronLeft", "M14.5 6.75L9.25 12l5.25 5.25", mirror = true) }
    /** 下一个/进入（取代 AutoMirrored.Outlined.KeyboardArrowRight, 旧 ChevronRight） */
    val ChevronRight: ImageVector by lazy { icon("ChevronRight", "M9.5 6.75L14.75 12 9.5 17.25", mirror = true) }
    /** 展开（取代 Outlined.KeyboardArrowDown, Rounded.KeyboardArrowDown, Outlined.ExpandMore, 旧 ChevronDown） */
    val ChevronDown: ImageVector by lazy { icon("ChevronDown", "M6.75 9.5L12 14.75l5.25-5.25") }
    /** 收起（取代 Rounded.KeyboardArrowUp） */
    val ChevronUp: ImageVector by lazy { icon("ChevronUp", "M6.75 14.5L12 9.25l5.25 5.25") }
    /** 菜单（取代 Outlined.Menu） */
    val Menu: ImageVector by lazy { icon("Menu", "M4.5 7h15 M4.5 12h15 M4.5 17h15") }
    /** 更多（取代 旧 More, Outlined.MoreVert） */
    val More: ImageVector by lazy { icon("More", "F:M4.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "F:M10.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z", "F:M16.4 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z") }
    /** 拖动排序（取代 Outlined.DragHandle） */
    val DragHandle: ImageVector by lazy { icon("DragHandle", "M5.5 9.5h13 M5.5 14.5h13") }
    /** 全屏（取代 旧 Expand） */
    val Expand: ImageVector by lazy { icon("Expand", "M14.5 4.25h5.25V9.5 M19.5 4.5l-5 5 M9.5 19.75H4.25V14.5 M4.5 19.5l5-5") }
    /** 设置（App 设置入口） */
    val Gear: ImageVector by lazy { icon("Gear", "M9.72 6.13L9.99 3.43A8.8 8.8 0 0 1 14.01 3.43L14.28 6.13A6.3 6.3 0 0 1 15.95 7.09L18.42 5.98A8.8 8.8 0 0 1 20.42 9.45L18.23 11.04A6.3 6.3 0 0 1 18.23 12.96L20.42 14.55A8.8 8.8 0 0 1 18.42 18.02L15.95 16.91A6.3 6.3 0 0 1 14.28 17.87L14.01 20.57A8.8 8.8 0 0 1 9.99 20.57L9.72 17.87A6.3 6.3 0 0 1 8.05 16.91L5.58 18.02A8.8 8.8 0 0 1 3.58 14.55L5.77 12.96A6.3 6.3 0 0 1 5.77 11.04L3.58 9.45A8.8 8.8 0 0 1 5.58 5.98L8.05 7.09A6.3 6.3 0 0 1 9.72 6.13Z", "M9.4 12a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z") }
    /** 设置/调节（取代 旧 Settings, Outlined.Tune） */
    val Settings: ImageVector by lazy { icon("Settings", "M4.5 7.5h6.25 M17.25 7.5h2.25 M4.5 16.5h2.25 M13.25 16.5h6.25", "M11.25 7.5a2.75 2.75 0 1 0 5.5 0a2.75 2.75 0 1 0 -5.5 0z", "M7.25 16.5a2.75 2.75 0 1 0 5.5 0a2.75 2.75 0 1 0 -5.5 0z") }

    // ---- 状态 ----
    /** 信息/关于（取代 Outlined.Info, 旧 Info） */
    val Info: ImageVector by lazy { icon("Info", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 11.25v5", "F:M10.7 7.9a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z") }
    /** 出错（取代 Outlined.ErrorOutline） */
    val Error: ImageVector by lazy { icon("Error", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 7.5v5", "F:M10.7 16.1a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z") }
    /** 等待回答（取代 AutoMirrored.Outlined.HelpOutline） */
    val Help: ImageVector by lazy { icon("Help", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M9.6 9.75a2.5 2.5 0 1 1 3.6 2.25c-.7.33-1.2 1-1.2 1.8v.2", "F:M10.7 16.75a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z", mirror = true) }
    /** 步骤完成（取代 Outlined.CheckCircle） */
    val CheckCircle: ImageVector by lazy { icon("CheckCircle", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M8.1 12.3l2.75 2.7 5.05-5.5") }
    /** 被拒绝（取代 Outlined.Block） */
    val Block: ImageVector by lazy { icon("Block", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M5.75 5.75l12.5 12.5") }
    /** 未勾选（取代 Outlined.CheckBoxOutlineBlank） */
    val CheckboxOff: ImageVector by lazy { icon("CheckboxOff", "M11.8 4H12.2C18.05 4 20 5.95 20 11.8V12.2C20 18.05 18.05 20 12.2 20H11.8C5.95 20 4 18.05 4 12.2V11.8C4 5.95 5.95 4 11.8 4z") }
    /** 已勾选（取代 Outlined.CheckBox） */
    val CheckboxOn: ImageVector by lazy { icon("CheckboxOn", "F:M11.8 4H12.2C18.05 4 20 5.95 20 11.8V12.2C20 18.05 18.05 20 12.2 20H11.8C5.95 20 4 18.05 4 12.2V11.8C4 5.95 5.95 4 11.8 4z M10.19 15.61L10.41 15.77L10.66 15.87L10.92 15.9L11.19 15.86L11.43 15.75L11.64 15.57L16.64 10.07L16.79 9.86L16.88 9.61L16.9 9.35L16.85 9.1L16.74 8.86L16.57 8.66L16.36 8.51L16.11 8.42L15.85 8.4L15.6 8.45L15.36 8.56L15.16 8.73L10.87 13.45L8.96 11.54L8.75 11.38L8.51 11.28L8.25 11.25L7.99 11.28L7.75 11.38L7.54 11.54L7.38 11.75L7.28 11.99L7.25 12.25L7.28 12.51L7.38 12.75L7.54 12.96z") }
    /** 收藏（未选）（取代 Outlined.StarBorder） */
    val Star: ImageVector by lazy { icon("Star", "M13.07 5.79L14.43 8.44A1.2 1.2 0 0 0 15.3 9.07L18.25 9.55A1.2 1.2 0 0 1 18.91 11.58L16.8 13.69A1.2 1.2 0 0 0 16.47 14.72L16.93 17.67A1.2 1.2 0 0 1 15.2 18.92L12.54 17.57A1.2 1.2 0 0 0 11.46 17.57L8.8 18.92A1.2 1.2 0 0 1 7.07 17.67L7.53 14.72A1.2 1.2 0 0 0 7.2 13.69L5.09 11.58A1.2 1.2 0 0 1 5.75 9.55L8.7 9.07A1.2 1.2 0 0 0 9.57 8.44L10.93 5.79A1.2 1.2 0 0 1 13.07 5.79z") }
    /** 收藏（已选）（取代 Filled.Star） */
    val StarFill: ImageVector by lazy { icon("StarFill", "M13.07 5.79L14.43 8.44A1.2 1.2 0 0 0 15.3 9.07L18.25 9.55A1.2 1.2 0 0 1 18.91 11.58L16.8 13.69A1.2 1.2 0 0 0 16.47 14.72L16.93 17.67A1.2 1.2 0 0 1 15.2 18.92L12.54 17.57A1.2 1.2 0 0 0 11.46 17.57L8.8 18.92A1.2 1.2 0 0 1 7.07 17.67L7.53 14.72A1.2 1.2 0 0 0 7.2 13.69L5.09 11.58A1.2 1.2 0 0 1 5.75 9.55L8.7 9.07A1.2 1.2 0 0 0 9.57 8.44L10.93 5.79A1.2 1.2 0 0 1 13.07 5.79z", "F:M13.07 5.79L14.43 8.44A1.2 1.2 0 0 0 15.3 9.07L18.25 9.55A1.2 1.2 0 0 1 18.91 11.58L16.8 13.69A1.2 1.2 0 0 0 16.47 14.72L16.93 17.67A1.2 1.2 0 0 1 15.2 18.92L12.54 17.57A1.2 1.2 0 0 0 11.46 17.57L8.8 18.92A1.2 1.2 0 0 1 7.07 17.67L7.53 14.72A1.2 1.2 0 0 0 7.2 13.69L5.09 11.58A1.2 1.2 0 0 1 5.75 9.55L8.7 9.07A1.2 1.2 0 0 0 9.57 8.44L10.93 5.79A1.2 1.2 0 0 1 13.07 5.79z") }
    /** 时间（取代 旧 Clock） */
    val Clock: ImageVector by lazy { icon("Clock", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M12 7.5V12l3 2") }
    /** 诊断（取代 旧 Pulse） */
    val Pulse: ImageVector by lazy { icon("Pulse", "M3 12.5h3.6c.4 0 .75-.25.9-.62l1.6-4.1c.3-.8 1.45-.78 1.72.04l3.36 9.36c.28.8 1.4.83 1.72.05l1.6-4.1c.15-.38.5-.63.9-.63H21") }
    /** 性能/速度（取代 旧 Gauge） */
    val Gauge: ImageVector by lazy { icon("Gauge", "M4.9 17.75a8 8 0 1 1 14.2 0", "M12 13.5l3.25-3.75", "F:M10.4 13.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0z") }

    // ---- 媒体 ----
    /** 播放（取代 Outlined.PlayArrow） */
    val Play: ImageVector by lazy { icon("Play", "F:M9.65 5.88L17.85 10.61A1.6 1.6 0 0 1 17.85 13.39L9.65 18.12A1.6 1.6 0 0 1 7.25 16.73L7.25 7.27A1.6 1.6 0 0 1 9.65 5.88z") }
    /** 视频播放（缩略图上） */
    val PlayCircle: ImageVector by lazy { icon("PlayCircle", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "F:M 11.09,8.33 L 16.01,11.17 A 0.96,0.96 0 0,1 16.01,12.83 L 11.09,15.67 A 0.96,0.96 0 0,1 9.65,14.84 L 9.65,9.16 A 0.96,0.96 0 0,1 11.09,8.33 z") }
    /** 停止生成（取代 旧 Stop） */
    val Stop: ImageVector by lazy { icon("Stop", "F:M10.73 6.5H13.27C16.44 6.5 17.5 7.56 17.5 10.73V13.27C17.5 16.44 16.44 17.5 13.27 17.5H10.73C7.56 17.5 6.5 16.44 6.5 13.27V10.73C6.5 7.56 7.56 6.5 10.73 6.5z") }
    /** 停止播放/录音（取代 Outlined.StopCircle, 旧 StopSpeak） */
    val StopCircle: ImageVector by lazy { icon("StopCircle", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "F:M11.22 8.75H12.78C14.63 8.75 15.25 9.37 15.25 11.22V12.78C15.25 14.63 14.63 15.25 12.78 15.25H11.22C9.37 15.25 8.75 14.63 8.75 12.78V11.22C8.75 9.37 9.37 8.75 11.22 8.75z") }
    /** 麦克风（取代 Outlined.Mic, w30_ic_mic） */
    val Mic: ImageVector by lazy { icon("Mic", "M12 3H12C14.44 3 15.25 3.81 15.25 6.25V11.25C15.25 13.69 14.44 14.5 12 14.5H12C9.56 14.5 8.75 13.69 8.75 11.25V6.25C8.75 3.81 9.56 3 12 3z", "M5.5 11.25a6.5 6.5 0 0 0 13 0 M12 17.75V20.5") }
    /** 静音（取代 Outlined.MicOff） */
    val MicOff: ImageVector by lazy { icon("MicOff", "F:M11.81 2L12.69 2.02L13.33 2.1L13.97 2.25L14.49 2.46L14.92 2.72L15.33 3.09L15.64 3.5L15.9 4L16.15 4.89L16.24 5.9L16.25 11.42L16.15 12.61L14.25 10.71L14.23 5.7L14.1 4.9L13.97 4.6L13.83 4.42L13.6 4.25L13.27 4.13L12.43 4.01L11.21 4.04L10.45 4.23L10.14 4.45L9.93 4.83L9.79 5.46L9.75 6.21L7.96 4.42L8.16 3.86L8.44 3.37L8.77 2.98L9.25 2.61L9.75 2.35L10.33 2.17L10.99 2.05z M7.75 11.29L11.96 15.5L10.96 15.44L10.07 15.26L9.33 14.94L8.77 14.52L8.31 13.92L8 13.22L7.82 12.42z M4.57 12.24L4.51 11.09L4.56 10.9L4.77 10.57L5.09 10.34L5.47 10.25L5.85 10.31L6.03 10.4L6.31 10.67L6.47 11.02L6.6 12.3L6.78 12.98L7.05 13.64L7.59 14.54L8.3 15.32L9.15 15.95L9.77 16.28L10.44 16.52L11.12 16.68L11.82 16.75L12.53 16.72L13.1 16.64L14.71 18.24L13.7 18.55L13 18.68L12.98 20.7L12.92 20.88L12.71 21.21L12.56 21.33L12.2 21.48L11.8 21.48L11.44 21.33L11.17 21.06L11.08 20.88L11 20.5L11 18.68L9.84 18.43L8.99 18.12L8.5 17.88L7.74 17.42L7.3 17.09L6.31 16.14L5.7 15.31L5.23 14.48L4.87 13.58z M18.52 14.96L17.02 13.49L17.22 12.98L17.4 12.3L17.5 11.22L17.59 10.84L17.82 10.52L17.97 10.4L18.15 10.31L18.53 10.25L18.91 10.34L19.23 10.57L19.44 10.9L19.5 11.28L19.43 12.24L19.25 13.18L18.94 14.09z", "M4.5 4.5L19.5 19.5") }
    /** 朗读/音效（取代 旧 Speaker, 旧 Sound） */
    val Speaker: ImageVector by lazy { icon("Speaker", "M4 10.25c0-.97.78-1.75 1.75-1.75h1.5c.43 0 .85-.16 1.17-.45L11 5.75c.48-.43 1.25-.09 1.25.56v11.38c0 .65-.77.99-1.25.56l-2.58-2.3a1.75 1.75 0 0 0-1.17-.45h-1.5A1.75 1.75 0 0 1 4 13.75z", "M15.5 9.25a3.9 3.9 0 0 1 0 5.5 M18.25 6.75a7.5 7.5 0 0 1 0 10.5") }
    /** 语音（取代 旧 Voice） */
    val Voice: ImageVector by lazy { icon("Voice", "M4.5 10.5v3 M8.25 7.5v9 M12 4.5v15 M15.75 8v8 M19.5 10.5v3") }
    /** 音频附件（取代 Outlined.Audiotrack） */
    val MusicNote: ImageVector by lazy { icon("MusicNote", "M9.5 17.5V6.6c0-.7.48-1.3 1.16-1.46l6.5-1.5A1.5 1.5 0 0 1 19 5.1V15.5", "M4.5 17.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z", "M14 15.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z") }
    /** 视频附件（取代 Outlined.Movie） */
    val Video: ImageVector by lazy { icon("Video", "M8.2 6H10.3C14.2 6 15.5 7.3 15.5 11.2V12.8C15.5 16.7 14.2 18 10.3 18H8.2C4.3 18 3 16.7 3 12.8V11.2C3 7.3 4.3 6 8.2 6z", "M15.5 10.6l3.6-2.2c.75-.45 1.7.09 1.7.96v5.28c0 .87-.95 1.41-1.7.96l-3.6-2.2") }
    /** 图片（取代 旧 Image, w30_ic_image） */
    val Image: ImageVector by lazy { icon("Image", "M9.5 4H14.5C19.38 4 21 5.62 21 10.5V13.5C21 18.38 19.38 20 14.5 20H9.5C4.62 20 3 18.38 3 13.5V10.5C3 5.62 4.62 4 9.5 4z", "M3.5 16.25l3.9-3.9a1.75 1.75 0 0 1 2.45 0l6.9 6.9 M14 16l1.4-1.4a1.75 1.75 0 0 1 2.45 0l2.8 2.8", "F:M13.75 9a1.75 1.75 0 1 0 3.5 0a1.75 1.75 0 1 0 -3.5 0z") }
    /** 相册（取代 Outlined.PhotoLibrary） */
    val Gallery: ImageVector by lazy { icon("Gallery", "M8.53 7.5H10.97C15.12 7.5 16.5 8.88 16.5 13.03V15.47C16.5 19.62 15.12 21 10.97 21H8.53C4.38 21 3 19.62 3 15.47V13.03C3 8.88 4.38 7.5 8.53 7.5z", "M7.25 4h9.25a4 4 0 0 1 4 4v9.25", "M3.5 18l2.75-2.75a1.6 1.6 0 0 1 2.25 0l5 5", "F:M10.1 11.75a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z") }
    /** 拍照（取代 旧 Camera） */
    val Camera: ImageVector by lazy { icon("Camera", "M3.5 10a3.5 3.5 0 0 1 3.5-3.5h.9c.5 0 .95-.25 1.2-.66l.6-.98c.36-.58 1-.94 1.69-.94h1.22c.69 0 1.33.36 1.69.94l.6.98c.25.41.7.66 1.2.66h.9a3.5 3.5 0 0 1 3.5 3.5v6.5a3.5 3.5 0 0 1-3.5 3.5H7a3.5 3.5 0 0 1-3.5-3.5z", "M8.4 13a3.6 3.6 0 1 0 7.2 0a3.6 3.6 0 1 0 -7.2 0z") }
    /** 切换镜头（取代 Outlined.FlipCameraAndroid） */
    val CameraFlip: ImageVector by lazy { icon("CameraFlip", "M5.2 10.5a7 7 0 0 1 12.3-3.5 M18.8 13.5a7 7 0 0 1-12.3 3.5", "M17.9 3.6v3.75h-3.75 M6.1 20.4v-3.75h3.75", "M9.4 12a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z") }
    /** 小游戏 */
    val Game: ImageVector by lazy { icon("Game", "M7.9 7.4h8.2a4.6 4.6 0 0 1 4.5 3.7l.8 4.1a2.35 2.35 0 0 1-4.05 2l-1.95-1.6H8.6l-1.95 1.6a2.35 2.35 0 0 1-4.05-2l.8-4.1A4.6 4.6 0 0 1 7.9 7.4z", "M8 10.25v2.75 M6.6 11.6h2.8", "F:M14.55 10.8a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0z", "F:M16.45 12.7a1.05 1.05 0 1 0 2.1 0a1.05 1.05 0 1 0 -2.1 0z") }
    /** 4.0.1：小应用（四格；取代小游戏手柄用在「存进小应用」和工坊入口） */
    val Apps: ImageVector by lazy { icon("Apps", "M6.2 4.5h2.6a1.7 1.7 0 0 1 1.7 1.7v2.6a1.7 1.7 0 0 1-1.7 1.7H6.2a1.7 1.7 0 0 1-1.7-1.7V6.2a1.7 1.7 0 0 1 1.7-1.7z", "M15.2 4.5h2.6a1.7 1.7 0 0 1 1.7 1.7v2.6a1.7 1.7 0 0 1-1.7 1.7h-2.6a1.7 1.7 0 0 1-1.7-1.7V6.2a1.7 1.7 0 0 1 1.7-1.7z", "M6.2 13.5h2.6a1.7 1.7 0 0 1 1.7 1.7v2.6a1.7 1.7 0 0 1-1.7 1.7H6.2a1.7 1.7 0 0 1-1.7-1.7v-2.6a1.7 1.7 0 0 1 1.7-1.7z", "M15.2 13.5h2.6a1.7 1.7 0 0 1 1.7 1.7v2.6a1.7 1.7 0 0 1-1.7 1.7h-2.6a1.7 1.7 0 0 1-1.7-1.7v-2.6a1.7 1.7 0 0 1 1.7-1.7z") }
    /** 闪电/速度/资源档（取代 Rounded.Bolt, Outlined.Bolt, 旧 Bolt） */
    val Bolt: ImageVector by lazy { icon("Bolt", "M13.48 3.52L5.86 12.6A0.7 0.7 0 0 0 6.4 13.75L11.53 13.75A0.35 0.35 0 0 1 11.87 14.2L10.09 20.25A0.25 0.25 0 0 0 10.52 20.48L18.14 11.4A0.7 0.7 0 0 0 17.6 10.25L12.47 10.25A0.35 0.35 0 0 1 12.13 9.8L13.91 3.75A0.25 0.25 0 0 0 13.48 3.52z") }
    /** 闪光灯开（取代 Outlined.FlashOn） */
    val FlashOn: ImageVector by lazy { icon("FlashOn", "M13.48 3.52L5.86 12.6A0.7 0.7 0 0 0 6.4 13.75L11.53 13.75A0.35 0.35 0 0 1 11.87 14.2L10.09 20.25A0.25 0.25 0 0 0 10.52 20.48L18.14 11.4A0.7 0.7 0 0 0 17.6 10.25L12.47 10.25A0.35 0.35 0 0 1 12.13 9.8L13.91 3.75A0.25 0.25 0 0 0 13.48 3.52z") }
    /** 闪光灯关（取代 Outlined.FlashOff） */
    val FlashOff: ImageVector by lazy { icon("FlashOff", "F:M10.67 14.75L6.4 14.75L6.02 14.71L5.74 14.62L5.24 14.3L4.97 13.98L4.83 13.72L4.7 13.14L4.74 12.67L4.83 12.39L5.09 11.96L6.61 10.15L8.03 11.57L7.04 12.75L9.21 12.75L12.4 15.94L12.06 17.09L12.74 16.28L14.16 17.7L11.29 21.12L10.83 21.46L10.28 21.57L9.74 21.42L9.32 21.05L9.1 20.54L9.09 20.21z M17.39 13.85L15.97 12.43L16.96 11.25L14.79 11.25L11.6 8.06L11.94 6.91L11.26 7.72L9.84 6.3L12.71 2.88L13.17 2.54L13.72 2.43L14.26 2.58L14.68 2.95L14.83 3.24L14.91 3.68L14.87 4.03L13.33 9.25L17.6 9.25L17.98 9.29L18.26 9.38L18.62 9.59L18.96 9.92L19.17 10.28L19.26 10.57L19.3 11.03L19.26 11.33L19.12 11.72L18.91 12.04z", "M4.5 4.5L19.5 19.5") }
    /** 闪光灯自动（取代 Outlined.FlashAuto） */
    val FlashAuto: ImageVector by lazy { icon("FlashAuto", "M 9.78,3.22 L 3.69,10.48 A 0.56,0.56 0 0,0 4.12,11.4 L 8.22,11.4 A 0.28,0.28 0 0,1 8.5,11.76 L 7.07,16.6 A 0.2,0.2 0 0,0 7.42,16.78 L 13.51,9.52 A 0.56,0.56 0 0,0 13.08,8.6 L 8.98,8.6 A 0.28,0.28 0 0,1 8.7,8.24 L 10.13,3.4 A 0.2,0.2 0 0,0 9.78,3.22 z", "M14.9 20.5l2.35-5.9c.17-.42.33-.55.5-.55s.33.13.5.55l2.35 5.9 M15.85 18.25h3.8") }
    /** 裁剪（取代 Outlined.Crop） */
    val Crop: ImageVector by lazy { icon("Crop", "M7 3.5v10a3.5 3.5 0 0 0 3.5 3.5h10 M3.5 7h10A3.5 3.5 0 0 1 17 10.5v10") }
    /** 向左旋转（取代 Outlined.RotateLeft） */
    val RotateLeft: ImageVector by lazy { icon("RotateLeft", "M7.4 10.5H9.6C12.53 10.5 13.5 11.47 13.5 14.4V16.6C13.5 19.52 12.53 20.5 9.6 20.5H7.4C4.47 20.5 3.5 19.52 3.5 16.6V14.4C3.5 11.47 4.47 10.5 7.4 10.5z", "M20 15.5V12.25a6.5 6.5 0 0 0-6.5-6.5H8.5 M10.5 3.75l-2 2 2 2") }
    /** 画笔（取代 Outlined.Brush） */
    val Brush: ImageVector by lazy { icon("Brush", "M 18.65,5.35 L 18.65,5.35 C 19.5,6.2 19.5,6.77 18.65,7.62 L 13.7,12.57 C 12.85,13.41 12.28,13.41 11.43,12.57 L 11.43,12.57 C 10.59,11.72 10.59,11.15 11.43,10.3 L 16.38,5.35 C 17.23,4.5 17.8,4.5 18.65,5.35 z", "M9.4 13.1a3.1 3.1 0 0 0-4.4 0c-1.4 1.4-.6 3.6-2 5.4 2.6.75 5.3.4 6.8-1.1a3.1 3.1 0 0 0-.4-4.3z") }

    // ---- 文件 ----
    /** 文件夹（取代 旧 Folder, Outlined.Folder, Outlined.FolderOpen） */
    val Folder: ImageVector by lazy { icon("Folder", "M3.5 8.25A3.75 3.75 0 0 1 7.25 4.5h2.2c.8 0 1.55.35 2.05.95l.9 1.1c.5.6 1.25.95 2.05.95h2.3a3.75 3.75 0 0 1 3.75 3.75v5A3.75 3.75 0 0 1 16.75 20h-9.5A3.75 3.75 0 0 1 3.5 16.25z") }
    /** 新建文件夹（取代 旧 FolderPlus, Outlined.CreateNewFolder） */
    val FolderPlus: ImageVector by lazy { icon("FolderPlus", "M3.5 8.25A3.75 3.75 0 0 1 7.25 4.5h2.2c.8 0 1.55.35 2.05.95l.9 1.1c.5.6 1.25.95 2.05.95h2.3a3.75 3.75 0 0 1 3.75 3.75v5A3.75 3.75 0 0 1 16.75 20h-9.5A3.75 3.75 0 0 1 3.5 16.25z", "M12 11.25v5 M9.5 13.75h5") }
    /** 文件（取代 Outlined.InsertDriveFile） */
    val File: ImageVector by lazy { icon("File", "M8.5 3.5h4.3c.66 0 1.3.26 1.77.73l4.2 4.2c.47.47.73 1.1.73 1.77V16.5a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-9a4 4 0 0 1 4-4z", "M13 3.75V7a2 2 0 0 0 2 2h4.25") }
    /** 文本文件（取代 旧 File, Outlined.Description） */
    val FileText: ImageVector by lazy { icon("FileText", "M8.5 3.5h4.3c.66 0 1.3.26 1.77.73l4.2 4.2c.47.47.73 1.1.73 1.77V16.5a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-9a4 4 0 0 1 4-4z", "M13 3.75V7a2 2 0 0 0 2 2h4.25", "M8.75 13h6.5 M8.75 16.5h4") }
    /** 选音频文件（取代 Outlined.AudioFile） */
    val FileAudio: ImageVector by lazy { icon("FileAudio", "M8.5 3.5h4.3c.66 0 1.3.26 1.77.73l4.2 4.2c.47.47.73 1.1.73 1.77V16.5a4 4 0 0 1-4 4h-7a4 4 0 0 1-4-4v-9a4 4 0 0 1 4-4z", "M13 3.75V7a2 2 0 0 0 2 2h4.25", "M9 14v2 M12 12.5v5 M15 13.5v3") }
    /** 附件/对话文件（取代 Outlined.AttachFile） */
    val Paperclip: ImageVector by lazy { icon("Paperclip", "M19.25 11.75l-7 7a4.75 4.75 0 0 1-6.7-6.7l7.5-7.5a3.15 3.15 0 0 1 4.45 4.45l-7.4 7.4a1.55 1.55 0 0 1-2.2-2.2l6.75-6.75") }
    /** 档案模式（取代 旧 Archive） */
    val Archive: ImageVector by lazy { icon("Archive", "M6 4H18C19.88 4 20.5 4.62 20.5 6.5V6.5C20.5 8.38 19.88 9 18 9H6C4.12 9 3.5 8.38 3.5 6.5V6.5C3.5 4.62 4.12 4 6 4z", "M5 9v8a3.5 3.5 0 0 0 3.5 3.5h7A3.5 3.5 0 0 0 19 17V9", "M10 13h4") }
    /** 存储空间（取代 旧 Storage） */
    val Storage: ImageVector by lazy { icon("Storage", "M12 3.5c4.3 0 7.75 1.35 7.75 3s-3.45 3-7.75 3-7.75-1.35-7.75-3 3.45-3 7.75-3z", "M4.25 6.5v11c0 1.65 3.45 3 7.75 3s7.75-1.35 7.75-3v-11 M4.25 12c0 1.65 3.45 3 7.75 3s7.75-1.35 7.75-3") }
    /** 源码（取代 旧 Code） */
    val Code: ImageVector by lazy { icon("Code", "M8.25 7.75L4 12l4.25 4.25 M15.75 7.75L20 12l-4.25 4.25 M13.25 5.25l-2.5 13.5") }
    /** 自定义指令（取代 旧 Prompt） */
    val Prompt: ImageVector by lazy { icon("Prompt", "M11.8 4H12.2C18.05 4 20 5.95 20 11.8V12.2C20 18.05 18.05 20 12.2 20H11.8C5.95 20 4 18.05 4 12.2V11.8C4 5.95 5.95 4 11.8 4z", "M8.25 9.5l2.5 2.5-2.5 2.5 M13.25 14.5h2.5") }

    // ---- 对话 ----
    /** 对话（取代 旧 Chat, Outlined.Forum, w30_ic_chat） */
    val Chat: ImageVector by lazy { icon("Chat", "M9 4.5h6a5.5 5.5 0 0 1 5.5 5.5v2a5.5 5.5 0 0 1-5.5 5.5h-2.6l-3.75 2.9c-.6.45-1.45.03-1.45-.72V17.2A5.5 5.5 0 0 1 3.5 12V10A5.5 5.5 0 0 1 9 4.5z") }
    /** 新对话（取代 Outlined.EditNote） */
    val NewChat: ImageVector by lazy { icon("NewChat", "M9 4.5h6a5.5 5.5 0 0 1 5.5 5.5v2a5.5 5.5 0 0 1-5.5 5.5h-2.6l-3.75 2.9c-.6.45-1.45.03-1.45-.72V17.2A5.5 5.5 0 0 1 3.5 12V10A5.5 5.5 0 0 1 9 4.5z", "M12 8.5v4.5 M9.75 10.75h4.5") }
    /** 发送（取代 旧 Send） */
    val Send: ImageVector by lazy { icon("Send", "M12 19V5.5 M6.75 10.75L12 5.5l5.25 5.25") }
    /** 智能体（取代 旧 Agent） */
    val Agent: ImageVector by lazy { icon("Agent", "M10.5 8H13.5C18.19 8 19.75 9.56 19.75 14.25V14.25C19.75 18.94 18.19 20.5 13.5 20.5H10.5C5.81 20.5 4.25 18.94 4.25 14.25V14.25C4.25 9.56 5.81 8 10.5 8z", "M12 8V5.75", "F:M10.6 3.9a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", "F:M7.9 14a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0 -2.7 0z", "F:M13.4 14a1.35 1.35 0 1 0 2.7 0a1.35 1.35 0 1 0 -2.7 0z") }
    /** 生成/AI（取代 旧 Spark） */
    val Spark: ImageVector by lazy { icon("Spark", "M12 3.5c.55 4.4 2.95 6.85 7.5 8.5-4.55 1.65-6.95 4.1-7.5 8.5-.55-4.4-2.95-6.85-7.5-8.5 4.55-1.65 6.95-4.1 7.5-8.5z") }
    /** 智能建议/问 AI（取代 Outlined.AutoAwesome, w31_ic_spark） */
    val Sparkles: ImageVector by lazy { icon("Sparkles", "M 10,6.45 c 0.44,3.52 2.36,5.48 6,6.8 c -3.64,1.32 -5.56,3.28 -6,6.8 c -0.44,-3.52 -2.36,-5.48 -6,-6.8 c 3.64,-1.32 5.56,-3.28 6,-6.8 z", "M 18,2.94 c 0.2,1.58 1.06,2.47 2.7,3.06 c -1.64,0.59 -2.5,1.48 -2.7,3.06 c -0.2,-1.58 -1.06,-2.47 -2.7,-3.06 c 1.64,-0.59 2.5,-1.48 2.7,-3.06 z") }
    /** 深度思考（关）（取代 旧 Think） */
    val Think: ImageVector by lazy { icon("Think", "M 12,6.1 a 5.25,5.25 0 0,0 -3.1,9.5 c 0.6,0.45 0.95,1.1 0.95,1.85 l 0,0.4 l 4.3,0 l 0,-0.4 c 0,-0.75 0.35,-1.4 0.95,-1.85 A 5.25,5.25 0 0,0 12,6.1 z", "M 10,20.35 l 4,0") }
    /** 思考·低（取代 旧 ThinkLow） */
    val ThinkLow: ImageVector by lazy { icon("ThinkLow", "M 12,6.1 a 5.25,5.25 0 0,0 -3.1,9.5 c 0.6,0.45 0.95,1.1 0.95,1.85 l 0,0.4 l 4.3,0 l 0,-0.4 c 0,-0.75 0.35,-1.4 0.95,-1.85 A 5.25,5.25 0 0,0 12,6.1 z", "M 10,20.35 l 4,0", "F:M10.85 3.2a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z") }
    /** 思考·中（取代 旧 ThinkMid） */
    val ThinkMid: ImageVector by lazy { icon("ThinkMid", "M 12,6.1 a 5.25,5.25 0 0,0 -3.1,9.5 c 0.6,0.45 0.95,1.1 0.95,1.85 l 0,0.4 l 4.3,0 l 0,-0.4 c 0,-0.75 0.35,-1.4 0.95,-1.85 A 5.25,5.25 0 0,0 12,6.1 z", "M 10,20.35 l 4,0", "F:M10.85 3.2a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M4.75 5.7a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M16.95 5.7a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z") }
    /** 思考·高（取代 旧 ThinkHigh） */
    val ThinkHigh: ImageVector by lazy { icon("ThinkHigh", "M 12,6.1 a 5.25,5.25 0 0,0 -3.1,9.5 c 0.6,0.45 0.95,1.1 0.95,1.85 l 0,0.4 l 4.3,0 l 0,-0.4 c 0,-0.75 0.35,-1.4 0.95,-1.85 A 5.25,5.25 0 0,0 12,6.1 z", "M 10,20.35 l 4,0", "F:M10.85 3.2a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M4.75 5.7a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M16.95 5.7a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M2.45 11.5a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z", "F:M19.25 11.5a1.15 1.15 0 1 0 2.3 0a1.15 1.15 0 1 0 -2.3 0z") }
    /** 长期记忆（取代 旧 Memory, Outlined.Face） */
    val Memory: ImageVector by lazy { icon("Memory", "M 5,17.5 L 5,6.5 a 3.5,3.5 0 0,1 3.5,-3.5 L 19,3 L 19,16 L 7.5,16 a 2.5,2.5 0 0,0 0,5 L 19,21", "M 10.5,3 l 0,6 l 2,-1.5 l 2,1.5 l 0,-6") }
    /** 翻译（取代 旧 Translate, w31_ic_translate） */
    val Translate: ImageVector by lazy { icon("Translate", "M4 5.5h8 M8 3.5v2 M10.25 5.5c-.6 3-2.6 5.5-5.5 7 M6.5 8.75c1 1.5 2.4 2.65 4 3.35", "M12.75 20.5l3.4-8.45c.15-.36.3-.5.6-.5s.45.14.6.5l3.4 8.45 M14.1 17.5h5.3") }
    /** 技能（取代 旧 Skill） */
    val Skill: ImageVector by lazy { icon("Skill", "M7 7.5h2.9a2.6 2.6 0 1 1 4.2 0H17a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3v-2.4a2.6 2.6 0 1 0 0-4.2V10.5a3 3 0 0 1 3-3z") }
    /** 工具/执行中（取代 旧 Tool, Outlined.Build, w30_ic_tool） */
    val Tool: ImageVector by lazy { icon("Tool", "M 16.93,4.12 L 14.42,6.63 a 2.23,2.23 45 0,0 3.15,3.15 L 20.08,7.27 A 5.72,5.72 45 0,1 12.66,14.69 L 8.2,19.15 a 2.23,2.23 45 0,1 -3.15,-3.15 L 9.51,11.54 A 5.72,5.72 45 0,1 16.93,4.12 z") }
    /** 上下文（取代 旧 Layers） */
    val Layers: ImageVector by lazy { icon("Layers", "M10.9 4.3c.7-.35 1.5-.35 2.2 0l6.1 3.05c.75.37.75 1.43 0 1.8l-6.1 3.05c-.7.35-1.5.35-2.2 0L4.8 9.15c-.75-.37-.75-1.43 0-1.8z", "M4.5 12.75l6.4 3.2c.7.35 1.5.35 2.2 0l6.4-3.2 M4.5 16.5l6.4 3.2c.7.35 1.5.35 2.2 0l6.4-3.2") }
    /** 打断（取代 Outlined.PanTool） */
    val Hand: ImageVector by lazy { icon("Hand", "M7.5 13.5V6.75a2 2 0 0 1 4 0v4 M11.5 10.5V5a2 2 0 0 1 4 0v5.5 M15.5 10.5V7.5a2 2 0 0 1 4 0v6a7 7 0 0 1-7 7h-.6a6.4 6.4 0 0 1-5.1-2.55l-2.45-3.3a1.85 1.85 0 0 1 2.95-2.2L7.5 13.5") }
    /** 角色卡（取代 旧 Person） */
    val Person: ImageVector by lazy { icon("Person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z", "M4.75 20.25c.9-3.6 3.75-5.75 7.25-5.75s6.35 2.15 7.25 5.75") }
    /** 无角色（取代 Outlined.PersonOff） */
    val PersonOff: ImageVector by lazy { icon("PersonOff", "F:M15.29 11.76L13.88 10.34L14.4 9.79L14.7 9.3L14.9 8.76L14.99 8.19L14.97 7.62L14.85 7.05L14.61 6.53L14.28 6.06L13.87 5.65L13.21 5.26L12.48 5.04L11.9 5L11.15 5.12L10.61 5.34L10.13 5.65L9.66 6.13L8.24 4.71L8.66 4.28L9.44 3.71L10.3 3.3L11.23 3.06L11.87 3L12.45 3.02L13.39 3.2L14.28 3.55L15.09 4.07L15.79 4.73L16.34 5.52L16.73 6.39L16.95 7.33L16.99 8.29L16.84 9.24L16.49 10.2L15.99 11.02z M5.89 19.92L5.72 20.5L5.55 20.86L5.25 21.11L5.08 21.2L4.69 21.25L4.31 21.15L4 20.91L3.8 20.58L3.75 20.19L3.78 20L4.07 19.05L4.54 17.97L5.14 16.97L6.04 15.9L6.69 15.32L7.25 14.9L8 14.46L8.63 14.16L9.46 13.86L10.15 13.69L11.96 15.5L10.9 15.58L10.04 15.78L9.08 16.15L8.22 16.66L7.45 17.32L6.79 18.11L6.24 19.04z M18.35 20.69L19.93 19.07L20.25 20.19L20.2 20.58L20 20.91L19.86 21.05L19.5 21.22L19.12 21.24L18.75 21.11L18.59 21z", "M4.5 4.5L19.5 19.5") }
    /** 管理角色（取代 Outlined.ManageAccounts） */
    val People: ImageVector by lazy { icon("People", "M6 8.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z", "M3.25 19.75c.75-3.25 3.2-5.25 6.25-5.25s5.5 2 6.25 5.25 M15.25 5.3a3.5 3.5 0 0 1 0 6.4 M17.5 14.6c1.6.75 2.75 2.5 3.25 5.15") }
    /** 显示/视觉效果（取代 旧 Eye） */
    val Eye: ImageVector by lazy { icon("Eye", "M 3.07,12 c 2.12,-4.15 5.11,-6.27 8.93,-6.27 s 6.8,2.12 8.93,6.27 c -2.12,4.15 -5.11,6.27 -8.93,6.27 S 5.2,16.15 3.07,12 z", "M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z") }
    /** 隐藏/无痕（取代 旧 EyeOff, Outlined.VisibilityOff） */
    val EyeOff: ImageVector by lazy { icon("EyeOff", "F:M2.11 12.29L2.07 12.1L2.07 11.9L2.18 11.54L2.75 10.51L3.35 9.57L4 8.7L4.54 8.07L5.95 9.49L5 10.7L4.2 12L5.14 13.5L5.71 14.23L6.3 14.88L7.08 15.57L7.89 16.14L8.74 16.6L9.63 16.93L10.58 17.15L11.58 17.26L12.62 17.25L13.59 17.12L15.22 18.76L14.25 19.03L13.27 19.2L12.27 19.27L11.25 19.24L10.26 19.13L9.51 18.97L8.6 18.7L7.71 18.32L7.04 17.97L6.21 17.43L5.45 16.82L4.71 16.11L4.17 15.51L3.51 14.66L2.9 13.74z M19.47 15.92L18.05 14.51L19 13.3L19.8 12L18.86 10.5L18.29 9.77L17.7 9.12L16.92 8.43L16.11 7.86L15.26 7.4L14.37 7.07L13.42 6.85L12.42 6.74L11.38 6.75L10.41 6.88L8.78 5.24L10.02 4.92L11.5 4.74L13.02 4.78L14.46 5.02L15.65 5.4L16.94 6.02L17.98 6.72L19.11 7.7L19.98 8.68L20.79 9.78L21.68 11.27L21.89 11.71L21.93 11.9L21.93 12.1L21.82 12.46L21.11 13.72L20.32 14.89z M8.01 12.22L8.03 11.56L12.44 15.97L11.65 15.98L10.89 15.84L10.12 15.53L9.48 15.11L8.93 14.57L8.41 13.76L8.12 12.98z M15.97 12.44L11.56 8.03L12.35 8.02L13.17 8.17L14.05 8.56L14.71 9.06L15.33 9.79L15.72 10.53L15.96 11.46z", "M4.5 4.5L19.5 19.5") }
    /** 识屏（取代 w31_ic_screen） */
    val ScreenScan: ImageVector by lazy { icon("ScreenScan", "M4 9V8a4 4 0 0 1 4-4h1 M15 4h1a4 4 0 0 1 4 4v1 M20 15v1a4 4 0 0 1-4 4h-1 M9 20H8a4 4 0 0 1-4-4v-1", "M8 12h8") }

    // ---- 系统 ----
    /** 处理器/CPU（取代 旧 Chip, Outlined.DeveloperBoard, Outlined.Memory） */
    val Chip: ImageVector by lazy { icon("Chip", "M9.25 6H14.75C17.19 6 18 6.81 18 9.25V14.75C18 17.19 17.19 18 14.75 18H9.25C6.81 18 6 17.19 6 14.75V9.25C6 6.81 6.81 6 9.25 6z", "M9.25 3V6 M14.75 3V6 M9.25 18v3 M14.75 18v3 M3 9.25H6 M3 14.75H6 M18 9.25h3 M18 14.75h3", "F:M11.45 9.5H12.55C14.01 9.5 14.5 9.99 14.5 11.45V12.55C14.5 14.01 14.01 14.5 12.55 14.5H11.45C9.99 14.5 9.5 14.01 9.5 12.55V11.45C9.5 9.99 9.99 9.5 11.45 9.5z") }
    /** 模型管理（取代 旧 Cube） */
    val Cube: ImageVector by lazy { icon("Cube", "M10.9 3.6c.68-.38 1.52-.38 2.2 0l5.75 3.2c.7.39 1.15 1.13 1.15 1.94v6.52c0 .81-.45 1.55-1.15 1.94l-5.75 3.2c-.68.38-1.52.38-2.2 0l-5.75-3.2A2.22 2.22 0 0 1 4 15.26V8.74c0-.81.45-1.55 1.15-1.94z", "M4.5 7.75L12 12l7.5-4.25 M12 12v8.75") }
    /** 联网/浏览器（取代 旧 Globe） */
    val Globe: ImageVector by lazy { icon("Globe", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "M3.5 12h17", "M12 3c2.4 2.5 3.75 5.6 3.75 9s-1.35 6.5-3.75 9c-2.4-2.5-3.75-5.6-3.75-9S9.6 5.5 12 3z") }
    /** API 服务（取代 旧 Plug） */
    val Plug: ImageVector by lazy { icon("Plug", "M9 3.5v3.25 M15 3.5v3.25 M6.5 8.25c0-.83.67-1.5 1.5-1.5h8c.83 0 1.5.67 1.5 1.5v1.5a5.5 5.5 0 0 1-11 0z M12 15.25v5.25") }
    /** 启动时预加载（取代 旧 Power） */
    val Power: ImageVector by lazy { icon("Power", "M12 3.5v7.5 M7.25 6.4a7.25 7.25 0 1 0 9.5 0") }
    /** 通知/后台生成（取代 Outlined.Notifications） */
    val Bell: ImageVector by lazy { icon("Bell", "M 5.25,16.75 l 13.5,0 c 0.6,0 0.95,-0.7 0.6,-1.2 l -0.85,-1.2 a 3.5,3.5 0 0,1 -0.65,-2.03 L 17.85,10 a 5.85,5.85 0 0,0 -11.7,0 l 0,2.32 c 0,0.73 -0.23,1.44 -0.65,2.03 l -0.85,1.2 c -0.35,0.5 0,1.2 0.6,1.2 z", "M 10,19.75 a 2.25,2.25 0 0,0 4,0") }
    /** 屏幕常亮（取代 Outlined.ScreenLockPortrait） */
    val ScreenOn: ImageVector by lazy { icon("ScreenOn", "M11.03 3H12.97C17.12 3 18.5 4.38 18.5 8.53V15.47C18.5 19.62 17.12 21 12.97 21H11.03C6.88 21 5.5 19.62 5.5 15.47V8.53C5.5 4.38 6.88 3 11.03 3z", "F:M9.6 12a2.4 2.4 0 1 0 4.8 0a2.4 2.4 0 1 0 -4.8 0z", "F:M11 7.25a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "F:M11 16.75a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "F:M14.36 8.64a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "F:M14.36 15.36a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "F:M7.64 15.36a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z", "F:M7.64 8.64a1 1 0 1 0 2 0a1 1 0 1 0 -2 0z") }
    /** 应用内灵动岛（取代 旧 Island） */
    val Island: ImageVector by lazy { icon("Island", "M11.03 3H12.97C17.12 3 18.5 4.38 18.5 8.53V15.47C18.5 19.62 17.12 21 12.97 21H11.03C6.88 21 5.5 19.62 5.5 15.47V8.53C5.5 4.38 6.88 3 11.03 3z", "F:M10.75 5.25H13.25C14.19 5.25 14.5 5.56 14.5 6.5V6.5C14.5 7.44 14.19 7.75 13.25 7.75H10.75C9.81 7.75 9.5 7.44 9.5 6.5V6.5C9.5 5.56 9.81 5.25 10.75 5.25z") }
    /** 触感（取代 旧 Haptic） */
    val Haptic: ImageVector by lazy { icon("Haptic", "M11.9 4H12.1C15.03 4 16 4.97 16 7.9V16.1C16 19.02 15.03 20 12.1 20H11.9C8.97 20 8 19.02 8 16.1V7.9C8 4.97 8.97 4 11.9 4z", "M4.5 9v6 M19.5 9v6") }
    /** 配色（取代 旧 Palette） */
    val Palette: ImageVector by lazy { icon("Palette", "M12 3.25a8.75 8.75 0 0 0 0 17.5c1.25 0 1.85-.95 1.45-2-.4-1 .3-2.1 1.4-2.1h2.15a4 4 0 0 0 4-4C21 7.2 17 3.25 12 3.25z", "F:M6.35 11.5a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", "F:M9.1 7.75a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z", "F:M13.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z") }
    /** 纯色背景（取代 旧 Solid） */
    val Solid: ImageVector by lazy { icon("Solid", "M11.8 4H12.2C18.05 4 20 5.95 20 11.8V12.2C20 18.05 18.05 20 12.2 20H11.8C5.95 20 4 18.05 4 12.2V11.8C4 5.95 5.95 4 11.8 4z", "F:M11.5 8.25H12.5C14.94 8.25 15.75 9.06 15.75 11.5V12.5C15.75 14.94 14.94 15.75 12.5 15.75H11.5C9.06 15.75 8.25 14.94 8.25 12.5V11.5C8.25 9.06 9.06 8.25 11.5 8.25z") }
    /** 动态混色（取代 旧 Blend） */
    val Blend: ImageVector by lazy { icon("Blend", "M3 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z", "M9 12a6 6 0 1 0 12 0a6 6 0 1 0 -12 0z") }
    /** 外观/深浅（取代 旧 Contrast） */
    val Contrast: ImageVector by lazy { icon("Contrast", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", "F:M12 3a9 9 0 0 1 0 18z") }

    /** 全部图标名（单测 / 预览用）。 */
    val NAMES: List<String> = listOf(
        "Close",
        "Plus",
        "Check",
        "Trash",
        "TrashX",
        "Eraser",
        "Copy",
        "Paste",
        "Scissors",
        "Edit",
        "Rename",
        "Undo",
        "Reload",
        "Restore",
        "Search",
        "SearchOff",
        "Share",
        "Download",
        "Upload",
        "CloudDownload",
        "OpenExternal",
        "Pin",
        "Filter",
        "Sort",
        "Compress",
        "Uncompress",
        "Unlink",
        "Eject",
        "ArrowLeft",
        "ChevronLeft",
        "ChevronRight",
        "ChevronDown",
        "ChevronUp",
        "Menu",
        "More",
        "DragHandle",
        "Expand",
        "Gear",
        "Settings",
        "Info",
        "Error",
        "Help",
        "CheckCircle",
        "Block",
        "CheckboxOff",
        "CheckboxOn",
        "Star",
        "StarFill",
        "Clock",
        "Pulse",
        "Gauge",
        "Play",
        "PlayCircle",
        "Stop",
        "StopCircle",
        "Mic",
        "MicOff",
        "Speaker",
        "Voice",
        "MusicNote",
        "Video",
        "Image",
        "Gallery",
        "Camera",
        "CameraFlip",
        "Game",
        "Apps",
        "Bolt",
        "FlashOn",
        "FlashOff",
        "FlashAuto",
        "Crop",
        "RotateLeft",
        "Brush",
        "Folder",
        "FolderPlus",
        "File",
        "FileText",
        "FileAudio",
        "Paperclip",
        "Archive",
        "Storage",
        "Code",
        "Prompt",
        "Chat",
        "NewChat",
        "Send",
        "Agent",
        "Spark",
        "Sparkles",
        "Think",
        "ThinkLow",
        "ThinkMid",
        "ThinkHigh",
        "Memory",
        "Translate",
        "Skill",
        "Tool",
        "Layers",
        "Hand",
        "Person",
        "PersonOff",
        "People",
        "Eye",
        "EyeOff",
        "ScreenScan",
        "Chip",
        "Cube",
        "Globe",
        "Plug",
        "Power",
        "Bell",
        "ScreenOn",
        "Island",
        "Haptic",
        "Palette",
        "Solid",
        "Blend",
        "Contrast",
    )
}
