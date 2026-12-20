package local.enco.aac;

import android.Manifest;
import android.bluetooth.*;
import android.companion.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.*;
import java.util.List;
import java.util.concurrent.*;

final class Codec {
    static final String TAG = "EncoAAC";
    static final int READ = 0, AUTO = 1, APPLY = 2;
    static final ExecutorService worker = Executors.newSingleThreadExecutor();
    static final int AAC = BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC;
    static final int SBC = BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC;
    static final class Result {
        final String label, detail;
        Result(String label, String detail) {this.label=label; this.detail=detail;}
    }
    static boolean enabled(Context c) {
        return c.getSharedPreferences("codec", 0).getBoolean("automatic", true);
    }
    static void enable(Context c, boolean value) {
        c.getSharedPreferences("codec", 0).edit().putBoolean("automatic", value).apply();
    }
    static boolean hasPermission(Context c) {
        return c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }
    // Only the one device associated with this app. Its address is never stored in the app.
    static BluetoothDevice associated(Context c, BluetoothAdapter bt) {
        List<AssociationInfo> list = c.getSystemService(CompanionDeviceManager.class).getMyAssociations();
        if (list.size()!=1 || list.get(0).getDeviceMacAddress()==null) return null;
        return bt.getRemoteDevice(list.get(0).getDeviceMacAddress().toString().toUpperCase(java.util.Locale.ROOT));
    }
    // The paired name can be edited. It is only a label, never the device identity.
    static String deviceTitle(Context ctx) {
        if (!hasPermission(ctx)) return null;
        try {
            BluetoothAdapter adapter = ctx.getSystemService(BluetoothManager.class).getAdapter();
            BluetoothDevice device = associated(ctx, adapter);
            if (device == null) return null;
            String alias = device.getAlias();
            if (alias != null && !alias.trim().isEmpty()) return alias.trim();
            String name = device.getName();
            return (name == null || name.trim().isEmpty()) ? null : name.trim();
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "Unable to read the associated device label", unavailable);
            return null;
        }
    }
    private static final class Proxy implements BluetoothProfile.ServiceListener, AutoCloseable {
        final BluetoothAdapter adapter;
        final CountDownLatch ready = new CountDownLatch(1);
        volatile BluetoothA2dp profile;
        boolean closed;
        Proxy(BluetoothAdapter adapter) {this.adapter = adapter;}
        @Override public synchronized void onServiceConnected(int id, BluetoothProfile value) {
            if (closed) adapter.closeProfileProxy(id, value);
            else profile = (BluetoothA2dp)value;
            ready.countDown();
        }
        @Override public void onServiceDisconnected(int id) {profile=null; ready.countDown();}
        @Override public synchronized void close() {
            closed=true;
            if (profile!=null) adapter.closeProfileProxy(BluetoothProfile.A2DP, profile);
            profile=null;
        }
    }
    // On this Wear OS build the platform requires a valid CDM association for both calls.
    static BluetoothCodecStatus status(BluetoothA2dp p, BluetoothDevice d) throws Exception {
        Method read=BluetoothA2dp.class.getMethod("getCodecStatus", BluetoothDevice.class);
        return (BluetoothCodecStatus)read.invoke(p,d);
    }
    static BluetoothCodecConfig format(int type) {
        return new BluetoothCodecConfig.Builder().setCodecType(type)
            .setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
            .setSampleRate(BluetoothCodecConfig.SAMPLE_RATE_44100)
            .setBitsPerSample(BluetoothCodecConfig.BITS_PER_SAMPLE_16)
            .setChannelMode(BluetoothCodecConfig.CHANNEL_MODE_STEREO).build();
    }
    static Result describe(BluetoothCodecConfig c) {
        if(c==null) return new Result("未连接", "等待耳机连接");
        int type=c.getCodecType();
        String name=type==AAC?"AAC":type==SBC?"SBC":type==7?"LHDC":"其他";
        String rate=c.getSampleRate()==BluetoothCodecConfig.SAMPLE_RATE_44100?"44.1 kHz":
                c.getSampleRate()==BluetoothCodecConfig.SAMPLE_RATE_48000?"48 kHz":"已连接";
        String depth=c.getBitsPerSample()==BluetoothCodecConfig.BITS_PER_SAMPLE_16?" · 16 bit":
                c.getBitsPerSample()==BluetoothCodecConfig.BITS_PER_SAMPLE_24?" · 24 bit":"";
        return new Result(name, rate+depth);
    }
    static Result run(Context ctx, BluetoothDevice event, int mode) {
        try {
            if (!hasPermission(ctx)) return new Result("未授权","需要蓝牙连接权限");
            BluetoothAdapter bt=ctx.getSystemService(BluetoothManager.class).getAdapter();
            BluetoothDevice d=associated(ctx,bt);
            if (d==null) return new Result("未关联","请关联蓝牙耳机");
            if (event!=null && !d.equals(event)) return null;
            if(!bt.isEnabled()) return new Result("未连接","蓝牙已关闭");
            try(Proxy h = new Proxy(bt)) {
                if (!bt.getProfileProxy(ctx,h,BluetoothProfile.A2DP) || !h.ready.await(2200,TimeUnit.MILLISECONDS) || h.profile==null)
                    return new Result("未连接","蓝牙暂不可用");
                BluetoothA2dp p=h.profile;
                if(mode==AUTO) SystemClock.sleep(550);
                if(p.getConnectionState(d)!=BluetoothProfile.STATE_CONNECTED)
                    return describe(null);
                BluetoothCodecStatus s=status(p,d);
                if (s==null) return describe(null);
                BluetoothCodecConfig current = s.getCodecConfig();
                if (mode==READ || (mode==AUTO && !enabled(ctx))) return describe(current);
                int desired=enabled(ctx)?AAC:SBC;
                if (current!=null && current.getCodecType()==desired) return describe(current);
                BluetoothCodecConfig cfg=format(desired);
                if (!s.isCodecConfigSelectable(cfg)) return describe(current);
                Method change=BluetoothA2dp.class.getMethod("setCodecConfigPreference",BluetoothDevice.class,BluetoothCodecConfig.class);
                change.invoke(p,d,cfg);
                for(int i=0;i<10;i++) {
                    SystemClock.sleep(220);
                    s=status(p,d);
                    if(s==null) return describe(null);
                    current=s.getCodecConfig();
                    if(current!=null && current.getCodecType()==desired) break;
                }
                return describe(current);
            }
        } catch(Exception e) {
            Throwable cause=e instanceof InvocationTargetException ? e.getCause() : e;
            Log.w(TAG,"Codec request failed",cause);
            if(cause instanceof InterruptedException) Thread.currentThread().interrupt();
            return new Result("不可用", cause instanceof SecurityException?"请检查设备关联":"暂时无法获取编码");
        }
    }
}
