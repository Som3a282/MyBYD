package com.bydmate.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.bydmate.app.R
import com.bydmate.app.data.automation.RouteNavigatorUris

/** The map apps this head unit has; the one that opens is marked, also when nobody chose it. */
@Composable
internal fun NavigatorChoiceRow(chosen: String, onSelect: (String) -> Unit) {
    val packages = LocalContext.current.packageManager
    fun installed(name: String) = runCatching { packages.getLaunchIntentForPackage(name) != null }.getOrDefault(false)
    val names = mapOf(
        RouteNavigatorUris.YANDEX to stringResource(R.string.settings_route_navigator_yandex),
        RouteNavigatorUris.DGIS to stringResource(R.string.settings_route_navigator_dgis),
        RouteNavigatorUris.MAPS to stringResource(R.string.settings_route_navigator_maps),
        RouteNavigatorUris.WAZE to stringResource(R.string.settings_route_navigator_waze),
        RouteNavigatorUris.MAPSME to stringResource(R.string.settings_route_navigator_organic_maps_mapsme),
    )
    val ids = names.keys.filter { RouteNavigatorUris.resolve(it, ::installed).first == it }
    SettingChipRow(
        title = stringResource(R.string.settings_route_navigator_label),
        description = stringResource(R.string.settings_route_navigator_hint),
        options = ids.map(names::getValue),
        selectedIndex = ids.indexOf(RouteNavigatorUris.resolve(chosen, ::installed).first),
        onSelect = { onSelect(ids[it]) },
    )
}
