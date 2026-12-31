// RedefineNCM_KMP@8c2cc52 (ui/icon/AppIcons.kt) — LSPosed Android port, 2026-12-15. SPDX-License-Identifier: AGPL-3.0-only
// Modified 2026-12-29: original rounded player glyphs shared by the deck and AMLL.
// Modified 2026-12-31: isolate the original portrait AMLL glyphs from the shared player set.
package com.leejlredstar.redefinencm.kmp.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp
import com.redstar.redefinencm.PlayMode

/**
 * 播放控件使用独立绘制的 24 单位矢量图。其余 symbol() 路径来自
 * google/material-design-icons `symbols/web/<name>/materialsymbolsoutlined/`，
 * viewBox 为 `0 -960 960 960`，故用 group(translationY = 960f) 平移到正坐标系。
 */
object AppIcons {
    val Menu: ImageVector by lazy {
        symbol("Menu", "M120-240v-80h720v80H120Zm0-200v-80h720v80H120Zm0-200v-80h720v80H120Z")
    }
    val Clear: ImageVector by lazy {
        symbol("Clear", "m256-200-56-56 224-224-224-224 56-56 224 224 224-224 56 56-224 224 224 224-56 56-224-224-224 224Z")
    }
    val Refresh: ImageVector by lazy {
        playerGlyph("Refresh", line = "M20.5 10C19.5 5.9 16.3 3.5 12 3.5C7.1 3.5 3.5 7.3 3.5 12" +
            "C3.5 16.8 7.2 20.5 12 20.5C15.6 20.5 18.6 18.5 20 15.4M15.2 10H20.6V4.6")
    }
    val Info: ImageVector by lazy {
        symbol("Info", "M440-280h80v-240h-80v240Zm40-320q17 0 28.5-11.5T520-640q0-17-11.5-28.5T480-680q-17 0-28.5 11.5T440-640q0 17 11.5 28.5T480-600Zm0 520q-83 0-156-31.5T197-197q-54-54-85.5-127T80-480q0-83 31.5-156T197-763q54-54 127-85.5T480-880q83 0 156 31.5T763-763q54 54 85.5 127T880-480q0 83-31.5 156T763-197q-54 54-127 85.5T480-80Zm0-80q134 0 227-93t93-227q0-134-93-227t-227-93q-134 0-227 93t-93 227q0 134 93 227t227 93Z")
    }
    val Delete: ImageVector by lazy {
        symbol("Delete", "M280-120q-33 0-56.5-23.5T200-200v-520h-40v-80h200v-40h240v40h200v80h-40v520q0 33-23.5 56.5T680-120H280Zm80-160h80v-360h-80v360Zm160 0h80v-360h-80v360Z")
    }
    val Check: ImageVector by lazy {
        symbol("Check", "M382-240 154-468l57-57 171 171 367-367 57 57-424 424Z")
    }
    val ArrowBack: ImageVector by lazy {
        symbol("ArrowBack", "m313-440 224 224-57 56-320-320 320-320 57 56-224 224h487v80H313Z", autoMirror = true)
    }
    val ArrowDropDown: ImageVector by lazy {
        symbol("ArrowDropDown", "M480-360 280-560h400L480-360Z")
    }
    val KeyboardArrowLeft: ImageVector by lazy {
        symbol("KeyboardArrowLeft", "M560-240 320-480l240-240 56 56-184 184 184 184-56 56Z", autoMirror = true)
    }
    val KeyboardArrowDown: ImageVector by lazy {
        playerGlyph("KeyboardArrowDown", line = "M4.5 8.6L12 15.6L19.5 8.6", weight = 2.65f)
    }
    val KeyboardArrowRight: ImageVector by lazy {
        symbol("KeyboardArrowRight", "M504-480 320-664l56-56 240 240-240 240-56-56 184-184Z", autoMirror = true)
    }
    // The paired triangles share a waist. Mirror the whole shape, including its optical inset.
    private const val Skip = "M1.4 6.5C1.4 5.2 2.35 4.7 3.46 5.41L11.76 10.76V6.5" +
        "C11.76 5.2 12.72 4.7 13.82 5.41L22.1 10.78C23.2 11.49 23.2 12.51 22.1 13.22" +
        "L13.82 18.59C12.72 19.3 11.76 18.8 11.76 17.5V13.24L3.46 18.59" +
        "C2.35 19.3 1.4 18.8 1.4 17.5Z"
    val SkipPrevious by lazy { playerGlyph("SkipPrevious", solid = Skip, flipped = true, autoMirror = true) }
    val SkipNext by lazy { playerGlyph("SkipNext", solid = Skip, autoMirror = true) }
    val PlayArrow by lazy {
        playerGlyph("PlayArrow", solid = "M5.1 4.12C5.1 2.55 6.32 1.87 7.66 2.67L20.86 10.52" +
            "C22.27 11.36 22.27 12.64 20.86 13.48L7.66 21.33C6.32 22.13 5.1 21.45 5.1 19.88Z")
    }
    val Pause by lazy {
        playerGlyph("Pause", solid = "M6.1 2.5H8.6Q10.1 2.5 10.1 4V20Q10.1 21.5 8.6 21.5H6.1" +
            "Q4.6 21.5 4.6 20V4Q4.6 2.5 6.1 2.5ZM15.4 2.5H17.9Q19.4 2.5 19.4 4V20" +
            "Q19.4 21.5 17.9 21.5H15.4Q13.9 21.5 13.9 20V4Q13.9 2.5 15.4 2.5Z")
    }

