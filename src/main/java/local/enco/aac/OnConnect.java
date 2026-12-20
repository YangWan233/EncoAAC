package local.enco.aac;

import android.bluetooth.*;
import android.content.*;
import android.util.Log;

public final class OnConnect extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(intent.getAction()) ||
            intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) != BluetoothProfile.STATE_CONNECTED ||
            !Codec.enabled(context)) return;
        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        if (device == null) return;
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        Codec.worker.execute(() -> {
            try {
                Codec.Result result = Codec.run(app, device, Codec.AUTO);
                if (result != null) Log.i(Codec.TAG, "A2DP connected, " + result.label + " " + result.detail);
            } finally {
                pending.finish();
            }
        });
    }
}
