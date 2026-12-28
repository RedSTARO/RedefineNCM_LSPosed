package com.redstar.redefinencm

import android.annotation.SuppressLint
import android.content.res.Resources

// Host resource IDs, resolved at startup from the host's own resource table by entry name.
// No build numbers and no per-version tables: every host build whose entry names still exist
// resolves here. An entry that cannot be resolved stays 0, and its feature keeps the native UI.
@SuppressLint("ResourceType") internal var PLAYER_ROOT = 0 // playerAlbumCover
@SuppressLint("ResourceType") internal var PLAYER_CONTAINER = 0 // player_container
@SuppressLint("ResourceType") internal var PLAYER_CONTROLS = 0 // playerControlContainer
@SuppressLint("ResourceType") internal var MUSIC_OP_CONTAINER = 0 // musicOpContainerStyle1
@SuppressLint("ResourceType") internal var AUTHORS_CONTAINER = 0 // authorsContainer
@SuppressLint("ResourceType") internal var AUTHOR_NAME = 0 // authorName
@SuppressLint("ResourceType") internal var SEEK_CONTAINER = 0 // playSeekbarContainer
@SuppressLint("ResourceType") internal var SONG_TITLE = 0 // songName
@SuppressLint("ResourceType") internal var TIME_NOW = 0 // currentTime
@SuppressLint("ResourceType") internal var TIME_TOTAL = 0 // totalTime
@SuppressLint("ResourceType") internal var PODCAST_CONTAINER = 0 // podcastSceneContainer
@SuppressLint("ResourceType") internal var MAIN_PAGER = 0 // mainActivityViewPager
@SuppressLint("ResourceType") internal var MAIN_LIST = 0 // mainVpRecyclerView
@SuppressLint("ResourceType") internal var DISCOVERY_LAYOUT = 0 // discoveryLayout
@SuppressLint("ResourceType") internal var DISCOVERY_TABS = 0 // tabRoot
@SuppressLint("ResourceType") internal var DISCOVERY_FLOOR = 0 // dslSecondFloorView
@SuppressLint("ResourceType") internal var FEED = 0 // mixContainerRecyclerView
@SuppressLint("ResourceType") internal var MINE_PROXY = 0 // my_music_fragment_proxy_container
@SuppressLint("ResourceType") internal var DRAWER = 0 // mainActivityContainer
@SuppressLint("ResourceType") internal var DRAWER_PANEL = 0 // mainDrawerContainer
@SuppressLint("ResourceType") internal var DRAWER_ACCOUNT = 0 // mainAccountContainer
@SuppressLint("ResourceType") internal var VIDEO_CONTAINER = 0 // mainActivityVideoContainer
@SuppressLint("ResourceType") internal var MAIN_FRAME = 0 // mainActivityRealContainer
@SuppressLint("ResourceType") internal var PAGE_OVERLAY = 0 // mainActivityViewPagerContainer
@SuppressLint("ResourceType") internal var HEADER = 0 // top_header
@SuppressLint("ResourceType") internal var NAV = 0 // bottomNav
@SuppressLint("ResourceType") internal var DIVIDER = 0 // bottomNavDividerLine
@SuppressLint("ResourceType") internal var MINI_STACK = 0 // minPlayerBarContainer
@SuppressLint("ResourceType") internal var MINI = 0 // minPlayerBar
@SuppressLint("ResourceType") internal var MINI_CONTENT = 0 // miniPlayBarReallyRoot
@SuppressLint("ResourceType") internal var NAV_BACKGROUND = 0 // navigationBarBackground
@SuppressLint("ResourceType") internal var NAV_CENTER_BACKGROUND = 0 // navCenterBackground
@SuppressLint("ResourceType") internal var RAIL_BACKGROUND = 0 // navigationBarBackgroundPadLand
@SuppressLint("ResourceType") internal var MAIN_CONTAINER = 0 // mainContainer
@SuppressLint("ResourceType") internal var H5_CONTAINER = 0 // H5Container
@SuppressLint("ResourceType") internal var EASTER_EGG_CONTAINER = 0 // homeEasterEggContainer
@SuppressLint("ResourceType") internal var LOADING_CONTAINER = 0 // loadingContainer
@SuppressLint("ResourceType") internal var LAUNCHER_CONTAINER = 0 // mainlauncherContainer
@SuppressLint("ResourceType") internal var PLAYER_UI_MODE_CONTAINER = 0 // playerUIModeContainer
@SuppressLint("ResourceType") internal var RN_ROOT_VIEW = 0 // rn_root_view
@SuppressLint("ResourceType") internal var RN_CONTENT = 0 // rn_content
@SuppressLint("ResourceType") internal var MUSIC_CONTAINER = 0 // musicContainer
@SuppressLint("ResourceType") internal var SETTING_SWITCH = 0 // settingSwitch
internal var MAIN_OVERLAYS = intArrayOf(
    MAIN_CONTAINER, H5_CONTAINER, EASTER_EGG_CONTAINER, LOADING_CONTAINER, LAUNCHER_CONTAINER,
    PLAYER_UI_MODE_CONTAINER,
)

