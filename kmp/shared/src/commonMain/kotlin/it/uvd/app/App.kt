package it.uvd.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import it.uvd.app.ui.AppShell
import it.uvd.app.ui.UvdTheme
import it.uvd.app.ui.download.DownloadState
import it.uvd.app.ui.history.HistoryState

const val APP_NAME = "Universal Video Downloader"

@Composable
fun App(
    dark: Boolean = isSystemInDarkTheme(), history: HistoryState? = null, download: DownloadState? = null, touch: Boolean = false,
    convert: it.uvd.app.ui.convert.ConvertState? = null, overlay: @Composable () -> Unit = {}, menu: it.uvd.app.ui.AppMenu? = null,
) = UvdTheme(dark) { androidx.compose.foundation.layout.Box { AppShell(history, download, touch, convert, menu); overlay() } }