    private const val Heart = "M12 6.52C10.86 4.67 9.21 3.65 7.12 3.65C4.27 3.65 2.25 5.9 2.25 8.82" +
        "C2.25 12.65 5.56 16.07 11.31 20.24Q12 20.74 12.69 20.24" +
        "C18.44 16.07 21.75 12.65 21.75 8.82C21.75 5.9 19.73 3.65 16.88 3.65C14.79 3.65 13.14 4.67 12 6.52Z"
    val FavoriteBorder by lazy { playerGlyph("FavoriteBorder", line = Heart) }
    val Favorite by lazy { playerGlyph("Favorite", line = Heart, solid = Heart) }
    val QueueMusic by lazy {
        playerGlyph("QueueMusic", autoMirror = true, line = "M7.4 5.5H21.5M7.4 12H21.5M7.4 18.5H21.5",
            solid = dot(2.9f, 5.5f) + dot(2.9f, 12f) + dot(2.9f, 18.5f))
    }
    val Comment by lazy {
        playerGlyph("Comment", autoMirror = true,
            line = "M12 3.3C6.33 3.3 2 6.7 2 11.28C2 13.9 3.42 16.06 5.78 17.57" +
                "C5.65 18.76 5.1 19.91 4.2 20.95C6.38 20.91 8.3 20.2 9.78 19.06" +
                "Q10.89 19.25 12 19.25C17.67 19.25 22 15.86 22 11.28C22 6.7 17.67 3.3 12 3.3Z",
            solid = dot(7.6f, 11.36f) + dot(12f, 11.36f) + dot(16.4f, 11.36f))
    }
    val FormatQuote by lazy {
        playerGlyph("FormatQuote",
            line = "M6.7 3.6H17.3Q21.85 3.6 21.85 8.15V13.95Q21.85 18.5 17.3 18.5H12" +
                "L7.45 21.55V18.5H6.7Q2.15 18.5 2.15 13.95V8.15Q2.15 3.6 6.7 3.6Z",
            solid = "M7.37 14.25C9 13.35 9.37 12.55 9.4 11.89C6.49 12.14 6.22 7.8 9.17 7.8" +
                "C12.52 7.8 11.81 13.74 8 15.24ZM13.1 14.25C14.73 13.35 15.1 12.55 15.13 11.89" +
                "C12.22 12.14 11.95 7.8 14.9 7.8C18.25 7.8 17.54 13.74 13.73 15.24Z")
    }