/**
 * Resolve every host id by its entry name against the running host's own resources.
 * Returns how many names resolved so a build that renames entries stays visible in the
 * log instead of failing silently; unresolved entries remain 0 and their feature degrades
 * to the native UI.
 */
internal fun refreshHostIds(resources: Resources, packageName: String): Int {
    var resolved = 0
    fun id(name: String): Int {
        val value = resources.getIdentifier(name, "id", packageName)
        if (value != 0) resolved++
        return value
    }
    PLAYER_ROOT = id("playerAlbumCover")
    PLAYER_CONTAINER = id("player_container")
    PLAYER_CONTROLS = id("playerControlContainer")
    MUSIC_OP_CONTAINER = id("musicOpContainerStyle1")
    AUTHORS_CONTAINER = id("authorsContainer")
    AUTHOR_NAME = id("authorName")
    SEEK_CONTAINER = id("playSeekbarContainer")
    SONG_TITLE = id("songName")
    TIME_NOW = id("currentTime")
    TIME_TOTAL = id("totalTime")
    PODCAST_CONTAINER = id("podcastSceneContainer")
    MAIN_PAGER = id("mainActivityViewPager")
    MAIN_LIST = id("mainVpRecyclerView")
    DISCOVERY_LAYOUT = id("discoveryLayout")
    DISCOVERY_TABS = id("tabRoot")
    DISCOVERY_FLOOR = id("dslSecondFloorView")
    FEED = id("mixContainerRecyclerView")
    MINE_PROXY = id("my_music_fragment_proxy_container")
    DRAWER = id("mainActivityContainer")
    DRAWER_PANEL = id("mainDrawerContainer")
    DRAWER_ACCOUNT = id("mainAccountContainer")
    VIDEO_CONTAINER = id("mainActivityVideoContainer")
    MAIN_FRAME = id("mainActivityRealContainer")
    PAGE_OVERLAY = id("mainActivityViewPagerContainer")
    HEADER = id("top_header")
    NAV = id("bottomNav")
    DIVIDER = id("bottomNavDividerLine")
    MINI_STACK = id("minPlayerBarContainer")
    MINI = id("minPlayerBar")
    MINI_CONTENT = id("miniPlayBarReallyRoot")
    NAV_BACKGROUND = id("navigationBarBackground")
    NAV_CENTER_BACKGROUND = id("navCenterBackground")
    RAIL_BACKGROUND = id("navigationBarBackgroundPadLand")
    MAIN_CONTAINER = id("mainContainer")
    H5_CONTAINER = id("H5Container")
    EASTER_EGG_CONTAINER = id("homeEasterEggContainer")
    LOADING_CONTAINER = id("loadingContainer")
    LAUNCHER_CONTAINER = id("mainlauncherContainer")
    PLAYER_UI_MODE_CONTAINER = id("playerUIModeContainer")
    RN_ROOT_VIEW = id("rn_root_view")
    RN_CONTENT = id("rn_content")
    MUSIC_CONTAINER = id("musicContainer")
    SETTING_SWITCH = id("settingSwitch")
    MAIN_OVERLAYS = intArrayOf(
        MAIN_CONTAINER, H5_CONTAINER, EASTER_EGG_CONTAINER, LOADING_CONTAINER, LAUNCHER_CONTAINER,
        PLAYER_UI_MODE_CONTAINER,
    )
    return resolved
}
