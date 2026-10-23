package app.fedilab.castlab.api;

// Append only, see ICastService
oneway interface ICastStateCallback {
    void onStateChanged(String state);
    // Previous or next from the casting notification
    void onCommand(String command);
    // Receivers as a JSON array
    void onDevicesChanged(String devices);
}
