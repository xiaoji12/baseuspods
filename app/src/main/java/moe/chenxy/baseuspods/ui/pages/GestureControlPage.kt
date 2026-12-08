package moe.chenxy.baseuspods.ui.pages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.chenxy.baseuspods.R
import moe.chenxy.baseuspods.artwork.EarphonePref
import moe.chenxy.baseuspods.artwork.ui.rememberArtworkPainter
import moe.chenxy.baseuspods.pods.BaseusPackets
import moe.chenxy.baseuspods.pods.GestureCapability
import moe.chenxy.baseuspods.ui.components.AppearanceCard
import moe.chenxy.baseuspods.ui.components.AppearanceDropdown
import moe.chenxy.baseuspods.ui.components.AppearanceTabs
import moe.chenxy.baseuspods.utils.miuiStrongToast.data.OppoPodsAction
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class BaseusGestureSlot(
    val type: Int,
    val titleRes: Int,
)

private data class BaseusGestureActionOption(
    val code: Int,
    val labelRes: Int,
)

private val BASEUS_GESTURE_SLOTS = listOf(
    BaseusGestureSlot(0x03, R.string.gesture_tap),
    BaseusGestureSlot(0x00, R.string.gesture_double_tap),
    BaseusGestureSlot(0x02, R.string.gesture_triple_tap),
    BaseusGestureSlot(0x01, R.string.gesture_touch_hold),
)

private val BASEUS_GESTURE_ACTIONS = listOf(
    BaseusGestureActionOption(0x00, R.string.gesture_none),
    BaseusGestureActionOption(0x01, R.string.gesture_play_pause),
    BaseusGestureActionOption(0x02, R.string.gesture_previous),
    BaseusGestureActionOption(0x03, R.string.gesture_next),
    BaseusGestureActionOption(0x04, R.string.gesture_voice_assistant),
    BaseusGestureActionOption(0x0B, R.string.gesture_volume_up),
    BaseusGestureActionOption(0x0C, R.string.gesture_volume_down),
)

@Composable
internal fun GestureControlPage(
    address: String,
    connected: Boolean,
    capability: GestureCapability,
    earphone: EarphonePref?,
    contentPadding: PaddingValues,
) {
    val context = LocalContext.current
    var side by rememberSaveable(address) { mutableIntStateOf(1) } // 1 = left, 2 = right
    var leftMap by remember(address, connected) { mutableStateOf<Map<Int, Int>>(emptyMap()) }
    var rightMap by remember(address, connected) { mutableStateOf<Map<Int, Int>>(emptyMap()) }

    fun send(command: String, extras: Intent.() -> Unit = {}) {
        if (!connected) return
        context.sendBroadcast(Intent(OppoPodsAction.ACTION_GESTURE_COMMAND).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra("address", address)
            putExtra("command", command)
            extras()
        })
    }

    DisposableEffect(context, address, connected) {
        if (!connected) return@DisposableEffect onDispose {}
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != OppoPodsAction.ACTION_PODS_GESTURE_REPORT) return
                val target = intent.getStringExtra("address")
                if (target != null && !target.equals(address, ignoreCase = true)) return
                val raw = intent.getStringExtra("baseus_gesture") ?: return
                val parsed = BaseusPackets.parseGesture(raw) ?: return
                leftMap = leftMap + (parsed.gestureType to parsed.leftAction)
                rightMap = rightMap + (parsed.gestureType to parsed.rightAction)
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(OppoPodsAction.ACTION_PODS_GESTURE_REPORT),
            Context.RECEIVER_EXPORTED,
        )
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    LaunchedEffect(address, connected) {
        if (connected) send("query")
    }

    val activeMap = if (side == 1) leftMap else rightMap
    val actionLabels = BASEUS_GESTURE_ACTIONS.map { stringResource(it.labelRes) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding(),
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppearanceTabs(
                tabs = listOf(stringResource(R.string.gesture_left), stringResource(R.string.gesture_right)),
                selectedIndex = side - 1,
                onSelect = { side = it + 1 },
                inTopBar = false,
            )
        }
        item {
            Box(
                modifier = Modifier.fillMaxWidth().height(156.dp),
                contentAlignment = Alignment.Center,
            ) {
                val path = if (side == 1) earphone?.leftImagePath else earphone?.rightImagePath
                val fallback = if (side == 1) R.drawable.img_left else R.drawable.img_right
                Image(
                    painter = rememberArtworkPainter(path, fallback),
                    contentDescription = null,
                    modifier = Modifier.height(136.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        item {
            AppearanceCard {
                if (!connected) {
                    Text(
                        text = stringResource(R.string.earphone_disconnected),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                    )
                } else {
                    BASEUS_GESTURE_SLOTS.forEach { slot ->
                        val currentCode = activeMap[slot.type] ?: 0x00
                        val selectedIdx = BASEUS_GESTURE_ACTIONS.indexOfFirst { it.code == currentCode }.coerceAtLeast(0)
                        AppearanceDropdown(
                            title = stringResource(slot.titleRes),
                            items = actionLabels,
                            selectedIndex = selectedIdx,
                            onSelectedIndexChange = { idx ->
                                val chosen = BASEUS_GESTURE_ACTIONS[idx].code
                                if (side == 1) {
                                    leftMap = leftMap + (slot.type to chosen)
                                } else {
                                    rightMap = rightMap + (slot.type to chosen)
                                }
                                send("baseus_set") {
                                    putExtra("gesture_type", slot.type)
                                    putExtra("side", side)
                                    putExtra("action", chosen)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
