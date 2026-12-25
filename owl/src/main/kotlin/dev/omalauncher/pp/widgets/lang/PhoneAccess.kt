package dev.omalauncher.pp.widgets.lang

internal enum class PhoneAccess(
    val text: String,
) {
    Notifications("read Android notifications (apps, titles and text)"),
    Apps("read installed Android apps (names, packages and icons)"),
    Recent("read the recently opened apps"),
    Drawer("read the launcher's apps (names and icons)"),
    Speech("listen through the microphone after a tap, and read what you say"),
    Location("read the phone's approximate location, once you allow it"),
    Usage("read how long you used each app today"),
    Calendar("read events in the phone's calendars, once you allow it"),
    Calls("read the phone's calls and contacts, once you allow it"),
    Sms("read your text messages, once you allow it"),
    AirPods("read and change the AirPods connected to the phone over Bluetooth, once you allow it"),
    Motion("read how the phone is tilted while it shows"),
    Acceleration("read how the phone is moved and shaken while it shows"),
    Compass("read which way the phone points while it shows"),
    Steps("read how many steps you walked today, once you allow it"),
    Environment("read the phone's air pressure, light, temperature and humidity sensors while it shows"),
    Shortcuts("read an app's shortcuts (the actions its long-press menu offers)"),
    Clipboard("read the clipboard when you tap or long-press"),
    ShowPhotos("show photos you pick on Android"),
    NotificationReply("reply to notifications as you: "),
    NotificationButtons("press the buttons on notifications"),
    NotificationAny("press the buttons on notifications, or reply to them as you with text built from widget values"),
    PlaceCalls("place phone calls when you tap"),
    DeleteCalls("delete calls from the call log when you swipe or tap"),
    SendSms("send text messages when you tap"),
    AppAction("act on an app from the drawer's menu: "),
    Focus("switch focus mode, which hides apps: "),
    Ssh("read the launcher's SSH server: whether it's on, its port, the phone's addresses and the keys that may log in"),
    SshSwitch("turn the launcher's SSH server into Linux on and off"),
    AskAgent("ask the agent: "),
    AskAgentBuilt("ask the agent something built from widget values"),
    ;

    companion object {
        fun covers(command: String) = entries.any { command.startsWith(it.text) }
    }
}
