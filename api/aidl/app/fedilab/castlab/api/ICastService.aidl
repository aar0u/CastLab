package app.fedilab.castlab.api;

import android.app.PendingIntent;
import android.os.ParcelFileDescriptor;
import app.fedilab.castlab.api.ICastStateCallback;

// Append only, since transaction ids follow the declaration order
interface ICastService {
    int apiVersion();
    boolean isConnected();
    String deviceName();
    String state();
    // An optional returnIntent reopens the caller from the casting notification
    boolean cast(in ParcelFileDescriptor media, String mimeType, String displayName, in PendingIntent returnIntent);
    // Only http and https are accepted
    boolean castUri(String url, String mimeType, String displayName, in PendingIntent returnIntent);
    // Either a url or a descriptor
    boolean setArtwork(String url, in ParcelFileDescriptor image);
    boolean play();
    boolean pause();
    boolean seek(int positionSeconds);
    boolean setVolume(float volume);
    boolean mute(boolean muted);
    boolean disconnect();
    void registerCallback(ICastStateCallback callback);
    void unregisterCallback(ICastStateCallback callback);
    boolean startDiscovery();
    boolean stopDiscovery();
    String devices();
    boolean connect(String deviceId);
}