    private const val Loop = "M3 13V11C3 7.8 4.96 5.9 8.1 5.9H18.9M15.9 3L18.9 5.9L15.9 8.8" +
        "M21 11V13C21 16.2 19.04 18.1 15.9 18.1H5.1M8.1 21L5.1 18.1L8.1 15.2"
    val Repeat by lazy { playerGlyph("Repeat", line = Loop) }
    val RepeatOne by lazy { playerGlyph("RepeatOne", line = Loop + "M10.55 10.4L12.7 8.95V15.05") }
    val Shuffle by lazy {
        playerGlyph("Shuffle", line = "M2.3 17.5H4C10.1 17.5 11.2 6.5 17.6 6.5H21.3M18.25 3.5L21.3 6.5L18.25 9.5" +
            "M2.3 6.5H4C6.4 6.5 8.1 8.2 9.26 9.8M12.65 14.28C14.05 16.18 15.54 17.5 17.6 17.5H21.3" +
            "M18.25 14.5L21.3 17.5L18.25 20.5")
    }
    val HeartPulse by lazy {
        playerGlyph("HeartPulse", line = Heart + "M6.9 11.54H9.42L11.08 8.91L13.04 14.37L14.64 11.54H17.1", weight = 1.7f)
    }
    val CenterFocus by lazy {
        playerGlyph("CenterFocus", line = "M3 8V6.5Q3 3 6.5 3H8M16 3H17.5Q21 3 21 6.5V8" +
            "M21 16V17.5Q21 21 17.5 21H16M8 21H6.5Q3 21 3 17.5V16", solid = dot(12f, 12f, 4f))
    }
    val PlaylistPlay by lazy {
        playerGlyph("PlaylistPlay", autoMirror = true, line = "M2.8 5.5H20M2.8 12H11M2.8 18.5H11",
            solid = "M15 10.87Q15 9.43 16.22 10.21L22.05 14.18Q23.1 14.93 22.05 15.68" +
                "L16.22 19.65Q15 20.43 15 18.99Z")
    }
    val Infinite by lazy {
        playerGlyph("Infinite", weight = 2.15f, line = "M12 12C9.68 8.86 8.21 7.35 6.16 7.35" +
            "C.62 7.35 .62 16.65 6.16 16.65C10.42 16.65 13.58 7.35 17.84 7.35" +
            "C23.38 7.35 23.38 16.65 17.84 16.65C15.79 16.65 14.32 15.14 12 12Z")
    }
    val Download: ImageVector by lazy {
        symbol("Download", "M480-320 280-520l56-58 104 104v-326h80v326l104-104 56 58-200 200ZM240-160q-33 0-56.5-23.5T160-240v-120h80v120h480v-120h80v120q0 33-23.5 56.5T720-160H240Z")
    }
    val AttachFile: ImageVector by lazy {
        symbol("AttachFile", "M720-330q0 104-73 177T470-80q-104 0-177-73t-73-177v-370q0-75 52.5-127.5T400-880q75 0 127.5 52.5T580-700v350q0 46-32 78t-78 32q-46 0-78-32t-32-78v-370h80v370q0 13 8.5 21.5T470-320q13 0 21.5-8.5T500-350v-350q-1-42-29.5-71T400-800q-42 0-71 29t-29 71v370q-1 71 49 120.5T470-160q70 0 119-49.5T640-330v-390h80v390Z")
    }
    val GraphicEq: ImageVector by lazy {
        symbol("GraphicEq", "M280-240v-480h80v480h-80ZM440-80v-800h80v800h-80ZM120-400v-160h80v160h-80Zm480 160v-480h80v480h-80Zm160-160v-160h80v160h-80Z")
    }
    val VolumeUp: ImageVector by lazy {
        symbol("VolumeUp", "M560-131v-82q90-26 145-100t55-168q0-94-55-168T560-749v-82q124 28 202 125.5T840-481q0 127-78 224.5T560-131ZM120-360v-240h160l200-200v640L280-360H120Zm440 40v-322q47 22 73.5 66t26.5 96q0 51-26.5 94.5T560-320Z")
    }
    /** [VolumeUp] without its outer wave. */
    val VolumeDown: ImageVector by lazy {
        symbol("VolumeDown", "M120-360v-240h160l200-200v640L280-360H120Zm440 40v-322q47 22 73.5 66t26.5 96q0 51-26.5 94.5T560-320Z")
    }
    /** Artwork placeholder and "a song" in empty states; GraphicEq stays for listening. */
    val MusicNote: ImageVector by lazy {
        classic("MusicNote", "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z")
    }
    val Mic: ImageVector by lazy {
        classic("Mic", "M12 14c1.66 0 2.99-1.34 2.99-3L15 5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z")
    }
    val MoreVert: ImageVector by lazy {
        classic("MoreVert", "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z")
    }
    val ErrorOutline: ImageVector by lazy {
        classic("ErrorOutline", "M11 15h2v2h-2zm0-8h2v6h-2zm.99-5C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8z")
    }
    /** Trailing affordance of a row that opens a menu in place, as opposed to a chevron. */
    val UnfoldMore: ImageVector by lazy {
        classic("UnfoldMore", "M12 5.83L15.17 9l1.41-1.41L12 3 7.41 7.59 8.83 9 12 5.83zm0 12.34L8.83 15l-1.41 1.41L12 21l4.59-4.59L15.17 15 12 18.17z")
    }
    val Logout: ImageVector by lazy {
        classic("Logout", "M17 7l-1.41 1.41L18.17 11H8v2h10.17l-2.58 2.58L17 17l5-5zM4 5h8V3H4c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h8v-2H4V5z", autoMirror = true)
    }
    val FolderOpen: ImageVector by lazy {
        classic("FolderOpen", "M20 6h-8l-2-2H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm0 12H4V8h16v10z")
    }
    val Image: ImageVector by lazy {
        classic("Image", "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z")
    }
    val PlaylistAdd: ImageVector by lazy {
        classic("PlaylistAdd", "M14 10H2v2h12v-2zm0-4H2v2h12V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM2 16h8v-2H2v2z")
    }
    val Link: ImageVector by lazy {
        classic("Link", "M3.9 12c0-1.71 1.39-3.1 3.1-3.1h4V7H7c-2.76 0-5 2.24-5 5s2.24 5 5 5h4v-1.9H7c-1.71 0-3.1-1.39-3.1-3.1zM8 13h8v-2H8v2zm9-6h-4v1.9h4c1.71 0 3.1 1.39 3.1 3.1s-1.39 3.1-3.1 3.1h-4V17h4c2.76 0 5-2.24 5-5s-2.24-5-5-5z")
    }
    val DownloadDone: ImageVector by lazy {
        classic("DownloadDone", "M5 18h14v2H5v-2zm4.6-2.7L5 10.7l2-1.9 2.6 2.6L17 4l2 2-9.4 9.3z")
    }
    val OpenInNew: ImageVector by lazy {
        classic("OpenInNew", "M19 19H5V5h7V3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2v-7h-2v7zM14 3v2h3.59l-9.83 9.83 1.41 1.41L19 6.41V10h2V3h-7z")
    }
    val Lock: ImageVector by lazy {
        classic("Lock", "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z")
    }
    val LockOpen: ImageVector by lazy {
        classic("LockOpen", "M12 17c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm6-9h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6h1.9c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm0 12H6V10h12v10z")
    }
    val Add: ImageVector by lazy {
        classic("Add", "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    }
    val Remove: ImageVector by lazy {
        classic("Remove", "M19 13H5v-2h14v2z")
    }
    val Album: ImageVector by lazy {
        classic(
            "Album",
            "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z",
        )
    }
    val DragIndicator: ImageVector by lazy {
        classic(
            "DragIndicator",
            "M11 18c0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2 2 .9 2 2zm-2-8c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 4c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
        )
    }
    val QrCode2: ImageVector by lazy {
        symbol("QrCode2", "M520-120v-80h80v80h-80Zm-80-80v-200h80v200h-80Zm320-120v-160h80v160h-80Zm-80-160v-80h80v80h-80Zm-480 80v-80h80v80h-80Zm-80-80v-80h80v80h-80Zm360-280v-80h80v80h-80ZM180-660h120v-120H180v120Zm-60 60v-240h240v240H120Zm60 420h120v-120H180v120Zm-60 60v-240h240v240H120Zm540-540h120v-120H660v120Zm-60 60v-240h240v240H600Zm80 480v-120h-80v-80h160v120h80v80H680ZM520-400v-80h160v80H520Zm-160 0v-80h-80v-80h240v80h-80v80h-80Zm40-200v-160h80v80h80v80H400Zm-190-90v-60h60v60h-60Zm0 480v-60h60v60h-60Zm480-480v-60h60v60h-60Z")
    }
}

/** Material Symbols and classic paths from d35a420, exclusive to the portrait lyric island. */
internal object PortraitIslandIcons {
    fun playMode(mode: PlayMode?): ImageVector = when (mode) {
        PlayMode.LIST_LOOP, null -> Repeat
        PlayMode.SHUFFLE -> Shuffle
        PlayMode.SINGLE_LOOP -> RepeatOne
        PlayMode.AI -> HeartPulse
        PlayMode.FOCUS -> CenterFocus
        PlayMode.SEQUENTIAL -> PlaylistPlay
        PlayMode.INFINITE -> Infinite
    }

    val KeyboardArrowDown: ImageVector by lazy {
        symbol("KeyboardArrowDown", "M480-344 240-584l56-56 184 184 184-184 56 56-240 240Z")
    }
    val PlayArrow: ImageVector by lazy {
        symbol("PlayArrow", "M320-200v-560l440 280-440 280Z")
    }
    val Pause: ImageVector by lazy {
        symbol("Pause", "M560-200v-560h160v560H560Zm-320 0v-560h160v560H240Z")
    }
    val Shuffle: ImageVector by lazy {
        symbol("Shuffle", "M560-160v-80h104L537-367l57-57 126 126v-102h80v240H560Zm-344 0-56-56 504-504H560v-80h240v240h-80v-104L216-160Zm151-377L160-744l56-56 207 207-56 56Z")
    }
    val Repeat: ImageVector by lazy {
        classic("Repeat", "M7 7h10v3l4-4-4-4v3H5v6h2zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2z")
    }
    val RepeatOne: ImageVector by lazy {
        classic("RepeatOne", "M7 7h10v3l4-4-4-4v3H5v6h2zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2zM13 15V9h-1l-2 1v1h1.5v4z")
    }
    val HeartPulse: ImageVector by lazy {
        outlined("HeartPulse", "M12 20s-9-5.7-9-11a4.5 4.5 0 0 1 9-1a4.5 4.5 0 0 1 9 1c0 5.3-9 11-9 11z M8 12h2l1.25-2 1.5 4 1.25-2H16")
    }
    val CenterFocus: ImageVector by lazy {
        classic("CenterFocus", "M3 9V3h6v2H5v4zm12-6h6v6h-2V5h-4zm6 12v6h-6v-2h4v-4zm-12 6H3v-6h2v4h4zm3-13a4 4 0 1 1 0 8 4 4 0 0 1 0-8z")
    }
    val PlaylistPlay: ImageVector by lazy {
        classic("PlaylistPlay", "M3 6h13v2H3zm0 4h13v2H3zm0 4h8v2H3zm11-1l7 4-7 4v-8z", autoMirror = true)
    }
    val Infinite: ImageVector by lazy {
        outlined("Infinite", "M12 12C10 9.5 8.7 7.5 6.5 7.5a4.5 4.5 0 0 0 0 9c2.2 0 3.5-2 5.5-4.5s3.3-4.5 5.5-4.5a4.5 4.5 0 0 1 0 9c-2.2 0-3.5-2-5.5-4.5z")
    }
    val QueueMusic: ImageVector by lazy {
        symbol("QueueMusic", "M640-160q-50 0-85-35t-35-85q0-50 35-85t85-35q11 0 21 1.5t19 6.5v-328h200v80H760v360q0 50-35 85t-85 35ZM120-320v-80h320v80H120Zm0-160v-80h480v80H120Zm0-160v-80h480v80H120Z", autoMirror = true)
    }
    val Comment: ImageVector by lazy {
        symbol("Comment", "M240-400h480v-80H240v80Zm0-120h480v-80H240v80Zm0-120h480v-80H240v80Zm-80 400q-33 0-56.5-23.5T80-320v-480q0-33 23.5-56.5T160-880h640q33 0 56.5 23.5T880-800v720L720-240H160Z", autoMirror = true)
    }
    val Favorite: ImageVector by lazy {
        symbol("Favorite", "m480-120-58-52q-101-91-167-157T150-447.5Q111-500 95.5-544T80-634q0-94 63-157t157-63q52 0 99 22t81 62q34-40 81-62t99-22q94 0 157 63t63 157q0 46-15.5 90T810-447.5Q771-395 705-329T538-172l-58 52Z")
    }
    val FavoriteBorder: ImageVector by lazy {
        symbol("FavoriteBorder", "m480-120-58-52q-101-91-167-157T150-447.5Q111-500 95.5-544T80-634q0-94 63-157t157-63q52 0 99 22t81 62q34-40 81-62t99-22q94 0 157 63t63 157q0 46-15.5 90T810-447.5Q771-395 705-329T538-172l-58 52Zm0-108q96-86 158-147.5t98-107q36-45.5 50-81t14-70.5q0-60-40-100t-100-40q-47 0-87 26.5T518-680h-76q-15-41-55-67.5T300-774q-60 0-100 40t-40 100q0 35 14 70.5t50 81q36 45.5 98 107T480-228Zm0-273Z")
    }
    val SkipPrevious: ImageVector by lazy {
        classic("SkipPrevious", "M6 6h2v12H6zm3.5 6l8.5 6V6z", autoMirror = true)
    }
    val SkipNext: ImageVector by lazy {
        classic("SkipNext", "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z", autoMirror = true)
    }

    private fun outlined(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(pathData = addPathNodes(pathData), stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }.build()
}

/**
 * Classic Material Icons (24px grid, filled), from the same google/material-design-icons
 * repository. Used where the app needed a glyph whose Symbols path is not vendored here;
 * the filled silhouettes sit alongside the fill=1 symbols without a visible style break.
 */
private fun classic(name: String, pathData: String, autoMirror: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply {
        addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black))
    }.build()

private fun dot(x: Float, y: Float, r: Float = 1.35f) =
    "M${x - r} $y a$r $r 0 1 0 ${2 * r} 0 a$r $r 0 1 0 ${-2 * r} 0Z"

// All paints receive the same Icon tint, including when disabled. Parse each path only once.
private fun playerGlyph(
    name: String,
    solid: String? = null,
    line: String? = null,
    weight: Float = 1.95f,
    flipped: Boolean = false,
    autoMirror: Boolean = false,
): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
    val ink = SolidColor(Color.Black)
    group(scaleX = if (flipped) -1f else 1f, pivotX = 12f) {
        if (solid != null) addPath(pathData = addPathNodes(solid), fill = ink)
        if (line != null) addPath(pathData = addPathNodes(line), stroke = ink,
            strokeLineWidth = weight, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }
}.build()

private fun symbol(name: String, pathData: String, autoMirror: Boolean = false): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 960f,
        viewportHeight = 960f,
        autoMirror = autoMirror,
    ).apply {
        group(translationY = 960f) {
            addPath(pathData = addPathNodes(pathData), fill = SolidColor(Color.Black))
        }
    }.build()
