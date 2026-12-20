import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

/**
 * Optional one-time ADB setup for watches without a per-headset HD audio switch.
 * Runs under the paired ADB shell, outside the APK. Never changes global priorities.
 */
public final class SbcPreference {
    private static final Class<BluetoothA2dp> PROFILE = BluetoothA2dp.class;

    // Standalone app_process does not run the usual application startup path.
    private static Context shellContext() throws Exception {
        Class<?> thread = Class.forName("android.app.ActivityThread");
        Object instance = thread.getMethod("systemMain").invoke(null);
        Context system = (Context) thread.getMethod("getSystemContext").invoke(instance);
        Class<?> init = Class.forName("android.bluetooth.BluetoothFrameworkInitializer");
        Class<?> manager = Class.forName("android.os.BluetoothServiceManager");
        if (init.getMethod("getBluetoothServiceManager").invoke(null) == null) {
            init.getMethod("setBluetoothServiceManager", manager)
                .invoke(null, manager.getConstructor().newInstance());
        }
        return system.createPackageContext("com.android.shell", 0);
    }

    private static int read(BluetoothA2dp profile, BluetoothDevice device) throws Exception {
        return (Integer) PROFILE.getMethod("isOptionalCodecsEnabled", BluetoothDevice.class)
                                .invoke(profile, device);
    }

    private static void run(BluetoothA2dp profile, BluetoothDevice device, String action)
            throws Exception {
        if (device.getBondState() != BluetoothDevice.BOND_BONDED ||
                !profile.getConnectedDevices().contains(device)) {
            throw new IllegalStateException("Connect the paired A2DP headset and check its address.");
        }
        int before = read(profile, device);
        System.out.println("Headset: " + device.getName());
        System.out.println("Original optional-codec preference: " + before);
        if ("status".equals(action)) return;

        int value;
        switch (action) {
            case "sbc": value = 0; break;
            case "optional": value = 1; break;
            case "default": value = -1; break;
            default: throw new IllegalArgumentException("Unknown action");
        }
        if (value == before) {
            System.out.println("Already set. No change.");
            return;
        }
        if (profile.isA2dpPlaying(device)) {
            throw new IllegalStateException("Pause playback, wait 15 seconds and try again.");
        }
        PROFILE.getMethod("setOptionalCodecsEnabled", BluetoothDevice.class, int.class)
               .invoke(profile, device, value);
        for (int i = 0; i < 10; i++) {
            Thread.sleep(150);
            if (read(profile, device) == value) {
                System.out.println("Saved: " + value + ". Disconnect and reconnect the headset.");
                return;
            }
        }
        throw new IllegalStateException("Could not confirm the new setting. Check status again.");
    }

    public static void main(String[] args) throws Exception {
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            error.printStackTrace();
            System.exit(1);
        });
        if (args.length != 2 || !BluetoothAdapter.checkBluetoothAddress(args[0])) {
            throw new IllegalArgumentException("Expected a headset Bluetooth address and action");
        }
        Looper.prepareMainLooper();
        Context context = shellContext();
        BluetoothAdapter adapter = context.getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            throw new IllegalStateException("Bluetooth is off or unavailable.");
        }
        BluetoothDevice device = adapter.getRemoteDevice(args[0]);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            System.err.println("No A2DP service reply.");
            System.exit(2);
        }, 10000);
        BluetoothProfile.ServiceListener listener = new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int id, BluetoothProfile proxy) {
                int code = 0;
                try {
                    run((BluetoothA2dp) proxy, device, args[1]);
                } catch (Exception e) {
                    e.printStackTrace();
                    code = 1;
                } finally {
                    adapter.closeProfileProxy(id, proxy);
                }
                System.exit(code);
            }
            @Override public void onServiceDisconnected(int id) {}
        };
        if (!adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)) {
            throw new IllegalStateException("Unable to open the A2DP profile.");
        }
        Looper.loop();
    }
}
