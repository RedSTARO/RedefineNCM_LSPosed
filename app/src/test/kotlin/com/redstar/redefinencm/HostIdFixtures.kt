package com.redstar.redefinencm

/**
 * Sets the host id globals to the numbers the view fixtures in tests use. Production resolves
 * them from the host resource table by entry name; tests build views with fixed ids and set the
 * same numbers here. Call from every test class whose fixtures reference host ids.
 */
internal fun applyHostIdFixtures() {
    PLAYER_ROOT = 0x7f0929e9
    PLAYER_CONTAINER = 0x7f092a36
    PLAYER_CONTROLS = 0x7f0929fb
    MUSIC_OP_CONTAINER = 0x7f0923c9
    AUTHORS_CONTAINER = 0x7f090421
    AUTHOR_NAME = 0x7f09041c
    SEEK_CONTAINER = 0x7f0929b5
    SONG_TITLE = 0x7f093484
    TIME_NOW = 0x7f090dcf
    TIME_TOTAL = 0x7f094bf8
    PODCAST_CONTAINER = 0x7f092ad5
    MAIN_PAGER = 0x7f091fd4
    MAIN_LIST = 0x7f091ff1
    DISCOVERY_LAYOUT = 0x7f090f34
    DISCOVERY_TABS = 0x7f094924
    DISCOVERY_FLOOR = 0x7f091063
    FEED = 0x7f092156
    MINE_PROXY = 0x7f0924a4
    DRAWER = 0x7f091fcf
    DRAWER_PANEL = 0x7f091fdb
    DRAWER_ACCOUNT = 0x7f091fce
    VIDEO_CONTAINER = 0x7f091fd3
    MAIN_FRAME = 0x7f091fd1
    PAGE_OVERLAY = 0x7f091fd5
    HEADER = 0x7f094b9b
    NAV = 0x7f09062a
    DIVIDER = 0x7f09062b
    MINI_STACK = 0x7f092128
    MINI = 0x7f092127
    MINI_CONTENT = 0x7f09213a
    NAV_BACKGROUND = 0x7f0924c5
    NAV_CENTER_BACKGROUND = 0x7f0924bf
    RAIL_BACKGROUND = 0x7f0924c6
    MAIN_CONTAINER = 0x7f091fda
    H5_CONTAINER = 0x7f090011
    EASTER_EGG_CONTAINER = 0x7f091718
    LOADING_CONTAINER = 0x7f091e07
    LAUNCHER_CONTAINER = 0x7f091ff7
    PLAYER_UI_MODE_CONTAINER = 0x7f092a23
    RN_ROOT_VIEW = 0x7f09304b
    RN_CONTENT = 0x7f09303f
    SETTING_SWITCH = 0x7f0932d1
    MAIN_OVERLAYS = intArrayOf(
        MAIN_CONTAINER, H5_CONTAINER, EASTER_EGG_CONTAINER, LOADING_CONTAINER, LAUNCHER_CONTAINER,
        PLAYER_UI_MODE_CONTAINER,
    )
}
