package moe.chenxy.baseuspods.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import moe.chenxy.baseuspods.R
import moe.chenxy.baseuspods.ui.components.AppIcons

internal enum class MainTab {
    Module,
    Earphones,
    Settings;

    val icon: ImageVector
        @Composable get() = when (this) {
            Module -> AppIcons.Home
            Earphones -> AppIcons.Headphones
            Settings -> ImageVector.vectorResource(R.drawable.ic_nav_settings)
        }
}

@Composable
internal fun MainTab.title(): String = when (this) {
    MainTab.Module -> stringResource(R.string.module)
    MainTab.Earphones -> stringResource(R.string.earphones)
    MainTab.Settings -> stringResource(R.string.settings)
}
