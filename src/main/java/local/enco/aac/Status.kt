package local.enco.aac

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.dynamicColorScheme

private data class AudioState(
    val device: String = "蓝牙耳机",
    val codec: String = "…",
    val detail: String = "正在读取编码",
    val automatic: Boolean = true,
    val available: Boolean = false,
)

class Status : ComponentActivity() {
    private var state by mutableStateOf(AudioState())
    private val ui = Handler(Looper.getMainLooper())
    private var generation = 0
    private val refresh = Runnable { load(Codec.READ) }
    private val requestConnect = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        load(Codec.READ)
    }
    private val events = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ui.removeCallbacks(refresh)
            val delay = when (intent.action) {
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED -> 1300L
                else -> 150L
            }
            ui.postDelayed(refresh, delay)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = state.copy(automatic = Codec.enabled(this))
        setContent {
            MaterialTheme(colorScheme = dynamicColorScheme(LocalContext.current) ?: ColorScheme()) {
                AudioScreen(state, ::toggle)
            }
        }
        if (!Codec.hasPermission(this)) requestConnect.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED).apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ALIAS_CHANGED)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction("android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED")
        }
        registerReceiver(events, filter, Context.RECEIVER_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        load(Codec.READ)
    }

    override fun onStop() {
        unregisterReceiver(events)
        ui.removeCallbacks(refresh)
        generation++
        super.onStop()
    }

    private fun toggle(checked: Boolean) {
        if (!state.available || checked == state.automatic) return
        Codec.enable(this, checked)
        state = state.copy(automatic = checked, detail = "正在切换…", available = false)
        load(Codec.APPLY)
    }

    private fun load(mode: Int) {
        val id = ++generation
        val app = applicationContext
        Codec.worker.execute {
            val title = Codec.deviceTitle(app)
            val reading = Codec.run(app, null, mode)
            val fresh = AudioState(
                device = title ?: "蓝牙耳机",
                codec = reading.label,
                detail = reading.detail,
                automatic = Codec.enabled(app),
                available = Codec.hasPermission(app),
            )
            ui.post { if (id == generation && !isDestroyed) state = fresh }
        }
    }
}

@Composable
private fun AudioScreen(state: AudioState, onToggle: (Boolean) -> Unit) {
    val list = rememberTransformingLazyColumnState()
    val size = LocalConfiguration.current
    val inset = size.screenWidthDp.dp * 0.095f
    val height = size.screenHeightDp.dp
    val motion = rememberTransformationSpec()
    // A round screen needs extra travel so the whole switch can reach the wide area.
    val safePadding = PaddingValues(
        start = inset, end = inset,
        top = height * 0.135f, bottom = height * 0.27f,
    )
    // Never let the ambient return of the clock cover a still-visible scrolled header.
    AppScaffold(timeText = {
        if (!list.canScrollBackward) TimeText()
    }) {
        ScreenScaffold(
            scrollState = list,
            contentPadding = safePadding,
            scrollIndicator = { ScrollIndicator(state = list, modifier = Modifier.align(Alignment.CenterEnd)) },
        ) { padding ->
            TransformingLazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = padding,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Top),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier.transformedHeight(this, motion).fillMaxWidth(),
                        transformation = SurfaceTransformation(motion),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        Text(
                            text = state.device,
                            modifier = Modifier.fillMaxWidth().semantics { heading() },
                            style = MaterialTheme.typography.titleSmall.copy(lineBreak = LineBreak.Heading),
                            textAlign = TextAlign.Center,
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                }
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                        },
                    ) {
                        Text(
                            text = state.codec,
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = state.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                item {
                    SwitchButton(
                        modifier = Modifier.transformedHeight(this, motion).fillMaxWidth(0.92f),
                        transformation = SurfaceTransformation(motion),
                        checked = state.automatic,
                        enabled = state.available,
                        onCheckedChange = onToggle,
                        label = { Text("自动 AAC") },
                    )
                }
            }
        }
    }
}
